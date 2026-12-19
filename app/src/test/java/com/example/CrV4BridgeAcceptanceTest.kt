package com.example

import android.content.Context
import android.util.Base64
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ComfyChairRepository
import com.example.data.local.ComfyChairDatabase
import com.example.data.local.GalleryMediaEntity
import com.example.data.local.ChatterboxTtsConfigEntity
import com.example.data.local.LlmChatMessageEntity
import com.example.data.local.LmLinkNodeEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.WorkflowPresetEntity
import com.example.data.remote.ChatterboxTtsClient
import com.example.data.remote.ComfyUiApiClient
import com.example.data.remote.GeneratedOutputFile
import com.example.data.remote.LmStudioApiClient
import com.example.data.remote.ServerCapabilities
import com.example.domain.ChangeRequestEngine
import com.example.domain.CheckpointIntelligenceEngine
import com.example.domain.LlmToolCall
import com.example.domain.LlmToolEngine
import com.example.domain.ResearchToolsEngine
import com.example.ui.ComfyChairViewModel
import com.example.ui.ServerConnectionStatus
import com.example.ui.components.UiComponentCaptureManager
import com.example.ui.components.formatShortGpuName
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrV4BridgeAcceptanceTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    private fun viewModel(): ComfyChairViewModel =
        ViewModelProvider(composeTestRule.activity)[ComfyChairViewModel::class.java]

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

    // =========================================================================
    // Tier 0 (T0-1): Devsource APK Asset Bundling & Dynamic Version Stamp
    // =========================================================================
    @Test
    fun t0_1_devsourceBundle_containsBuildInfoWithGitShaDirtyAndDynamicVersion() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()

        val listRaw = vm.executeToolCall(
            LlmToolCall("t0_list", "project_file", """{"action":"list"}""")
        )
        val listJson = JSONObject(listRaw)
        assertFalse("Debug build must bundle devsource/ assets: $listRaw", listJson.has("error"))
        val entries = listJson.getJSONArray("entries")
        assertTrue("Expected bundled source files in devsource/", entries.length() > 5)
        assertEquals("build-info.json", entries.getString(0))

        val buildInfo = listJson.getJSONObject("build_info")
        assertTrue("baseline_kind must be present", buildInfo.optString("baseline_kind").isNotBlank())
        assertTrue("git_available must be present", buildInfo.has("git_available"))
        assertFalse("Placeholder workspace-head must not be used", buildInfo.toString().contains("workspace-head"))
        if (buildInfo.getBoolean("git_available")) {
            assertEquals("git_commit", buildInfo.getString("baseline_kind"))
            assertTrue(buildInfo.getString("git_sha").matches(Regex("^[0-9a-fA-F]{40}$")))
        } else {
            assertEquals("workspace_state", buildInfo.getString("baseline_kind"))
            assertTrue("git_sha must be null when git_available=false", buildInfo.isNull("git_sha"))
            assertTrue("baseline_note must explain workspace_state", buildInfo.getString("baseline_note").contains("workspace state", ignoreCase = true))
        }
        assertTrue("git_dirty key must be present", buildInfo.has("git_dirty"))
        assertTrue("uncommitted_changes_count key must be present", buildInfo.has("uncommitted_changes_count"))
        assertEquals("repo_root_relative", buildInfo.getString("path_layout"))
        assertEquals(BuildConfig.VERSION_NAME, buildInfo.getString("app_version"))
    }

    // =========================================================================
    // Tier 1 (D-1): fetch_url — SSRF Blocklist, HTML Cleaner, Binary Reject, 8K Cap
    // =========================================================================
    @Test
    fun d1_fetchUrl_blocksPrivateRangesCleansHtmlTruncates8kAndRejectsBinaries() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()

        // 1. SSRF blocklist via tool dispatch (default production handler)
        val blockedUrls = listOf(
            "http://127.0.0.1:8188/system_stats",
            "http://localhost:8188/",
            "http://100.72.60.80:8809/health",     // CGNAT / Tailscale 100.64.0.0/10
            "http://100.64.0.1/",                  // CGNAT lower bound
            "http://100.127.255.254/",             // CGNAT upper bound
            "http://10.0.0.5/",                    // RFC1918
            "http://172.16.10.2/",                 // RFC1918
            "http://192.168.1.1/",                 // RFC1918
            "http://169.254.169.254/latest/meta-data/", // Link-local metadata
            "http://[::1]:8080/",                  // IPv6 loopback
            "http://[fd12:3456:789a::1]/"          // IPv6 ULA fc00::/7
        )
        for (url in blockedUrls) {
            val raw = vm.executeToolCall(
                LlmToolCall("ssrf_${url.hashCode()}", "fetch_url", JSONObject().put("url", url).toString())
            )
            assertEquals(
                "Expected private_range_blocked for $url, got: $raw",
                "private_range_blocked",
                JSONObject(raw).optString("error")
            )
        }

        // Non-http(s) scheme rejected
        val badSchemeRaw = vm.executeToolCall(
            LlmToolCall("ssrf_file", "fetch_url", """{"url":"file:///etc/hosts"}""")
        )
        assertEquals("invalid_scheme", JSONObject(badSchemeRaw).optString("error"))

        // 2. Real HTTP behavior: HTML cleaning + inline links, binary rejection, 8000-char cap, redirect SSRF check
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val binaryReadCounter = AtomicInteger(0)
        server.createContext("/article") { ex ->
            val html = """
                <html>
                  <head><style>.hidden{display:none}</style><script>alert('bad')</script></head>
                  <body>
                    <nav>Top Menu Link</nav>
                    <header>Site Header Banner</header>
                    <main>
                      <h1>ComfyUI Guide</h1>
                      <p>Read the <a href="/docs/nodes">Node Reference</a> for details &amp; examples.</p>
                    </main>
                    <aside>Sidebar Ad</aside>
                    <footer>Copyright Footer</footer>
                  </body>
                </html>
            """.trimIndent().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, html.size.toLong())
            ex.responseBody.use { it.write(html) }
        }
        server.createContext("/large") { ex ->
            val payload = "A".repeat(9500).toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/plain")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/binary") { ex ->
            binaryReadCounter.incrementAndGet()
            val pngBytes = ByteArray(1024) { 0x42 }
            ex.responseHeaders.add("Content-Type", "image/png")
            ex.sendResponseHeaders(200, pngBytes.size.toLong())
            ex.responseBody.use { it.write(pngBytes) }
        }
        server.createContext("/redirect_to_tailscale") { ex ->
            ex.responseHeaders.add("Location", "http://100.72.60.80:8809/health")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.start()
        try {
            // HTML cleaning & inline links
            val articleRaw = ResearchToolsEngine.fetchUrl(
                rawUrl = "http://127.0.0.1:$port/article",
                allowLoopbackForTest = true
            )
            val articleJson = JSONObject(articleRaw)
            assertTrue("Expected ok=true for HTML fetch: $articleRaw", articleJson.optBoolean("ok"))
            val cleaned = articleJson.getString("content")
            assertTrue("Expected heading text preserved", cleaned.contains("ComfyUI Guide"))
            assertTrue(
                "Expected inline markdown link preserved: $cleaned",
                cleaned.contains("[Node Reference](http://127.0.0.1:$port/docs/nodes)")
            )
            assertFalse("Expected <script> stripped", cleaned.contains("alert"))
            assertFalse("Expected <nav> stripped", cleaned.contains("Top Menu Link"))
            assertFalse("Expected <footer> stripped", cleaned.contains("Copyright Footer"))
            assertFalse("Expected <aside> stripped", cleaned.contains("Sidebar Ad"))

            // 8000-char cap
            val largeRaw = ResearchToolsEngine.fetchUrl(
                rawUrl = "http://127.0.0.1:$port/large",
                allowLoopbackForTest = true
            )
            val largeJson = JSONObject(largeRaw)
            assertTrue("Expected truncated=true", largeJson.getBoolean("truncated"))
            assertEquals(9500, largeJson.getInt("total_chars"))
            assertEquals(ResearchToolsEngine.MAX_CONTENT_CHARS, largeJson.getString("content").length)

            // Binary rejection without body
            val binaryRaw = ResearchToolsEngine.fetchUrl(
                rawUrl = "http://127.0.0.1:$port/binary",
                allowLoopbackForTest = true
            )
            val binaryJson = JSONObject(binaryRaw)
            assertEquals("unsupported_content_type", binaryJson.getString("error"))
            assertEquals("image/png", binaryJson.getString("content_type"))
            assertFalse("Must not return body on unsupported content type", binaryJson.has("content"))

            // Redirect to Tailscale CGNAT must still be blocked on redirect hop!
            val redirectRaw = ResearchToolsEngine.fetchUrl(
                rawUrl = "http://127.0.0.1:$port/redirect_to_tailscale",
                allowLoopbackForTest = true
            )
            assertEquals(
                "Redirect to 100.72.60.80 must be blocked",
                "private_range_blocked",
                JSONObject(redirectRaw).optString("error")
            )
        } finally {
            server.stop(0)
        }
    }

    // =========================================================================
    // Tier 1 (D-2): web_search — DDG HTML Parser, 5-Result Cap, Rate Limiter
    // =========================================================================
    @Test
    fun d2_webSearch_parsesDdgHtmlCapsAt5AndRateLimitsFourthRapidCall() = runBlocking {
        ResearchToolsEngine.resetSearchRateLimiterForTest()

        // Ensure existing web_search_instant tool remains registered and unchanged
        val builtIns = LlmToolEngine.defaultBuiltInTools().map { it.name }
        assertTrue("web_search_instant must remain intact", "web_search_instant" in builtIns)
        assertTrue("web_search must be registered", "web_search" in builtIns)
        assertTrue("fetch_url must be registered", "fetch_url" in builtIns)
        assertTrue("submit_change must be registered", "submit_change" in builtIns)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val return429 = AtomicInteger(0)
        server.createContext("/html/") { ex ->
            if (return429.get() == 1) {
                ex.sendResponseHeaders(429, -1)
                ex.close()
                return@createContext
            }
            val ddgHtml = buildString {
                append("<html><body><div id='links'>")
                for (i in 1..7) {
                    append(
                        """
                        <div class="result">
                          <h2 class="result__title">
                            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fdoc$i">ComfyUI Result $i</a>
                          </h2>
                          <a class="result__snippet">Snippet description number $i for ComfyUI node graph.</a>
                        </div>
                        """.trimIndent()
                    )
                }
                append("</div></body></html>")
            }.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, ddgHtml.size.toLong())
            ex.responseBody.use { it.write(ddgHtml) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:$port/html/"
            val t0 = 1_000_000L

            // 1st call succeeds with 5 capped results and unwrapped URLs
            val r1 = JSONObject(
                ResearchToolsEngine.webSearch(
                    query = "comfyui nodes",
                    baseUrl = base,
                    nowMs = t0,
                    allowLoopbackForTest = true
                )
            )
            assertTrue("Expected found=true: $r1", r1.getBoolean("found"))
            assertEquals("comfyui nodes", r1.getString("query"))
            val results = r1.getJSONArray("results")
            assertEquals("Results must be capped at 5", 5, results.length())
            assertEquals("ComfyUI Result 1", results.getJSONObject(0).getString("title"))
            assertEquals("https://example.com/doc1", results.getJSONObject(0).getString("url"))
            assertTrue(results.getJSONObject(0).getString("snippet").contains("Snippet description number 1"))

            // 2nd and 3rd rapid calls within 3s succeed; 4th triggers rate_limited
            assertTrue(
                JSONObject(ResearchToolsEngine.webSearch("q2", base, t0 + 200, true)).optBoolean("found")
            )
            assertTrue(
                JSONObject(ResearchToolsEngine.webSearch("q3", base, t0 + 400, true)).optBoolean("found")
            )
            val r4 = JSONObject(ResearchToolsEngine.webSearch("q4", base, t0 + 600, true))
            assertEquals("4th rapid call within 3s must trigger rate_limited", "rate_limited", r4.optString("error"))

            // After 3s window passes, HTTP 429 from upstream also returns rate_limited
            return429.set(1)
            val r429 = JSONObject(ResearchToolsEngine.webSearch("q5", base, t0 + 4_000, true))
            assertEquals("HTTP 429 must map to rate_limited", "rate_limited", r429.optString("error"))
        } finally {
            server.stop(0)
            ResearchToolsEngine.resetSearchRateLimiterForTest()
        }
    }

    // =========================================================================
    // Tier 1 (D-3): Standing Autonomy Protocol in LM Link Preprocessed Context
    // =========================================================================
    @Test
    fun d3_standingOperatingProtocol_appearsVerbatimInPreprocessedContext() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()

        val hooks = vm.buildPersistentContextHooks()
        assertTrue(
            "Standing operating protocol must appear verbatim in persistent hooks",
            hooks.any { it.contains(ComfyChairViewModel.STANDING_OPERATING_PROTOCOL) }
        )
        assertTrue(
            "Session standing operating protocol must appear verbatim in persistent hooks",
            hooks.any { it.contains(ComfyChairViewModel.SESSION_STANDING_OPERATING_PROTOCOL) }
        )

        // Verify the directives also flow into the real outbound LM Link HTTP payload
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        var capturedPayload = ""
        server.createContext("/v1/chat/completions") { ex ->
            capturedPayload = ex.requestBody.bufferedReader().readText()
            val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"
                .toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, sse.size.toLong())
            ex.responseBody.use { it.write(sse) }
        }
        server.start()
        try {
            val api = LmStudioApiClient()
            val node = LmLinkNodeEntity(
                id = 1L,
                name = "Test LM",
                baseUrl = "http://127.0.0.1:$port",
                systemPrompt = "You are a helpful studio agent."
            )
            val res = api.streamChatCompletion(
                node = node,
                modelId = "test-model",
                history = listOf(LlmChatMessageEntity(sessionId = 1L, role = "user", content = "Check status")),
                activePluginHooks = hooks,
                onUpdate = {}
            )
            assertTrue("Expected stream completion success: ${res.exceptionOrNull()}", res.isSuccess)
            val parsedReq = JSONObject(capturedPayload)
            val systemMessageContent = parsedReq.getJSONArray("messages").getJSONObject(0).getString("content")
            assertTrue(
                "Outbound LM Link system context must contain verbatim standing operating protocol: $systemMessageContent",
                systemMessageContent.contains(ComfyChairViewModel.STANDING_OPERATING_PROTOCOL)
            )
            assertTrue(
                "Outbound LM Link system context must contain verbatim session standing operating protocol: $systemMessageContent",
                systemMessageContent.contains(ComfyChairViewModel.SESSION_STANDING_OPERATING_PROTOCOL)
            )
        } finally {
            server.stop(0)
        }
    }

    // =========================================================================
    // Tier 2 (D-4): submit_change Patch Artifact Pipeline & Queue Management
    // =========================================================================
    @Test
    fun d4_submitChange_writesUnifiedDiffListsCopiesDeletesAndRejectsNoBaseline() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()
        val context: Context = vm.getApplication<android.app.Application>()

        // Read a real bundled file baseline via project_file using canonical repo-root-relative path
        val readRaw = vm.executeToolCall(
            LlmToolCall(
                "sc_read",
                "project_file",
                """{"action":"read","path":"app/src/main/java/com/example/domain/ProjectFileToolEngine.kt"}"""
            )
        )
        val originalText = JSONObject(readRaw).getString("content")
        val modifiedText = originalText.replace(
            "object ProjectFileToolEngine {",
            "// CR v4 patch test marker\nobject ProjectFileToolEngine {"
        )

        // 1. submit_change with modify + create using canonical repo-root-relative paths
        val submitArgs = JSONObject().apply {
            put("title", "Add diagnostic comment to ProjectFileToolEngine")
            put("rationale", "Verify git-apply compatible unified diff generation against devsource baseline.")
            put(
                "files",
                JSONArray()
                    .put(
                        JSONObject().apply {
                            put("path", "app/src/main/java/com/example/domain/ProjectFileToolEngine.kt")
                            put("action", "modify")
                            put("content", modifiedText)
                        }
                    )
                    .put(
                        JSONObject().apply {
                            put("path", "app/src/main/java/com/example/domain/NewHelper.kt")
                            put("action", "create")
                            put("content", "package com.example.domain\n\nobject NewHelper\n")
                        }
                    )
            )
            put("acceptance_tests", JSONArray().put("git apply --check succeeds cleanly"))
        }

        val submitRaw = vm.executeToolCall(
            LlmToolCall("sc_submit", "submit_change", submitArgs.toString())
        )
        val submitJson = JSONObject(submitRaw)
        assertTrue("submit_change must succeed: $submitRaw", submitJson.optBoolean("ok"))
        assertEquals("repo_root_relative", submitJson.optString("path_layout"))
        assertTrue("baseline_kind must be returned", submitJson.optString("baseline_kind").isNotBlank())
        val artifactId = submitJson.getString("id")

        val queueDir = File(context.filesDir, ChangeRequestEngine.QUEUE_RELATIVE_PATH)
        val patchFile = File(queueDir, "$artifactId.patch")
        val metaFile = File(queueDir, "$artifactId.meta.json")
        assertTrue(
            "Expected .patch file in app-private change_requests/queue/ at ${patchFile.absolutePath}; " +
                "queueFiles=${queueDir.listFiles()?.map { it.name }}; submitRaw=$submitRaw",
            patchFile.exists()
        )
        assertTrue("Expected .meta.json file in app-private change_requests/queue/", metaFile.exists())

        val patchText = patchFile.readText(Charsets.UTF_8)
        assertTrue("Patch header must declare Baseline-Kind", patchText.contains("# Baseline-Kind:"))
        assertTrue("Patch header must declare repo-root-relative path layout", patchText.contains("# Path-Layout: repo-root-relative"))
        if (!submitJson.optBoolean("git_available", false)) {
            assertTrue("Workspace-state patch header must explicitly declare workspace_state", patchText.contains("workspace_state"))
        }
        assertTrue("Unified diff must contain --- a/app/src/main header", patchText.contains("--- a/app/src/main/java/com/example/domain/ProjectFileToolEngine.kt"))
        assertTrue("Unified diff must contain +++ b/app/src/main header", patchText.contains("+++ b/app/src/main/java/com/example/domain/ProjectFileToolEngine.kt"))
        assertTrue("Unified diff must contain hunk header", patchText.contains("@@ -"))
        assertTrue("Unified diff must contain added line", patchText.contains("+// CR v4 patch test marker"))
        assertTrue("Created file diff must contain --- /dev/null", patchText.contains("--- /dev/null"))
        assertTrue(
            "Created file diff must contain +++ b/app/src/main/java/com/example/domain/NewHelper.kt",
            patchText.contains("+++ b/app/src/main/java/com/example/domain/NewHelper.kt")
        )

        // 2. Listed in ViewModel changeRequests and clipboard payload formatted properly
        val queued = vm.changeRequests.value.firstOrNull { it.id == artifactId }
        assertNotNull("Artifact must appear in ViewModel changeRequests list", queued)
        val clipboardPayload = ChangeRequestEngine.formatClipboardPayload(queued!!)
        assertTrue(
            "Clipboard payload must document title and baseline provenance: $clipboardPayload",
            clipboardPayload.startsWith("# Title: Add diagnostic comment to ProjectFileToolEngine | Baseline")
        )
        assertFalse("Clipboard payload must never include placeholder workspace-head", clipboardPayload.contains("workspace-head"))
        assertTrue(clipboardPayload.contains("```diff\n"))
        assertTrue(clipboardPayload.endsWith("```"))

        // 3. modify on non-existent or legacy non-canonical src/main baseline -> no_baseline
        val missingBaselineArgs = JSONObject().apply {
            put("title", "Missing baseline test")
            put("rationale", "Should fail cleanly")
            put(
                "files",
                JSONArray().put(
                    JSONObject()
                        .put("path", "app/src/main/java/com/example/DoesNotExist.kt")
                        .put("action", "modify")
                        .put("content", "class X")
                )
            )
            put("acceptance_tests", JSONArray().put("returns no_baseline"))
        }
        val missingRaw = vm.executeToolCall(
            LlmToolCall("sc_missing", "submit_change", missingBaselineArgs.toString())
        )
        assertEquals("no_baseline", JSONObject(missingRaw).optString("error"))

        val legacyAmbiguousArgs = JSONObject().apply {
            put("title", "Legacy src/main path rejection")
            put("rationale", "Prevent ambiguous non-repo-root paths")
            put(
                "files",
                JSONArray().put(
                    JSONObject()
                        .put("path", "src/main/java/com/example/domain/ProjectFileToolEngine.kt")
                        .put("action", "modify")
                        .put("content", modifiedText)
                )
            )
            put("acceptance_tests", JSONArray().put("rejects non-canonical path"))
        }
        val legacyRaw = vm.executeToolCall(
            LlmToolCall("sc_legacy", "submit_change", legacyAmbiguousArgs.toString())
        )
        assertEquals("no_baseline", JSONObject(legacyRaw).optString("error"))

        // 4. Missing devsource bundle (release simulation) -> devsource_not_bundled
        val releaseRaw = ChangeRequestEngine.submitChange(
            context = context,
            assetManager = context.assets,
            args = submitArgs,
            devSourceRoot = "nonexistent_release_devsource"
        )
        assertEquals("devsource_not_bundled", JSONObject(releaseRaw).optString("error"))

        // 5. Delete removes both .patch and .meta.json
        vm.deleteChangeRequest(artifactId)
        assertFalse(".patch file must be deleted", patchFile.exists())
        assertFalse(".meta.json file must be deleted", metaFile.exists())
        assertTrue(vm.changeRequests.value.none { it.id == artifactId })
    }

    // =========================================================================
    // Tier 3 (E-1): Chatterbox TTS Error Distinction, flat_chatterbox Dialect, Toast Dedup
    // =========================================================================
    @Test
    fun e1_chatterboxTts_distinguishesHttp404FromUnreachableSupportsFlatDialectAndDedupsToasts() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = ChatterboxTtsClient(context)

        // Mock a Flat Chatterbox server (/health -> 200, /speak -> WAV bytes, /v1/* -> 404)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val fakeWav = ByteArray(128).apply {
            this[0] = 'R'.code.toByte()
            this[1] = 'I'.code.toByte()
            this[2] = 'F'.code.toByte()
            this[3] = 'F'.code.toByte()
        }
        server.createContext("/health") { ex ->
            val ok = """{"status":"ok"}""".toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, ok.size.toLong())
            ex.responseBody.use { it.write(ok) }
        }
        server.createContext("/speak") { ex ->
            val query = ex.requestURI.rawQuery.orEmpty()
            assertTrue("Expected text query param in /speak: $query", query.contains("text="))
            assertTrue("Expected voice query param in /speak: $query", query.contains("voice=Emily.wav"))
            ex.responseHeaders.add("Content-Type", "audio/wav")
            ex.sendResponseHeaders(200, fakeWav.size.toLong())
            ex.responseBody.use { it.write(fakeWav) }
        }
        server.createContext("/") { ex ->
            val msg = "Not Found".toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(404, msg.size.toLong())
            ex.responseBody.use { it.write(msg) }
        }
        server.start()
        try {
            // 1. E-1a: openai_compatible against server answering 404 on /v1/* must report HTTP 404, NOT unreachable
            val openAiConfig = ChatterboxTtsConfigEntity(
                dialect = ChatterboxTtsClient.DIALECT_OPENAI_COMPATIBLE,
                baseUrl = "http://127.0.0.1:$port",
                voiceId = "Emily.wav"
            )
            // Hermetic probes (no port-fallback candidates): a locally running Chatterbox/LM Studio on
            // 8810/8345 must not shadow the mock or make "unreachable" assertions environment-dependent.
            val pingErr = client.fetchVoicesAndPing(openAiConfig, extraCandidatePorts = emptyList()).exceptionOrNull()
            assertNotNull("Expected failure when /v1/* returns 404", pingErr)
            assertTrue(
                "HTTP 404 must report 'server responded, route not found (HTTP 404)': ${pingErr!!.message}",
                pingErr.message!!.contains("server responded, route not found (HTTP 404)", ignoreCase = true)
            )
            assertFalse(
                "HTTP 404 must NEVER claim 'unreachable': ${pingErr.message}",
                pingErr.message!!.contains("unreachable", ignoreCase = true)
            )

            val synthErr = client.synthesizeSpeechToFile("Hello world", openAiConfig).exceptionOrNull()
            assertNotNull("Expected synthesis failure on /v1/audio/speech 404", synthErr)
            assertTrue(
                "Synthesis HTTP 404 must report route not found: ${synthErr!!.message}",
                synthErr.message!!.contains("server responded, route not found (HTTP 404)", ignoreCase = true)
            )

            // 2. E-1a: Real closed port (connection refused) must report 'server unreachable'
            val closedPort = ServerSocket(0).use { it.localPort }
            val unreachableCfg = openAiConfig.copy(baseUrl = "http://127.0.0.1:$closedPort")
            val connErr = client.fetchVoicesAndPing(unreachableCfg, extraCandidatePorts = emptyList()).exceptionOrNull()
            assertNotNull("Expected failure on closed port", connErr)
            assertTrue(
                "Closed port must report 'server unreachable': ${connErr!!.message}",
                connErr.message!!.contains("server unreachable", ignoreCase = true)
            )

            // 3. E-1b: Switching dialect to flat_chatterbox succeeds end-to-end via /health and /speak
            val flatConfig = openAiConfig.copy(dialect = ChatterboxTtsClient.DIALECT_FLAT_CHATTERBOX)
            val flatPing = client.fetchVoicesAndPing(flatConfig, extraCandidatePorts = emptyList())
            assertTrue("flat_chatterbox ping via /health must succeed: ${flatPing.exceptionOrNull()}", flatPing.isSuccess)

            val flatSynth = client.synthesizeSpeechToFile("Testing flat Chatterbox speech!", flatConfig)
            assertTrue("flat_chatterbox synthesis via /speak must succeed: ${flatSynth.exceptionOrNull()}", flatSynth.isSuccess)
            val audioFile = File(flatSynth.getOrThrow().audioFilePath)
            assertTrue("Expected WAV file written on disk", audioFile.exists() && audioFile.extension == "wav")
            audioFile.delete()
        } finally {
            server.stop(0)
        }

        // 4. E-1c: Toast deduplication — 3 identical errors collapse into 1 banner with count == 3
        vm.dismissToastBanner()
        val repeatedError = "Chatterbox TTS server responded, route not found (HTTP 404)"
        vm.notifyToast(repeatedError)
        vm.notifyToast(repeatedError)
        vm.notifyToast(repeatedError)
        val dedupState = vm.deduplicatedToast.value
        assertNotNull(dedupState)
        assertEquals(repeatedError, dedupState!!.message)
        assertEquals("Three identical toasts must collapse into count == 3", 3, dedupState.count)

        // New distinct message appears immediately with count == 1
        vm.notifyToast("Connected to Chatterbox (:8810)")
        val nextState = vm.deduplicatedToast.value
        assertEquals("Connected to Chatterbox (:8810)", nextState!!.message)
        assertEquals(1, nextState.count)
        vm.dismissToastBanner()
    }

    // =========================================================================
    // Tier 3 (E-2): Idempotent Persistence & Startup Deduplication
    // =========================================================================
    @Test
    fun e2_idempotentPersistence_andStartupDeduplicationAcrossEntities() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ComfyChairDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ComfyChairRepository(
            context = context,
            db = db,
            prefsRepo = UserPreferencesRepository(context),
            api = ComfyUiApiClient()
        )

        val mediaServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = mediaServer.address.port
        mediaServer.createContext("/view") { ex ->
            val bytes = ByteArray(128) { 0x55 }
            ex.responseHeaders.add("Content-Type", "image/png")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        mediaServer.start()

        try {
            // 1. Saving identical server URL twice yields 1 row
            val s1 = repo.saveServer(
                ServerProfileEntity(name = "Home GPU", baseUrl = "http://127.0.0.1:$port", isActive = true)
            )
            val s2 = repo.saveServer(
                ServerProfileEntity(name = "Home GPU Renamed", baseUrl = "http://127.0.0.1:$port/", isActive = true)
            )
            assertEquals("Duplicate server URL must reuse existing ID", s1, s2)
            assertEquals(1, db.serverProfileDao().getAllServersOnce().size)

            // 2. Saving identical workflow 3 times yields 1 row with same ID
            val wf1 = repo.saveWorkflow(
                WorkflowPresetEntity(name = "My Custom SDXL", category = "IMAGE", description = "v1", workflowJson = "{}")
            )
            val wf2 = repo.saveWorkflow(
                WorkflowPresetEntity(name = "My Custom SDXL", category = "IMAGE", description = "v2", workflowJson = "{}")
            )
            val wf3 = repo.saveWorkflow(
                WorkflowPresetEntity(name = "  my custom sdxl ", category = "image", description = "v3", workflowJson = "{}")
            )
            assertEquals(wf1, wf2)
            assertEquals(wf1, wf3)
            assertEquals(1, db.workflowPresetDao().getAllWorkflowsOnce().size)

            // 3. Concurrent gallery caching for the same (promptId, fileName) yields 1 row
            val srv = db.serverProfileDao().getAllServersOnce().first()
            val outFile = GeneratedOutputFile(filename = "render_0001.png", subfolder = "", type = "output", isVideo = false)
            val results = (1..3).map {
                async {
                    repo.cacheOutputToGallery(
                        server = srv,
                        file = outFile,
                        promptId = "prompt-concurrent-1",
                        promptText = "a neon cat",
                        negativePrompt = "",
                        modelName = "sdxl.safetensors",
                        width = 1024,
                        height = 1024,
                        seed = 42L,
                        steps = 20,
                        cfg = 6.0f,
                        sampler = "euler",
                        scheduler = "normal",
                        workflowJson = "{}"
                    )
                }
            }.awaitAll()
            assertTrue(results.all { it != null })
            assertEquals(
                "Concurrent gallery writes for identical prompt+file must produce exactly 1 row",
                1,
                db.galleryMediaDao().getAllMediaOnce().size
            )

            // 4. Seed pre-existing duplicates directly via DAOs -> startup deduplication collapses keeping oldest IDs
            val oldestServerId = db.serverProfileDao().getAllServersOnce().first().id
            db.serverProfileDao().insertServer(
                ServerProfileEntity(name = "Duplicate Home GPU", baseUrl = "http://127.0.0.1:$port", isActive = true)
            )
            val oldestWorkflowId = db.workflowPresetDao().getAllWorkflowsOnce().first().id
            db.workflowPresetDao().insertWorkflow(
                WorkflowPresetEntity(name = "My Custom SDXL", category = "IMAGE", description = "dup", workflowJson = "{}")
            )
            val oldestGalleryId = db.galleryMediaDao().getAllMediaOnce().first().id
            db.galleryMediaDao().insertMedia(
                GalleryMediaEntity(
                    promptId = "prompt-concurrent-1",
                    fileName = "render_0001.png",
                    localFilePath = "/tmp/dup.png",
                    mediaType = "IMAGE",
                    promptText = "dup",
                    negativePrompt = "",
                    modelName = "sdxl.safetensors",
                    width = 1024,
                    height = 1024,
                    seed = 42L,
                    steps = 20,
                    cfg = 6.0f,
                    sampler = "euler",
                    scheduler = "normal",
                    serverName = "Home GPU",
                    workflowJson = "{}"
                )
            )
            val firstLmId = db.lmLinkDao().insertLmNode(
                LmLinkNodeEntity(name = "Rig LM", baseUrl = "http://100.72.60.80:1234", isActive = true)
            )
            db.lmLinkDao().insertLmNode(
                LmLinkNodeEntity(name = "Rig LM Dup", baseUrl = "http://100.72.60.80:1234", isActive = true)
            )

            val report = repo.deduplicateExistingEntitiesOnStartup()
            assertEquals(1, report.collapsedServers)
            assertEquals(1, report.collapsedWorkflows)
            assertEquals(1, report.collapsedGalleryItems)
            assertEquals(1, report.collapsedLmNodes)

            val finalServers = db.serverProfileDao().getAllServersOnce()
            assertEquals(1, finalServers.size)
            assertEquals("Must preserve oldest server ID", oldestServerId, finalServers.first().id)
            assertTrue("Keeper server must remain active", finalServers.first().isActive)

            val finalWorkflows = db.workflowPresetDao().getAllWorkflowsOnce()
            assertEquals(1, finalWorkflows.size)
            assertEquals("Must preserve oldest workflow ID", oldestWorkflowId, finalWorkflows.first().id)

            val finalMedia = db.galleryMediaDao().getAllMediaOnce()
            assertEquals(1, finalMedia.size)
            assertEquals("Must preserve oldest gallery ID", oldestGalleryId, finalMedia.first().id)

            val finalLm = db.lmLinkDao().getAllLmNodesOnce()
            assertEquals(1, finalLm.size)
            assertEquals("Must preserve oldest LM node ID", firstLmId, finalLm.first().id)
        } finally {
            mediaServer.stop(0)
            db.close()
        }
    }

    // =========================================================================
    // Tier 3 (E-3): UI Polish — Short GPU Name, Live Checkpoint Count, Render Smoke
    // =========================================================================
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun e3_uiPolish_shortGpuNameLiveModelInventoryAndCaptureSmoke() {
        // E-3c: GPU name formatting never cuts off model number
        assertEquals(
            "RTX 5090",
            formatShortGpuName("cuda:0 NVIDIA GeForce RTX 5090 : cudaMallocAsync")
        )
        assertEquals(
            "RTX 4090",
            formatShortGpuName("cuda:0 NVIDIA GeForce RTX 4090")
        )
        assertEquals(
            "RX 7900 XTX",
            formatShortGpuName("rocm:0 AMD Radeon RX 7900 XTX")
        )
        assertEquals(
            "A100-SXM4-80GB",
            formatShortGpuName("cuda:0 NVIDIA A100-SXM4-80GB : cudaMallocAsync")
        )

        // E-3d: Live server inventory unification (8 live checkpoints -> exact 8, not inflated 47)
        val liveEight = (1..8).map { "live_ckpt_$it.safetensors" }
        val connectedCatalog = CheckpointIntelligenceEngine.mergeCatalogWithServerModels(
            serverCheckpoints = liveEight,
            serverUnets = emptyList(),
            includeCuratedFallback = false
        )
        assertEquals(
            "Connected catalog must match exact live server model count (8)",
            8,
            connectedCatalog.size
        )
        assertTrue(connectedCatalog.all { it.isServerInstalled })

        val offlineCatalog = CheckpointIntelligenceEngine.mergeCatalogWithServerModels(
            serverCheckpoints = emptyList(),
            serverUnets = emptyList(),
            includeCuratedFallback = true
        )
        assertTrue(
            "Disconnected offline catalog should include curated models",
            offlineCatalog.size >= CheckpointIntelligenceEngine.curatedCheckpoints().size
        )

        // Render IMAGE_STUDIO via capture_ui pumping the Robolectric main looper cleanly
        composeTestRule.waitForIdle()
        val vm = viewModel()
        UiComponentCaptureManager.registerHostActivity(composeTestRule.activity)
        val capRaw = executeToolPumpingUi(
            vm,
            LlmToolCall("e3_cap", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"both"}""")
        )
        val capJson = JSONObject(capRaw)
        assertEquals("both", capJson.getString("mode"))
        assertTrue("Expected live PNG capture from updated ImageScreen: $capRaw", capJson.getInt("png_bytes") > 0)
    }

    // =========================================================================
    // CR v4-R T0-1 MANDATORY BLOCKING GATE: ZipFile inspection of FINAL APKs
    // =========================================================================
    @Test
    fun v4r_t0_1_finalDebugApkZipFile_containsDevSourceBuildInfoAndReleaseHasNone() {
        val userDir = File(System.getProperty("user.dir") ?: ".")
        val debugApkCandidates = listOf(
            File(userDir, "build/outputs/apk/debug/app-debug.apk"),
            File(userDir, "app/build/outputs/apk/debug/app-debug.apk")
        )
        val debugApk = debugApkCandidates.firstOrNull { it.exists() }
        assertNotNull(
            "MANDATORY T0-1 GATE FAILED: final app-debug.apk not found in ${debugApkCandidates.map { it.absolutePath }}",
            debugApk
        )

        ZipFile(debugApk!!).use { zip ->
            val buildInfoEntry = zip.getEntry("assets/devsource/build-info.json")
            assertNotNull(
                "MANDATORY T0-1 GATE FAILED: assets/devsource/build-info.json missing from ${debugApk.absolutePath}",
                buildInfoEntry
            )
            val buildInfoText = zip.getInputStream(buildInfoEntry!!).use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            val json = JSONObject(buildInfoText)
            assertFalse("build-info.json must never contain placeholder workspace-head: $buildInfoText", buildInfoText.contains("workspace-head"))
            assertTrue("baseline_kind must be present: $buildInfoText", json.optString("baseline_kind").isNotBlank())
            assertTrue("git_available must be present: $buildInfoText", json.has("git_available"))
            assertTrue("baseline_schema must document workspace_state: $buildInfoText", json.optString("baseline_schema").contains("workspace_state"))
            assertEquals("repo_root_relative", json.optString("path_layout"))
            if (json.getBoolean("git_available")) {
                assertEquals("git_commit", json.getString("baseline_kind"))
                assertTrue("Real git_sha must be 40-char hex", json.getString("git_sha").matches(Regex("^[0-9a-fA-F]{40}$")))
            } else {
                assertEquals("workspace_state", json.getString("baseline_kind"))
                assertTrue("git_sha must be null when git_available=false", json.isNull("git_sha"))
            }
            assertTrue("built_at must be present and non-blank: $buildInfoText", json.optString("built_at").isNotBlank())
            assertEquals(
                "app_version in APK build-info.json must match BuildConfig.VERSION_NAME",
                BuildConfig.VERSION_NAME,
                json.optString("app_version")
            )
            assertTrue("git_dirty key must be present in build-info.json bytes: $buildInfoText", json.has("git_dirty"))

            var ktFilesCount = 0
            val duplicateLegacyPaths = mutableListOf<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entryName = entries.nextElement().name
                if (entryName.startsWith("assets/devsource/src/main/")) {
                    duplicateLegacyPaths.add(entryName)
                }
                if (entryName.startsWith("assets/devsource/app/src/main/java/com/example/") && entryName.endsWith(".kt")) {
                    ktFilesCount++
                }
            }
            assertTrue(
                "Final debug APK must contain ZERO duplicated legacy assets/devsource/src/main/ entries, found: $duplicateLegacyPaths",
                duplicateLegacyPaths.isEmpty()
            )
            assertTrue(
                "Final debug APK must contain real Kotlin sources under canonical assets/devsource/app/src/main/java/com/example/",
                ktFilesCount >= 10
            )
        }

        // Release artifact check (if release APK or AAB exists on disk, assert ZERO devsource entries)
        val releaseCandidates = listOf(
            File(userDir, "build/outputs/apk/release/app-release.apk"),
            File(userDir, "app/build/outputs/apk/release/app-release.apk"),
            File(userDir, "build/outputs/bundle/release/app-release.aab"),
            File(userDir, "app/build/outputs/bundle/release/app-release.aab")
        ).filter { it.exists() }

        for (releaseArtifact in releaseCandidates) {
            ZipFile(releaseArtifact).use { zip ->
                val leaked = mutableListOf<String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.contains("devsource/", ignoreCase = true)) {
                        leaked.add(name)
                    }
                }
                assertTrue(
                    "Release artifact ${releaseArtifact.absolutePath} must contain ZERO devsource/ entries, found: $leaked",
                    leaked.isEmpty()
                )
            }
        }
    }

    // =========================================================================
    // CR v4-R E-3d: Live Checkpoint Count Matches /models/checkpoints Strictly
    // =========================================================================
    @Test
    fun v4r_e3d_imageScreenSelectorShowsExactLiveCheckpointCountNotUnetsAndOfflineFallbackWhenDisconnected() {
        val vm = viewModel()
        vm.setOptimisticOnboardingForTest(true)
        composeTestRule.waitForIdle()

        // Simulate x-labs server returning 8 /models/checkpoints AND 24 /models/diffusion_models (UNETs)
        val eightCheckpoints = (1..8).map { "xlabs_checkpoint_$it.safetensors" }
        val twentyFourUnets = (1..24).map { "xlabs_unet_$it.gguf" }
        vm.updateConnectionStatusForTest(
            ServerConnectionStatus(
                isConnected = true,
                capabilities = ServerCapabilities(
                    checkpoints = eightCheckpoints,
                    unets = twentyFourUnets
                )
            )
        )
        composeTestRule.waitForIdle()

        // Must display "(8 on server)" — NOT "(32 on server)"
        composeTestRule.onNodeWithTag("image_model_selector")
            .performScrollTo()
            .assert(hasText("Checkpoint (8 on server)", substring = true))

        // Disconnect -> must switch to offline catalog with explicit "offline" wording
        vm.updateConnectionStatusForTest(
            ServerConnectionStatus(isConnected = false, capabilities = ServerCapabilities())
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("image_model_selector")
            .performScrollTo()
            .assert(hasText("offline catalog", substring = true))
    }

    // =========================================================================
    // CR v4-R E-1b: Deduplicated visible_toasts + Max 3 Banners with Overflow
    // =========================================================================
    @Test
    fun v4r_e1b_visibleToastsDeduplicateRapidTtsRepeatsAndCapAtThreeWithOverflow() = runBlocking {
        composeTestRule.waitForIdle()
        val vm = viewModel()
        vm.dismissToastBanner()

        // Trigger repeated Kokoro TTS updates rapidly (including varying ms latency + exact voice repeats)
        vm.notifyToast("Kokoro-82M Ready (190ms · 22 voices)")
        vm.notifyToast("Kokoro-82M Ready (184ms · 22 voices)")
        vm.notifyToast("Active Kokoro voice: Heart (af_heart)")
        vm.notifyToast("Active Kokoro voice: Heart (af_heart)")
        vm.notifyToast("Active Kokoro voice: Heart (af_heart)")

        val stateRaw1 = vm.executeToolCall(
            LlmToolCall("e1b_state1", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"state"}""")
        )
        val state1 = JSONObject(stateRaw1).getJSONObject("state")
        val toasts1 = state1.getJSONArray("visible_toasts")
        assertEquals("Two distinct TTS messages must collapse to exactly 2 entries: $toasts1", 2, toasts1.length())
        assertEquals(0, state1.getInt("visible_toasts_overflow"))

        val byPrefix = (0 until toasts1.length()).associate { i ->
            val obj = toasts1.getJSONObject(i)
            obj.getString("message") to obj.getInt("count")
        }
        assertEquals(
            "Kokoro-82M Ready repeats must collapse into count=2: $byPrefix",
            2,
            byPrefix.entries.first { it.key.startsWith("Kokoro-82M Ready") }.value
        )
        assertEquals(
            "Active Kokoro voice repeats must collapse into count=3: $byPrefix",
            3,
            byPrefix["Active Kokoro voice: Heart (af_heart)"]
        )

        // Add 3 more distinct messages -> total 5 distinct -> capped at 3 visible + 2 overflow
        vm.notifyToast("Distinct Notice 3")
        vm.notifyToast("Distinct Notice 4")
        vm.notifyToast("Distinct Notice 5")

        val stateRaw2 = vm.executeToolCall(
            LlmToolCall("e1b_state2", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"state"}""")
        )
        val state2 = JSONObject(stateRaw2).getJSONObject("state")
        val toasts2 = state2.getJSONArray("visible_toasts")
        assertEquals("Visible toast banners must be capped at 3", 3, toasts2.length())
        assertEquals("Overflow count must reflect 2 hidden banners", 2, state2.getInt("visible_toasts_overflow"))
        vm.dismissToastBanner()
    }

    // =========================================================================
    // CR v4-R NEW (v4.1 item 4): capture_ui scroll_offset_px & Validation
    // =========================================================================
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun v4r_captureUi_scrollOffsetChangesRenderedPixelsAndRejectsInvalidOffsets() {
        // 1. Existing capture_ui schema exposes scroll_offset_px and scroll_target (no separate tool)
        val captureTool = LlmToolEngine.defaultBuiltInTools().firstOrNull { it.name == "capture_ui" }
        assertNotNull("capture_ui tool must exist", captureTool)
        val props = JSONObject(captureTool!!.parametersSchemaJson).getJSONObject("properties")
        assertTrue("capture_ui schema must define scroll_offset_px", props.has("scroll_offset_px"))
        assertTrue("capture_ui schema must define scroll_target", props.has("scroll_target"))

        composeTestRule.waitForIdle()
        val vm = viewModel()
        UiComponentCaptureManager.registerHostActivity(composeTestRule.activity)

        // 2. Negative / invalid scroll_offset_px and invalid scroll_target -> clean precondition error
        val negRaw = executeToolPumpingUi(
            vm,
            LlmToolCall("scr_neg", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"both","scroll_offset_px":-50}""")
        )
        assertEquals("invalid_scroll_offset", JSONObject(negRaw).optString("error"))

        val strRaw = executeToolPumpingUi(
            vm,
            LlmToolCall("scr_str", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"both","scroll_offset_px":"abc"}""")
        )
        assertEquals("invalid_scroll_offset", JSONObject(strRaw).optString("error"))

        val floatRaw = executeToolPumpingUi(
            vm,
            LlmToolCall("scr_flt", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"both","scroll_offset_px":12.5}""")
        )
        assertEquals("invalid_scroll_offset", JSONObject(floatRaw).optString("error"))

        val badTargetRaw = executeToolPumpingUi(
            vm,
            LlmToolCall("scr_tgt", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"both","scroll_offset_px":100,"scroll_target":"diagonal"}""")
        )
        assertEquals("invalid_scroll_target", JSONObject(badTargetRaw).optString("error"))

        // 3. Real pixel difference between scroll_offset_px=0 and scroll_offset_px=200 on IMAGE_STUDIO
        val cap0Raw = executeToolPumpingUi(
            vm,
            LlmToolCall("scr_0", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"both","scroll_offset_px":0,"scroll_target":"first_horizontal"}""")
        )
        val cap0 = JSONObject(cap0Raw)
        assertEquals(0, cap0.getInt("scroll_offset_px"))
        val png0 = Base64.decode(cap0.getString("image_base64"), Base64.DEFAULT)

        val cap200Raw = executeToolPumpingUi(
            vm,
            LlmToolCall("scr_200", "capture_ui", """{"panel":"IMAGE_STUDIO","mode":"both","scroll_offset_px":200,"scroll_target":"first_horizontal"}""")
        )
        val cap200 = JSONObject(cap200Raw)
        assertEquals(200, cap200.getInt("scroll_offset_px"))
        assertEquals("first_horizontal", cap200.getString("scroll_target"))
        assertTrue(
            "Expected at least one overflowing horizontal container scrolled: $cap200Raw",
            cap200.getInt("scrolled_containers") > 0
        )
        val png200 = Base64.decode(cap200.getString("image_base64"), Base64.DEFAULT)

        assertFalse(
            "IMAGE_STUDIO render at scroll_offset_px=200 MUST differ in PNG bytes from scroll_offset_px=0",
            png0.contentEquals(png200)
        )
    }
}
