package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.ComfyChairViewModel
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.ImageScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoScreen
import com.example.ui.screens.WorkflowEditorScreen
import com.example.ui.theme.ComfyChairTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

enum class CaptureScrollTarget(val wireValue: String) {
    FIRST_HORIZONTAL("first_horizontal"),
    FIRST_VERTICAL("first_vertical");

    companion object {
        val ALLOWED_VALUES = entries.map { it.wireValue }
        fun fromWireOrNull(raw: String?): CaptureScrollTarget? {
            if (raw.isNullOrBlank()) return FIRST_HORIZONTAL
            return entries.firstOrNull { it.wireValue.equals(raw.trim(), ignoreCase = true) }
        }
    }
}

class OffscreenCaptureScrollSpec(
    val offsetPx: Int = 0,
    val target: CaptureScrollTarget = CaptureScrollTarget.FIRST_HORIZONTAL
) {
    val scrolledContainers = AtomicInteger(0)
    internal val registeredStates = mutableListOf<ScrollState>()

    internal fun registerIfMatching(isHorizontal: Boolean, state: ScrollState) {
        val matchesTarget = (isHorizontal && target == CaptureScrollTarget.FIRST_HORIZONTAL) ||
            (!isHorizontal && target == CaptureScrollTarget.FIRST_VERTICAL)
        if (matchesTarget && registeredStates.none { it === state }) {
            registeredStates.add(state)
        }
    }
}

val LocalOffscreenCaptureScrollSpec = staticCompositionLocalOf<OffscreenCaptureScrollSpec?> { null }

/**
 * ScrollState helper that behaves identically to [rememberScrollState] during interactive use,
 * while registering with [LocalOffscreenCaptureScrollSpec] during offscreen `capture_ui` renders
 * so clipped horizontal chip/carousel rows and lower vertical content scroll deterministically
 * right after Compose measures their real overflow bounds.
 */
@Composable
fun rememberCaptureAwareScrollState(isHorizontal: Boolean): ScrollState {
    val scrollState = rememberScrollState()
    val captureSpec = LocalOffscreenCaptureScrollSpec.current
    if (captureSpec != null && captureSpec.offsetPx > 0) {
        captureSpec.registerIfMatching(isHorizontal = isHorizontal, state = scrollState)
    }
    return scrollState
}

data class OffscreenCaptureOutcome(
    val pngBytes: ByteArray? = null,
    val base64Png: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val offscreen: Boolean = true,
    val scrollOffsetPx: Int = 0,
    val scrollTarget: String = CaptureScrollTarget.FIRST_HORIZONTAL.wireValue,
    val scrolledContainers: Int = 0,
    val error: String? = null,
    val detail: String? = null
)

/**
 * CR v3 Section B (`capture_ui`) — Genuine Jetpack Compose offscreen component renderer.
 *
 * Locked Decision L1:
 * - Renders ACTUAL target `@Composable` panels (`ImageScreen`, `VideoScreen`, `GalleryScreen`,
 *   `WorkflowEditorScreen`, `SettingsScreen`, or active studio content for `FULL_APP`) bound to
 *   the live [ComfyChairViewModel] state store inside [ComfyChairTheme].
 * - Never draws a synthetic mockup/schematic canvas.
 * - Never switches the user's visible tab, steals focus, or blocks UI input.
 * - Uses a [Mutex] so only one offscreen mount executes at a time, bounded by a 5s timeout.
 * - Mounts outside visible viewport (`translationX = -10_000f`, `alpha = 1f` — never 0-alpha so
 *   hardware buffers allocate reliably).
 */
object UiComponentCaptureManager {

    const val MAX_IMAGE_WIDTH_PX = 1280
    const val MAX_PNG_BYTES = 300 * 1024 // 300KB
    const val MAX_COMBINED_PAYLOAD_BYTES = 640 * 1024 // 655,360 bytes (accommodates ~400KB base64 + state JSON)
    const val CAPTURE_TIMEOUT_MS = 5_000L
    const val MAX_SCROLL_OFFSET_PX = 50_000

