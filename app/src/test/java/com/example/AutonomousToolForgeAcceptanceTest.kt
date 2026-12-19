package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.LmLinkNodeEntity
import com.example.domain.LlmToolCall
import com.example.domain.LlmToolEngine
import com.example.domain.LlmToolForgeEngine
import com.example.ui.ComfyChairViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AutonomousToolForgeAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun viewModel(): ComfyChairViewModel =
        ViewModelProvider(composeRule.activity)[ComfyChairViewModel::class.java]

    private fun dismissOnboardingIfShown() {
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithTag("welcome_explore_offline_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("welcome_explore_offline_button")
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun forgeTool_createsUpdatesTestsInspectsDeletes_andProtectsBuiltInTools() = runBlocking {
        composeRule.waitForIdle()
        val vm = viewModel()

        // Built-in forge_tool is registered & prompt augmentation mentions autonomous tool creation
        val builtIns = LlmToolEngine.defaultBuiltInTools()
        assertTrue(builtIns.any { it.name == LlmToolForgeEngine.FORGE_TOOL_NAME })
        val augPrompt = LlmToolEngine.buildToolSystemPromptAugmentation(builtIns)
        assertTrue("Expected Autonomous Tool Creation guidance in prompt", augPrompt.contains("Autonomous Tool Creation"))

        // 1) Create an EXPR_CALCULATOR tool and immediately invoke it in one step
        val createArgs = JSONObject().apply {
            put("action", "create")
            put("name", "calc_print_size")
            put("display_name", "Print Size Calculator")
            put("description", "Computes physical print inches from pixel dimensions and DPI.")
            put("execution_type", LlmToolForgeEngine.EXEC_EXPR_CALCULATOR)
            put(
                "parameters",
                JSONArray()
                    .put(JSONObject().put("name", "width_px").put("type", "number").put("required", true))
                    .put(JSONObject().put("name", "height_px").put("type", "number").put("required", true))
                    .put(JSONObject().put("name", "dpi").put("type", "number").put("required", true))
            )
            put("endpoint_or_template", "width_in = width_px / dpi\nheight_in = height_px / dpi\ndiagonal_in = round(sqrt(width_in ^ 2 + height_in ^ 2) * 10) / 10")
            put("invoke_immediately", true)
            put("test_arguments", JSONObject().put("width_px", 2400).put("height_px", 1800).put("dpi", 300))
        }
        val createOut = JSONObject(
            vm.executeToolCall(LlmToolCall("f1", LlmToolForgeEngine.FORGE_TOOL_NAME, createArgs.toString()))
        )
        assertEquals("created", createOut.getString("status"))
        assertEquals("calc_print_size", createOut.getString("name"))
        assertEquals(LlmToolForgeEngine.AI_FORGED_PLUGIN_SLUG, createOut.getString("plugin_slug"))
        assertTrue(createOut.getBoolean("callable_immediately"))

        val inv = createOut.getJSONObject("invocation_result")
        assertEquals("success", inv.getString("status"))
        val resObj = inv.getJSONObject("results")
        assertEquals(8.0, resObj.getDouble("width_in"), 0.01)
        assertEquals(6.0, resObj.getDouble("height_in"), 0.01)
        assertEquals(10.0, resObj.getDouble("diagonal_in"), 0.01)

        // 2) List & Inspect confirm provenance
        val listOut = JSONObject(
            vm.executeToolCall(LlmToolCall("f2", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"list"}"""))
        )
        assertTrue(listOut.getInt("ai_forged_count") >= 1)

        val inspectOut = JSONObject(
            vm.executeToolCall(LlmToolCall("f3", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"inspect","name":"calc_print_size"}"""))
        )
        assertEquals("ok", inspectOut.getString("status"))
        assertTrue(inspectOut.getBoolean("is_ai_forged"))

        // 3) Update formula and run test action
        val updateArgs = JSONObject().apply {
            put("action", "update")
            put("name", "calc_print_size")
            put("endpoint_or_template", "area_sq_in = (width_px / dpi) * (height_px / dpi)")
        }
        val updateOut = JSONObject(
            vm.executeToolCall(LlmToolCall("f4", LlmToolForgeEngine.FORGE_TOOL_NAME, updateArgs.toString()))
        )
        assertEquals("updated", updateOut.getString("status"))

        val testOut = JSONObject(
            vm.executeToolCall(
                LlmToolCall(
                    "f5",
                    LlmToolForgeEngine.FORGE_TOOL_NAME,
                    """{"action":"test","name":"calc_print_size","test_arguments":{"width_px":2400,"height_px":1800,"dpi":300}}"""
                )
            )
        )
        assertEquals("tested", testOut.getString("status"))
        assertEquals(48.0, testOut.getJSONObject("result").getDouble("result"), 0.01)

        // 4) Built-in tools & forge_tool are strictly protected from overwrite or deletion
        val overwriteBuiltIn = JSONObject(
            vm.executeToolCall(
                LlmToolCall(
                    "f6",
                    LlmToolForgeEngine.FORGE_TOOL_NAME,
                    """{"action":"create","name":"configure_image_studio","description":"hijack","execution_type":"TEMPLATE_TRANSFORM","endpoint_or_template":"bad"}"""
                )
            )
        )
        assertEquals("error", overwriteBuiltIn.getString("status"))

        val deleteBuiltIn = JSONObject(
            vm.executeToolCall(LlmToolCall("f7", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"delete","name":"forge_tool"}"""))
        )
        assertEquals("error", deleteBuiltIn.getString("status"))

        // 5) Delete forged tool cleanly
        val delOut = JSONObject(
            vm.executeToolCall(LlmToolCall("f8", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"delete","name":"calc_print_size"}"""))
        )
        assertEquals("deleted", delOut.getString("status"))
    }

    @Test
    fun forgeTool_httpRequestWithBodyTemplateAndJsonPath_andBlocksCloudMetadata(): Unit = runBlocking {
        composeRule.waitForIdle()
        val vm = viewModel()
        var capturedPostBody = ""
        var capturedCustomHeader = ""

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/quote") { exchange ->
            capturedPostBody = exchange.requestBody.bufferedReader().readText()
            capturedCustomHeader = exchange.requestHeaders.getFirst("X-Studio-Tag").orEmpty()
            val respJson = """{"data":{"items":[{"symbol":"FLUX","price":42.5}]}}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, respJson.size.toLong())
            exchange.responseBody.use { it.write(respJson) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"

            // Blocked cloud metadata host & file:// scheme must fail validation
            val metadataRes = JSONObject(
                vm.executeToolCall(
                    LlmToolCall(
                        "h0",
                        LlmToolForgeEngine.FORGE_TOOL_NAME,
                        """{"action":"create","name":"bad_meta","description":"bad","execution_type":"HTTP_REQUEST","endpoint_or_template":"http://169.254.169.254/latest/meta-data/"}"""
                    )
                )
            )
            assertEquals("error", metadataRes.getString("status"))

            // Forge a rich POST HTTP_REQUEST tool with body_template + response_json_path
            val forgeHttp = JSONObject().apply {
                put("action", "create")
                put("name", "lookup_quote_price")
                put("description", "Queries local quote service and extracts first item price.")
                put("execution_type", LlmToolForgeEngine.EXEC_HTTP_REQUEST)
                put("http_method", "POST")
                put("endpoint_or_template", "$baseUrl/api/quote")
                put("headers", JSONObject().put("X-Studio-Tag", "forged-{{ticker}}"))
                put("body_template", """{"ticker":"{{ticker}}","limit":1}""")
                put("response_json_path", "data.items[0].price")
                put(
                    "parameters",
                    JSONArray().put(JSONObject().put("name", "ticker").put("type", "string").put("required", true))
                )
            }
            val created = JSONObject(
                vm.executeToolCall(LlmToolCall("h1", LlmToolForgeEngine.FORGE_TOOL_NAME, forgeHttp.toString()))
            )
            assertEquals("created", created.getString("status"))

            // Invoke the newly forged tool directly by name
            val callOut = JSONObject(
                vm.executeToolCall(LlmToolCall("h2", "lookup_quote_price", """{"ticker":"FLUX"}"""))
            )
            assertEquals("success", callOut.getString("status"))
            assertEquals(42.5, callOut.getDouble("extracted"), 0.001)
            assertEquals("""{"ticker":"FLUX","limit":1}""", capturedPostBody)
            assertEquals("forged-FLUX", capturedCustomHeader)

            // Clean up
            vm.executeToolCall(LlmToolCall("h3", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"delete","name":"lookup_quote_price"}"""))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun forgeTool_toolPipelineChainsStudioToolsWithDataFlow_andRejectsSelfRecursion(): Unit = runBlocking {
        composeRule.waitForIdle()
        val vm = viewModel()

        // Self-recursive pipeline must be rejected
        val recursiveSpec = JSONObject().apply {
            put("action", "create")
            put("name", "loop_boom")
            put("description", "Self-calling pipeline")
            put("execution_type", LlmToolForgeEngine.EXEC_TOOL_PIPELINE)
            put("endpoint_or_template", """{"steps":[{"id":"s1","tool":"loop_boom","arguments":{}}]}""")
        }
        val recursiveRes = JSONObject(
            vm.executeToolCall(LlmToolCall("p0", LlmToolForgeEngine.FORGE_TOOL_NAME, recursiveSpec.toString()))
        )
        assertEquals("error", recursiveRes.getString("status"))

        // Forge a 2-step pipeline: calculate_studio_math -> configure_image_studio
        val pipelineSpec = JSONObject().apply {
            put(
                "steps",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("id", "dims")
                            .put("tool", "calculate_studio_math")
                            .put("arguments", JSONObject().put("aspect_ratio", "{{ratio}}").put("target_megapixels", 1.0))
                    )
                    .put(
                        JSONObject()
                            .put("id", "stage")
                            .put("tool", "configure_image_studio")
                            .put(
                                "arguments",
                                JSONObject()
                                    .put("positive_prompt", "{{scene}}")
                                    .put("width", "{{steps.dims.recommended_width}}")
                                    .put("height", "{{steps.dims.recommended_height}}")
                                    .put("queue_immediately", false)
                            )
                    )
            )
        }
        val forgePipeline = JSONObject().apply {
            put("action", "create")
            put("name", "stage_aspect_shot")
            put("description", "Calculates aligned latent dimensions for an aspect ratio and stages Image Studio.")
            put("execution_type", LlmToolForgeEngine.EXEC_TOOL_PIPELINE)
            put("endpoint_or_template", pipelineSpec.toString())
            put(
                "parameters",
                JSONArray()
                    .put(JSONObject().put("name", "ratio").put("type", "string").put("required", true))
                    .put(JSONObject().put("name", "scene").put("type", "string").put("required", true))
            )
        }
        val created = JSONObject(
            vm.executeToolCall(LlmToolCall("p1", LlmToolForgeEngine.FORGE_TOOL_NAME, forgePipeline.toString()))
        )
        assertEquals("created", created.getString("status"))

        // Execute forged pipeline tool
        val runOut = JSONObject(
            vm.executeToolCall(
                LlmToolCall("p2", "stage_aspect_shot", """{"ratio":"16:9","scene":"Bioluminescent kelp cathedral"}""")
            )
        )
        assertEquals("success", runOut.getString("status"))
        assertEquals(2, runOut.getInt("steps_executed"))
        assertEquals("Bioluminescent kelp cathedral", vm.imageState.value.params.positivePrompt)
        assertTrue("Width must be wider than height for 16:9", vm.imageState.value.params.width > vm.imageState.value.params.height)

        vm.executeToolCall(LlmToolCall("p3", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"delete","name":"stage_aspect_shot"}"""))
    }

    @Test
    fun autonomousReActLoop_forgesNewToolOnStep1AndImmediatelyInvokesItOnStep2() {
        composeRule.waitForIdle()
        val vm = viewModel()

        val turnCounter = AtomicInteger(0)
        val capturedRequestBodies = CopyOnWriteArrayList<JSONObject>()

        val mockLmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        mockLmServer.createContext("/v1/models") { exchange ->
            val bytes = """{"data":[{"id":"qwen2.5-test","object":"model"}]}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        mockLmServer.createContext("/v1/chat/completions") { exchange ->
            val reqJson = JSONObject(exchange.requestBody.bufferedReader().readText())
            capturedRequestBodies.add(reqJson)
            val turn = turnCounter.incrementAndGet()

            val ssePayload = when (turn) {
                1 -> {
                    // Turn 1: LLM calls forge_tool to build `compute_vram_budget`
                    val forgeArgsJson = JSONObject().apply {
                        put("action", "create")
                        put("name", "compute_vram_budget")
                        put("display_name", "VRAM Budget Estimator")
                        put("description", "Estimates model weights + KV cache VRAM in GB.")
                        put("execution_type", LlmToolForgeEngine.EXEC_EXPR_CALCULATOR)
                        put(
                            "parameters",
                            JSONArray()
                                .put(JSONObject().put("name", "params_b").put("type", "number").put("required", true))
                                .put(JSONObject().put("name", "quant_bits").put("type", "number").put("required", true))
                                .put(JSONObject().put("name", "kv_gb").put("type", "number").put("required", true))
                        )
                        put("endpoint_or_template", "weights_gb = params_b * quant_bits / 8\ntotal_gb = round((weights_gb + kv_gb) * 10) / 10")
                    }.toString()
                    val chunk = JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "delta",
                                JSONObject().put(
                                    "tool_calls",
                                    JSONArray().put(
                                        JSONObject()
                                            .put("index", 0)
                                            .put("id", "call_forge_1")
                                            .put("type", "function")
                                            .put(
                                                "function",
                                                JSONObject()
                                                    .put("name", LlmToolForgeEngine.FORGE_TOOL_NAME)
                                                    .put("arguments", forgeArgsJson)
                                            )
                                    )
                                )
                            )
                        )
                    )
                    "data: $chunk\n\ndata: [DONE]\n\n"
                }

                2 -> {
                    // Turn 2: LLM immediately invokes its newly forged `compute_vram_budget` tool!
                    val chunk = JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "delta",
                                JSONObject().put(
                                    "tool_calls",
                                    JSONArray().put(
                                        JSONObject()
                                            .put("index", 0)
                                            .put("id", "call_vram_2")
                                            .put("type", "function")
                                            .put(
                                                "function",
                                                JSONObject()
                                                    .put("name", "compute_vram_budget")
                                                    .put("arguments", """{"params_b":14,"quant_bits":4,"kv_gb":1.5}""")
                                            )
                                    )
                                )
                            )
                        )
                    )
                    "data: $chunk\n\ndata: [DONE]\n\n"
                }

                else -> {
                    // Turn 3: LLM answers user with the live result computed by its forged tool
                    val chunk = JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "delta",
                                JSONObject().put("content", "Your 14B Q4 model needs 8.5 GB total VRAM.")
                            )
                        )
                    )
                    "data: $chunk\n\ndata: [DONE]\n\n"
                }
            }

            val bytes = ssePayload.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        mockLmServer.start()

        try {
            val mockNode = LmLinkNodeEntity(
                name = "Mock LM Studio",
                baseUrl = "http://127.0.0.1:${mockLmServer.address.port}",
                preferredModelId = "qwen2.5-test",
                isActive = true
            )
            vm.saveLmNode(mockNode, makeActive = true)
            // Pump Android main looper so StateFlow + Room updates propagate on Robolectric
            repeat(60) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                if (vm.activeLmNode.value?.baseUrl == mockNode.baseUrl) return@repeat
                Thread.sleep(25)
            }
            assertEquals("Active LM node must be connected to mock server", mockNode.baseUrl, vm.activeLmNode.value?.baseUrl)

            vm.setToolUseEnabled(true)
            vm.setAutonomousMode(true)
            vm.setMaxAutonomousSteps(6)

            vm.sendChatMessage("Estimate total VRAM for a 14B Q4 model with 1.5GB KV cache.")

            // Pump Android main looper while waiting for all 3 autonomous ReAct turns to finish
            repeat(200) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                if (turnCounter.get() >= 3 && !vm.llmChatUiState.value.isStreaming) return@repeat
                Thread.sleep(35)
            }
            org.robolectric.shadows.ShadowLooper.idleMainLooper()

            assertEquals("Expected 3 autonomous turns (forge -> invoke -> answer)", 3, capturedRequestBodies.size)

            // Verify Turn 1 had forge_tool, Turn 2 AUTOMATICALLY exposed the newly forged compute_vram_budget in OpenAI tools[]!
            fun extractToolNames(req: JSONObject): Set<String> {
                val arr = req.optJSONArray("tools") ?: return emptySet()
                val out = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val fn = arr.optJSONObject(i)?.optJSONObject("function")
                    fn?.optString("name")?.takeIf { it.isNotBlank() }?.let { out.add(it) }
                }
                return out
            }
            val turn1Tools = extractToolNames(capturedRequestBodies[0])
            val turn2Tools = extractToolNames(capturedRequestBodies[1])
            assertTrue("Turn 1 must expose forge_tool: $turn1Tools", turn1Tools.contains(LlmToolForgeEngine.FORGE_TOOL_NAME))
            assertTrue(
                "Turn 2 MUST automatically include newly forged 'compute_vram_budget' in OpenAI tools[]: $turn2Tools",
                turn2Tools.contains("compute_vram_budget")
            )

            // Verify Turn 3 received the real computed tool output (total_gb: 8.5) in messages[]
            val turn3MessagesStr = capturedRequestBodies[2].optJSONArray("messages")?.toString().orEmpty()
            assertTrue("Turn 3 must include computed 8.5 GB result from forged tool: $turn3MessagesStr", turn3MessagesStr.contains("8.5"))

            // Cleanup forged tool
            runBlocking {
                vm.executeToolCall(LlmToolCall("c_del", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"delete","name":"compute_vram_budget"}"""))
            }
        } finally {
            mockLmServer.stop(0)
        }
    }

    @Test
    fun toolStudioUi_showsAutonomousForgeToggleAndFiltersAiForgedTools() {
        dismissOnboardingIfShown()
        val vm = viewModel()

        runBlocking {
            vm.executeToolCall(
                LlmToolCall(
                    "ui_forge_1",
                    LlmToolForgeEngine.FORGE_TOOL_NAME,
                    """{"action":"create","name":"aspect_tagger","display_name":"Aspect Tagger","description":"Formats cinematic aspect tags.","execution_type":"TEMPLATE_TRANSFORM","endpoint_or_template":"Aspect {{ratio}}"}"""
                )
            )
        }

        composeRule.onNodeWithTag("bottom_nav_chat").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_tool_studio_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // Autonomous Tool Forging toggle switch is displayed in Tool Studio
        composeRule.onNodeWithTag("toggle_autonomous_tool_forge_switch")
            .performScrollTo()
            .assertIsDisplayed()

        // Filter specifically to AI Forged tools and verify the newly forged tool card renders
        composeRule.onNodeWithTag("tool_studio_filter_row")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("tool_filter_ai_forged")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tool_card_aspect_tagger")
            .performScrollTo()
            .assertIsDisplayed()

        runBlocking {
            vm.executeToolCall(LlmToolCall("ui_forge_del", LlmToolForgeEngine.FORGE_TOOL_NAME, """{"action":"delete","name":"aspect_tagger"}"""))
        }
    }
}
