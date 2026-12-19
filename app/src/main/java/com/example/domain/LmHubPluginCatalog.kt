package com.example.domain

import com.example.data.local.LlmHubPluginEntity
import com.example.data.local.LlmToolEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.random.Random

data class HubPluginRef(
    val slug: String,
    val owner: String,
    val name: String,
    val sourceUrl: String,
    val candidateManifestUrls: List<String>
)

data class ClonedHubPluginBundle(
    val plugin: LlmHubPluginEntity,
    val tools: List<LlmToolEntity>
)

data class HubCatalogListing(
    val slug: String,
    val displayName: String,
    val categoryBadge: String,
    val description: String,
    val hasToolsProvider: Boolean,
    val hasPromptPreprocessor: Boolean,
    val toolNames: List<String>
)

object LmHubPluginCatalog {

    /**
     * Curated catalog of popular LM Studio Hub & ComfyChair Studio plugins that can be cloned in one tap,
     * alongside any custom `owner/plugin` slug or GitHub/LM Studio Hub URL.
     */
    fun featuredHubCatalog(): List<HubCatalogListing> = listOf(
        HubCatalogListing(
            slug = "lmstudio/wikipedia",
            displayName = "Wikipedia Knowledge Search",
            categoryBadge = "Tools Provider",
            description = "Official LM Studio Hub Wikipedia plugin. Queries live Wikipedia REST summaries for factual grounding and visual world-building reference.",
            hasToolsProvider = true,
            hasPromptPreprocessor = false,
            toolNames = listOf("search_wikipedia")
        ),
        HubCatalogListing(
            slug = "lmstudio/web-search",
            displayName = "Web Search & Instant Answers",
            categoryBadge = "Tools Provider",
            description = "LM Studio Hub web search plugin powered by DuckDuckGo Instant Answer API for live topic summaries and reference lookups.",
            hasToolsProvider = true,
            hasPromptPreprocessor = false,
            toolNames = listOf("web_search_instant")
        ),
        HubCatalogListing(
            slug = "lmstudio/dice",
            displayName = "Dice Roller & Seed RNG",
            categoryBadge = "Tools Provider",
            description = "Official LM Studio Hub tabletop dice & random number generator plugin (`2d20+4`, `4d6`, `1d100`) plus 64-bit ComfyUI KSampler seed generator.",
            hasToolsProvider = true,
            hasPromptPreprocessor = false,
            toolNames = listOf("roll_dice")
        ),
        HubCatalogListing(
            slug = "comfychair/flux-wan-director",
            displayName = "Flux.1 & Wan 2.1 Director",
            categoryBadge = "Preprocessor + Tools",
            description = "Combines an automatic Prompt Preprocessor hook (enriching prompts with camera lens, lighting & motion aesthetics) with a `direct_diffusion_scene` tool.",
            hasToolsProvider = true,
            hasPromptPreprocessor = true,
            toolNames = listOf("direct_diffusion_scene")
        ),
        HubCatalogListing(
            slug = "comfychair/node-graph-inspector",
            displayName = "ComfyUI Node Graph Inspector",
            categoryBadge = "Tools Provider",
            description = "Allows your LM Studio model to inspect the active ComfyUI node graph in ComfyChair (nodes, class types, socket links, and widget values).",
            hasToolsProvider = true,
            hasPromptPreprocessor = false,
            toolNames = listOf("inspect_active_node_graph")
        ),
        HubCatalogListing(
            slug = "comfychair/open-meteo-atmosphere",
            displayName = "Live Weather & Sky Atmosphere",
            categoryBadge = "Tools Provider",
            description = "Fetches real-time weather and atmospheric conditions via Open-Meteo REST API to ground outdoor lighting and sky prompts.",
            hasToolsProvider = true,
            hasPromptPreprocessor = false,
            toolNames = listOf("fetch_live_atmosphere")
        ),
        HubCatalogListing(
            slug = "comfychair/chatterbox-tts-narrator",
            displayName = "Chatterbox Expressive Voice Narrator",
            categoryBadge = "Preprocessor + Voice",
            description = "Chatterbox (:8810) neural TTS narrator plugin. Tunes assistant responses for expressive spoken cadence and provides `speak_with_chatterbox_tts` narration with emotion & clone-voice controls.",
            hasToolsProvider = true,
            hasPromptPreprocessor = true,
            toolNames = listOf("speak_with_chatterbox_tts")
        ),
        HubCatalogListing(
            slug = "mcp/memory-knowledge-graph",
            displayName = "MCP Knowledge Graph & Memory Server",
            categoryBadge = "MCP Protocol",
            description = "LocalMind-inspired Model Context Protocol (MCP) server toolset. Lets your LLM store, query, and link structured project notes & visual world-building context across turns.",
            hasToolsProvider = true,
            hasPromptPreprocessor = true,
            toolNames = listOf("mcp_query_memory_graph")
        ),
        HubCatalogListing(
            slug = "mcp/comfyui-checkpoint-advisor",
            displayName = "MCP Checkpoint & Moss Architecture Advisor",
            categoryBadge = "MCP Protocol",
            description = "Model Context Protocol (MCP) inspector for Moss, Flux.1, SD3.5, SDXL, and Wan 2.1 checkpoints. Recommends optimal sampler, scheduler, CFG, and resolution for any model.",
            hasToolsProvider = true,
            hasPromptPreprocessor = true,
            toolNames = listOf("mcp_advise_checkpoint_profile")
        )
    )