    /**
     * Validates optional `scroll_offset_px` and `scroll_target` arguments for `capture_ui`.
     * Returns `spec to null` on success, or `null to errorJson` on invalid/negative input.
     */
    fun parseScrollArguments(argsObj: JSONObject): Pair<OffscreenCaptureScrollSpec?, String?> {
        val offsetPx: Int = if (!argsObj.has("scroll_offset_px")) {
            0
        } else {
            val raw = argsObj.opt("scroll_offset_px")
            val parsed: Int? = when (raw) {
                is Int -> raw
                is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) raw.toInt() else null
                is Double -> if (raw.isFinite() && raw == raw.toLong().toDouble() && raw.toLong() in Int.MIN_VALUE..Int.MAX_VALUE) {
                    raw.toInt()
                } else {
                    null
                }
                is Float -> if (raw.isFinite() && raw == raw.toInt().toFloat()) raw.toInt() else null
                else -> null
            }
            if (parsed == null || parsed < 0 || parsed > MAX_SCROLL_OFFSET_PX) {
                return null to JSONObject().apply {
                    put("error", "invalid_scroll_offset")
                    put("scroll_offset_px", raw ?: JSONObject.NULL)
                    put("detail", "scroll_offset_px must be a non-negative integer between 0 and $MAX_SCROLL_OFFSET_PX.")
                }.toString(2)
            }
            parsed
        }

        val target: CaptureScrollTarget = if (!argsObj.has("scroll_target") || argsObj.isNull("scroll_target")) {
            CaptureScrollTarget.FIRST_HORIZONTAL
        } else {
            val rawTarget = argsObj.opt("scroll_target") as? String
            val resolved = CaptureScrollTarget.fromWireOrNull(rawTarget)
            if (rawTarget == null || resolved == null) {
                return null to JSONObject().apply {
                    put("error", "invalid_scroll_target")
                    put("scroll_target", argsObj.opt("scroll_target") ?: JSONObject.NULL)
                    put("allowed_targets", JSONArray(CaptureScrollTarget.ALLOWED_VALUES))
                    put("detail", "scroll_target must be one of ${CaptureScrollTarget.ALLOWED_VALUES.joinToString(", ")}.")
                }.toString(2)
            }
            resolved
        }

