package com.example

import android.content.Context
import android.util.Base64
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.LlmChatMessageEntity
import com.example.data.local.LmLinkNodeEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.remote.ComfyUiApiClient
import com.example.data.remote.LmStudioApiClient
import com.example.domain.LlmToolCall
import com.example.domain.LlmToolEngine
import com.example.domain.ProjectFileToolEngine
import com.example.domain.WorkflowGraphEngine
import com.example.ui.ComfyChairViewModel
import com.example.ui.ServerConnectionStatus
import com.example.ui.components.OffscreenCaptureOutcome
import com.example.ui.components.UiComponentCaptureManager
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrV3BridgeAcceptanceTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    private fun viewModel(): ComfyChairViewModel =
        ViewModelProvider(composeTestRule.activity)[ComfyChairViewModel::class.java]

    private fun startMockHttpServer(routes: Map<String, Pair<Int, String>>): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val match = routes[path]
            val status = match?.first ?: 404
            val body = match?.second ?: """{"error":"not_found","path":"$path"}"""
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        return server
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun executeToolPumpingUi(vm: ComfyChairViewModel, call: LlmToolCall): String {
        val deferred = CompletableDeferred<String>()
        composeTestRule.activity.lifecycleScope.launch {
            deferred.complete(vm.executeToolCall(call))
        }
        val deadline = System.currentTimeMillis() + 8_000L
        while (!deferred.isCompleted && System.currentTimeMillis() < deadline) {
            composeTestRule.waitForIdle()
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            Thread.sleep(20)
        }
        assertTrue("Tool ${call.name} did not complete within 8s", deferred.isCompleted)
        return deferred.getCompleted()
    }

    @Test
    fun l3_allV3ToolsShipEnabledByDefaultWithZeroConfig() {
        val builtIn = LlmToolEngine.defaultBuiltInTools()
        val byName = builtIn.associateBy { it.name }
        listOf("capture_ui", "project_file", "export_workflow_graph", "get_comfy_server_status").forEach { name ->
            val tool = byName[name]
            assertNotNull("Expected built-in v3 tool '$name' to be registered", tool)
            assertTrue("Expected tool '$name' to ship enabled by default", tool!!.isEnabled)
            assertTrue("Expected tool '$name' to be marked built-in", tool.isBuiltIn)
        }
    }

    @Test
    fun a1_samplerValidation_filtersUppercaseSocketTokensAndLogsDiscarded() = runBlocking {
        val kSamplerJson = """
            {
              "KSampler": {
                "input": {
                  "required": {
                    "sampler_name": [["er_sde", "dpmpp_2m", "SAMPLER", "{}", "  ", "sigmas", "euler", "MODEL"]]
                  }
                }
              }
            }
        """.trimIndent()
        val samplerCustomJson = """
            {
              "SamplerCustom": {
                "input": {
                  "required": {
                    "sampler": [["uni_pc", "GUIDER", "noise", "dpmpp_sde"]]
                  }
                }
              }
            }
        """.trimIndent()
        val http = startMockHttpServer(
            mapOf(
                "/object_info/KSampler" to (200 to kSamplerJson),
                "/object_info/SamplerCustom" to (200 to samplerCustomJson)
            )
        )
        try {
            val client = ComfyUiApiClient()
            val server = ServerProfileEntity(
                id = 101L,
                name = "Mock Comfy A1",
                baseUrl = "http://127.0.0.1:${http.address.port}",
                isActive = true
            )
            val result = client.fetchLiveSamplers(server, forceRefresh = true)
            assertTrue("Expected sampler fetch to succeed", result.isSuccess)
            val samplers = result.getOrThrow()

            assertTrue(samplers.contains("er_sde"))
            assertTrue(samplers.contains("dpmpp_2m"))
            assertTrue(samplers.contains("euler"))
            assertTrue(samplers.contains("uni_pc"))
            assertTrue(samplers.contains("dpmpp_sde"))

            assertFalse("Uppercase SAMPLER must fail regex", samplers.contains("SAMPLER"))
            assertFalse("Malformed braces must fail regex", samplers.contains("{}"))
            assertFalse("Blank entry must fail regex", samplers.contains("  "))
            assertFalse("Blocklisted 'sigmas' must be filtered", samplers.contains("sigmas"))
            assertFalse("Uppercase MODEL must fail regex", samplers.contains("MODEL"))
            assertFalse("Uppercase GUIDER must fail regex", samplers.contains("GUIDER"))
            assertFalse("Blocklisted 'noise' must be filtered", samplers.contains("noise"))

            val discarded = client.getLastDiscardedSamplers()
            assertTrue("Expected SAMPLER in discarded list: $discarded", discarded.contains("SAMPLER"))
            assertTrue("Expected {} in discarded list: $discarded", discarded.contains("{}"))
            assertTrue("Expected sigmas in discarded list: $discarded", discarded.contains("sigmas"))
        } finally {
            http.stop(0)
        }
    }

    @Test
    fun a2_heartbeatAndContextHook_tracksLastSeenAndStaleTransitions() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()
        val statsBody = """
            {
              "system": {"os": "linux", "comfyui_version": "0.3.10", "python_version": "3.11"},
              "devices": [{"name": "RTX 4090", "type": "cuda", "vram_total": 25769803776, "vram_free": 20000000000}]
            }
        """.trimIndent()
        val http = startMockHttpServer(mapOf("/system_stats" to (200 to statsBody)))
        val port = http.address.port
        val server = ServerProfileEntity(
            id = 202L,
            name = "Heartbeat Comfy",
            baseUrl = "http://127.0.0.1:$port",
            isActive = true
        )
        try {
            val t0 = 1_760_000_000_000L
            val ok = vm.performSingleHeartbeatCheck(server, nowMs = t0)
            assertTrue("Heartbeat against live /system_stats must succeed", ok)
            val liveStatus = vm.connectionStatus.value
            assertTrue(liveStatus.isConnected)
            assertEquals(ServerConnectionStatus.formatIsoTimestamp(t0), liveStatus.lastSeenIso)
            assertFalse(liveStatus.isStale(t0 + 10_000L))

            val freshHook = vm.buildLiveStudioContextHook(nowMs = t0 + 10_000L)
            assertTrue("Context hook must include last_seen ISO: $freshHook", freshHook.contains("last_seen=${liveStatus.lastSeenIso}"))
            assertTrue("Context hook must report stale=false when fresh: $freshHook", freshHook.contains("stale=false"))

            // Advance > 60s without new heartbeat -> stale=true
            val agedHook = vm.buildLiveStudioContextHook(nowMs = t0 + 65_000L)
            assertTrue("Context hook must report stale=true after >60s: $agedHook", agedHook.contains("stale=true"))

            // Stop server -> next heartbeat fails -> connected=false, stale=true, preserves last_seen
            http.stop(0)
            val failed = vm.performSingleHeartbeatCheck(server, nowMs = t0 + 70_000L)
            assertFalse("Heartbeat after server stop must fail", failed)
            val offlineStatus = vm.connectionStatus.value
            assertFalse(offlineStatus.isConnected)
            assertEquals(liveStatus.lastSeenIso, offlineStatus.lastSeenIso)
            val offlineHook = vm.buildLiveStudioContextHook(nowMs = t0 + 70_000L)
            assertTrue("Offline hook must emit stale=true: $offlineHook", offlineHook.contains("stale=true"))
            assertTrue("Offline hook must retain last_seen timestamp: $offlineHook", offlineHook.contains("last_seen=${liveStatus.lastSeenIso}"))
        } finally {
            runCatching { http.stop(0) }
        }
    }

    @Test
    fun a3_serverStatusExtendedModels_fetchesCategoriesCapsAt50AndSkips404() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()
        val clipModels60 = (1..60).map { idx -> "clip_model_${idx.toString().padStart(2, '0')}.safetensors" }
        val http = startMockHttpServer(
            mapOf(
                "/system_stats" to (200 to """{"system":{"os":"linux"},"devices":[{"name":"RTX 4090","vram_total":25769803776,"vram_free":20000000000}]}"""),
                "/object_info/KSampler" to (200 to """{"KSampler":{"input":{"required":{"sampler_name":[["euler","dpmpp_2m"]]}}}}"""),
                "/object_info/SamplerCustom" to (404 to """{"error":"not_found"}"""),
                "/models/vae" to (200 to JSONArray(listOf("sdxl_vae.safetensors", "ae.safetensors")).toString()),
                "/models/clip" to (200 to JSONArray(clipModels60).toString()),
                "/models/controlnet" to (404 to """{"error":"not_found"}"""),
                "/models/upscale_models" to (200 to JSONArray(listOf("4x-UltraSharp.pth", "RealESRGAN_x4plus.pth")).toString())
            )
        )
        try {
            val baseUrl = "http://127.0.0.1:${http.address.port}"
            // Verify ComfyUiApiClient.fetchExtendedModelInventory directly first
            val apiClient = ComfyUiApiClient()
            val mockServer = ServerProfileEntity(id = 303L, name = "A3 Server", baseUrl = baseUrl, isActive = true)
            val ext = apiClient.fetchExtendedModelInventory(mockServer)
            assertEquals(listOf("sdxl_vae.safetensors", "ae.safetensors"), ext["vae"])
            assertEquals(60, ext["clip"]?.size)
            assertFalse("404 controlnet endpoint must be skipped", ext.containsKey("controlnet"))
            assertEquals(listOf("4x-UltraSharp.pth", "RealESRGAN_x4plus.pth"), ext["upscale_models"])

            // Activate mock server in ViewModel without mutating persistent onboarding preferences
            vm.setActiveServerForTest(mockServer)
            val deadline = System.currentTimeMillis() + 5_000L
            while (vm.activeServer.value?.baseUrl != baseUrl && System.currentTimeMillis() < deadline) {
                composeTestRule.waitForIdle()
                ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
                Thread.sleep(20)
            }
            assertEquals(baseUrl, vm.activeServer.value?.baseUrl)

            val rawOut = vm.executeToolCall(
                LlmToolCall(
                    id = "call_a3_status",
                    name = "get_comfy_server_status",
                    argumentsJson = """{"include_models": true}"""
                )
            )
            val statusJson = JSONObject(rawOut)
            val vaeArr = statusJson.getJSONArray("vae")
            assertEquals(2, vaeArr.length())
            assertEquals("sdxl_vae.safetensors", vaeArr.getString(0))

            val clipArr = statusJson.getJSONArray("clip")
            assertEquals("clip category must be capped at 50", 50, clipArr.length())
            val clipMeta = statusJson.getJSONObject("clip_meta")
            assertTrue(clipMeta.getBoolean("truncated"))
            assertEquals(60, clipMeta.getInt("total_count"))
            assertTrue(statusJson.getJSONObject("models_truncation").has("clip"))

            assertFalse("404 controlnet category must be skipped in status output", statusJson.has("controlnet"))

            val upscaleArr = statusJson.getJSONArray("upscale_models")
            assertEquals(2, upscaleArr.length())
            assertEquals("4x-UltraSharp.pth", upscaleArr.getString(0))
        } finally {
            vm.setActiveServerForTest(null)
            http.stop(0)
        }
    }

    @Test
    fun b_state_captureUiImageStudioReturnsLiveStateWithoutSwitchingTab() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()
        vm.updateUiVisibilitySnapshot(activeTab = "CHAT", openDialogs = emptyList())

        vm.executeToolCall(
            LlmToolCall(
                id = "stage_img",
                name = "configure_image_studio",
                argumentsJson = """{"positive_prompt": "Architectural studio shot", "moss": false, "seed": 12345}"""
            )
        )

        val out = vm.executeToolCall(
            LlmToolCall(
                id = "cap_state",
                name = "capture_ui",
                argumentsJson = """{"panel": "IMAGE_STUDIO", "mode": "state"}"""
            )
        )
        val json = JSONObject(out)
        assertEquals("IMAGE_STUDIO", json.getString("panel"))
        assertEquals("state", json.getString("mode"))
        assertFalse(json.has("image_base64"))

        val stateObj = json.getJSONObject("state")
        assertEquals(false, stateObj.getBoolean("moss"))
        assertEquals(12345L, stateObj.getLong("seed"))
        assertTrue(json.getString("panel_summary").contains("moss off", ignoreCase = true))
        assertEquals("capture_ui must never switch active tab", "CHAT", vm.uiVisibilitySnapshot.value.activeTab)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun b_liveness_captureUiOffscreenRendersDistinctPngBytesForMossOffVsOn() {
        composeTestRule.waitForIdle()
        val vm = viewModel()
        UiComponentCaptureManager.registerHostActivity(composeTestRule.activity)
        vm.updateUiVisibilitySnapshot(activeTab = "CHAT", openDialogs = emptyList())

        // 1. Capture IMAGE_STUDIO with moss = false
        executeToolPumpingUi(
            vm,
            LlmToolCall(
                id = "stage_moss_off",
                name = "configure_image_studio",
                argumentsJson = """{"positive_prompt": "Brutalist concrete gallery", "moss": false, "seed": 42}"""
            )
        )
        val offRaw = executeToolPumpingUi(
            vm,
            LlmToolCall(
                id = "cap_moss_off",
                name = "capture_ui",
                argumentsJson = """{"panel": "IMAGE_STUDIO", "mode": "both"}"""
            )
        )
        val offJson = JSONObject(offRaw)
        assertFalse("Expected live offscreen capture, not degraded: $offRaw", offJson.has("degraded"))
        assertTrue("Expected offscreen=true", offJson.getBoolean("offscreen"))
        val offB64 = offJson.getString("image_base64")
        val pngOff = Base64.decode(offB64, Base64.DEFAULT)

        // 2. Capture IMAGE_STUDIO with moss = true
        executeToolPumpingUi(
            vm,
            LlmToolCall(
                id = "stage_moss_on",
                name = "configure_image_studio",
                argumentsJson = """{"positive_prompt": "Brutalist concrete gallery", "moss": true, "seed": 42}"""
            )
        )
        val onRaw = executeToolPumpingUi(
            vm,
            LlmToolCall(
                id = "cap_moss_on",
                name = "capture_ui",
                argumentsJson = """{"panel": "IMAGE_STUDIO", "mode": "both"}"""
            )
        )
        val onJson = JSONObject(onRaw)
        assertFalse("Expected live offscreen capture, not degraded: $onRaw", onJson.has("degraded"))
        assertTrue("Expected offscreen=true", onJson.getBoolean("offscreen"))
        val onB64 = onJson.getString("image_base64")
        val pngOn = Base64.decode(onB64, Base64.DEFAULT)

        // Verify valid PNG magic header, width/size budgets, and genuine pixel difference
        fun assertValidPng(bytes: ByteArray) {
            assertTrue("PNG must be non-empty", bytes.size > 100)
            assertTrue("PNG must fit <= 300KB budget (was ${bytes.size})", bytes.size <= UiComponentCaptureManager.MAX_PNG_BYTES)
            assertEquals(0x89.toByte(), bytes[0])
            assertEquals(0x50.toByte(), bytes[1])
            assertEquals(0x4E.toByte(), bytes[2])
            assertEquals(0x47.toByte(), bytes[3])
        }
        assertValidPng(pngOff)
        assertValidPng(pngOn)
        assertTrue(offJson.getInt("width") <= UiComponentCaptureManager.MAX_IMAGE_WIDTH_PX)
        assertTrue(onJson.getInt("width") <= UiComponentCaptureManager.MAX_IMAGE_WIDTH_PX)
        assertFalse(
            "Pixel liveness failed: PNG bytes for moss=false and moss=true must differ!",
            pngOff.contentEquals(pngOn)
        )
        assertEquals("Offscreen capture must not switch active tab", "CHAT", vm.uiVisibilitySnapshot.value.activeTab)
    }

    @Test
    fun b_fallbacks_handlesBogusPanelMissingHostWindowAndOversizedPayload() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()

        // 1. Unknown panel -> panel_not_found
        val bogusRaw = vm.executeToolCall(
            LlmToolCall("cap_bogus", "capture_ui", """{"panel": "BOGUS", "mode": "both"}""")
        )
        val bogusJson = JSONObject(bogusRaw)
        assertEquals("panel_not_found", bogusJson.getString("error"))
        val availablePanels = bogusJson.getJSONArray("available_panels")
        assertTrue(availablePanels.length() >= 6)

        // 2. Missing host window -> screenshot returns capture_unavailable; both degrades to state_only
        UiComponentCaptureManager.clearHostActivityForTest()
        try {
            val screenshotRaw = vm.executeToolCall(
                LlmToolCall("cap_no_host_ss", "capture_ui", """{"panel": "IMAGE_STUDIO", "mode": "screenshot"}""")
            )
            val screenshotJson = JSONObject(screenshotRaw)
            assertEquals("capture_unavailable", screenshotJson.getString("error"))

            val bothRaw = vm.executeToolCall(
                LlmToolCall("cap_no_host_both", "capture_ui", """{"panel": "IMAGE_STUDIO", "mode": "both"}""")
            )
            val bothJson = JSONObject(bothRaw)
            assertEquals("state_only", bothJson.getString("degraded"))
            assertFalse(bothJson.has("image_base64"))
            assertTrue(bothJson.has("state"))
            assertTrue(bothJson.getString("panel_summary").isNotBlank())
        } finally {
            UiComponentCaptureManager.registerHostActivity(composeTestRule.activity)
        }

        // 3. Combined payload > 640KB -> degrades cleanly to state_only
        val hugeBase64 = "A".repeat(700 * 1024)
        val degradedRaw = UiComponentCaptureManager.assembleCapturePayload(
            mode = "both",
            panel = "IMAGE_STUDIO",
            stateObj = JSONObject().put("moss", true),
            panelSummary = "IMAGE_STUDIO: moss on",
            captureOutcome = OffscreenCaptureOutcome(
                pngBytes = ByteArray(500 * 1024),
                base64Png = hugeBase64,
                width = 1280,
                height = 1920,
                offscreen = true
            )
        )
        val degradedJson = JSONObject(degradedRaw)
        assertEquals("state_only", degradedJson.getString("degraded"))
        assertFalse(degradedJson.has("image_base64"))
        assertTrue(degradedJson.getJSONObject("state").getBoolean("moss"))
    }

    @Test
    fun b_transport_lmStudioApiClientDelivers500KbToolResultWithImageUrlUntruncated() = runBlocking {
        // Generate ~500KB base64 payload (~375KB raw bytes) inside a capture_ui tool result
        val rawPngMock = ByteArray(375 * 1024) { idx -> ((idx * 31) and 0xFF).toByte() }
        val largeBase64 = Base64.encodeToString(rawPngMock, Base64.NO_WRAP)
        assertTrue("Expected base64 > 500KB", largeBase64.length >= 500_000)

        val captureToolResultJson = JSONObject().apply {
            put("panel", "IMAGE_STUDIO")
            put("mode", "both")
            put("offscreen", true)
            put("panel_summary", "IMAGE_STUDIO: Text to Image · sd_xl_base_1.0 · moss on · seed 42")
            put("state", JSONObject().put("moss", true).put("seed", 42))
            put("image_mime", "image/png")
            put("width", 1080)
            put("height", 2000)
            put("png_bytes", rawPngMock.size)
            put("image_base64", largeBase64)
        }.toString()

        val capturedRequestBody = AtomicReference<String>("")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            val reqBytes = exchange.requestBody.readBytes()
            capturedRequestBody.set(String(reqBytes, Charsets.UTF_8))
            val sseResponse = "data: {\"choices\":[{\"delta\":{\"content\":\"Screenshot verified\"}}]}\n\ndata: [DONE]\n\n"
            val outBytes = sseResponse.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, outBytes.size.toLong())
            exchange.responseBody.use { it.write(outBytes) }
        }
        server.start()

        try {
            val node = LmLinkNodeEntity(
                id = 505L,
                name = "Transport Test Node",
                baseUrl = "http://127.0.0.1:${server.address.port}",
                preferredModelId = "qwen2.5-vl-7b"
            )
            val messages = listOf(
                LlmChatMessageEntity(
                    sessionId = 1L,
                    role = "user",
                    content = "Capture the Image Studio screen and verify Moss mode."
                ),
                LlmChatMessageEntity(
                    sessionId = 1L,
                    role = "tool",
                    content = captureToolResultJson,
                    toolCallId = "call_capture_1",
                    toolName = "capture_ui"
                )
            )
            val api = LmStudioApiClient()
            val updates = mutableListOf<com.example.data.remote.LlmStreamUpdate>()
            val streamResult = api.streamChatCompletion(
                node = node.copy(systemPrompt = "You are a vision-capable studio agent."),
                modelId = "qwen2.5-vl-7b",
                history = messages,
                onUpdate = { updates.add(it) }
            )

            assertTrue("Expected SSE stream completion to succeed: ${streamResult.exceptionOrNull()}", streamResult.isSuccess)
            assertTrue("Expected at least one SSE stream update", updates.isNotEmpty())

            val receivedBody = capturedRequestBody.get()
            assertTrue(
                "Expected ~500KB+ payload to pass through LM Link transport untruncated (got ${receivedBody.length} bytes)",
                receivedBody.length > 500_000
            )

            val reqJson = JSONObject(receivedBody)
            val msgArray = reqJson.getJSONArray("messages")

            // Find the tool message and the attached vision user message
            var toolMsg: JSONObject? = null
            var visionAttachmentMsg: JSONObject? = null
            for (i in 0 until msgArray.length()) {
                val m = msgArray.getJSONObject(i)
                if (m.optString("role") == "tool") {
                    toolMsg = m
                } else if (m.optString("role") == "user" && m.opt("content") is JSONArray) {
                    visionAttachmentMsg = m
                }
            }

            assertNotNull("Expected role=tool message in request", toolMsg)
            assertNotNull("Expected multimodal image_url attachment message in request", visionAttachmentMsg)

            val toolContent = toolMsg!!.getString("content")
            assertTrue("Tool text must retain panel_summary", toolContent.contains("IMAGE_STUDIO: Text to Image"))
            assertFalse("Tool text must strip raw base64 to avoid duplicating pixels", toolContent.contains(largeBase64.take(128)))

            val contentArr = visionAttachmentMsg!!.getJSONArray("content")
            var extractedImageUrl = ""
            for (i in 0 until contentArr.length()) {
                val block = contentArr.getJSONObject(i)
                if (block.optString("type") == "image_url") {
                    extractedImageUrl = block.getJSONObject("image_url").getString("url")
                }
            }
            assertEquals(
                "image_url data URI must match the complete ~500KB base64 payload untruncated",
                "data:image/png;base64,$largeBase64",
                extractedImageUrl
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun c1_projectFile_listsBuildInfoFirstReadsSourcesAndRejectsTraversalAndBinaries() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. project_file(action="list") surfaces build-info.json first with honest baseline schema and canonical repo-root paths
        val listRaw = vm.executeToolCall(
            LlmToolCall("pf_list", "project_file", """{"action": "list"}""")
        )
        val listJson = JSONObject(listRaw)
        assertFalse("Debug APK must bundle devsource/ assets: $listRaw", listJson.has("error"))
        val entries = listJson.getJSONArray("entries")
        assertTrue("Expected bundled entries in devsource/", entries.length() > 1)
        assertEquals("build-info.json must be surfaced first", "build-info.json", entries.getString(0))
        val entryList = (0 until entries.length()).map { entries.getString(it) }
        assertTrue("Must list canonical app/src/main/ paths", entryList.any { it.startsWith("app/src/main/") })
        assertTrue("Must not list duplicated legacy src/main/ paths", entryList.none { it.startsWith("src/main/") })

        val buildInfo = listJson.getJSONObject("build_info")
        val gitAvailable = buildInfo.getBoolean("git_available")
        val baselineKind = buildInfo.getString("baseline_kind")
        if (gitAvailable) {
            assertEquals("git_commit", baselineKind)
            assertTrue("Real git_sha must be 40-char hex", buildInfo.getString("git_sha").matches(Regex("^[0-9a-fA-F]{40}$")))
        } else {
            assertEquals("workspace_state", baselineKind)
            assertTrue("git_sha must be null when git_available=false", buildInfo.isNull("git_sha"))
        }
        assertFalse("Placeholder workspace-head must never appear", buildInfo.toString().contains("workspace-head"))
        assertTrue("build-info.json must include git_dirty key", buildInfo.has("git_dirty"))
        assertTrue("build-info.json must include built_at", buildInfo.getString("built_at").isNotBlank())
        assertTrue("build-info.json must document baseline_schema", buildInfo.getString("baseline_schema").contains("workspace_state"))
        assertEquals("repo_root_relative", buildInfo.getString("path_layout"))
        assertEquals(BuildConfig.VERSION_NAME, buildInfo.getString("app_version"))

        // 2. Read real bundled Kotlin source and Gradle config via canonical repo-root-relative paths
        val gradleRaw = vm.executeToolCall(
            LlmToolCall("pf_read_gradle", "project_file", """{"action": "read", "path": "app/build.gradle.kts"}""")
        )
        val gradleJson = JSONObject(gradleRaw)
        assertFalse("Reading app/build.gradle.kts must succeed: $gradleRaw", gradleJson.has("error"))
        assertTrue(gradleJson.getString("content").contains("com.aistudio.comfychair.kxmpzq"))

        val kotlinRaw = vm.executeToolCall(
            LlmToolCall(
                "pf_read_kt",
                "project_file",
                """{"action": "read", "path": "app/src/main/java/com/example/domain/ProjectFileToolEngine.kt"}"""
            )
        )
        val kotlinJson = JSONObject(kotlinRaw)
        assertFalse("Reading bundled Kotlin source must succeed: $kotlinRaw", kotlinJson.has("error"))
        assertTrue(kotlinJson.getString("content").contains("object ProjectFileToolEngine"))

        // Legacy duplicated src/main/... path must be rejected with canonical hint
        val legacyRaw = vm.executeToolCall(
            LlmToolCall(
                "pf_read_legacy",
                "project_file",
                """{"action": "read", "path": "src/main/java/com/example/domain/ProjectFileToolEngine.kt"}"""
            )
        )
        assertEquals("path_not_allowed", JSONObject(legacyRaw).getString("error"))

        // 3. Reject path traversal
        val traversalRaw = vm.executeToolCall(
            LlmToolCall("pf_traversal", "project_file", """{"action": "read", "path": "../../etc/hosts"}""")
        )
        assertEquals("path_not_allowed", JSONObject(traversalRaw).getString("error"))

        // 4. Reject binary file
        val binaryRaw = vm.executeToolCall(
            LlmToolCall("pf_binary", "project_file", """{"action": "read", "path": "app/src/main/res/drawable/hero.png"}""")
        )
        assertEquals("binary_file_not_supported", JSONObject(binaryRaw).getString("error"))

        // 5. Missing devsource/ bundle (release APK simulation) -> devsource_not_bundled
        val releaseRaw = ProjectFileToolEngine.execute(
            assetManager = context.assets,
            action = "list",
            rawPath = "",
            devSourceRoot = "missing_release_devsource"
        )
        assertEquals("devsource_not_bundled", JSONObject(releaseRaw).getString("error"))
    }

    @Test
    fun c2_exportWorkflowGraph_exportsSdxlTopologyHandlesMissingIdAndTruncatesAt80Kb() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()

        // 1. Export workflow_id = 1 (SDXL Txt2Img starter preset)
        val sdxlRaw = vm.executeToolCall(
            LlmToolCall("wf_1", "export_workflow_graph", """{"workflow_id": 1}""")
        )
        val sdxlJson = JSONObject(sdxlRaw)
        assertFalse("Expected valid workflow graph export: $sdxlRaw", sdxlJson.has("error"))
        assertEquals(1L, sdxlJson.getLong("workflow_id"))

        val nodesArr = sdxlJson.getJSONArray("nodes")
        val classTypes = (0 until nodesArr.length()).map { nodesArr.getJSONObject(it).getString("class_type") }.toSet()
        assertTrue("Expected CheckpointLoaderSimple", classTypes.contains("CheckpointLoaderSimple"))
        assertTrue("Expected CLIPTextEncode", classTypes.contains("CLIPTextEncode"))
        assertTrue("Expected KSampler", classTypes.contains("KSampler"))
        assertTrue("Expected VAEDecode", classTypes.contains("VAEDecode"))

        val linksArr = sdxlJson.getJSONArray("links")
        assertTrue("Expected directed links between nodes", linksArr.length() >= 4)
        val groupingsArr = sdxlJson.getJSONArray("groupings")
        assertTrue("Expected stage cluster groupings", groupingsArr.length() >= 2)

        val refModels = sdxlJson.getJSONObject("referenced_models")
        val ckpts = refModels.getJSONArray("checkpoints")
        assertTrue("Expected checkpoint in referenced_models", ckpts.length() >= 1)

        // 2. Unknown workflow_id = 999 -> workflow_not_found + available_ids
        val missingRaw = vm.executeToolCall(
            LlmToolCall("wf_999", "export_workflow_graph", """{"workflow_id": 999}""")
        )
        val missingJson = JSONObject(missingRaw)
        assertEquals("workflow_not_found", missingJson.getString("error"))
        assertTrue(missingJson.getJSONArray("available_ids").length() >= 1)

        // 3. 80KB truncation cap on a giant synthetic workflow
        val hugeGraph = JSONObject()
        val bigPrompt = "detailed cinematic studio lighting ".repeat(40)
        for (i in 1..120) {
            hugeGraph.put(
                i.toString(),
                JSONObject().apply {
                    put("class_type", "CLIPTextEncode")
                    put("_meta", JSONObject().put("title", "Huge Prompt Node #$i"))
                    put("inputs", JSONObject().put("text", "$bigPrompt #$i").put("clip", JSONArray().put("1").put(1)))
                }
            )
        }
        val truncatedRaw = WorkflowGraphEngine.exportStructuredWorkflowGraph(
            workflowId = 777L,
            workflowName = "Giant Synthetic Graph",
            category = "IMAGE",
            workflowJson = hugeGraph.toString()
        )
        val truncatedBytes = truncatedRaw.toByteArray(Charsets.UTF_8).size
        assertTrue(
            "Exported workflow must stay <= 80KB (was $truncatedBytes bytes)",
            truncatedBytes <= WorkflowGraphEngine.EXPORT_WORKFLOW_MAX_BYTES
        )
        val truncatedJson = JSONObject(truncatedRaw)
        assertTrue("Expected truncated=true on giant workflow", truncatedJson.getBoolean("truncated"))
        val summaryText = truncatedJson.getString("node_count_summary")
        assertTrue("Expected summary to mention 120 nodes: $summaryText", summaryText.contains("120"))
        assertEquals(120, truncatedJson.getInt("total_nodes"))
        assertTrue(truncatedJson.getInt("included_nodes") < 120)
    }
}