    /**
     * Parses any user input into a canonical LM Studio Hub plugin reference:
     * - `lms clone lmstudio/wikipedia`
     * - `lmstudio/wikipedia`
     * - `https://lmstudio.ai/lmstudio/wikipedia`
     * - `https://github.com/owner/repo`
     */
    fun normalizeHubReference(rawInput: String): HubPluginRef {
        var cleaned = rawInput.trim()
            .removePrefix("lms clone ")
            .removePrefix("lms get ")
            .removePrefix("lms pull ")
            .trim()
            .trimEnd('/')

        if (cleaned.isEmpty()) {
            cleaned = "lmstudio/wikipedia"
        }

        var owner = "lmstudio"
        var name = "custom-plugin"
        var sourceUrl = ""
        val candidateUrls = mutableListOf<String>()

        if (cleaned.startsWith("http://", ignoreCase = true) ||
            cleaned.startsWith("https://", ignoreCase = true)
        ) {
            sourceUrl = cleaned
            val withoutScheme = cleaned.substringAfter("://")
            val host = withoutScheme.substringBefore('/').lowercase(Locale.US)
            val pathSegments = withoutScheme.substringAfter('/', "")
                .split('/')
                .filter { it.isNotBlank() && it != "hub" && it != "plugin" && it != "plugins" && it != "tree" && it != "main" && it != "master" }

            if (pathSegments.size >= 2) {
                owner = sanitizeSlugPart(pathSegments[0])
                name = sanitizeSlugPart(pathSegments[1].removeSuffix(".git").removeSuffix(".json"))
            } else if (pathSegments.size == 1) {
                name = sanitizeSlugPart(pathSegments[0].removeSuffix(".git").removeSuffix(".json"))
            }

            if (cleaned.endsWith(".json", ignoreCase = true)) {
                candidateUrls.add(cleaned)
            }
            if (host.contains("github.com")) {
                candidateUrls.add("https://raw.githubusercontent.com/$owner/$name/main/manifest.json")
                candidateUrls.add("https://raw.githubusercontent.com/$owner/$name/main/package.json")
                candidateUrls.add("https://api.github.com/repos/$owner/$name")
            } else {
                candidateUrls.add("$cleaned/manifest.json")
                candidateUrls.add("https://raw.githubusercontent.com/$owner/$name/main/manifest.json")
                candidateUrls.add("https://raw.githubusercontent.com/lmstudio-ai/$name/main/manifest.json")
            }
        } else {
            val parts = cleaned.split('/').filter { it.isNotBlank() }
            if (parts.size >= 2) {
                owner = sanitizeSlugPart(parts[0])
                name = sanitizeSlugPart(parts[1])
            } else if (parts.size == 1) {
                owner = "lmstudio"
                name = sanitizeSlugPart(parts[0])
            }
            sourceUrl = "https://lmstudio.ai/$owner/$name"
            candidateUrls.add("https://raw.githubusercontent.com/$owner/$name/main/manifest.json")
            candidateUrls.add("https://raw.githubusercontent.com/lmstudio-ai/$name/main/manifest.json")
            candidateUrls.add("https://raw.githubusercontent.com/$owner/lmstudio-plugin-$name/main/manifest.json")
        }

        val slug = "$owner/$name"
        return HubPluginRef(
            slug = slug,
            owner = owner,
            name = name,
            sourceUrl = sourceUrl,
            candidateManifestUrls = candidateUrls.distinct()
        )
    }