        return OffscreenCaptureScrollSpec(offsetPx = offsetPx, target = target) to null
    }

    val AVAILABLE_PANELS = listOf(
        "FULL_APP",
        "IMAGE_STUDIO",
        "VIDEO_STUDIO",
        "GALLERY",
        "WORKFLOWS",
        "SETTINGS"
    )

    private val captureMutex = Mutex()
    @Volatile
    private var hostActivityRef: WeakReference<ComponentActivity>? = null

    fun registerHostActivity(activity: ComponentActivity) {
        hostActivityRef = WeakReference(activity)
    }

    fun unregisterHostActivity(activity: ComponentActivity) {
        if (hostActivityRef?.get() === activity) {
            hostActivityRef = null
        }
    }

    fun clearHostActivityForTest() {
        hostActivityRef = null
    }

    fun hasActiveHostWindow(): Boolean {
        val act = hostActivityRef?.get() ?: return false
        return !act.isFinishing && !act.isDestroyed && act.window?.decorView is ViewGroup
    }

    /**
     * Captures the real Jetpack Compose component for [panel] offscreen without disturbing the
     * visible tab. Returns [OffscreenCaptureOutcome] with real PNG bytes or an explicit
     * `"capture_unavailable"` error (never a fake schematic or mislabeled active tab screenshot).
     */
    suspend fun capturePanelOffscreen(
        panel: String,
        viewModel: ComfyChairViewModel,
        scrollSpec: OffscreenCaptureScrollSpec = OffscreenCaptureScrollSpec()
    ): OffscreenCaptureOutcome = captureMutex.withLock {
        val activity = hostActivityRef?.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            return@withLock OffscreenCaptureOutcome(
                error = "capture_unavailable",
                detail = "No active host Activity window available for offscreen Compose rendering."
            )
        }
        val decorView = activity.window?.decorView as? ViewGroup
            ?: return@withLock OffscreenCaptureOutcome(
                error = "capture_unavailable",
                detail = "Host Activity window decorView is unavailable."
            )

        val renderAttempt: Pair<Bitmap?, String?>? = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
            renderTargetComposableToBitmap(activity, decorView, panel, viewModel, scrollSpec)
        }

        val rawBitmap = renderAttempt?.first
        if (rawBitmap == null) {
            val detailMsg = renderAttempt?.second
                ?: "Offscreen Compose render timed out after ${CAPTURE_TIMEOUT_MS}ms for panel $panel."
            return@withLock OffscreenCaptureOutcome(
                error = "capture_unavailable",
                detail = detailMsg
            )
        }

        // Perform downscaling, PNG budget enforcement (<=300KB), and Base64 encoding off the main thread
        withContext(Dispatchers.Default) {
            try {
                val (pngBytes, finalWidth, finalHeight) = encodeWithinBudget(
                    source = rawBitmap,
                    maxWidthPx = MAX_IMAGE_WIDTH_PX,
                    maxPngBytes = MAX_PNG_BYTES
                )
                val b64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
                OffscreenCaptureOutcome(
                    pngBytes = pngBytes,
                    base64Png = b64,
                    width = finalWidth,
                    height = finalHeight,
                    offscreen = true,
                    scrollOffsetPx = scrollSpec.offsetPx,
                    scrollTarget = scrollSpec.target.wireValue,
                    scrolledContainers = scrollSpec.scrolledContainers.get()
                )
            } catch (e: Exception) {
                OffscreenCaptureOutcome(
                    error = "capture_unavailable",
                    detail = e.message ?: "PNG encoding failed"
                )
            } finally {
                if (!rawBitmap.isRecycled) {
                    rawBitmap.recycle()
                }
            }
        }
    }

    private suspend fun renderTargetComposableToBitmap(
        activity: ComponentActivity,
        decorView: ViewGroup,
        panel: String,
        viewModel: ComfyChairViewModel,
        scrollSpec: OffscreenCaptureScrollSpec
    ): Pair<Bitmap?, String?> = withContext(Dispatchers.Main) {
        val targetWidth = decorView.width.takeIf { it >= 360 }?.coerceAtMost(MAX_IMAGE_WIDTH_PX) ?: 1080
        // Generous vertical viewport (2000..2400px) ensures full studio controls (incl. Moss toggle) render
        val targetHeight = decorView.height.takeIf { it >= 640 }?.coerceIn(2000, 2400) ?: 2000

        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            // Position outside visible bounds rather than 0-alpha so hardware buffers allocate reliably
            translationX = -10_000f
            alpha = 1f
        }

        try {
            composeView.setContent {
                CompositionLocalProvider(LocalOffscreenCaptureScrollSpec provides scrollSpec) {
                    RenderReadOnlyPanelComposable(panel = panel, viewModel = viewModel)
                }
            }

            decorView.addView(
                composeView,
                ViewGroup.LayoutParams(targetWidth, targetHeight)
            )

            // Wait for Compose composition & initial layout pass
            awaitUiFrame(composeView)

            val wSpec = View.MeasureSpec.makeMeasureSpec(targetWidth, View.MeasureSpec.EXACTLY)
            val hSpec = View.MeasureSpec.makeMeasureSpec(targetHeight, View.MeasureSpec.EXACTLY)
            composeView.measure(wSpec, hSpec)
            composeView.layout(0, 0, targetWidth, targetHeight)

            // Allow one additional frame after layout for state-backed Compose nodes to commit
            awaitUiFrame(composeView)
            composeView.measure(wSpec, hSpec)
            composeView.layout(0, 0, targetWidth, targetHeight)

            // Apply requested scroll_offset_px synchronously now that Compose has measured real maxValue bounds
            if (scrollSpec.offsetPx > 0) {
                for (st in scrollSpec.registeredStates.toList()) {
                    if (st.maxValue in 1 until Int.MAX_VALUE) {
                        val clamped = scrollSpec.offsetPx.coerceAtMost(st.maxValue)
                        if (st.value != clamped) {
                            st.scrollTo(clamped)
                            scrollSpec.scrolledContainers.incrementAndGet()
                        }
                    }
                }
                awaitUiFrame(composeView)
                composeView.measure(wSpec, hSpec)
                composeView.layout(0, 0, targetWidth, targetHeight)
            }

            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            composeView.draw(canvas)

            // If we're capturing FULL_APP on API 26+ with a live hardware window, optionally attempt PixelCopy
            // when the compose canvas was completely empty, while keeping the offscreen render as primary.
            if (panel == "FULL_APP" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isBitmapUniform(bitmap)) {
                val pixelCopyBitmap = tryPixelCopyWindow(activity, decorView, targetWidth, targetHeight)
                if (pixelCopyBitmap != null) {
                    bitmap.recycle()
                    return@withContext pixelCopyBitmap to null
                }
            }

            bitmap to null
        } catch (t: Throwable) {
            val frames = t.stackTrace.take(5).joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            null to "${t::class.java.simpleName}: ${t.message ?: "offscreen render error"} [$frames]"
        } finally {
            runCatching {
                composeView.disposeComposition()
                decorView.removeView(composeView)
            }
        }
    }

    private suspend fun awaitUiFrame(view: View) {
        val deferred = CompletableDeferred<Unit>()
        view.post {
            if (!deferred.isCompleted) deferred.complete(Unit)
        }
        withTimeoutOrNull(800L) { deferred.await() }
    }

    private suspend fun tryPixelCopyWindow(
        activity: ComponentActivity,
        decorView: ViewGroup,
        width: Int,
        height: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val window = activity.window ?: return null
        val vw = decorView.width
        val vh = decorView.height
        if (vw <= 0 || vh <= 0) return null
        val out = Bitmap.createBitmap(vw.coerceAtMost(width), vh.coerceAtMost(height), Bitmap.Config.ARGB_8888)
        val resultDeferred = CompletableDeferred<Int>()
        return runCatching {
            val rect = Rect(0, 0, out.width, out.height)
            PixelCopy.request(
                window,
                rect,
                out,
                { copyResult -> resultDeferred.complete(copyResult) },
                Handler(Looper.getMainLooper())
            )
            val code = withTimeoutOrNull(1_500L) { resultDeferred.await() }
            if (code == PixelCopy.SUCCESS) out else {
                out.recycle()
                null
            }
        }.getOrElse {
            out.recycle()
            null
        }
    }

    private fun isBitmapUniform(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 2 || h <= 2) return true
        val first = bitmap.getPixel(w / 4, h / 4)
        val stepX = (w / 8).coerceAtLeast(1)
        val stepY = (h / 8).coerceAtLeast(1)
        var y = stepY
        while (y < h) {
            var x = stepX
            while (x < w) {
                if (bitmap.getPixel(x, y) != first) return false
                x += stepX
            }
            y += stepY
        }
        return true
    }

    /**
     * Downscales [source] to at most [maxWidthPx] width and encodes PNG <= [maxPngBytes].
     */
    fun encodeWithinBudget(
        source: Bitmap,
        maxWidthPx: Int = MAX_IMAGE_WIDTH_PX,
        maxPngBytes: Int = MAX_PNG_BYTES
    ): Triple<ByteArray, Int, Int> {
        var working: Bitmap = if (source.width > maxWidthPx) {
            val ratio = maxWidthPx.toFloat() / source.width.toFloat()
            Bitmap.createScaledBitmap(
                source,
                maxWidthPx,
                (source.height * ratio).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }

        fun compressPng(bmp: Bitmap): ByteArray {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            return out.toByteArray()
        }

        var pngBytes = compressPng(working)
        var scaleAttempts = 0
        while (pngBytes.size > maxPngBytes && working.width > 320 && scaleAttempts < 6) {
            val nextW = (working.width * 0.80f).roundToInt().coerceAtLeast(320)
            val nextH = (working.height * 0.80f).roundToInt().coerceAtLeast(240)
            val scaled = Bitmap.createScaledBitmap(working, nextW, nextH, true)
            if (working !== source && !working.isRecycled) {
                working.recycle()
            }
            working = scaled
            pngBytes = compressPng(working)
            scaleAttempts++
        }

        val finalW = working.width
        val finalH = working.height
        if (working !== source && !working.isRecycled) {
            working.recycle()
        }
        return Triple(pngBytes, finalW, finalH)
    }

    /**
     * Assembles the final `capture_ui` JSON payload and enforces the 640KB (`655,360` bytes)
     * combined cap in `mode="both"`. If exceeded, drops the image and sets `degraded: "state_only"`.
     */
    fun assembleCapturePayload(
        mode: String,
        panel: String,
        stateObj: JSONObject,
        panelSummary: String,
        captureOutcome: OffscreenCaptureOutcome?,
        maxCombinedBytes: Int = MAX_COMBINED_PAYLOAD_BYTES
    ): String {
        val normalizedMode = mode.trim().lowercase()

        if (normalizedMode == "state") {
            return JSONObject().apply {
                put("panel", panel)
                put("mode", "state")
                put("panel_summary", panelSummary)
                put("state", stateObj)
            }.toString(2)
        }

        if (normalizedMode == "screenshot") {
            if (captureOutcome?.base64Png == null || captureOutcome.error != null) {
                return JSONObject().apply {
                    put("error", "capture_unavailable")
                    put("panel", panel)
                    put("detail", captureOutcome?.detail ?: "Offscreen capture unavailable")
                }.toString(2)
            }
            return JSONObject().apply {
                put("panel", panel)
                put("mode", "screenshot")
                put("panel_summary", panelSummary)
                put("offscreen", captureOutcome.offscreen)
                put("scroll_offset_px", captureOutcome.scrollOffsetPx)
                put("scroll_target", captureOutcome.scrollTarget)
                put("scrolled_containers", captureOutcome.scrolledContainers)
                put("image_mime", "image/png")
                put("width", captureOutcome.width)
                put("height", captureOutcome.height)
                put("png_bytes", captureOutcome.pngBytes?.size ?: 0)
                put("image_base64", captureOutcome.base64Png)
            }.toString(2)
        }

        // mode == "both"
        if (captureOutcome?.base64Png == null || captureOutcome.error != null) {
            return JSONObject().apply {
                put("panel", panel)
                put("mode", "both")
                put("degraded", "state_only")
                put("detail", captureOutcome?.detail ?: "Offscreen capture unavailable")
                put("panel_summary", panelSummary)
                put("state", stateObj)
            }.toString(2)
        }

        val combined = JSONObject().apply {
            put("panel", panel)
            put("mode", "both")
            put("offscreen", captureOutcome.offscreen)
            put("scroll_offset_px", captureOutcome.scrollOffsetPx)
            put("scroll_target", captureOutcome.scrollTarget)
            put("scrolled_containers", captureOutcome.scrolledContainers)
            put("panel_summary", panelSummary)
            put("state", stateObj)
            put("image_mime", "image/png")
            put("width", captureOutcome.width)
            put("height", captureOutcome.height)
            put("png_bytes", captureOutcome.pngBytes?.size ?: 0)
            put("image_base64", captureOutcome.base64Png)
        }.toString(2)

        if (combined.toByteArray(Charsets.UTF_8).size > maxCombinedBytes) {
            return JSONObject().apply {
                put("panel", panel)
                put("mode", "both")
                put("degraded", "state_only")
                put("degraded_reason", "combined_payload_exceeded_${maxCombinedBytes}_bytes")
                put("panel_summary", panelSummary)
                put("state", stateObj)
            }.toString(2)
        }

        return combined
    }

    @Composable
    private fun RenderReadOnlyPanelComposable(
        panel: String,
        viewModel: ComfyChairViewModel
    ) {
        val prefs by viewModel.preferences.collectAsStateWithLifecycle()
        val servers by viewModel.servers.collectAsStateWithLifecycle()
        val lmNodes by viewModel.lmNodes.collectAsStateWithLifecycle()
        val workflows by viewModel.workflows.collectAsStateWithLifecycle()
        val galleryMedia by viewModel.galleryMedia.collectAsStateWithLifecycle()
        val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()
        val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
        val queueState by viewModel.queueState.collectAsStateWithLifecycle()
        val executionProgress by viewModel.executionProgress.collectAsStateWithLifecycle()
        val imageState by viewModel.imageState.collectAsStateWithLifecycle()
        val videoState by viewModel.videoState.collectAsStateWithLifecycle()
        val graphEditorState by viewModel.graphEditorState.collectAsStateWithLifecycle()
        val llmChatUiState by viewModel.llmChatUiState.collectAsStateWithLifecycle()

        ComfyChairTheme(
            themePreference = prefs.themePreference,
            dynamicColor = prefs.dynamicColor
        ) {
            val effectivePanel = if (panel == "FULL_APP") {
                when (viewModel.uiVisibilitySnapshot.value.activeTab.uppercase()) {
                    "VIDEO" -> "VIDEO_STUDIO"
                    "GALLERY" -> "GALLERY"
                    "SETTINGS" -> "SETTINGS"
                    else -> "IMAGE_STUDIO"
                }
            } else {
                panel
            }

            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
            when (effectivePanel) {
                "IMAGE_STUDIO" -> ImageScreen(
                    state = imageState,
                    workflows = workflows,
                    activeServer = activeServer,
                    connectionStatus = connectionStatus,
                    queueState = queueState,
                    executionProgress = executionProgress,
                    onModeChange = {},
                    onSelectWorkflow = {},
                    onUpdateParams = {},
                    onToggleSeedLock = {},
                    onRandomizeSeed = {},
                    onPickSourceImage = {},
                    onSelectServerSourceFile = {},
                    onAddLora = {},
                    onUpdateLora = { _, _ -> },
                    onRemoveLora = {},
                    onOpenMaskEditor = {},
                    onOpenGraphEditor = {},
                    onOpenQueueSheet = {},
                    onInterrupt = {},
                    onGenerate = {},
                    onSendToAiCoPilot = {}
                )

                "VIDEO_STUDIO" -> VideoScreen(
                    state = videoState,
                    workflows = workflows,
                    activeServer = activeServer,
                    connectionStatus = connectionStatus,
                    queueState = queueState,
                    executionProgress = executionProgress,
                    onModeChange = {},
                    onSelectWorkflow = {},
                    onUpdateParams = {},
                    onToggleSeedLock = {},
                    onPickKeyframeImage = {},
                    onAddLora = {},
                    onUpdateLora = { _, _ -> },
                    onRemoveLora = {},
                    onOpenGraphEditor = {},
                    onOpenQueueSheet = {},
                    onInterrupt = {},
                    onGenerateVideo = {},
                    onSendToAiCoPilot = {}
                )

                "GALLERY" -> GalleryScreen(
                    mediaItems = galleryMedia,
                    activeServer = activeServer,
                    connectionStatus = connectionStatus,
                    queueState = queueState,
                    onOpenQueueSheet = {},
                    onDeleteMedia = {},
                    onReuseParams = {},
                    onSendToInpaint = {},
                    onSendToChatCritique = {}
                )

                "WORKFLOWS" -> WorkflowEditorScreen(
                    state = graphEditorState,
                    serverNodeCatalog = connectionStatus.capabilities.nodeCatalog,
                    onBack = {},
                    onSelectNode = {},
                    onMoveNode = { _, _, _ -> },
                    onUpdateWidget = { _, _, _ -> },
                    onLinkSockets = { _, _, _, _ -> },
                    onDisconnectInput = { _, _ -> },
                    onAddNode = {},
                    onDeleteNode = {},
                    onUpdateNotes = {},
                    onSaveWorkflow = {},
                    onAuditInChat = {}
                )

                "SETTINGS" -> SettingsScreen(
                    servers = servers,
                    lmNodes = lmNodes,
                    workflows = workflows,
                    preferences = prefs,
                    activeServer = activeServer,
                    connectionStatus = connectionStatus,
                    queueState = queueState,
                    onOpenQueueSheet = {},
                    onAddServerClick = {},
                    onEditServerClick = {},
                    onActivateServer = {},
                    onDeleteServer = {},
                    onAddLmNodeClick = {},
                    onEditLmNodeClick = {},
                    onActivateLmNode = {},
                    onDeleteLmNode = {},
                    onOpenWorkflowEditor = {},
                    onCreateBlankWorkflow = { _, _ -> },
                    onImportWorkflowJson = { _, _, _ -> },
                    onDeleteWorkflow = {},
                    onExportBackupJson = { "" },
                    onImportBackupJson = {},
                    onThemeChange = {},
                    onDynamicColorChange = {},
                    onCacheOfflineChange = {},
                    onShowWelcomeGuide = {},
                    onQuickInitializeBoth = {},
                    onAutoDetectServers = {},
                    isAutoDetectingServers = false,
                    chatSystemPrompt = llmChatUiState.systemPrompt,
                    chatTemperature = llmChatUiState.temperature,
                    chatMaxTokens = llmChatUiState.maxTokens,
                    chatTopP = llmChatUiState.topP,
                    onUpdateChatTuning = { _, _, _, _ -> },
                    onOpenChatStudio = {}
                )
            }
            }
        }
    }
}
