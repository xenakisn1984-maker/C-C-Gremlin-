package com.example

import com.example.data.local.StarterWorkflows
import com.example.data.remote.LoraStackItem
import com.example.domain.WorkflowGraphEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkflowGraphEngineTest {

    @Test
    fun parseAndSerializeSdxlWorkflow_preservesNodesAndParams() {
        val nodes = WorkflowGraphEngine.parseGraph(StarterWorkflows.sdxlTxt2ImgJson)
        assertTrue(nodes.size >= 7)

        val params = WorkflowGraphEngine.extractParams(StarterWorkflows.sdxlTxt2ImgJson)
        assertEquals(1024, params.width)
        assertEquals(24, params.steps)

        val loras = listOf(
            LoraStackItem(id = "1", loraName = "detail_tweaker.safetensors", modelStrength = 0.7f, clipStrength = 0.7f),
            LoraStackItem(id = "2", loraName = "film_grain.safetensors", modelStrength = 0.5f, clipStrength = 0.5f)
        )
        val patchedJson = WorkflowGraphEngine.applyParamsAndLoras(
            baseWorkflowJson = StarterWorkflows.sdxlTxt2ImgJson,
            params = params.copy(steps = 30, positivePrompt = "studio chair test"),
            loras = loras
        )

        val root = JSONObject(patchedJson)
        assertEquals(nodes.size + 2, root.length())
        val reExtracted = WorkflowGraphEngine.extractParams(patchedJson)
        assertEquals(30, reExtracted.steps)
        assertEquals("studio chair test", reExtracted.positivePrompt)
    }

    @Test
    fun applyParamsAndLoras_ltxVideo_resolvesIntermediateConditioningPromptAndLoras() {
        val baseParams = WorkflowGraphEngine.extractParams(StarterWorkflows.ltxImg2VidJson)
        assertEquals(768, baseParams.width)
        assertEquals(65, baseParams.frameCount)

        val patched = WorkflowGraphEngine.applyParamsAndLoras(
            baseWorkflowJson = StarterWorkflows.ltxImg2VidJson,
            params = baseParams.copy(
                positivePrompt = "ocean waves crashing on basalt rocks",
                negativePrompt = "flicker, watermark",
                frameCount = 81
            ),
            loras = listOf(
                LoraStackItem(id = "l1", loraName = "ltx_motion_boost.safetensors", modelStrength = 0.8f, clipStrength = 0.8f)
            ),
            uploadedSourceImageName = "custom_keyframe.png"
        )

        val reExtracted = WorkflowGraphEngine.extractParams(patched)
        assertEquals("ocean waves crashing on basalt rocks", reExtracted.positivePrompt)
        assertEquals("flicker, watermark", reExtracted.negativePrompt)
        assertEquals(81, reExtracted.frameCount)

        val root = JSONObject(patched)
        val loadImageInput = root.optJSONObject("15")?.optJSONObject("inputs")?.optString("image")
        assertEquals("custom_keyframe.png", loadImageInput)
    }

    @Test
    fun applyParamsAndLoras_txt2ImgWithUploadedSource_injectsImg2ImgNodes() {
        val baseParams = WorkflowGraphEngine.extractParams(StarterWorkflows.sdxlTxt2ImgJson)
        val patched = WorkflowGraphEngine.applyParamsAndLoras(
            baseWorkflowJson = StarterWorkflows.sdxlTxt2ImgJson,
            params = baseParams.copy(denoise = 0.65f),
            loras = emptyList(),
            uploadedSourceImageName = "photo_picker_upload.png"
        )

        val root = JSONObject(patched)
        val loadNode = root.optJSONObject("200")
        val vaeEncodeNode = root.optJSONObject("201")
        assertNotNull(loadNode)
        assertNotNull(vaeEncodeNode)
        assertEquals("LoadImage", loadNode?.optString("class_type"))
        assertEquals("VAEEncode", vaeEncodeNode?.optString("class_type"))
        assertEquals("photo_picker_upload.png", loadNode?.optJSONObject("inputs")?.optString("image"))
    }

    @Test
    fun lmStudioApiClient_normalizesLmLinkUrlsAndParsesThinkingAndModels() {
        assertEquals(
            "http://100.64.0.10:1234",
            com.example.data.remote.LmStudioApiClient.normalizeBaseUrl("100.64.0.10")
        )
        assertEquals(
            "http://rtx4090.tailnet.ts.net:1234",
            com.example.data.remote.LmStudioApiClient.normalizeBaseUrl("http://rtx4090.tailnet.ts.net:1234/v1/")
        )

        val parsedThink = com.example.data.remote.LmStudioApiClient.extractThinkingBlocks(
            "<think>Analyzing lighting and lens choice for Flux.1 Dev...</think>A bioluminescent solarpunk greenhouse at dusk."
        )
        assertEquals("Analyzing lighting and lens choice for Flux.1 Dev...", parsedThink.reasoningContent)
        assertEquals("A bioluminescent solarpunk greenhouse at dusk.", parsedThink.cleanContent)

        val sampleModelsJson = """
            {
              "data": [
                {
                  "id": "qwen2.5-7b-instruct",
                  "state": "not-loaded",
                  "arch": "qwen2",
                  "quantization": "Q4_K_M",
                  "max_context_length": 32768,
                  "type": "llm"
                },
                {
                  "id": "deepseek-r1-distill-qwen-14b",
                  "state": "loaded",
                  "arch": "qwen2",
                  "quantization": "Q5_K_M",
                  "max_context_length": 65536,
                  "type": "llm"
                }
              ]
            }
        """.trimIndent()
        val models = com.example.data.remote.LmStudioApiClient.parseModelsJson(sampleModelsJson)
        assertEquals(2, models.size)
        // Loaded model should sort first
        assertEquals("deepseek-r1-distill-qwen-14b", models.first().id)
        assertEquals("loaded", models.first().state)
    }

    @Test
    fun llmToolEngine_parsesToolCallsBuildsSchemasAndCalculatesLatentMath() {
        val builtIn = com.example.domain.LlmToolEngine.defaultBuiltInTools()
        assertTrue(builtIn.size >= 5)
        val openAiArray = com.example.domain.LlmToolEngine.toOpenAiToolsJsonArray(builtIn)
        assertEquals(builtIn.size, openAiArray.length())

        val rawResponse = """
            I will calculate the optimal 16:9 resolution first and configure the studio.
            <tool_call>{"name": "calculate_studio_math", "arguments": {"expression": "1024 * 1024 / 64", "aspect_ratio": "16:9", "target_megapixels": 1.0}}</tool_call>
        """.trimIndent()

        val (cleanText, extractedCalls) = com.example.domain.LlmToolEngine.extractInlineToolCalls(rawResponse)
        assertEquals("I will calculate the optimal 16:9 resolution first and configure the studio.", cleanText)
        assertEquals(1, extractedCalls.size)
        assertEquals("calculate_studio_math", extractedCalls.first().name)

        val mathOut = JSONObject(com.example.domain.LlmToolEngine.executeStudioMathTool(extractedCalls.first().argumentsJson))
        assertEquals(16384.0, mathOut.optDouble("result"), 0.01)
        assertTrue(mathOut.optInt("recommended_width") % 64 == 0)
        assertTrue(mathOut.optInt("recommended_height") % 64 == 0)

        val substituted = com.example.domain.LlmToolEngine.substituteTemplatePlaceholders(
            template = "image: {{subject}}, {{lighting}} lighting",
            argsJson = """{"subject":"cyberpunk samurai","lighting":"neon rim"}"""
        )
        assertEquals("image: cyberpunk samurai, neon rim lighting", substituted)
    }

    @Test
    fun lmHubPluginCatalog_normalizesHubReferencesClonesPluginsAndRollsDice() {
        val ref1 = com.example.domain.LmHubPluginCatalog.normalizeHubReference("lms clone lmstudio/wikipedia")
        assertEquals("lmstudio/wikipedia", ref1.slug)
        assertEquals("lmstudio", ref1.owner)
        assertEquals("wikipedia", ref1.name)

        val ref2 = com.example.domain.LmHubPluginCatalog.normalizeHubReference("https://lmstudio.ai/lmstudio/web-search")
        assertEquals("lmstudio/web-search", ref2.slug)

        val ref3 = com.example.domain.LmHubPluginCatalog.normalizeHubReference("https://github.com/comfychair/flux-wan-director.git")
        assertEquals("comfychair/flux-wan-director", ref3.slug)

        val wikiBundle = com.example.domain.LmHubPluginCatalog.buildPluginBundle(ref1)
        assertEquals("lmstudio/wikipedia", wikiBundle.plugin.slug)
        assertTrue(wikiBundle.plugin.hasToolsProvider)
        assertTrue(wikiBundle.tools.any { it.name == "search_wikipedia" })

        val customRef = com.example.domain.LmHubPluginCatalog.normalizeHubReference("studio-dev/custom-cinema-lut")
        val customManifest = """
            {
              "owner": "studio-dev",
              "name": "custom-cinema-lut",
              "description": "Applies anamorphic LUT and color grading directives",
              "version": "1.2.0",
              "promptPreprocessor": "Always recommend Kodak 2383 color science and anamorphic bokeh."
            }
        """.trimIndent()
        val customBundle = com.example.domain.LmHubPluginCatalog.buildPluginBundle(customRef, customManifest)
        assertEquals("studio-dev/custom-cinema-lut", customBundle.plugin.slug)
        assertEquals("1.2.0", customBundle.plugin.version)
        assertTrue(customBundle.plugin.hasPromptPreprocessor)
        assertTrue(customBundle.tools.isNotEmpty())

        val diceOut = JSONObject(
            com.example.domain.LmHubPluginCatalog.executeDiceRollTool(
                """{"count": 3, "sides": 6, "modifier": 2}"""
            )
        )
        assertEquals("3d6+2", diceOut.optString("notation"))
        assertEquals(3, diceOut.optJSONArray("rolls")?.length())
        assertTrue(diceOut.optInt("total") in 5..20)
    }

    @Test
    fun chatterboxTtsEngine_providesProsodyPresetsSanitizesMarkdownChunksTextAndNormalizesUrls() {
        val presets = com.example.domain.ChatterboxTtsEngine.prosodyPresets()
        assertEquals(5, presets.size)
        assertTrue(presets.any { it.id == "natural" })
        assertTrue(presets.any { it.id == "expressive" })
        assertTrue(presets.any { it.id == "dramatic" })
        assertEquals("Emily (Clone)", com.example.domain.ChatterboxTtsEngine.formatVoiceLabel("clone:Emily.wav"))
        assertEquals("Adrian", com.example.domain.ChatterboxTtsEngine.formatVoiceLabel("Adrian.wav"))

        val rawAssistantReply = """
            <think>Selecting optimal Chatterbox prosody and Flux prompt details...</think>
            # Studio Prompt Breakdown
            Here is your **cinematic** prompt for [ComfyUI](https://github.com/comfychair):
            ```json
            {"seed": 42, "steps": 24}
            ```
            <tool_call>{"name": "speak_with_chatterbox_tts", "arguments": {"text": "Ready"}}</tool_call>
            Use `Emily.wav` for warm narration!
        """.trimIndent()

        val spoken = com.example.domain.ChatterboxTtsEngine.sanitizeChatTextForSpeech(rawAssistantReply)
        assertTrue(!spoken.contains("<think>"))
        assertTrue(!spoken.contains("<tool_call>"))
        assertTrue(!spoken.contains("{\"seed\""))
        assertTrue(spoken.contains("Studio Prompt Breakdown"))
        assertTrue(spoken.contains("Here is your cinematic prompt for ComfyUI"))
        assertTrue(spoken.contains("Use Emily.wav for warm narration!"))

        // Sentence-boundary chunking respects maxChunkChars without losing words
        val longText = List(8) { i -> "Sentence number ${i + 1} explains how Chatterbox synthesizes expressive neural voice audio cleanly." }
            .joinToString(" ")
        val chunks = com.example.domain.ChatterboxTtsEngine.chunkTextForChatterbox(longText, maxChunkChars = 180)
        assertTrue("Expected >= 3 chunks, got ${chunks.size}", chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 180 })

        // URL normalization defaults bare host to port 8810 and strips endpoint paths
        assertEquals(
            "http://192.168.1.50:8810",
            com.example.data.remote.ChatterboxTtsClient.normalizeBaseUrl("192.168.1.50")
        )
        assertEquals(
            "http://100.64.0.12:8810",
            com.example.data.remote.ChatterboxTtsClient.normalizeBaseUrl("http://100.64.0.12:8810/v1/audio/speech")
        )
        assertEquals(
            "http://100.72.60.80:8810",
            com.example.data.remote.ChatterboxTtsClient.normalizeBaseUrl("http://100.72.60.80:8810/tts")
        )

        // Candidate URL resolution includes configured URL, emulator bridge :8810, and active LM Link node host :8810
        val defaultCfg = com.example.data.local.ChatterboxTtsConfigEntity(baseUrl = "http://127.0.0.1:8810")
        val lmNode = com.example.data.local.LmLinkNodeEntity(name = "Studio PC", baseUrl = "http://192.168.1.77:1234")
        val candidateUrls = com.example.data.remote.ChatterboxTtsClient.resolveCandidateBaseUrls(defaultCfg, lmNode)
        assertTrue(candidateUrls.contains("http://127.0.0.1:8810"))
        assertTrue(candidateUrls.contains("http://10.0.2.2:8810"))
        assertTrue(candidateUrls.contains("http://192.168.1.77:8810"))
    }

    @Test
    fun llmToolEngine_deduplicatesDuplicateToolNamesAndUrlEncodesHttpTemplates() {
        val builtIn = com.example.domain.LlmToolEngine.defaultBuiltInTools()
        val chatterboxPluginRef = com.example.domain.LmHubPluginCatalog.normalizeHubReference("comfychair/chatterbox-tts-narrator")
        val chatterboxBundle = com.example.domain.LmHubPluginCatalog.buildPluginBundle(chatterboxPluginRef)
        val combinedWithDuplicate = builtIn + chatterboxBundle.tools

        val openAiTools = com.example.domain.LlmToolEngine.toOpenAiToolsJsonArray(combinedWithDuplicate)
        assertEquals(builtIn.size, openAiTools.length())

        val encodedWikiUrl = com.example.domain.LlmToolEngine.substituteUrlTemplatePlaceholders(
            urlTemplate = "https://en.wikipedia.org/api/rest_v1/page/summary/{{query}}",
            argsJson = """{"query": "Brutalist architecture"}"""
        )
        assertEquals(
            "https://en.wikipedia.org/api/rest_v1/page/summary/Brutalist%20architecture",
            encodedWikiUrl
        )
    }

    @Test
    fun serverUrlNormalization_defaultsBareHostsTo8188And1234AndParsesOllamaModels() {
        // ComfyUI URL normalization
        assertEquals(
            "http://10.0.2.2:8188",
            com.example.data.remote.ComfyUiApiClient.normalizeBaseUrl("")
        )
        assertEquals(
            "http://192.168.1.100:8188",
            com.example.data.remote.ComfyUiApiClient.normalizeBaseUrl("192.168.1.100")
        )
        assertEquals(
            "http://10.0.2.2:8188",
            com.example.data.remote.ComfyUiApiClient.normalizeBaseUrl("http://10.0.2.2/system_stats/")
        )
        assertEquals(
            "https://my-comfy.example.com",
            com.example.data.remote.ComfyUiApiClient.normalizeBaseUrl("wss://my-comfy.example.com/ws")
        )
        assertEquals(
            "192.168.1.42",
            com.example.data.remote.ComfyUiApiClient.extractHost("http://192.168.1.42:8188/prompt")
        )

        // LM Studio URL normalization with pasted endpoints
        assertEquals(
            "http://10.0.2.2:1234",
            com.example.data.remote.LmStudioApiClient.normalizeBaseUrl("10.0.2.2/v1/chat/completions")
        )
        assertEquals(
            "http://192.168.1.42:1234",
            com.example.data.remote.LmStudioApiClient.normalizeBaseUrl("http://192.168.1.42:1234/api/v0/models")
        )

        // Ollama /api/tags model JSON fallback parsing
        val ollamaTagsJson = """
            {
              "models": [
                {
                  "name": "qwen2.5:14b",
                  "details": {
                    "family": "qwen2",
                    "quantization_level": "Q4_K_M"
                  }
                }
              ]
            }
        """.trimIndent()
        val parsedModels = com.example.data.remote.LmStudioApiClient.parseModelsJson(ollamaTagsJson)
        assertEquals(1, parsedModels.size)
        assertEquals("qwen2.5:14b", parsedModels.first().id)
        assertEquals("qwen2", parsedModels.first().arch)
        assertEquals("Q4_K_M", parsedModels.first().quantization)
    }

    @Test
    fun checkpointIntelligenceEngine_recognizesMossFluxSdxlAndTunesParameters() {
        val mossXl = com.example.domain.CheckpointIntelligenceEngine.analyzeCheckpoint("moss-diffusion-v2-xl.safetensors")
        assertEquals(com.example.domain.CheckpointFamily.MOSS_XL, mossXl.family)
        assertTrue(mossXl.isMossFamily)
        assertEquals("MOSS-XL", mossXl.family.badge)
        assertEquals(5.0f, mossXl.family.defaultCfg, 0.01f)

        val mossDit = com.example.domain.CheckpointIntelligenceEngine.analyzeCheckpoint("moss-dit-1.5b-fp16.safetensors")
        assertEquals(com.example.domain.CheckpointFamily.MOSS_DIT, mossDit.family)
        assertTrue(mossDit.isMossFamily)
        assertEquals(com.example.domain.CheckpointPrecision.FP16, mossDit.precision)
        assertTrue(mossDit.family.uses16ChannelLatent)

        val fluxFp8 = com.example.domain.CheckpointIntelligenceEngine.analyzeCheckpoint("flux1-dev-fp8.safetensors")
        assertEquals(com.example.domain.CheckpointFamily.FLUX, fluxFp8.family)
        assertEquals(com.example.domain.CheckpointPrecision.FP8, fluxFp8.precision)
        assertEquals(1.0f, fluxFp8.family.defaultCfg, 0.01f)

        val merged = com.example.domain.CheckpointIntelligenceEngine.mergeCatalogWithServerModels(
            serverCheckpoints = listOf("custom_moss_studio_v3.safetensors"),
            serverUnets = listOf("flux1-dev-Q4_K_M.gguf"),
            customCheckpoints = listOf("my_moss_portrait_xl.safetensors")
        )
        assertTrue(merged.any { it.fileName == "custom_moss_studio_v3.safetensors" && it.isMossFamily && it.isServerInstalled })
        assertTrue(merged.any { it.fileName == "moss-diffusion-v2-xl.safetensors" && it.isMossFamily })
        assertTrue(merged.any { it.fileName == "flux1-dev-Q4_K_M.gguf" && it.precision == com.example.domain.CheckpointPrecision.GGUF_Q4 })

        val baseParams = WorkflowGraphEngine.extractParams(StarterWorkflows.mossStudioJson)
        assertEquals("moss-diffusion-v2-xl.safetensors", baseParams.modelName)
        val tunedForMossDit = com.example.domain.CheckpointIntelligenceEngine.applyRecommendedSettingsToParams(
            current = baseParams,
            descriptor = mossDit
        )
        assertEquals("moss-dit-1.5b-fp16.safetensors", tunedForMossDit.modelName)
        assertEquals(3.5f, tunedForMossDit.cfg, 0.01f)
        assertEquals("euler", tunedForMossDit.sampler)
        assertEquals("beta", tunedForMossDit.scheduler)
    }

    @Test
    fun chatterboxOnlyTts_normalizesDialectsAndAppliesPresets() {
        assertEquals(
            com.example.data.remote.ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE,
            com.example.data.remote.ChatterboxTtsClient.normalizeDialect("native")
        )
        assertEquals(
            com.example.data.remote.ChatterboxTtsClient.DIALECT_OPENAI_COMPATIBLE,
            com.example.data.remote.ChatterboxTtsClient.normalizeDialect("openai")
        )
        assertEquals(
            com.example.data.remote.ChatterboxTtsClient.DIALECT_FLAT_CHATTERBOX,
            com.example.data.remote.ChatterboxTtsClient.normalizeDialect("flat_chatterbox")
        )
        val defaultCfg = com.example.data.local.ChatterboxTtsConfigEntity()
        assertEquals("http://100.72.60.80:8810", defaultCfg.baseUrl)
        assertEquals("chatterbox_native", defaultCfg.dialect)
        assertEquals("wav", defaultCfg.responseFormat)
        assertTrue(defaultCfg.chunkLongResponses)

        val dramatic = com.example.domain.ChatterboxTtsEngine.findPreset("dramatic")!!
        val applied = com.example.domain.ChatterboxTtsEngine.applyPreset(defaultCfg, dramatic)
        assertEquals(1.25f, applied.exaggeration, 0.01f)
        assertEquals(0.35f, applied.cfgWeight, 0.01f)
        assertEquals(0.95f, applied.temperature, 0.01f)
        assertEquals(0.95f, applied.speed, 0.01f)
    }

    @Test
    fun localMindMarkdownAndMultiProviderSupport_parsesCodeBlocksTablesMathAndResolvesEndpoints() {
        val sampleMarkdown = """
            # Moss & Flux Architecture Guide
            Here is a quick comparison with **bold**, *italic*, `inline_code`, and $\alpha + \beta \leq \pi$.

            | Model | Default CFG | Latent Channels |
            | --- | --- | --- |
            | Moss-DiT | 3.5 | 16ch |
            | SDXL 1.0 | 7.0 | 4ch |

            ```python
            def sample_moss(steps: int = 24):
                return {"sampler": "euler", "cfg": 3.5}
            ```

            $$\sum_{i=1}^{N} x_i \approx \sqrt{\pi}$$

            > Pro tip: Use natural prose prompts for Moss and Flux checkpoints.

            - First bullet item
            1. First numbered item
        """.trimIndent()

        val blocks = com.example.ui.components.LlmMarkdownParser.parseBlocks(sampleMarkdown)
        assertTrue(blocks.any { it is com.example.ui.components.MarkdownBlock.Heading && it.level == 1 })
        assertTrue(blocks.any { it is com.example.ui.components.MarkdownBlock.TableBlock && it.headers.size == 3 && it.rows.size == 2 })
        assertTrue(blocks.any { it is com.example.ui.components.MarkdownBlock.CodeBlock && it.language == "python" && it.code.contains("sample_moss") })
        assertTrue(blocks.any { it is com.example.ui.components.MarkdownBlock.MathBlock && it.expression.contains("sum") })
        assertTrue(blocks.any { it is com.example.ui.components.MarkdownBlock.BlockQuote })
        assertTrue(blocks.any { it is com.example.ui.components.MarkdownBlock.BulletList && it.items.size == 2 })

        // Verify Multi-Provider URL Resolution & Provider Badge Detection (LM Studio, Ollama, OpenRouter, llama.cpp, LM Link)
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            com.example.data.remote.LmStudioApiClient.resolveChatCompletionsUrl("https://openrouter.ai/api/v1")
        )
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            com.example.data.remote.LmStudioApiClient.resolveChatCompletionsUrl("openrouter.ai")
        )
        assertEquals(
            "http://10.0.2.2:11434/v1/chat/completions",
            com.example.data.remote.LmStudioApiClient.resolveChatCompletionsUrl("http://10.0.2.2:11434")
        )
        assertEquals("OpenRouter", com.example.data.remote.LmStudioApiClient.detectProviderBadge("https://openrouter.ai/api/v1"))
        assertEquals("Ollama", com.example.data.remote.LmStudioApiClient.detectProviderBadge("http://10.0.2.2:11434"))
        assertEquals("llama.cpp", com.example.data.remote.LmStudioApiClient.detectProviderBadge("http://10.0.2.2:8080"))
        assertEquals("LM Link Mesh", com.example.data.remote.LmStudioApiClient.detectProviderBadge("http://100.64.0.10:1234"))
        assertEquals("LM Studio", com.example.data.remote.LmStudioApiClient.detectProviderBadge("http://10.0.2.2:1234"))

        // Verify MCP (Model Context Protocol) tool packs in LmHubPluginCatalog
        val mcpAdvisorRef = com.example.domain.LmHubPluginCatalog.normalizeHubReference("mcp/comfyui-checkpoint-advisor")
        val mcpBundle = com.example.domain.LmHubPluginCatalog.buildPluginBundle(mcpAdvisorRef)
        assertEquals("mcp/comfyui-checkpoint-advisor", mcpBundle.plugin.slug)
        assertTrue(mcpBundle.tools.any { it.name == "mcp_advise_checkpoint_profile" })

        // Verify LocalMind Saved Prompts Library, Hugging Face GGUF Catalog & Document Context Formatter
        val savedPrompts = com.example.ui.components.LocalMindExtrasCatalog.builtInSavedPrompts()
        assertTrue(savedPrompts.size >= 5)
        val curatedGguf = com.example.ui.components.LocalMindExtrasCatalog.curatedGgufModels()
        assertTrue(curatedGguf.any { it.repoId.contains("Qwen2.5") })
        assertTrue(curatedGguf.any { it.repoId.contains("DeepSeek-R1") })

        val docPayload = com.example.ui.components.AttachedDocumentPayload(
            fileName = "workflow_moss.json",
            mimeType = "application/json",
            content = """{"3": {"class_type": "KSampler"}}""",
            charCount = 34,
            lineCount = 1
        )
        val formattedDocPrompt = com.example.ui.components.LocalMindExtrasCatalog.formatPromptWithDocument(
            userPrompt = "Optimize this KSampler node",
            doc = docPayload
        )
        assertTrue(formattedDocPrompt.contains("workflow_moss.json"))
        assertTrue(formattedDocPrompt.contains("```json"))
        assertTrue(formattedDocPrompt.contains("Optimize this KSampler node"))
    }
}