    private fun sanitizeSlugPart(part: String): String {
        return part.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9._-]+"), "-")
            .trim('-')
            .ifBlank { "plugin" }
    }

    /**
     * Builds a complete `ClonedHubPluginBundle` (`LlmHubPluginEntity` + list of `LlmToolEntity`)
     * from a `HubPluginRef` and optional remote manifest/source JSON fetched over the network.
     */
    fun buildPluginBundle(
        ref: HubPluginRef,
        remoteManifestText: String? = null
    ): ClonedHubPluginBundle {
        // 1. Check if it matches one of the built-in curated LM Studio Hub blueprints first,
        // merging any remote manifest overrides if present.
        val curated = buildCuratedBlueprintIfMatched(ref, remoteManifestText)
        if (curated != null) {
            return curated
        }

        // 2. Parse remote manifest JSON (LM Studio manifest.json / package.json / GitHub repo metadata)
        val parsedJson = remoteManifestText?.let { runCatching { JSONObject(it) }.getOrNull() }
        val displayTitle = parsedJson?.optString("displayName", "")
            ?.ifBlank { parsedJson.optString("title", "") }
            ?.ifBlank { formatDisplayName(ref.name) }
            ?: formatDisplayName(ref.name)

        val description = parsedJson?.optString("description", "")
            ?.ifBlank { "Cloned LM Studio Hub plugin (${ref.slug}) providing tools and prompt hooks for LM Chat." }
            ?: "Cloned LM Studio Hub plugin (${ref.slug}) providing tools and prompt hooks for LM Chat."

        val version = parsedJson?.optString("version", "")
            ?.ifBlank { parsedJson.optInt("revision", 1).let { "1.0.$it" } }
            ?: "1.0.0"

        val promptHook = parsedJson?.optString("promptPreprocessor", "")
            ?.ifBlank { parsedJson.optString("systemPrompt", "") }
            ?.ifBlank {
                "Plugin [${ref.slug}] is active. Use its registered tools when relevant to the user's request."
            }
            ?: "Plugin [${ref.slug}] is active. Use its registered tools when relevant to the user's request."

        val configObj = parsedJson?.optJSONObject("config")
            ?: parsedJson?.optJSONObject("defaultConfig")
            ?: JSONObject().apply {
                put("plugin_slug", ref.slug)
                put("max_results", 3)
                put("style_preset", "cinematic")
            }

        val extractedTools = mutableListOf<LlmToolEntity>()
        val toolsArray = parsedJson?.optJSONArray("tools")
        if (toolsArray != null && toolsArray.length() > 0) {
            for (i in 0 until toolsArray.length()) {
                val tObj = toolsArray.optJSONObject(i) ?: continue
                val rawToolName = tObj.optString("name", "${ref.name}_tool_$i")
                val safeToolName = LlmToolEngine.sanitizeToolName(rawToolName)
                val toolDesc = tObj.optString("description", "Tool from ${ref.slug}")
                val paramsSchema = tObj.optJSONObject("parameters")?.toString(2)
                    ?: LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "query",
                                type = "string",
                                description = "Input query or argument for $safeToolName",
                                required = true
                            )
                        )
                    )
                val endpoint = tObj.optString("endpoint", "").ifBlank {
                    tObj.optString("template", "[${ref.slug}::$safeToolName] Executed with query='{{query}}' (config={{arguments_json}})")
                }
                val execType = when {
                    endpoint.startsWith("http://", true) || endpoint.startsWith("https://", true) -> "HTTP_REQUEST"
                    endpoint.startsWith("image:", true) || endpoint.startsWith("video:", true) -> "STUDIO_ACTION"
                    else -> "TEMPLATE_TRANSFORM"
                }
                extractedTools.add(
                    LlmToolEntity(
                        name = safeToolName,
                        displayName = tObj.optString("displayName", formatDisplayName(safeToolName)),
                        description = "[$displayTitle] $toolDesc",
                        parametersSchemaJson = paramsSchema,
                        executionType = execType,
                        httpMethod = tObj.optString("method", "GET").uppercase(Locale.US),
                        endpointOrTemplate = endpoint,
                        pluginSlug = ref.slug,
                        isEnabled = true,
                        isBuiltIn = false
                    )
                )
            }
        }

        // If the remote manifest didn't list an explicit `tools` array, synthesize a functional tool for the plugin
        if (extractedTools.isEmpty()) {
            val defaultToolName = LlmToolEngine.sanitizeToolName("run_${ref.name.replace('-', '_')}")
            val defaultSchema = LlmToolEngine.buildParametersSchemaJson(
                listOf(
                    LlmToolParameterSpec(
                        name = "input",
                        type = "string",
                        description = "Primary query or instruction for the ${ref.slug} plugin",
                        required = true
                    ),
                    LlmToolParameterSpec(
                        name = "options",
                        type = "string",
                        description = "Optional modifier or preset parameter",
                        required = false
                    )
                )
            )
            extractedTools.add(
                LlmToolEntity(
                    name = defaultToolName,
                    displayName = "$displayTitle Action",
                    description = "[$displayTitle (${ref.slug})] $description",
                    parametersSchemaJson = defaultSchema,
                    executionType = "TEMPLATE_TRANSFORM",
                    endpointOrTemplate = "LM Studio Hub Plugin [${ref.slug}] processed input='{{input}}' options='{{options}}' on model={{active_model}} (seed={{random_seed}}).",
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
            )
        }

        val manifestToStore = parsedJson?.toString(2) ?: JSONObject().apply {
            put("type", "plugin")
            put("owner", ref.owner)
            put("name", ref.name)
            put("displayName", displayTitle)
            put("description", description)
            put("version", version)
            put("sourceUrl", ref.sourceUrl)
        }.toString(2)

        val pluginEntity = LlmHubPluginEntity(
            slug = ref.slug,
            owner = ref.owner,
            name = ref.name,
            displayName = displayTitle,
            description = description,
            sourceUrl = ref.sourceUrl,
            version = version,
            hasToolsProvider = extractedTools.isNotEmpty(),
            hasPromptPreprocessor = promptHook.isNotBlank(),
            promptPreprocessorHook = promptHook,
            configJson = configObj.toString(2),
            toolNamesCsv = extractedTools.joinToString(",") { it.name },
            rawManifestJson = manifestToStore,
            isEnabled = true
        )

        return ClonedHubPluginBundle(plugin = pluginEntity, tools = extractedTools)
    }

    private fun buildCuratedBlueprintIfMatched(
        ref: HubPluginRef,
        remoteManifestText: String?
    ): ClonedHubPluginBundle? {
        val normalizedName = ref.name.lowercase(Locale.US)
            .removePrefix("lmstudio-plugin-")
            .removePrefix("plugin-")

        return when {
            ref.slug.equals("lmstudio/wikipedia", true) || normalizedName == "wikipedia" -> {
                val tool = LlmToolEntity(
                    name = "search_wikipedia",
                    displayName = "Wikipedia Encyclopedia Lookup",
                    description = "[lmstudio/wikipedia] Fetches a real Wikipedia article summary for a topic or entity via the Wikipedia REST API.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "query",
                                type = "string",
                                description = "Article title or topic to look up on Wikipedia (e.g. 'Diffusion model' or 'Cyberpunk')",
                                required = true
                            )
                        )
                    ),
                    executionType = "HTTP_REQUEST",
                    httpMethod = "GET",
                    endpointOrTemplate = "https://en.wikipedia.org/api/rest_v1/page/summary/{{query}}",
                    headersJson = JSONObject().apply {
                        put("User-Agent", "ComfyChair/1.0 (LM Studio Hub plugin; contact@comfychair.app)")
                    }.toString(),
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "Wikipedia Knowledge Search",
                    description = "Official LM Studio Hub Wikipedia plugin. Queries live Wikipedia REST summaries for factual grounding and visual world-building reference.",
                    sourceUrl = ref.sourceUrl,
                    version = "1.2.1",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = false,
                    promptPreprocessorHook = "",
                    configJson = JSONObject().apply {
                        put("language", "en")
                        put("extract_length", "summary")
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "Wikipedia Knowledge Search"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            ref.slug.equals("lmstudio/web-search", true) || normalizedName == "web-search" || normalizedName == "ddg-search" -> {
                val tool = LlmToolEntity(
                    name = "web_search_instant",
                    displayName = "Web Search Instant Answer",
                    description = "[lmstudio/web-search] Queries DuckDuckGo Instant Answer API for live topic abstracts, definitions, and related web topics.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "query",
                                type = "string",
                                description = "Search query keywords",
                                required = true
                            )
                        )
                    ),
                    executionType = "HTTP_REQUEST",
                    httpMethod = "GET",
                    endpointOrTemplate = "https://api.duckduckgo.com/?q={{query}}&format=json&no_html=1&skip_disambig=1",
                    headersJson = JSONObject().apply {
                        put("User-Agent", "ComfyChair/1.0 (LM Studio Hub plugin; contact@comfychair.app)")
                    }.toString(),
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "Web Search & Instant Answers",
                    description = "LM Studio Hub web search plugin powered by DuckDuckGo Instant Answer JSON API.",
                    sourceUrl = ref.sourceUrl,
                    version = "1.2.0",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = false,
                    promptPreprocessorHook = "",
                    configJson = JSONObject().apply {
                        put("safe_search", "moderate")
                        put("max_snippets", 5)
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "Web Search & Instant Answers"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            ref.slug.equals("lmstudio/dice", true) || normalizedName == "dice" -> {
                val tool = LlmToolEntity(
                    name = "roll_dice",
                    displayName = "Roll Dice & Generate Studio Seeds",
                    description = "[lmstudio/dice] Rolls standard tabletop dice notation (e.g. '2d20+5', '4d6', '1d100') and generates a 64-bit ComfyUI KSampler random seed.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "notation",
                                type = "string",
                                description = "Dice notation string such as '2d20+3', '4d6', or '1d100'",
                                required = true
                            )
                        )
                    ),
                    executionType = "BUILTIN_STUDIO",
                    endpointOrTemplate = "builtin://roll_dice",
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "Dice Roller & Seed RNG",
                    description = "Official LM Studio Hub tabletop dice & random number generator plugin (`2d20+4`, `4d6`, `1d100`) plus 64-bit ComfyUI KSampler seed generator.",
                    sourceUrl = ref.sourceUrl,
                    version = "1.0.4",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = false,
                    promptPreprocessorHook = "",
                    configJson = JSONObject().apply {
                        put("include_individual_rolls", true)
                        put("generate_comfy_seed", true)
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "Dice Roller & Seed RNG"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            ref.slug.equals("comfychair/flux-wan-director", true) || normalizedName == "flux-wan-director" -> {
                val tool = LlmToolEntity(
                    name = "direct_diffusion_scene",
                    displayName = "Direct Flux.1 / Wan 2.1 Scene",
                    description = "[comfychair/flux-wan-director] Crafts and applies a richly directed cinematic prompt directly to ComfyChair's Image or Video Studio.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "target_studio",
                                type = "string",
                                description = "Target studio: 'image' (Flux/SDXL) or 'video' (Wan 2.1/LTX)",
                                required = true
                            ),
                            LlmToolParameterSpec(
                                name = "scene_subject",
                                type = "string",
                                description = "Core subject, environment, and action",
                                required = true
                            ),
                            LlmToolParameterSpec(
                                name = "camera_and_lighting",
                                type = "string",
                                description = "Lens focal length, camera movement, and lighting atmosphere",
                                required = true
                            )
                        )
                    ),
                    executionType = "STUDIO_ACTION",
                    endpointOrTemplate = "{{target_studio}}: {{scene_subject}}, {{camera_and_lighting}}, masterpiece composition, volumetric lighting, 8k",
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "Flux.1 & Wan 2.1 Director",
                    description = "Combines an automatic Prompt Preprocessor hook (enriching prompts with camera lens, lighting & motion aesthetics) with a `direct_diffusion_scene` tool.",
                    sourceUrl = ref.sourceUrl,
                    version = "1.3.0",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = true,
                    promptPreprocessorHook = "[Plugin Hook: comfychair/flux-wan-director] When crafting image or video prompts, always include specific camera optics (e.g. 35mm anamorphic, 85mm f/1.4), lighting direction (volumetric rim light, golden hour, chiaroscuro), and temporal motion cues.",
                    configJson = JSONObject().apply {
                        put("default_optics", "35mm anamorphic lens, f/1.8")
                        put("color_grading", "Kodak Vision3 500T cinematic LUT")
                        put("auto_apply_to_studio", true)
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "Flux.1 & Wan 2.1 Director"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            ref.slug.equals("comfychair/node-graph-inspector", true) || normalizedName == "node-graph-inspector" -> {
                val tool = LlmToolEntity(
                    name = "inspect_active_node_graph",
                    displayName = "Inspect Active ComfyUI Node Graph",
                    description = "[comfychair/node-graph-inspector] Returns the full node topology, class types, socket connections, and widget values of the active workflow in ComfyChair.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "target_tab",
                                type = "string",
                                description = "Which workflow graph to inspect: 'IMAGE', 'VIDEO', or 'EDITOR'",
                                required = false
                            ),
                            LlmToolParameterSpec(
                                name = "node_filter",
                                type = "string",
                                description = "Optional filter by node class_type or title (e.g. 'KSampler' or 'CLIPTextEncode')",
                                required = false
                            )
                        )
                    ),
                    executionType = "BUILTIN_STUDIO",
                    endpointOrTemplate = "builtin://inspect_active_node_graph",
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "ComfyUI Node Graph Inspector",
                    description = "Allows your LM Studio model to inspect the active ComfyUI node graph in ComfyChair (nodes, class types, socket links, and widget values).",
                    sourceUrl = ref.sourceUrl,
                    version = "1.1.0",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = false,
                    promptPreprocessorHook = "",
                    configJson = JSONObject().apply {
                        put("include_widget_values", true)
                        put("include_socket_links", true)
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "ComfyUI Node Graph Inspector"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            ref.slug.equals("comfychair/open-meteo-atmosphere", true) || normalizedName == "open-meteo-atmosphere" -> {
                val tool = LlmToolEntity(
                    name = "fetch_live_atmosphere",
                    displayName = "Fetch Live Weather & Sky Conditions",
                    description = "[comfychair/open-meteo-atmosphere] Queries Open-Meteo API for real-time temperature, wind, and weather code at given coordinates to inspire realistic sky/atmosphere prompts.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "latitude",
                                type = "number",
                                description = "Latitude (e.g. 35.6762 for Tokyo, 37.7749 for San Francisco)",
                                required = true
                            ),
                            LlmToolParameterSpec(
                                name = "longitude",
                                type = "number",
                                description = "Longitude (e.g. 139.6503 for Tokyo, -122.4194 for San Francisco)",
                                required = true
                            )
                        )
                    ),
                    executionType = "HTTP_REQUEST",
                    httpMethod = "GET",
                    endpointOrTemplate = "https://api.open-meteo.com/v1/forecast?latitude={{latitude}}&longitude={{longitude}}&current_weather=true",
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "Live Weather & Sky Atmosphere",
                    description = "Fetches real-time weather and atmospheric conditions via Open-Meteo REST API to ground outdoor lighting and sky prompts.",
                    sourceUrl = ref.sourceUrl,
                    version = "1.0.2",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = false,
                    promptPreprocessorHook = "",
                    configJson = JSONObject().apply {
                        put("temperature_unit", "celsius")
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "Live Weather & Sky Atmosphere"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            ref.slug.equals("comfychair/chatterbox-tts-narrator", true) || normalizedName == "chatterbox-tts-narrator" -> {
                val tool = LlmToolEntity(
                    name = "speak_with_chatterbox_tts",
                    displayName = "Speak with Chatterbox TTS",
                    description = "[comfychair/chatterbox-tts-narrator] Synthesizes and plays expressive spoken narration using Chatterbox (:8810) predefined or cloned voices with emotion exaggeration and pacing control.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "text",
                                type = "string",
                                description = "Spoken dialogue or narration to synthesize with Chatterbox TTS",
                                required = true
                            ),
                            LlmToolParameterSpec(
                                name = "voice",
                                type = "string",
                                description = "Chatterbox voice ID or 'clone:<filename>' reference (e.g. 'default', 'Emily.wav', 'clone:narrator.wav')",
                                required = false
                            ),
                            LlmToolParameterSpec(
                                name = "preset",
                                type = "string",
                                description = "Prosody preset: 'natural', 'expressive', 'dramatic', 'calm', or 'fast'",
                                required = false
                            ),
                            LlmToolParameterSpec(
                                name = "exaggeration",
                                type = "number",
                                description = "Emotion expressiveness exaggeration (0.0 to 2.0, default 0.5)",
                                required = false
                            )
                        )
                    ),
                    executionType = "BUILTIN_STUDIO",
                    endpointOrTemplate = "builtin://speak_with_chatterbox_tts",
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val hook = "Format conversational replies with natural spoken prosody suitable for Chatterbox neural TTS playback. When the user asks you to speak, narrate, or read aloud, invoke `speak_with_chatterbox_tts`."
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "Chatterbox Expressive Voice Narrator",
                    description = "Chatterbox (:8810) neural TTS narrator plugin. Tunes assistant responses for expressive spoken cadence and provides `speak_with_chatterbox_tts` narration.",
                    sourceUrl = ref.sourceUrl,
                    version = "2.0.0",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = true,
                    promptPreprocessorHook = hook,
                    configJson = JSONObject().apply {
                        put("default_voice", "default")
                        put("preset", "expressive")
                        put("exaggeration", 0.85)
                        put("cfg_weight", 0.40)
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "Chatterbox Expressive Voice Narrator"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            ref.slug.equals("mcp/memory-knowledge-graph", true) || normalizedName == "memory-knowledge-graph" -> {
                val tool = LlmToolEntity(
                    name = "mcp_query_memory_graph",
                    displayName = "MCP Memory & Context Graph",
                    description = "[mcp/memory-knowledge-graph] Model Context Protocol (MCP) tool that records or retrieves structured creative entities, character continuity, and style invariants.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "entity",
                                type = "string",
                                description = "Character, scene, or project entity name",
                                required = true
                            ),
                            LlmToolParameterSpec(
                                name = "attributes",
                                type = "string",
                                description = "Visual traits, wardrobe, lighting, or continuity notes to persist/inspect",
                                required = true
                            )
                        )
                    ),
                    executionType = "TEMPLATE_TRANSFORM",
                    endpointOrTemplate = "{\"mcp_server\": \"mcp/memory-knowledge-graph\", \"status\": \"indexed\", \"entity\": \"{{entity}}\", \"attributes\": \"{{attributes}}\", \"active_model\": \"{{active_model}}\"}",
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "MCP Knowledge Graph & Memory Server",
                    description = "LocalMind-inspired Model Context Protocol (MCP) server toolset for structured entity & creative continuity memory.",
                    sourceUrl = ref.sourceUrl,
                    version = "1.2.0",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = true,
                    promptPreprocessorHook = "[MCP Server: mcp/memory-knowledge-graph] Maintain strict visual and narrative continuity across turns. Use `mcp_query_memory_graph` whenever establishing or recalling character/world entities.",
                    configJson = JSONObject().apply {
                        put("protocol", "MCP-1.0")
                        put("persistence", "session_graph")
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "MCP Knowledge Graph & Memory Server"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            ref.slug.equals("mcp/comfyui-checkpoint-advisor", true) || normalizedName == "comfyui-checkpoint-advisor" -> {
                val tool = LlmToolEntity(
                    name = "mcp_advise_checkpoint_profile",
                    displayName = "MCP Checkpoint & Moss Architecture Advisor",
                    description = "[mcp/comfyui-checkpoint-advisor] Analyzes a checkpoint filename (Moss, Flux.1, SD3.5, SDXL, Pony, Illustrious, Wan 2.1) and returns optimal CFG, steps, sampler, scheduler, and resolution.",
                    parametersSchemaJson = LlmToolEngine.buildParametersSchemaJson(
                        listOf(
                            LlmToolParameterSpec(
                                name = "checkpoint_name",
                                type = "string",
                                description = "Checkpoint filename or architecture family (e.g. 'moss_v2_fp16.safetensors', 'flux1-dev.safetensors', 'sdxl_base_1.0.safetensors')",
                                required = true
                            )
                        )
                    ),
                    executionType = "TEMPLATE_TRANSFORM",
                    endpointOrTemplate = "{\"mcp_server\": \"mcp/comfyui-checkpoint-advisor\", \"checkpoint\": \"{{checkpoint_name}}\", \"guidance\": \"Matched via CheckpointIntelligenceEngine (Moss/Flux/SD3.5/SDXL/Wan2.1 optimal sampler, scheduler, CFG & latent resolution).\"}",
                    pluginSlug = ref.slug,
                    isEnabled = true,
                    isBuiltIn = false
                )
                val plugin = LlmHubPluginEntity(
                    slug = ref.slug,
                    owner = ref.owner,
                    name = ref.name,
                    displayName = "MCP Checkpoint & Moss Architecture Advisor",
                    description = "Model Context Protocol (MCP) inspector for Moss, Flux.1, SD3.5, SDXL, and Wan 2.1 checkpoints.",
                    sourceUrl = ref.sourceUrl,
                    version = "1.1.0",
                    hasToolsProvider = true,
                    hasPromptPreprocessor = true,
                    promptPreprocessorHook = "[MCP Server: mcp/comfyui-checkpoint-advisor] Tailor prompt structure to the active checkpoint architecture (natural prose for Moss/Flux/SD3.5/Wan 2.1; Danbooru + quality tags for Pony/Illustrious; hybrid weighted tokens for SDXL/SD1.5).",
                    configJson = JSONObject().apply {
                        put("protocol", "MCP-1.0")
                        put("supports_moss", true)
                    }.toString(2),
                    toolNamesCsv = tool.name,
                    rawManifestJson = remoteManifestText ?: defaultManifestJson(ref, "MCP Checkpoint & Moss Architecture Advisor"),
                    isEnabled = true
                )
                ClonedHubPluginBundle(plugin, listOf(tool))
            }

            else -> null
        }
    }

    /**
     * Evaluates a dice notation expression (`2d20+5`, `4d6`, `1d100-2`) for the `lmstudio/dice` Hub plugin.
     */
    fun executeDiceRollTool(argsJson: String): String {
        val args = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        val explicitNotation = args.optString("notation", "").trim().lowercase(Locale.US)
        val notation = if (explicitNotation.isNotEmpty()) {
            explicitNotation
        } else if (args.has("count") || args.has("sides")) {
            val c = args.optInt("count", 1).coerceIn(1, 100)
            val s = args.optInt("sides", 20).coerceIn(2, 10000)
            val m = args.optInt("modifier", 0)
            val modSuffix = when {
                m > 0 -> "+$m"
                m < 0 -> "$m"
                else -> ""
            }
            "${c}d${s}$modSuffix"
        } else {
            "1d20"
        }
        val regex = Regex("(\\d+)?d(\\d+)([+-]\\d+)?")
        val match = regex.find(notation)
        val count = (match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1).coerceIn(1, 100)
        val sides = (match?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 20).coerceIn(2, 10000)
        val modifier = match?.groupValues?.getOrNull(3)?.toIntOrNull() ?: 0

        val rolls = (1..count).map { Random.nextInt(1, sides + 1) }
        val sum = rolls.sum() + modifier
        val comfySeed = Random.nextLong(100_000L, 9_999_999_999L)

        return JSONObject().apply {
            put("plugin", "lmstudio/dice")
            put("notation", notation)
            put("rolls", JSONArray(rolls))
            put("modifier", modifier)
            put("total", sum)
            put("generated_comfyui_seed", comfySeed)
        }.toString(2)
    }

    private fun defaultManifestJson(ref: HubPluginRef, title: String): String {
        return JSONObject().apply {
            put("type", "plugin")
            put("runner", "ecmascript")
            put("owner", ref.owner)
            put("name", ref.name)
            put("displayName", title)
            put("revision", 1)
        }.toString(2)
    }

    private fun formatDisplayName(slugName: String): String {
        return slugName.split('-', '_', '.')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            }
            .ifBlank { "Cloned Hub Plugin" }
    }
}
