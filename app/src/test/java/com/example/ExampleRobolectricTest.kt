package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ComfyChair", appName)
    }

    @Test
    fun `onboarding to studio navigation and editors CUJ`() {
        composeTestRule.waitForIdle()

        // 1. Complete onboarding via Explore Offline Studio
        composeTestRule.onNodeWithTag("welcome_explore_offline_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // 2. Verify Image Studio tab and switch modes (Txt2Img -> Inpaint)
        composeTestRule.onNodeWithTag("generate_image_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_mode_inpaint")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        // 3. Open Inpaint Mask Editor and apply mask
        composeTestRule.onNodeWithTag("open_mask_editor_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("save_mask_button")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // 4. Open Node Graph Editor and save workflow
        composeTestRule.onNodeWithTag("open_graph_editor_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("save_workflow_graph_button")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("graph_back_button").performClick()
        composeTestRule.waitForIdle()

        // 5. Navigate through Video, LM Chat, Gallery, and Settings tabs
        composeTestRule.onNodeWithTag("bottom_nav_video").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("generate_video_button").assertIsDisplayed()

        // 6. Verify Standalone LM Chat Tab & LM Link Node Setup
        composeTestRule.onNodeWithTag("bottom_nav_chat").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("open_lm_link_hub_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("llm_chat_input").assertIsDisplayed()

        // Open LM Link Node Dialog from onboarding CTA and save an LM Link mesh node
        composeTestRule.onNodeWithTag("connect_lm_link_cta_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("save_lm_link_node_button")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // Tap a starter prompt chip to populate the chat composer
        composeTestRule.onNodeWithTag("llm_chat_message_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("llm_starter_chip_0"))
        composeTestRule.onNodeWithTag("llm_starter_chip_0")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // Create a custom tool via the "+ Create Tool" chip and save it
        composeTestRule.onNodeWithTag("quick_create_tool_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("save_custom_tool_button")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // Toggle Autonomous Agent chip
        composeTestRule.onNodeWithTag("chat_autonomous_mode_chip")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // Open LM Studio Hub Plugins sheet and clone a Hub plugin into LM Chat
        composeTestRule.onNodeWithTag("open_hub_plugins_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("clone_hub_plugin_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("close_hub_plugins_sheet_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // Open Chatterbox Neural TTS Studio sheet, toggle Auto-Speak, select preset & save config
        composeTestRule.onNodeWithTag("open_chatterbox_tts_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("chatterbox_auto_speak_switch")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("chatterbox_presets_row")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("chatterbox_preset_expressive")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("save_chatterbox_tts_config_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // Open System Prompt & Sampling Studio from the streamlined Chat menu chip and save
        composeTestRule.onNodeWithTag("open_system_prompt_chip")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("system_prompt_input")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_llm_tuning_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_gallery").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("gallery_filter_all").assertIsDisplayed()

        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_add_server_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("save_server_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `CR v2 P1 P2 P3 tool bridge acceptance tests`() = kotlinx.coroutines.runBlocking {
        // P1-1: Verify Wikipedia User-Agent header is configured on built-in and Hub plugin tools
        val builtInTools = com.example.domain.LlmToolEngine.defaultBuiltInTools()
        val wikiTool = builtInTools.first { it.name == "search_wikipedia" }
        assertEquals(
            com.example.data.remote.LmStudioApiClient.COMFYCHAIR_HUB_USER_AGENT,
            org.json.JSONObject(wikiTool.headersJson).getString("User-Agent")
        )

        // P1-2: Verify DuckDuckGo response normalization strips stub metadata and returns clean shapes
        val stubRawJson = """
            {
              "Abstract": "",
              "Definition": "",
              "RelatedTopics": [
                {"Text": "Stable Diffusion - Latent diffusion model", "FirstURL": "https://duckduckgo.com/Stable_Diffusion"}
              ],
              "meta": {
                "maintainer": {"github": "duckduckgo"},
                "designer": "just_another_test",
                "production_state": "offline",
                "src_domain": "just_another_test"
              }
            }
        """.trimIndent()
        val normalizedNoInstant = com.example.data.remote.LmStudioApiClient.normalizeDuckDuckGoResponse(
            rawJson = stubRawJson,
            query = "Stable Diffusion"
        )
        val noInstantObj = org.json.JSONObject(normalizedNoInstant)
        assertEquals(false, noInstantObj.getBoolean("found"))
        assertEquals("No instant answer for this query", noInstantObj.getString("note"))
        org.junit.Assert.assertEquals(1, noInstantObj.getJSONArray("relatedTopics").length())
        org.junit.Assert.assertFalse(normalizedNoInstant.contains("just_another_test"))
        org.junit.Assert.assertFalse(normalizedNoInstant.contains("production_state"))
        org.junit.Assert.assertFalse(normalizedNoInstant.contains("maintainer"))

        val hitRawJson = """
            {
              "Heading": "Stable Diffusion",
              "AbstractText": "Stable Diffusion is a deep learning, text-to-image model released in 2022 based on diffusion techniques.",
              "AbstractSource": "Wikipedia",
              "AbstractURL": "https://en.wikipedia.org/wiki/Stable_Diffusion",
              "RelatedTopics": [],
              "meta": {"production_state": "offline", "src_name": "just_another_test"}
            }
        """.trimIndent()
        val normalizedHit = com.example.data.remote.LmStudioApiClient.normalizeDuckDuckGoResponse(
            rawJson = hitRawJson,
            query = "Stable Diffusion"
        )
        val hitObj = org.json.JSONObject(normalizedHit)
        assertEquals(true, hitObj.getBoolean("found"))
        org.junit.Assert.assertTrue(hitObj.getString("abstract").contains("text-to-image model"))
        org.junit.Assert.assertFalse(normalizedHit.contains("just_another_test"))
        org.junit.Assert.assertFalse(normalizedHit.contains("production_state"))

        // P1-3: Verify KSampler & SamplerCustom live object_info parser includes dpmpp_2m
        val ksamplerObjectInfo = """
            {
              "KSampler": {
                "inputs": {
                  "class_type": {
                    "enum": ["euler", "euler_ancestral", "dpmpp_2m", "dpmpp_2m_sde", "dpmpp_3m_sde", "uni_pc"]
                  }
                }
              }
            }
        """.trimIndent()
        val parsedSamplers = com.example.data.remote.ComfyUiApiClient.parseNodeOptionListFromObjectInfo(
            rawJson = ksamplerObjectInfo,
            nodeClass = "KSampler",
            fieldKeys = listOf("sampler_name", "class_type", "sampler")
        )
        org.junit.Assert.assertTrue(parsedSamplers.contains("dpmpp_2m"))

        val vm = androidx.lifecycle.ViewModelProvider(composeTestRule.activity)[com.example.ui.ComfyChairViewModel::class.java]
        val statusOut = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_status",
                name = "get_comfy_server_status",
                argumentsJson = """{"include_models": true}"""
            )
        )
        val statusJson = org.json.JSONObject(statusOut)
        val statusSamplers = statusJson.getJSONArray("samplers")
        val samplerSet = (0 until statusSamplers.length()).map { statusSamplers.getString(it) }.toSet()
        org.junit.Assert.assertTrue(samplerSet.contains("dpmpp_2m"))

        // P2-1: switch_image_model loads gonzalomoXLFluxPony_v70PhotoXLDMD with a 2-LoRA stack
        val switchOut = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_switch",
                name = "switch_image_model",
                argumentsJson = """
                    {
                      "checkpoint": "gonzalomoXLFluxPony_v70PhotoXLDMD",
                      "loras": [
                        {"name": "detail_tweaker_xl.safetensors", "strength": 0.8},
                        {"name": "cinematic_lighting_xl.safetensors", "strength": 0.65}
                      ],
                      "queue_immediately": false
                    }
                """.trimIndent()
            )
        )
        val switchJson = org.json.JSONObject(switchOut)
        assertEquals("success", switchJson.getString("status"))
        org.junit.Assert.assertTrue(
            vm.imageState.value.params.modelName.startsWith("gonzalomoXLFluxPony_v70PhotoXLDMD")
        )
        assertEquals(2, vm.imageState.value.loras.size)
        assertEquals("detail_tweaker_xl.safetensors", vm.imageState.value.loras[0].loraName)
        assertEquals(0.8f, vm.imageState.value.loras[0].modelStrength, 0.001f)
        assertEquals("cinematic_lighting_xl.safetensors", vm.imageState.value.loras[1].loraName)
        assertEquals(0.65f, vm.imageState.value.loras[1].modelStrength, 0.001f)

        // Verify validation failure returns {error, available:[...]}
        val invalidSwitchOut = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_switch_bad",
                name = "switch_image_model",
                argumentsJson = """{"checkpoint": "non_existent_checkpoint_xyz"}"""
            )
        )
        val invalidSwitchJson = org.json.JSONObject(invalidSwitchOut)
        org.junit.Assert.assertTrue(invalidSwitchJson.has("error"))
        org.junit.Assert.assertTrue(invalidSwitchJson.getJSONArray("available").length() > 0)

        // P2-2: configure_image_studio with moss=true + seed=42 persists across turns
        val configImgOut1 = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_img_1",
                name = "configure_image_studio",
                argumentsJson = """{"positive_prompt": "Moss temple in mist", "moss": true, "seed": 42}"""
            )
        )
        val configImgJson1 = org.json.JSONObject(configImgOut1)
        assertEquals(true, configImgJson1.getBoolean("moss"))
        assertEquals(42L, configImgJson1.getLong("seed"))
        assertEquals(true, vm.imageState.value.params.moss)
        assertEquals(42L, vm.imageState.value.params.seed)
        assertEquals(true, vm.imageState.value.lockSeed)

        // Second turn without passing moss/seed preserves moss=true and seed=42
        val configImgOut2 = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_img_2",
                name = "configure_image_studio",
                argumentsJson = """{"steps": 30}"""
            )
        )
        val configImgJson2 = org.json.JSONObject(configImgOut2)
        assertEquals(true, configImgJson2.getBoolean("moss"))
        assertEquals(42L, configImgJson2.getLong("seed"))
        assertEquals(30, vm.imageState.value.params.steps)

        // P2-3: configure_video_studio with seed
        val configVidFixed = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_vid_1",
                name = "configure_video_studio",
                argumentsJson = """{"positive_prompt": "Slow dolly through pine forest", "seed": 777}"""
            )
        )
        val configVidFixedJson = org.json.JSONObject(configVidFixed)
        assertEquals(777L, configVidFixedJson.getLong("seed"))
        assertEquals(777L, vm.videoState.value.params.seed)
        assertEquals(true, vm.videoState.value.lockSeed)

        val configVidRandom = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_vid_2",
                name = "configure_video_studio",
                argumentsJson = """{"positive_prompt": "Slow dolly through pine forest", "seed": -1}"""
            )
        )
        val configVidRandomJson = org.json.JSONObject(configVidRandom)
        assertEquals(-1L, configVidRandomJson.getLong("seed"))
        assertEquals(-1L, vm.videoState.value.params.seed)
        assertEquals(false, vm.videoState.value.lockSeed)

        // P3-1: comfy_api allowlist and constraints
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/object_info/KSampler"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/history/123"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/view?filename=out.png"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/prompt"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/queue"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/system_stats"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/models/checkpoints"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/experiment/test"))

        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/upload/image"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/interrupt"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/free"))
        org.junit.Assert.assertTrue(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/revisions"))
        org.junit.Assert.assertFalse(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/internal/reboot"))
        org.junit.Assert.assertFalse(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/settings"))
        org.junit.Assert.assertFalse(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("http://evil.example.com/object_info/KSampler"))
        org.junit.Assert.assertFalse(com.example.data.remote.ComfyUiApiClient.isComfyApiPathAllowed("/object_info/../etc/passwd"))

        val forbiddenOut = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_api_forbidden",
                name = "comfy_api",
                argumentsJson = """{"method": "GET", "path": "/internal/reboot"}"""
            )
        )
        val forbiddenJson = org.json.JSONObject(forbiddenOut)
        assertEquals(403, forbiddenJson.getInt("status"))

        val oversizedBody = "x".repeat(70_000)
        val oversizedOut = vm.executeToolCall(
            com.example.domain.LlmToolCall(
                id = "call_api_oversized",
                name = "comfy_api",
                argumentsJson = org.json.JSONObject()
                    .put("method", "POST")
                    .put("path", "/prompt")
                    .put("body", org.json.JSONObject().put("blob", oversizedBody))
                    .toString()
            )
        )
        val oversizedJson = org.json.JSONObject(oversizedOut)
        assertEquals(413, oversizedJson.getInt("status"))
    }

    @Test
    fun `chatterbox only TTS fails cleanly when server unreachable with no fallback`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = com.example.data.remote.ChatterboxTtsClient(
            context = context,
            okHttpClient = okhttp3.OkHttpClient.Builder()
                .connectTimeout(250, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(250, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
        )
        val offlineConfig = com.example.data.local.ChatterboxTtsConfigEntity(
            baseUrl = "http://127.0.0.1:1"
        )
        // Hermetic: no port-fallback candidates, so a locally running Chatterbox on :8810 cannot
        // shadow the offline probe.
        val pingResult = client.fetchVoicesAndPing(offlineConfig, extraCandidatePorts = emptyList())
        org.junit.Assert.assertTrue(pingResult.isFailure)
        org.junit.Assert.assertTrue(
            pingResult.exceptionOrNull()?.message.orEmpty().contains("Chatterbox TTS server unreachable")
        )

        val synthResult = client.synthesizeSpeechToFile("Hello Chatterbox", offlineConfig)
        org.junit.Assert.assertTrue(synthResult.isFailure)
        org.junit.Assert.assertTrue(
            synthResult.exceptionOrNull()?.message.orEmpty().contains("Chatterbox TTS server unreachable")
        )
    }
}
