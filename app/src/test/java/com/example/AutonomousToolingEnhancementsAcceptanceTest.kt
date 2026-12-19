package com.example

import android.util.Base64
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.ServerProfileEntity
import com.example.data.remote.LmStudioApiClient
import com.example.data.local.LlmChatMessageEntity
import com.example.domain.LlmToolCall
import com.example.domain.LlmToolForgeEngine
import com.example.ui.ComfyChairViewModel
import com.example.ui.ImageMode
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AutonomousToolingEnhancementsAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun viewModel(): ComfyChairViewModel =
        ViewModelProvider(composeRule.activity)[ComfyChairViewModel::class.java]

    private fun minimalValidPngBytes(): ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, // PNG magic header
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52, // IHDR chunk
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x02, 0x00, 0x00, 0x00, 0x90.toByte(), 0x77, 0x53, 0xDE.toByte(),
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, // IEND chunk
        0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
    )

    // -------------------------------------------------------------------------
    // C1: devsource bundled in debug APK + project_file(list, build-info.json) + submit_change modify
    // -------------------------------------------------------------------------
    @Test
    fun c1_devsource_listBuildInfoAndSubmitChangeModifyProducesCleanDiff(): Unit = runBlocking {
        composeRule.waitForIdle()
        val vm = viewModel()

        val listBuildInfo = JSONObject(
            vm.executeToolCall(
                LlmToolCall("c1_list", "project_file", """{"action":"list","path":"build-info.json"}""")
            )
        )
        assertFalse("devsource must be bundled in debug tests: $listBuildInfo", listBuildInfo.has("error"))
        val entries = listBuildInfo.getJSONArray("entries")
        assertEquals("build-info.json must appear once without duplicates", 1, entries.length())
        assertEquals("build-info.json", entries.getString(0))
        val buildInfo = listBuildInfo.getJSONObject("build_info")
        assertTrue(buildInfo.has("baseline_kind"))
        assertTrue(buildInfo.has("git_available"))
        assertTrue(buildInfo.has("git_sha"))
        assertEquals("repo_root_relative", buildInfo.getString("path_layout"))

        // Read a real Kotlin file and run submit_change(action="modify") against app/src/main/*
        val targetPath = "app/src/main/java/com/example/domain/LlmToolForgeEngine.kt"
        val readRes = JSONObject(
            vm.executeToolCall(
                LlmToolCall("c1_read", "project_file", """{"action":"read","path":"$targetPath"}""")
            )
        )
        assertFalse("Expected readable source: $readRes", readRes.has("error"))
        val originalText = readRes.getString("content")
        assertTrue(originalText.contains("object LlmToolForgeEngine"))

        val modifiedText = originalText.replace(
            "const val MAX_PIPELINE_STEPS = 8",
            "const val MAX_PIPELINE_STEPS = 10"
        )
        val submitArgs = JSONObject().apply {
            put("title", "C1 Acceptance Patch Verification")
            put("rationale", "Verify submit_change generates clean unified diff against bundled devsource baseline.")
            put(
                "files",
                JSONArray().put(
                    JSONObject()
                        .put("path", targetPath)
                        .put("action", "modify")
                        .put("content", modifiedText)
                )
            )
            put("acceptance_tests", JSONArray().put("git apply --check succeeds cleanly"))
        }
        val submitRes = JSONObject(
            vm.executeToolCall(LlmToolCall("c1_submit", "submit_change", submitArgs.toString()))
        )
        assertTrue("submit_change must succeed: $submitRes", submitRes.getBoolean("ok"))
        val artifactId = submitRes.getString("id")
        val appFilesDir = vm.getApplication<android.app.Application>().filesDir
        val patchFile = File(
            File(appFilesDir, submitRes.getString("queue_dir")),
            submitRes.getString("patch_file")
        )
        assertTrue(
            "Patch file must exist at ${patchFile.absolutePath}; queueFiles=${File(appFilesDir, submitRes.getString("queue_dir")).listFiles()?.map { it.name }}",
            patchFile.exists()
        )
        val patchText = patchFile.readText(Charsets.UTF_8)
        assertTrue(patchText.contains("--- a/$targetPath"))
        assertTrue(patchText.contains("+++ b/$targetPath"))
        assertTrue(patchText.contains("-    const val MAX_PIPELINE_STEPS = 8"))
        assertTrue(patchText.contains("+    const val MAX_PIPELINE_STEPS = 10"))
        assertNotNull("Queued artifact must appear in ViewModel changeRequests", vm.changeRequests.value.firstOrNull { it.id == artifactId })

        // Artifact-level ZipFile check on app-debug.apk
        val debugApk = File("build/outputs/apk/debug/app-debug.apk").takeIf { it.exists() }
            ?: File("app/build/outputs/apk/debug/app-debug.apk")
        assertTrue("Final app-debug.apk must exist at ${debugApk.absolutePath}", debugApk.exists())
        ZipFile(debugApk).use { zip ->
            assertNotNull("assets/devsource/build-info.json missing from APK", zip.getEntry("assets/devsource/build-info.json"))
            assertNotNull("LlmToolForgeEngine.kt missing from APK devsource", zip.getEntry("assets/devsource/$targetPath"))
        }
    }

    // -------------------------------------------------------------------------
    // C2: Multi-line EXPR_CALCULATOR (real \n, literal \\n, shared scope, string literals, single-line no regression)
    // -------------------------------------------------------------------------
    @Test
    fun c2_exprCalculator_multiLineRealAndEscapedNewlines_sharedScopeAndStringLiterals(): Unit = runBlocking {
        composeRule.waitForIdle()
        val vm = viewModel()

        // 1) Acceptance repro with literal escaped `\n` as emitted in LLM JSON tool arguments
        val literalNewlineArgs = JSONObject().apply {
            put("action", "create")
            put("name", "calc_multiline_escaped")
            put("description", "Multi-line calculator with escaped newline.")
            put("execution_type", LlmToolForgeEngine.EXEC_EXPR_CALCULATOR)
            put("endpoint_or_template", "a = 40 * 2\\nb = a + 1")
            put("invoke_immediately", true)
            put("test_arguments", JSONObject())
        }
        val escapedCreate = JSONObject(
            vm.executeToolCall(LlmToolCall("c2_1", LlmToolForgeEngine.FORGE_TOOL_NAME, literalNewlineArgs.toString()))
        )
        assertEquals("created", escapedCreate.getString("status"))
        val escapedInv = escapedCreate.getJSONObject("invocation_result")
        assertEquals("success", escapedInv.getString("status"))
        assertEquals(80, escapedInv.getInt("a"))
        assertEquals(81, escapedInv.getInt("b"))
        assertEquals(80, escapedInv.getJSONObject("results").getInt("a"))
        assertEquals(81, escapedInv.getJSONObject("results").getInt("b"))

        // 2) Exact Bug B2 repro: `result = 40 * 2\nlabel = "forge OK"` with literal `\n`
        val b2Repro = JSONObject(
            LlmToolForgeEngine.executeExprCalculator(
                toolName = "b2_repro",
                script = """result = 40 * 2\nlabel = "forge OK"""",
                argsJson = "{}"
            )
        )
        assertEquals("success", b2Repro.getString("status"))
        assertEquals(80, b2Repro.getInt("result"))
        assertEquals("forge OK", b2Repro.getString("label"))
        assertEquals(80, b2Repro.getJSONObject("results").getInt("result"))
        assertEquals("forge OK", b2Repro.getJSONObject("results").getString("label"))

        // 3) Real CRLF newlines + single-line template (no regression)
        val crlfOut = JSONObject(
            LlmToolForgeEngine.executeExprCalculator(
                toolName = "crlf_calc",
                script = "a = 40 * 2\r\nb = a + 1",
                argsJson = "{}"
            )
        )
        assertEquals(80, crlfOut.getInt("a"))
        assertEquals(81, crlfOut.getInt("b"))

        val singleLineOut = JSONObject(
            LlmToolForgeEngine.executeExprCalculator(
                toolName = "single_calc",
                script = "40 * 2",
                argsJson = "{}"
            )
        )
        assertEquals("success", singleLineOut.getString("status"))
        assertEquals(80, singleLineOut.getInt("result"))

        vm.executeToolCall(LlmToolCall("c2_del", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"delete","name":"calc_multiline_escaped"}"""))
    }

    // -------------------------------------------------------------------------
    // C3: Img2Img / denoise / batch_size on configure_image_studio + POST /upload/image on comfy_api
    // -------------------------------------------------------------------------
    @Test
    fun c3_configureImageStudio_img2imgDenoiseBatch_andComfyApiUploadImage() {
        composeRule.waitForIdle()
        val vm = viewModel()
        val pngBytes = minimalValidPngBytes()
        val capturedPromptGraphs = CopyOnWriteArrayList<JSONObject>()
        val capturedUploadRawBodies = CopyOnWriteArrayList<ByteArray>()
        val uploadedNames = CopyOnWriteArrayList<String>()

        val mockComfy = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        mockComfy.createContext("/system_stats") { ex ->
            val resp = """{"system":{"os":"linux","comfyui_version":"0.3.10"},"devices":[{"name":"RTX 4090","type":"cuda","vram_total":25769803776,"vram_free":20000000000}]}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        mockComfy.createContext("/object_info/CheckpointLoaderSimple") { ex ->
            val resp = """{"CheckpointLoaderSimple":{"input":{"required":{"ckpt_name":[["sdxl_base.safetensors"]]}}}}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        mockComfy.createContext("/view") { ex ->
            val query = ex.requestURI.rawQuery.orEmpty()
            if (query.contains("filename=X.png") && query.contains("type=output")) {
                ex.responseHeaders.add("Content-Type", "image/png")
                ex.sendResponseHeaders(200, pngBytes.size.toLong())
                ex.responseBody.use { it.write(pngBytes) }
            } else {
                ex.sendResponseHeaders(404, -1)
                ex.close()
            }
        }
        mockComfy.createContext("/upload/image") { ex ->
            val raw = ex.requestBody.readBytes()
            capturedUploadRawBodies.add(raw)
            val rawStr = String(raw, Charsets.ISO_8859_1)
            val nameMatch = Regex("""filename="([^"]+)"""").find(rawStr)?.groupValues?.get(1) ?: "uploaded.png"
            uploadedNames.add(nameMatch)
            val resp = JSONObject()
                .put("name", nameMatch)
                .put("subfolder", "")
                .put("type", "input")
                .toString()
                .toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        mockComfy.createContext("/prompt") { ex ->
            val payload = JSONObject(ex.requestBody.bufferedReader().readText())
            capturedPromptGraphs.add(payload.getJSONObject("prompt"))
            val resp = """{"prompt_id":"pid_img2img_001","number":1}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        mockComfy.createContext("/queue") { ex ->
            val resp = """{"queue_running":[],"queue_pending":[]}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        mockComfy.start()

        try {
            val baseUrl = "http://127.0.0.1:${mockComfy.address.port}"
            vm.saveServer(ServerProfileEntity(name = "Mock Comfy", baseUrl = baseUrl, isActive = true), makeActive = true)
            repeat(80) {
                ShadowLooper.idleMainLooper()
                if (vm.activeServer.value?.baseUrl == baseUrl && vm.connectionStatus.value.isConnected) return@repeat
                Thread.sleep(30)
            }
            assertTrue("Mock ComfyUI must be connected", vm.connectionStatus.value.isConnected)

            // 1) Upload reference image through comfy_api POST /upload/image (multipart base64)
            val pngB64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
            val uploadOut = runBlocking {
                JSONObject(
                    vm.executeToolCall(
                        LlmToolCall(
                            "c3_upload",
                            "comfy_api",
                            JSONObject()
                                .put("method", "POST")
                                .put("path", "/upload/image")
                                .put(
                                    "body",
                                    JSONObject()
                                        .put("filename", "ref_seed.png")
                                        .put("image_base64", pngB64)
                                        .put("overwrite", true)
                                )
                                .toString()
                        )
                    )
                )
            }
            assertFalse("POST /upload/image must be allowlisted: $uploadOut", uploadOut.has("error"))
            assertEquals("ref_seed.png", uploadOut.getString("name"))
            assertEquals("input", uploadOut.getString("type"))
            assertTrue("Uploaded multipart must contain PNG magic header", capturedUploadRawBodies.first().let { bytes ->
                String(bytes, Charsets.ISO_8859_1).contains("\u0089PNG")
            })

            // 2) configure_image_studio(init_image_path="X.png", denoise=0.55, batch_size=2, queue_immediately=true)
            val img2imgOut = runBlocking {
                JSONObject(
                    vm.executeToolCall(
                        LlmToolCall(
                            "c3_img2img",
                            "configure_image_studio",
                            JSONObject()
                                .put("positive_prompt", "Refined cybernetic owl portrait")
                                .put("init_image_path", "X.png")
                                .put("denoise", 0.55)
                                .put("batch_size", 2)
                                .put("seed", 424242)
                                .put("queue_immediately", true)
                                .toString()
                        )
                    )
                )
            }
            assertEquals("success", img2imgOut.getString("status"))
            assertEquals("pid_img2img_001", img2imgOut.getString("prompt_id"))
            assertEquals("X.png", img2imgOut.getString("init_image_path"))
            assertEquals(0.55, img2imgOut.getDouble("denoise"), 0.001)
            assertEquals(2, img2imgOut.getInt("batch_size"))
            assertEquals(ImageMode.IMG2IMG, vm.imageState.value.mode)

            // Verify auto-promotion copied output/X.png to input/ via /upload/image
            assertTrue("Expected X.png auto-staged via /upload/image: $uploadedNames", uploadedNames.contains("X.png"))

            // Verify queued graph has LoadImage -> VAEEncode -> RepeatLatentBatch -> KSampler(denoise=0.55) and NO Empty*LatentImage
            assertEquals("Expected 1 queued prompt", 1, capturedPromptGraphs.size)
            val graph = capturedPromptGraphs[0]
            val nodeTypes = mutableMapOf<String, JSONObject>()
            graph.keys().forEach { id ->
                val node = graph.getJSONObject(id)
                nodeTypes[node.getString("class_type")] = node
            }
            assertTrue("Queued graph must contain LoadImage: ${nodeTypes.keys}", nodeTypes.containsKey("LoadImage"))
            assertTrue("Queued graph must contain VAEEncode: ${nodeTypes.keys}", nodeTypes.containsKey("VAEEncode"))
            assertTrue("Queued graph must contain RepeatLatentBatch for batch_size=2: ${nodeTypes.keys}", nodeTypes.containsKey("RepeatLatentBatch"))
            assertFalse("Orphan EmptyLatentImage must be removed", nodeTypes.containsKey("EmptyLatentImage"))
            assertFalse("Orphan EmptySD3LatentImage must be removed", nodeTypes.containsKey("EmptySD3LatentImage"))
            assertEquals("X.png", nodeTypes["LoadImage"]!!.getJSONObject("inputs").getString("image"))
            assertEquals(2, nodeTypes["RepeatLatentBatch"]!!.getJSONObject("inputs").getInt("amount"))
            assertEquals(0.55, nodeTypes["KSampler"]!!.getJSONObject("inputs").getDouble("denoise"), 0.001)

            // 3) Clearing init_image_path="" returns to TXT2IMG with denoise=1.0
            runBlocking {
                vm.executeToolCall(
                    LlmToolCall("c3_clear", "configure_image_studio", """{"init_image_path":""}""")
                )
            }
            assertEquals(ImageMode.TXT2IMG, vm.imageState.value.mode)
            assertEquals(1.0f, vm.imageState.value.params.denoise, 0.001f)
        } finally {
            mockComfy.stop(0)
        }
    }

    // -------------------------------------------------------------------------
    // C4: Binary/base64 responses for HTTP_REQUEST forge engine + PNG header decode + 2MB cap + VLM attachment
    // -------------------------------------------------------------------------
    @Test
    fun c4_httpRequestForge_responseModeBase64_decodesValidPngHeader_andEnforces2MbCap(): Unit = runBlocking {
        composeRule.waitForIdle()
        val vm = viewModel()
        val pngBytes = minimalValidPngBytes()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/view") { ex ->
            val query = ex.requestURI.rawQuery.orEmpty()
            if (query.contains("huge.png")) {
                val oversized = ByteArray(2 * 1024 * 1024 + 256) { 0x41 }
                ex.responseHeaders.add("Content-Type", "image/png")
                ex.sendResponseHeaders(200, oversized.size.toLong())
                ex.responseBody.use { it.write(oversized) }
            } else {
                ex.responseHeaders.add("Content-Type", "image/png")
                ex.sendResponseHeaders(200, pngBytes.size.toLong())
                ex.responseBody.use { it.write(pngBytes) }
            }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val forgeSpec = JSONObject().apply {
                put("action", "create")
                put("name", "fetch_comfy_render")
                put("description", "Downloads a ComfyUI output image as base64 for inspection.")
                put("execution_type", LlmToolForgeEngine.EXEC_HTTP_REQUEST)
                put("http_method", "GET")
                put("endpoint_or_template", "$baseUrl/view?filename={{filename}}&type=output")
                put("response_mode", "base64")
                put(
                    "parameters",
                    JSONArray().put(JSONObject().put("name", "filename").put("type", "string").put("required", true))
                )
            }
            val created = JSONObject(
                vm.executeToolCall(LlmToolCall("c4_create", LlmToolForgeEngine.FORGE_TOOL_NAME, forgeSpec.toString()))
            )
            assertEquals("created", created.getString("status"))

            // 1) Fetch valid PNG and verify decoded header is 89 50 4E 47
            val toolOutStr = vm.executeToolCall(
                LlmToolCall("c4_get", "fetch_comfy_render", """{"filename":"render_01.png"}""")
            )
            val toolOut = JSONObject(toolOutStr)
            assertEquals("success", toolOut.getString("status"))
            assertEquals("base64", toolOut.getString("response_mode"))
            assertEquals("image/png", toolOut.getString("content_type"))
            assertEquals(pngBytes.size, toolOut.getInt("byte_length"))
            val decoded = Base64.decode(toolOut.getString("base64"), Base64.DEFAULT)
            assertArrayEquals(pngBytes, decoded)
            assertEquals(0x89.toByte(), decoded[0])
            assertEquals(0x50.toByte(), decoded[1])
            assertEquals(0x4E.toByte(), decoded[2])
            assertEquals(0x47.toByte(), decoded[3])

            // 2) Multimodal message builder attaches image/png as image_url while stripping huge base64 from text
            val msgs = LmStudioApiClient.buildChatMessagesJsonArray(
                augmentedSysPrompt = "sys",
                history = listOf(
                    LlmChatMessageEntity(
                        id = 10L,
                        sessionId = 1L,
                        role = "tool",
                        toolCallId = "c4_get",
                        toolName = "fetch_comfy_render",
                        content = toolOutStr
                    )
                )
            )
            val userAttachmentMsg = msgs.getJSONObject(msgs.length() - 1)
            assertEquals("user", userAttachmentMsg.getString("role"))
            val parts = userAttachmentMsg.getJSONArray("content")
            val imgUrl = parts.getJSONObject(1).getJSONObject("image_url").getString("url")
            assertTrue("Expected data:image/png;base64,... URL", imgUrl.startsWith("data:image/png;base64,"))

            // 3) Chunked base64 slicing works cleanly
            val chunk0 = JSONObject(
                vm.executeToolCall(
                    LlmToolCall("c4_chunk0", "fetch_comfy_render", """{"filename":"render_01.png","chunk_size":24,"chunk_index":0}""")
                )
            )
            assertTrue(chunk0.getBoolean("chunked"))
            assertTrue(chunk0.getBoolean("has_more"))
            assertEquals(24, chunk0.getString("base64").length)

            // 4) >2MB binary response is rejected cleanly by the cap
            val hugeOut = JSONObject(
                vm.executeToolCall(
                    LlmToolCall("c4_huge", "fetch_comfy_render", """{"filename":"huge.png"}""")
                )
            )
            assertEquals("error", hugeOut.getString("status"))
            assertTrue(hugeOut.getString("error").contains("binary_response_too_large"))

            vm.executeToolCall(LlmToolCall("c4_del", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"delete","name":"fetch_comfy_render"}"""))
        } finally {
            server.stop(0)
        }
    }

    // -------------------------------------------------------------------------
    // C5: Control-plane allowlist additions (/interrupt, /free, /revisions)
    // -------------------------------------------------------------------------
    @Test
    fun c5_comfyApi_controlPlaneAllowlist_interruptFreeRevisions_returnUpstreamJsonVerbatim() {
        composeRule.waitForIdle()
        val vm = viewModel()

        val mockComfy = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        mockComfy.createContext("/interrupt") { ex ->
            assertEquals("POST", ex.requestMethod)
            val body = """{"interrupted":true,"prompt_id":"active-123"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        mockComfy.createContext("/free") { ex ->
            assertEquals("POST", ex.requestMethod)
            val reqBody = ex.requestBody.bufferedReader().readText()
            assertTrue(reqBody.contains("unload_models"))
            val body = """{"freed":true,"unload_models":true,"free_memory":true}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        mockComfy.createContext("/revisions") { ex ->
            assertEquals("GET", ex.requestMethod)
            val body = """{"revisions":[{"id":"rev-42","status":"completed"}]}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        mockComfy.start()

        try {
            val baseUrl = "http://127.0.0.1:${mockComfy.address.port}"
            vm.saveServer(ServerProfileEntity(name = "Control Plane Comfy", baseUrl = baseUrl, isActive = true), makeActive = true)
            repeat(60) {
                ShadowLooper.idleMainLooper()
                if (vm.activeServer.value?.baseUrl == baseUrl) return@repeat
                Thread.sleep(20)
            }

            runBlocking {
                val intOut = vm.executeToolCall(
                    LlmToolCall("c5_int", "comfy_api", """{"method":"POST","path":"/interrupt"}""")
                )
                assertEquals("""{"interrupted":true,"prompt_id":"active-123"}""", intOut.trim())

                val freeOut = vm.executeToolCall(
                    LlmToolCall("c5_free", "comfy_api", """{"method":"POST","path":"/free","body":{"unload_models":true,"free_memory":true}}""")
                )
                assertEquals("""{"freed":true,"unload_models":true,"free_memory":true}""", freeOut.trim())

                val revOut = vm.executeToolCall(
                    LlmToolCall("c5_rev", "comfy_api", """{"method":"GET","path":"/revisions"}""")
                )
                assertEquals("""{"revisions":[{"id":"rev-42","status":"completed"}]}""", revOut.trim())

                // Disallowed paths must still be blocked with 403
                val blocked = JSONObject(
                    vm.executeToolCall(
                        LlmToolCall("c5_block", "comfy_api", """{"method":"GET","path":"/etc/passwd"}""")
                    )
                )
                assertEquals(403, blocked.getInt("status"))
            }
        } finally {
            mockComfy.stop(0)
        }
    }

    // -------------------------------------------------------------------------
    // C6: Chatterbox URL auto-discovery (:8345 -> :8810) + persistence + last_connection_error
    // -------------------------------------------------------------------------
    @Test
    fun c6_chatterboxPing_autoDiscoversPort8810FromStale8345_persistsBaseUrlAndSurfacesLastError() {
        // Hermeticity guard: this test verifies port-fallback discovery (stale :8345 -> live :8810) and
        // binds a mock to fixed port 8810, so it requires exclusive use of ports 8810/8345. If a local
        // Chatterbox TTS server or LM Studio is running on those ports, the probe's fallback candidates
        // would hit them and these assertions become environment-dependent (green in CI, red locally).
        val candidatePortsFree = listOf(8810, 8345).all { port ->
            runCatching { ServerSocket(port).use {} }.isSuccess
        }
        // JUnit 4 Assume has no message overload; the comment above explains why this skips.
        Assume.assumeTrue(candidatePortsFree)
        composeRule.waitForIdle()
        val vm = viewModel()

        // 1) Failing ping records last_connection_error and status surfaces it (never bare "unknown_or_offline")
        val closedPort = ServerSocket(0).use { it.localPort }
        runBlocking {
            val failPing = JSONObject(
                vm.executeToolCall(
                    LlmToolCall(
                        "c6_fail_ping",
                        "configure_chatterbox_tts",
                        """{"action":"ping","base_url":"http://127.0.0.1:$closedPort"}"""
                    )
                )
            )
            assertEquals("offline", failPing.getString("status"))
            assertTrue(failPing.getString("last_connection_error").isNotBlank())

            val failStatus = JSONObject(
                vm.executeToolCall(
                    LlmToolCall("c6_fail_status", "configure_chatterbox_tts", """{"action":"status"}""")
                )
            )
            assertEquals("offline", failStatus.getString("status"))
            assertFalse("Must not return bare unknown_or_offline", failStatus.getString("status") == "unknown_or_offline")
            assertTrue("status must surface last_connection_error", failStatus.getString("last_connection_error").isNotBlank())
        }

        // 2) Live Chatterbox on :8810 with stale :8345 config: one ping discovers :8810, persists it, flips to healthy
        val server8810 = HttpServer.create(InetSocketAddress("127.0.0.1", 8810), 0)
        server8810.createContext("/get_predefined_voices") { ex ->
            val resp = """[{"filename":"Emily.wav"},{"filename":"Adrian.wav"}]""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        server8810.createContext("/api/model-info") { ex ->
            val resp = """{"model":"chatterbox-turbo","device":"cuda:0"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        server8810.start()

        try {
            runBlocking {
                // Set stale :8345 URL first
                val cfgStale = JSONObject(
                    vm.executeToolCall(
                        LlmToolCall(
                            "c6_stale",
                            "configure_chatterbox_tts",
                            """{"action":"configure","base_url":"http://127.0.0.1:8345"}"""
                        )
                    )
                )
                assertEquals("http://127.0.0.1:8345", cfgStale.getString("base_url"))

                // One ping discovers :8810 and persists it
                val pingOk = JSONObject(
                    vm.executeToolCall(
                        LlmToolCall("c6_ping_ok", "configure_chatterbox_tts", """{"action":"ping"}""")
                    )
                )
                assertEquals("healthy", pingOk.getString("status"))
                assertTrue(pingOk.getBoolean("online"))
                assertEquals("http://127.0.0.1:8810", pingOk.getString("base_url"))
                assertTrue("Expected auto_discovered_url=true", pingOk.getBoolean("auto_discovered_url"))
                assertTrue(pingOk.isNull("last_connection_error"))

                // Pump looper so Room flow updates vm.chatterboxConfig
                ShadowLooper.idleMainLooper()

                val healthyStatus = JSONObject(
                    vm.executeToolCall(
                        LlmToolCall("c6_status_ok", "configure_chatterbox_tts", """{"action":"status"}""")
                    )
                )
                assertEquals("healthy", healthyStatus.getString("status"))
                assertEquals("http://127.0.0.1:8810", healthyStatus.getString("base_url"))
                assertTrue(healthyStatus.isNull("last_connection_error"))
            }
        } finally {
            server8810.stop(0)
        }
    }
}
