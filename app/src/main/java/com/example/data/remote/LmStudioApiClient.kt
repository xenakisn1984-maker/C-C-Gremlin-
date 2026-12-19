package com.example.data.remote

import com.example.data.local.LlmChatMessageEntity
import com.example.data.local.LlmToolEntity
import com.example.data.local.LmLinkNodeEntity
import com.example.domain.LlmToolCall
import com.example.domain.LlmToolEngine
import com.example.domain.LlmToolForgeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class LmStudioModelInfo(
    val id: String,
    val state: String = "loaded", // "loaded" or "not-loaded"
    val arch: String = "",
    val quantization: String = "",
    val maxContextLength: Int = 4096,
    val publisher: String = "",
    val type: String = "llm" // "llm", "vlm", "embeddings"
)

data class LmLinkStatus(
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val latencyMs: Long = 0L,
    val models: List<LmStudioModelInfo> = emptyList(),
    val activeModelId: String = "",
    val errorMessage: String? = null
)

data class LlmStreamUpdate(
    val fullContent: String,
    val fullReasoning: String,
    val deltaContent: String,
    val deltaReasoning: String,
    val tokensPerSec: Float,
    val totalTokens: Int,
    val isDone: Boolean,
    val toolCalls: List<LlmToolCall> = emptyList()
)

data class ThinkParseResult(
    val cleanContent: String,
    val reasoningContent: String
)

class LmStudioApiClient {

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    companion object {
        const val COMFYCHAIR_HUB_USER_AGENT =
            "ComfyChair/1.0 (LM Studio Hub plugin; contact@comfychair.app)"

        /**
         * CR v3 Section B Vision Attachment + ~500KB untruncated tool transport:
         * Serializes chat history into OpenAI-compatible `messages` JSONArray.
         * When a `role=="tool"` result contains `image_base64` (e.g. from `capture_ui`), extracts the
         * PNG base64 string, strips it from the text JSON (retaining `panel_summary` and `state`),
         * and attaches an `image_url` multimodal content block so vision models receive real pixels
         * while non-vision transports still receive accurate `panel_summary` text.
         */
        fun buildChatMessagesJsonArray(
            augmentedSysPrompt: String,
            history: List<LlmChatMessageEntity>,
            imageBase64ByMessageId: Map<Long, String> = emptyMap(),
            includeNativeOpenAiToolsParam: Boolean = true
        ): JSONArray {
            val messagesArray = JSONArray()
            if (augmentedSysPrompt.isNotBlank()) {
                messagesArray.put(
                    JSONObject().apply {
                        put("role", "system")
                        put("content", augmentedSysPrompt)
                    }
                )
            }

            for (msg in history) {
                val b64 = imageBase64ByMessageId[msg.id]
                when {
                    msg.role == "tool" -> {
                        val parsedToolJson = runCatching { JSONObject(msg.content) }.getOrNull()
                        val captureImgB64 = parsedToolJson?.optString("image_base64", "").orEmpty().trim()
                        val httpContentType = parsedToolJson?.optString("content_type", "").orEmpty().trim()
                        val httpBase64 = if (parsedToolJson != null &&
                            parsedToolJson.optString("response_mode", "").equals("base64", ignoreCase = true) &&
                            httpContentType.startsWith("image/", ignoreCase = true) &&
                            !parsedToolJson.optBoolean("chunked", false)
                        ) {
                            parsedToolJson.optString("base64", "").trim()
                        } else {
                            ""
                        }
                        val toolImageB64 = captureImgB64.ifEmpty { httpBase64 }
                        if (parsedToolJson != null && toolImageB64.isNotEmpty()) {
                            val mime = if (captureImgB64.isNotEmpty()) {
                                parsedToolJson.optString("image_mime", "image/png").ifBlank { "image/png" }
                            } else {
                                httpContentType.substringBefore(';').trim().ifBlank { "image/png" }
                            }
                            val summary = parsedToolJson.optString("panel_summary", "").trim()
                            val cleanToolJson = JSONObject(parsedToolJson.toString()).apply {
                                if (captureImgB64.isNotEmpty()) {
                                    remove("image_base64")
                                }
                                if (httpBase64.isNotEmpty()) {
                                    remove("base64")
                                    put("base64_preview", httpBase64.take(64))
                                }
                                put("image_attached", true)
                            }.toString()

                            val attachmentLabel = if (captureImgB64.isNotEmpty()) {
                                if (summary.isNotEmpty()) "[capture_ui screenshot attached] $summary"
                                else "[capture_ui screenshot attached]"
                            } else {
                                "[Tool ${msg.toolName} image attached ($mime, ${parsedToolJson.optInt("byte_length", 0)} bytes)]"
                            }

                            val multimodalParts = JSONArray().apply {
                                put(
                                    JSONObject().apply {
                                        put("type", "text")
                                        put("text", attachmentLabel)
                                    }
                                )
                                put(
                                    JSONObject().apply {
                                        put("type", "image_url")
                                        put(
                                            "image_url",
                                            JSONObject().apply {
                                                put("url", "data:$mime;base64,$toolImageB64")
                                            }
                                        )
                                    }
                                )
                            }

                            if (includeNativeOpenAiToolsParam) {
                                messagesArray.put(
                                    JSONObject().apply {
                                        put("role", "tool")
                                        put("tool_call_id", msg.toolCallId.ifBlank { "call_${msg.id}" })
                                        if (msg.toolName.isNotBlank()) {
                                            put("name", msg.toolName)
                                        }
                                        put("content", cleanToolJson)
                                    }
                                )
                                messagesArray.put(
                                    JSONObject().apply {
                                        put("role", "user")
                                        put("content", multimodalParts)
                                    }
                                )
                            } else {
                                val fallbackParts = JSONArray().apply {
                                    put(
                                        JSONObject().apply {
                                            put("type", "text")
                                            put("text", "[Tool Result for ${msg.toolName}]:\n$cleanToolJson")
                                        }
                                    )
                                    put(
                                        JSONObject().apply {
                                            put("type", "image_url")
                                            put(
                                                "image_url",
                                                JSONObject().apply {
                                                    put("url", "data:$mime;base64,$toolImageB64")
                                                }
                                            )
                                        }
                                    )
                                }
                                messagesArray.put(
                                    JSONObject().apply {
                                        put("role", "user")
                                        put("content", fallbackParts)
                                    }
                                )
                            }
                        } else if (includeNativeOpenAiToolsParam) {
                            messagesArray.put(
                                JSONObject().apply {
                                    put("role", "tool")
                                    put("tool_call_id", msg.toolCallId.ifBlank { "call_${msg.id}" })
                                    if (msg.toolName.isNotBlank()) {
                                        put("name", msg.toolName)
                                    }
                                    put("content", msg.content)
                                }
                            )
                        } else {
                            messagesArray.put(
                                JSONObject().apply {
                                    put("role", "user")
                                    put("content", "[Tool Result for ${msg.toolName}]:\n${msg.content}")
                                }
                            )
                        }
                    }

                    b64 != null && msg.role == "user" -> {
                        val contentParts = JSONArray().apply {
                            put(
                                JSONObject().apply {
                                    put("type", "text")
                                    put("text", msg.content)
                                }
                            )
                            put(
                                JSONObject().apply {
                                    put("type", "image_url")
                                    put(
                                        "image_url",
                                        JSONObject().apply {
                                            put("url", "data:image/jpeg;base64,$b64")
                                        }
                                    )
                                }
                            )
                        }
                        messagesArray.put(
                            JSONObject().apply {
                                put("role", msg.role)
                                put("content", contentParts)
                            }
                        )
                    }

                    else -> {
                        val msgJson = JSONObject().apply {
                            put("role", msg.role)
                            put("content", msg.content)
                        }
                        if (msg.role == "assistant" && msg.toolCallsJson.isNotBlank() && includeNativeOpenAiToolsParam) {
                            val previousCalls = LlmToolEngine.deserializeToolCalls(msg.toolCallsJson)
                            if (previousCalls.isNotEmpty()) {
                                val tcArray = JSONArray()
                                previousCalls.forEach { tc ->
                                    tcArray.put(
                                        JSONObject().apply {
                                            put("id", tc.id)
                                            put("type", "function")
                                            put(
                                                "function",
                                                JSONObject().apply {
                                                    put("name", tc.name)
                                                    put("arguments", tc.argumentsJson)
                                                }
                                            )
                                        }
                                    )
                                }
                                msgJson.put("tool_calls", tcArray)
                            }
                        }
                        messagesArray.put(msgJson)
                    }
                }
            }
            return messagesArray
        }

        private val TUNNEL_DOMAINS = listOf(
            ".ngrok",
            ".trycloudflare.com",
            ".gradio.live",
            ".run.app",
            ".loca.lt"
        )

        /**
         * Normalizes a raw DuckDuckGo Instant Answer API JSON payload (`/?q=...&format=json&no_html=1&skip_disambig=1`),
         * stripping all internal/stub metadata (`meta`, `maintainer`, `designer`, `production_state`, `just_another_test`).
         * If both `Abstract` and `Definition` are empty, returns `{found:false, relatedTopics:[...], note:"No instant answer for this query"}`.
         */
        fun normalizeDuckDuckGoResponse(rawJson: String, query: String = ""): String {
            val root = runCatching { JSONObject(rawJson) }.getOrNull()
                ?: return JSONObject().apply {
                    put("found", false)
                    put("relatedTopics", JSONArray())
                    put("note", "No instant answer for this query")
                }.toString(2)

            val abstractText = root.optString("AbstractText", "").trim()
                .ifBlank { root.optString("Abstract", "").trim() }
            val definitionText = root.optString("Definition", "").trim()
            val heading = root.optString("Heading", "").trim()
            val abstractSource = root.optString("AbstractSource", "").trim()
            val abstractUrl = root.optString("AbstractURL", "").trim()
            val definitionSource = root.optString("DefinitionSource", "").trim()
            val definitionUrl = root.optString("DefinitionURL", "").trim()

            val relatedArray = JSONArray()
            val rawRelated = root.optJSONArray("RelatedTopics")
            if (rawRelated != null) {
                fun appendTopicObj(topicObj: JSONObject) {
                    if (relatedArray.length() >= 8) return
                    val text = topicObj.optString("Text", "").trim()
                    val firstUrl = topicObj.optString("FirstURL", "").trim()
                    if (text.isNotEmpty()) {
                        relatedArray.put(
                            JSONObject().apply {
                                put("text", text)
                                if (firstUrl.isNotEmpty()) put("url", firstUrl)
                            }
                        )
                    }
                }
                for (i in 0 until rawRelated.length()) {
                    if (relatedArray.length() >= 8) break
                    val item = rawRelated.optJSONObject(i) ?: continue
                    val nestedTopics = item.optJSONArray("Topics")
                    if (nestedTopics != null) {
                        for (j in 0 until nestedTopics.length()) {
                            val sub = nestedTopics.optJSONObject(j) ?: continue
                            appendTopicObj(sub)
                        }
                    } else {
                        appendTopicObj(item)
                    }
                }
            }

            if (abstractText.isEmpty() && definitionText.isEmpty()) {
                return JSONObject().apply {
                    put("found", false)
                    if (query.isNotBlank()) put("query", query)
                    put("relatedTopics", relatedArray)
                    put("note", "No instant answer for this query")
                }.toString(2)
            }

            return JSONObject().apply {
                put("found", true)
                if (query.isNotBlank()) put("query", query)
                if (heading.isNotEmpty()) put("heading", heading)
                if (abstractText.isNotEmpty()) {
                    put("abstract", abstractText)
                    if (abstractSource.isNotEmpty()) put("abstractSource", abstractSource)
                    if (abstractUrl.isNotEmpty()) put("abstractUrl", abstractUrl)
                }
                if (definitionText.isNotEmpty()) {
                    put("definition", definitionText)
                    if (definitionSource.isNotEmpty()) put("definitionSource", definitionSource)
                    if (definitionUrl.isNotEmpty()) put("definitionUrl", definitionUrl)
                }
                put("relatedTopics", relatedArray)
            }.toString(2)
        }

        fun normalizeBaseUrl(rawUrl: String): String {
            var trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            trimmed = when {
                trimmed.startsWith("wss://", ignoreCase = true) ->
                    "https://" + trimmed.substring(6)
                trimmed.startsWith("ws://", ignoreCase = true) ->
                    "http://" + trimmed.substring(5)
                !trimmed.startsWith("http://", ignoreCase = true) &&
                    !trimmed.startsWith("https://", ignoreCase = true) -> {
                    val lower = trimmed.lowercase()
                    val isCloudHost = lower.startsWith("openrouter.ai") ||
                        lower.startsWith("api.openai.com") ||
                        lower.startsWith("api.groq.com") ||
                        lower.startsWith("api.together.xyz") ||
                        lower.startsWith("api.deepseek.com")
                    if (isCloudHost) "https://$trimmed" else "http://$trimmed"
                }
                else -> trimmed
            }
            trimmed = trimmed.trimEnd('/')
            val suffixes = listOf(
                "/v1/chat/completions",
                "/api/v1/chat/completions",
                "/api/v0/chat/completions",
                "/chat/completions",
                "/api/v1/models",
                "/api/v0/models",
                "/v1/models",
                "/api/tags",
                "/api/v1",
                "/api/v0",
                "/v1",
                "/models"
            )
            var changed = true
            while (changed) {
                changed = false
                for (suffix in suffixes) {
                    if (trimmed.endsWith(suffix, ignoreCase = true)) {
                        trimmed = trimmed.dropLast(suffix.length).trimEnd('/')
                        changed = true
                    }
                }
            }
            val schemeSplit = trimmed.split("://", limit = 2)
            if (schemeSplit.size == 2) {
                val scheme = schemeSplit[0].lowercase()
                val hostAndPath = schemeSplit[1]
                val hostPart = hostAndPath.substringBefore('/')
                val isTunnelDomain = TUNNEL_DOMAINS.any { hostPart.lowercase().contains(it) }
                if (!hostPart.contains(':') && scheme == "http" && !isTunnelDomain) {
                    val pathPart = hostAndPath.substringAfter('/', "")
                    trimmed = if (pathPart.isEmpty()) {
                        "$scheme://$hostPart:1234"
                    } else {
                        "$scheme://$hostPart:1234/$pathPart"
                    }
                }
            }
            return trimmed
        }

        /**
         * Resolves the OpenAI-compatible chat completions endpoint URL for LM Studio,
         * LM Link, Ollama, llama.cpp, or OpenRouter / cloud endpoints.
         */
        fun resolveChatCompletionsUrl(rawBaseUrl: String): String {
            val trimmed = rawBaseUrl.trim()
            val base = normalizeBaseUrl(trimmed)
            if (base.isEmpty()) return ""
            val lowerRaw = trimmed.lowercase()
            val lowerBase = base.lowercase()
            return if (
                lowerBase.contains("openrouter.ai") ||
                lowerRaw.contains("/api/v1")
            ) {
                "$base/api/v1/chat/completions"
            } else {
                "$base/v1/chat/completions"
            }
        }

        /**
         * Identifies the active LLM provider family from the base URL for LocalMind-style status badges.
         */
        fun detectProviderBadge(rawBaseUrl: String): String {
            val lower = rawBaseUrl.trim().lowercase()
            return when {
                lower.contains("openrouter.ai") -> "OpenRouter"
                lower.contains("groq.com") -> "Groq Cloud"
                lower.contains("deepseek.com") -> "DeepSeek"
                lower.contains("together.xyz") -> "Together AI"
                lower.contains("openai.com") -> "OpenAI"
                lower.contains(":11434") -> "Ollama"
                lower.contains(":8080") -> "llama.cpp"
                lower.contains("100.") -> "LM Link Mesh"
                else -> "LM Studio"
            }
        }

        fun extractHost(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            val normalized = normalizeBaseUrl(trimmed)
            return normalized.substringAfter("://").substringBefore('/').substringBefore(':').trim()
        }

        fun buildCandidateUrls(extraHosts: List<String> = emptyList()): List<String> {
            val hosts = linkedSetOf<String>()
            extraHosts.map { extractHost(it) }.filter { it.isNotBlank() }.forEach { hosts.add(it) }
            hosts.add("10.0.2.2")
            hosts.add("127.0.0.1")
            hosts.add("localhost")

            val urls = linkedSetOf<String>()
            for (host in hosts) {
                urls.add("http://$host:1234")
                urls.add("http://$host:11434")
            }
            return urls.toList()
        }

        fun formatConnectionError(baseUrl: String, error: Throwable?): String {
            val msg = error?.message.orEmpty()
            return when {
                error is java.net.ConnectException || msg.contains("ECONNREFUSED", ignoreCase = true) ||
                    msg.contains("Failed to connect", ignoreCase = true) ->
                    "Connection refused at $baseUrl. In LM Studio, open the Developer tab and start the server ('lms server start --cors' with 'Serve on Local Network' enabled, or use 10.0.2.2:1234 from the Android Emulator)."
                error is java.net.SocketTimeoutException || msg.contains("timed out", ignoreCase = true) ->
                    "Timed out reaching $baseUrl. Verify LM Studio is serving on 0.0.0.0:1234 (or LM Link is active) and port 1234 is allowed through your firewall."
                error is java.net.UnknownHostException || msg.contains("Unable to resolve host", ignoreCase = true) ->
                    "Could not resolve host for $baseUrl. Verify the workstation IP or LM Link address."
                msg.isNotBlank() -> msg
                else -> "Unable to reach LM Studio / OpenAI server at $baseUrl."
            }
        }

        fun extractThinkingBlocks(rawText: String, explicitReasoning: String = ""): ThinkParseResult {
            val reasoningBuilder = StringBuilder()
            if (explicitReasoning.isNotBlank()) {
                reasoningBuilder.append(explicitReasoning.trim())
            }

            var working = rawText
            val closedThinkRegex = Regex("<think>([\\s\\S]*?)</think>", RegexOption.IGNORE_CASE)
            val matches = closedThinkRegex.findAll(working).toList()
            if (matches.isNotEmpty()) {
                for (match in matches) {
                    val thought = match.groupValues[1].trim()
                    if (thought.isNotEmpty()) {
                        if (reasoningBuilder.isNotEmpty()) reasoningBuilder.append("\n\n")
                        reasoningBuilder.append(thought)
                    }
                }
                working = closedThinkRegex.replace(working, "")
            }

            val openIdx = working.indexOf("<think>", ignoreCase = true)
            if (openIdx != -1) {
                val trailingThought = working.substring(openIdx + 7).trim()
                if (trailingThought.isNotEmpty()) {
                    if (reasoningBuilder.isNotEmpty()) reasoningBuilder.append("\n\n")
                    reasoningBuilder.append(trailingThought)
                }
                working = working.substring(0, openIdx)
            }

            return ThinkParseResult(
                cleanContent = working.trimStart(),
                reasoningContent = reasoningBuilder.toString().trim()
            )
        }

        fun parseModelsJson(body: String): List<LmStudioModelInfo> {
            val trimmedBody = body.trim()
            if (trimmedBody.isEmpty()) return emptyList()
            val array: JSONArray = if (trimmedBody.startsWith("[")) {
                JSONArray(trimmedBody)
            } else {
                val root = JSONObject(trimmedBody)
                when {
                    root.has("data") -> root.optJSONArray("data") ?: JSONArray()
                    root.has("models") -> root.optJSONArray("models") ?: JSONArray()
                    else -> JSONArray()
                }
            }
            val list = mutableListOf<LmStudioModelInfo>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i)
                if (item == null) {
                    val rawStr = array.optString(i).trim()
                    if (rawStr.isNotEmpty()) {
                        list.add(LmStudioModelInfo(id = rawStr, state = "loaded"))
                    }
                    continue
                }
                val id = item.optString("id")
                    .ifBlank { item.optString("key") }
                    .ifBlank { item.optString("name") }
                    .ifBlank { item.optString("model") }
                    .trim()
                if (id.isEmpty()) continue
                val details = item.optJSONObject("details")
                val type = item.optString("type", "llm").lowercase()
                val state = item.optString("state", "loaded")
                val arch = item.optString("arch")
                    .ifBlank { item.optString("architecture") }
                    .ifBlank { details?.optString("family").orEmpty() }
                val quant = item.optString("quantization")
                    .ifBlank { details?.optString("quantization_level").orEmpty() }
                val maxCtx = item.optInt("max_context_length", item.optInt("context_length", 4096))
                val publisher = item.optString("publisher", item.optString("owned_by", ""))
                list.add(
                    LmStudioModelInfo(
                        id = id,
                        state = state,
                        arch = arch,
                        quantization = quant,
                        maxContextLength = maxCtx,
                        publisher = publisher,
                        type = type
                    )
                )
            }
            return list.sortedWith(
                compareByDescending<LmStudioModelInfo> { it.state.equals("loaded", ignoreCase = true) }
                    .thenBy { it.type == "embeddings" }
                    .thenBy { it.id }
            )
        }
    }

    private fun Request.Builder.applyAuth(apiKey: String): Request.Builder {
        val trimmed = apiKey.trim()
        if (trimmed.isNotEmpty()) {
            header("Authorization", "Bearer $trimmed")
        }
        header("HTTP-Referer", "https://comfychair.studio")
        header("X-Title", "ComfyChair Studio")
        return this
    }

    suspend fun fetchModels(node: LmLinkNodeEntity): Result<Pair<List<LmStudioModelInfo>, Long>> =
        withContext(Dispatchers.IO) {
            runCatching {
                fetchModelsWithClient(okHttpClient, node)
            }
        }

    private fun fetchModelsWithClient(
        httpClient: OkHttpClient,
        node: LmLinkNodeEntity
    ): Pair<List<LmStudioModelInfo>, Long> {
        val base = normalizeBaseUrl(node.baseUrl)
        require(base.isNotBlank()) { "LM Link / LM Studio URL cannot be empty" }

        val startNs = System.nanoTime()
        val candidatePaths = listOf("/api/v0/models", "/api/v1/models", "/v1/models", "/api/tags")
        var lastError: Throwable? = null
        var parsedModels: List<LmStudioModelInfo>? = null

        for (path in candidatePaths) {
            try {
                val req = Request.Builder()
                    .url("$base$path")
                    .applyAuth(node.apiKey)
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        parsedModels = runCatching { parseModelsJson(body) }.getOrDefault(emptyList())
                        break
                    } else if (resp.code == 401 || resp.code == 403) {
                        throw IllegalStateException("Authentication required (HTTP ${resp.code}). Check LM Link / LM Studio API token.")
                    }
                }
            } catch (e: Exception) {
                lastError = e
                if (e.message?.contains("Authentication required") == true) throw e
            }
        }

        val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val models = parsedModels
            ?: throw IllegalStateException(formatConnectionError(base, lastError), lastError)
        return Pair(models, latencyMs)
    }

    suspend fun probeCandidateNodes(
        candidates: List<String>,
        apiKey: String = ""
    ): Result<Triple<String, List<LmStudioModelInfo>, Long>> = withContext(Dispatchers.IO) {
        val fastClient = okHttpClient.newBuilder()
            .connectTimeout(2200, TimeUnit.MILLISECONDS)
            .readTimeout(3000, TimeUnit.MILLISECONDS)
            .build()

        var lastErr: Throwable? = null
        for (rawCandidate in candidates) {
            val normalized = normalizeBaseUrl(rawCandidate)
            if (normalized.isBlank()) continue
            val tempNode = LmLinkNodeEntity(
                name = "Probe",
                baseUrl = normalized,
                apiKey = apiKey
            )
            try {
                val (models, latencyMs) = fetchModelsWithClient(fastClient, tempNode)
                return@withContext Result.success(Triple(normalized, models, latencyMs))
            } catch (e: Throwable) {
                lastErr = e
            }
        }
        Result.failure(
            IllegalStateException(
                "No active LM Studio / OpenAI LLM server responded on tested endpoints (${candidates.take(3).joinToString(", ")}). " +
                    "Start LM Studio Server ('lms server start --cors') or enter your workstation IP.",
                lastErr
            )
        )
    }

    suspend fun loadModel(node: LmLinkNodeEntity, modelId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeBaseUrl(node.baseUrl)
                val payload = JSONObject().apply {
                    put("model", modelId)
                }.toString()
                val req = Request.Builder()
                    .url("$base/api/v1/models/load")
                    .applyAuth(node.apiKey)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errBody = resp.body?.string().orEmpty()
                        throw IllegalStateException("Load model failed (${resp.code}): $errBody")
                    }
                }
            }
        }

    suspend fun unloadModel(node: LmLinkNodeEntity, modelId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeBaseUrl(node.baseUrl)
                val payload = JSONObject().apply {
                    put("model", modelId)
                    put("instance_id", modelId)
                }.toString()
                val req = Request.Builder()
                    .url("$base/api/v1/models/unload")
                    .applyAuth(node.apiKey)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errBody = resp.body?.string().orEmpty()
                        throw IllegalStateException("Unload model failed (${resp.code}): $errBody")
                    }
                }
            }
        }

    /**
     * Fetches remote plugin manifest JSON from LM Studio Hub / GitHub / connected LM Studio server if reachable,
     * and builds a ClonedHubPluginBundle ready to install into Room.
     */
    suspend fun cloneHubPluginFromRemote(
        rawHubInput: String,
        activeNode: LmLinkNodeEntity? = null
    ): Result<com.example.domain.ClonedHubPluginBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val ref = com.example.domain.LmHubPluginCatalog.normalizeHubReference(rawHubInput)
            var fetchedManifest: String? = null

            // 1. If an active LM Studio / LM Link node is connected, probe if it serves hub plugin manifests
            if (activeNode != null && activeNode.baseUrl.isNotBlank()) {
                val base = normalizeBaseUrl(activeNode.baseUrl)
                val nodeUrl = "$base/api/v1/plugins/${ref.owner}/${ref.name}"
                runCatching {
                    val req = Request.Builder().url(nodeUrl).applyAuth(activeNode.apiKey).get().build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            if (body.trim().startsWith("{")) {
                                fetchedManifest = body
                            }
                        }
                    }
                }
            }

            // 2. Probe candidate manifest URLs (GitHub raw manifest.json / direct JSON URL) with a fast timeout
            if (fetchedManifest == null) {
                val fastClient = okHttpClient.newBuilder()
                    .connectTimeout(4, TimeUnit.SECONDS)
                    .readTimeout(5, TimeUnit.SECONDS)
                    .build()
                for (url in ref.candidateManifestUrls) {
                    val body = runCatching {
                        val req = Request.Builder().url(url).get().build()
                        fastClient.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) resp.body?.string() else null
                        }
                    }.getOrNull()
                    if (!body.isNullOrBlank() && body.trim().startsWith("{")) {
                        fetchedManifest = body
                        break
                    }
                }
            }

            com.example.domain.LmHubPluginCatalog.buildPluginBundle(
                ref = ref,
                remoteManifestText = fetchedManifest
            )
        }
    }

    /**
     * P1-1: Queries Wikipedia REST API (`GET /api/rest_v1/page/summary/{title}`) with the required
     * descriptive User-Agent header: `ComfyChair/1.0 (LM Studio Hub plugin; contact@comfychair.app)`.
     */
    suspend fun executeWikipediaSearch(rawQuery: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanQuery = rawQuery.trim().ifBlank { "Diffusion model" }
            val normalizedTitle = cleanQuery.replace(' ', '_')
            val encodedTitle = java.net.URLEncoder.encode(normalizedTitle, "UTF-8").replace("+", "%20")
            val summaryUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/$encodedTitle"

            fun fetchSummaryAt(url: String): Pair<Int, String> {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", COMFYCHAIR_HUB_USER_AGENT)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    return resp.code to resp.body?.string().orEmpty()
                }
            }

            var (code, bodyStr) = fetchSummaryAt(summaryUrl)
            if (code == 404) {
                // Resolve canonical article title via Wikipedia OpenSearch if exact title casing differed
                val encodedSearch = java.net.URLEncoder.encode(cleanQuery, "UTF-8")
                val searchUrl =
                    "https://en.wikipedia.org/w/api.php?action=opensearch&search=$encodedSearch&limit=1&namespace=0&format=json"
                val searchReq = Request.Builder()
                    .url(searchUrl)
                    .header("User-Agent", COMFYCHAIR_HUB_USER_AGENT)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                val canonicalTitle = runCatching {
                    okHttpClient.newCall(searchReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val arr = JSONArray(resp.body?.string().orEmpty())
                            arr.optJSONArray(1)?.optString(0, "").orEmpty()
                        } else ""
                    }
                }.getOrDefault("")
                if (canonicalTitle.isNotBlank()) {
                    val encCanonical = java.net.URLEncoder.encode(canonicalTitle.replace(' ', '_'), "UTF-8")
                        .replace("+", "%20")
                    val retry = fetchSummaryAt("https://en.wikipedia.org/api/rest_v1/page/summary/$encCanonical")
                    code = retry.first
                    bodyStr = retry.second
                }
            }

            if (code !in 200..299) {
                return@runCatching JSONObject().apply {
                    put("error", "Wikipedia HTTP $code")
                    put("query", cleanQuery)
                }.toString(2)
            }

            val json = runCatching { JSONObject(bodyStr) }.getOrNull()
            if (json != null) {
                val extract = json.optString("extract", "").trim()
                val title = json.optString("title", cleanQuery)
                val description = json.optString("description", "")
                val pageUrl = json.optJSONObject("content_urls")
                    ?.optJSONObject("desktop")
                    ?.optString("page", "")
                    .orEmpty()
                JSONObject().apply {
                    put("title", title)
                    if (description.isNotEmpty()) put("description", description)
                    put("extract", extract)
                    if (pageUrl.isNotEmpty()) put("url", pageUrl)
                }.toString(2)
            } else {
                bodyStr.take(4000)
            }
        }
    }

    /**
     * P1-2: Queries the live DuckDuckGo Instant Answer API
     * (`GET https://api.duckduckgo.com/?q={encoded_query}&format=json&no_html=1&skip_disambig=1`)
     * and normalizes the response so internal/stub metadata never leaks into tool output.
     */
    suspend fun executeWebSearchInstant(rawQuery: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanQuery = rawQuery.trim()
            val encodedQuery = java.net.URLEncoder.encode(cleanQuery, "UTF-8")
            val url = "https://api.duckduckgo.com/?q=$encodedQuery&format=json&no_html=1&skip_disambig=1"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", COMFYCHAIR_HUB_USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    JSONObject().apply {
                        put("found", false)
                        put("query", cleanQuery)
                        put("relatedTopics", JSONArray())
                        put("note", "No instant answer for this query (HTTP ${resp.code})")
                    }.toString(2)
                } else {
                    normalizeDuckDuckGoResponse(bodyStr, cleanQuery)
                }
            }
        }
    }

    /**
     * Executes a custom HTTP_REQUEST tool created by the user in Tool Studio or cloned from LM Studio Hub.
     */
    suspend fun executeHttpToolRequest(
        tool: LlmToolEntity,
        argumentsJson: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val argsObj = runCatching { JSONObject(argumentsJson) }.getOrElse { JSONObject() }
        val queryArg = argsObj.optString("query", "").trim()

        if (tool.name.equals("search_wikipedia", ignoreCase = true)) {
            return@withContext executeWikipediaSearch(queryArg)
        }
        if (tool.name.equals("web_search_instant", ignoreCase = true)) {
            return@withContext executeWebSearchInstant(queryArg)
        }

        runCatching {
            val spec = LlmToolForgeEngine.parseHttpToolSpec(tool.endpointOrTemplate)
            LlmToolForgeEngine.validateHttpUrlTemplate(spec.urlTemplate)
            val resolvedUrl = LlmToolEngine.substituteUrlTemplatePlaceholders(
                urlTemplate = spec.urlTemplate,
                argsJson = argumentsJson
            )
            LlmToolForgeEngine.validateHttpUrlTemplate(resolvedUrl)

            val reqBuilder = Request.Builder()
                .url(resolvedUrl)
                .header("User-Agent", COMFYCHAIR_HUB_USER_AGENT)

            runCatching {
                val headersObj = JSONObject(tool.headersJson.ifBlank { "{}" })
                val keys = headersObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = LlmToolEngine.substituteTemplatePlaceholders(headersObj.optString(k, ""), argumentsJson)
                    if (k.isNotBlank() && v.isNotBlank()) {
                        reqBuilder.header(k, v)
                    }
                }
            }

            if (resolvedUrl.contains("wikipedia.org", ignoreCase = true) ||
                resolvedUrl.contains("wikimedia.org", ignoreCase = true)
            ) {
                reqBuilder.header("User-Agent", COMFYCHAIR_HUB_USER_AGENT)
            }

            val method = tool.httpMethod.trim().uppercase(Locale.US)
            val bodyPayload = if (!spec.bodyTemplate.isNullOrBlank()) {
                LlmToolEngine.substituteTemplatePlaceholders(spec.bodyTemplate, argumentsJson)
            } else {
                argumentsJson.ifBlank { "{}" }
            }
            val jsonMedia = "application/json; charset=utf-8".toMediaType()
            when (method) {
                "POST" -> reqBuilder.post(bodyPayload.toRequestBody(jsonMedia))
                "PUT" -> reqBuilder.put(bodyPayload.toRequestBody(jsonMedia))
                "DELETE" -> if (!spec.bodyTemplate.isNullOrBlank()) {
                    reqBuilder.delete(bodyPayload.toRequestBody(jsonMedia))
                } else {
                    reqBuilder.delete()
                }
                else -> reqBuilder.get()
            }

            val effectiveResponseMode = argsObj.optString("response_mode", "")
                .trim()
                .lowercase(Locale.US)
                .takeIf { it in LlmToolForgeEngine.ALLOWED_RESPONSE_MODES }
                ?: spec.responseMode

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty()
                    return@runCatching "HTTP ${resp.code}: ${errText.take(4000)}"
                }

                if (effectiveResponseMode == LlmToolForgeEngine.RESPONSE_MODE_BASE64) {
                    val maxBinaryBytes = 2 * 1024 * 1024 // 2MB raw binary cap
                    val contentType = resp.header("Content-Type")
                        ?.substringBefore(';')
                        ?.trim()
                        ?.ifBlank { "application/octet-stream" }
                        ?: "application/octet-stream"
                    val declaredLen = resp.body?.contentLength() ?: -1L
                    if (declaredLen > maxBinaryBytes.toLong()) {
                        return@runCatching JSONObject().apply {
                            put("status", "error")
                            put("http_code", resp.code)
                            put("content_type", contentType)
                            put("byte_length", declaredLen)
                            put("max_bytes", maxBinaryBytes)
                            put("error", "binary_response_too_large: response exceeds 2MB cap for response_mode='base64'")
                        }.toString(2)
                    }
                    val stream = resp.body?.byteStream()
                    val out = java.io.ByteArrayOutputStream()
                    var exceededCap = false
                    if (stream != null) {
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = stream.read(buf)
                            if (read <= 0) break
                            if (out.size() + read > maxBinaryBytes) {
                                exceededCap = true
                                break
                            }
                            out.write(buf, 0, read)
                        }
                    }
                    if (exceededCap) {
                        return@runCatching JSONObject().apply {
                            put("status", "error")
                            put("http_code", resp.code)
                            put("content_type", contentType)
                            put("max_bytes", maxBinaryBytes)
                            put("error", "binary_response_too_large: response exceeds 2MB cap for response_mode='base64'")
                        }.toString(2)
                    }
                    val rawBytes = out.toByteArray()
                    val fullBase64 = android.util.Base64.encodeToString(rawBytes, android.util.Base64.NO_WRAP)
                    val requestedChunkSize = argsObj.optInt("chunk_size", 0).coerceIn(0, 256 * 1024)
                    val requestedChunkIndex = argsObj.optInt("chunk_index", 0).coerceAtLeast(0)

                    return@runCatching JSONObject().apply {
                        put("status", "success")
                        put("http_code", resp.code)
                        put("response_mode", LlmToolForgeEngine.RESPONSE_MODE_BASE64)
                        put("content_type", contentType)
                        put("byte_length", rawBytes.size)
                        if (requestedChunkSize > 0 && fullBase64.length > requestedChunkSize) {
                            val chunkCount = (fullBase64.length + requestedChunkSize - 1) / requestedChunkSize
                            val safeIdx = requestedChunkIndex.coerceIn(0, (chunkCount - 1).coerceAtLeast(0))
                            val start = safeIdx * requestedChunkSize
                            val end = minOf(start + requestedChunkSize, fullBase64.length)
                            put("chunked", true)
                            put("chunk_index", safeIdx)
                            put("chunk_count", chunkCount)
                            put("has_more", safeIdx + 1 < chunkCount)
                            put("total_base64_chars", fullBase64.length)
                            put("base64", fullBase64.substring(start, end))
                        } else {
                            put("chunked", false)
                            put("base64", fullBase64)
                        }
                    }.toString(2)
                }

                val rawBody = resp.body?.string().orEmpty()
                if (resolvedUrl.contains("api.duckduckgo.com", ignoreCase = true)) {
                    normalizeDuckDuckGoResponse(rawBody, queryArg)
                } else if (!spec.responseJsonPath.isNullOrBlank()) {
                    val extracted = LlmToolForgeEngine.extractJsonPath(rawBody, spec.responseJsonPath)
                    JSONObject().apply {
                        put("status", "success")
                        put("http_code", resp.code)
                        put("json_path", spec.responseJsonPath)
                        if (extracted != null) {
                            put("extracted", extracted)
                        } else {
                            put("extracted", JSONObject.NULL)
                            put("raw_preview", rawBody.take(1000))
                        }
                    }.toString(2)
                } else {
                    rawBody.take(4000).ifBlank { "{\"status\": \"ok\", \"code\": ${resp.code}}" }
                }
            }
        }
    }

    /**
     * Streams a chat completion from LM Studio's `/v1/chat/completions` SSE endpoint.
     * Supports OpenAI-compatible `tools` & `tool_calls` streaming deltas, `role: "tool"` history messages,
     * and universal `<tool_call>{...}</tool_call>` XML fallback extraction.
     */
    suspend fun streamChatCompletion(
        node: LmLinkNodeEntity,
        modelId: String,
        history: List<LlmChatMessageEntity>,
        enabledTools: List<LlmToolEntity> = emptyList(),
        activePluginHooks: List<String> = emptyList(),
        imageBase64ByMessageId: Map<Long, String> = emptyMap(),
        includeNativeOpenAiToolsParam: Boolean = true,
        onUpdate: suspend (LlmStreamUpdate) -> Unit
    ): Result<LlmStreamUpdate> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(node.baseUrl)
            require(base.isNotBlank()) { "LM Link endpoint URL is empty" }

            val activeTools = enabledTools.filter { it.isEnabled }
            val augmentedSysPrompt = buildString {
                if (node.systemPrompt.isNotBlank()) {
                    append(node.systemPrompt.trim())
                }
                val nonBlankHooks = activePluginHooks.map { it.trim() }.filter { it.isNotEmpty() }
                if (nonBlankHooks.isNotEmpty()) {
                    append("\n\n### Active LM Studio Hub Plugin Preprocessor Directives\n")
                    nonBlankHooks.forEach { hook ->
                        append("- ").append(hook).append("\n")
                    }
                }
                if (activeTools.isNotEmpty()) {
                    append(LlmToolEngine.buildToolSystemPromptAugmentation(activeTools))
                }
            }

            val messagesArray = buildChatMessagesJsonArray(
                augmentedSysPrompt = augmentedSysPrompt,
                history = history,
                imageBase64ByMessageId = imageBase64ByMessageId,
                includeNativeOpenAiToolsParam = includeNativeOpenAiToolsParam
            )

            val bodyJson = JSONObject().apply {
                if (modelId.isNotBlank()) {
                    put("model", modelId)
                }
                put("messages", messagesArray)
                put("temperature", node.temperature.toDouble())
                put("max_tokens", node.maxTokens)
                put("top_p", node.topP.toDouble())
                put("stream", true)
                if (activeTools.isNotEmpty() && includeNativeOpenAiToolsParam) {
                    put("tools", LlmToolEngine.toOpenAiToolsJsonArray(activeTools))
                    put("tool_choice", "auto")
                }
            }

            val chatUrl = resolveChatCompletionsUrl(node.baseUrl)
            val request = Request.Builder()
                .url(chatUrl)
                .applyAuth(node.apiKey)
                .header("Accept", "text/event-stream")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val rawContentBuilder = StringBuilder()
            val explicitReasoningBuilder = StringBuilder()
            // Accumulate OpenAI streaming tool_calls by index
            data class ToolCallAcc(
                var id: String = "",
                var name: String = "",
                val argsBuilder: StringBuilder = StringBuilder()
            )
            val toolCallsByIndex = linkedMapOf<Int, ToolCallAcc>()

            val startTimeNs = System.nanoTime()
            var firstTokenTimeNs = 0L
            var chunkCount = 0
            var usageTokens = 0

            val call = okHttpClient.newCall(request)
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val errText = response.body?.string().orEmpty()
                        // If the model template in LM Studio does not support native OpenAI `tools` parameter,
                        // retry transparently once using the universal `<tool_call>` XML system prompt fallback.
                        if (includeNativeOpenAiToolsParam && activeTools.isNotEmpty() && response.code in listOf(400, 422, 500)) {
                            return@runCatching streamChatCompletion(
                                node = node,
                                modelId = modelId,
                                history = history,
                                enabledTools = enabledTools,
                                activePluginHooks = activePluginHooks,
                                imageBase64ByMessageId = imageBase64ByMessageId,
                                includeNativeOpenAiToolsParam = false,
                                onUpdate = onUpdate
                            ).getOrThrow()
                        }
                        throw IllegalStateException("LM Studio HTTP ${response.code}: ${errText.ifBlank { response.message }}")
                    }

                    val contentType = response.header("Content-Type").orEmpty()
                    val bodyStream = response.body?.byteStream()
                        ?: throw IllegalStateException("Empty response stream from LM Studio")

                    // Non-SSE JSON fallback
                    if (contentType.contains("application/json", ignoreCase = true) &&
                        !contentType.contains("event-stream", ignoreCase = true)
                    ) {
                        val fullJsonText = response.body?.string().orEmpty()
                        val json = JSONObject(fullJsonText)
                        val choices = json.optJSONArray("choices")
                        if (choices != null && choices.length() > 0) {
                            val first = choices.getJSONObject(0)
                            val message = first.optJSONObject("message")
                            val content = message?.optString("content", "").orEmpty()
                            val reasoning = message?.optString("reasoning_content", "").orEmpty()
                            rawContentBuilder.append(content)
                            explicitReasoningBuilder.append(reasoning)

                            val tcArr = message?.optJSONArray("tool_calls")
                            if (tcArr != null) {
                                for (i in 0 until tcArr.length()) {
                                    val tcObj = tcArr.optJSONObject(i) ?: continue
                                    val fn = tcObj.optJSONObject("function") ?: continue
                                    val acc = toolCallsByIndex.getOrPut(i) { ToolCallAcc() }
                                    acc.id = tcObj.optString("id", "call_${UUID.randomUUID().toString().take(8)}")
                                    acc.name = fn.optString("name", "")
                                    acc.argsBuilder.append(fn.optString("arguments", "{}"))
                                }
                            }
                        }
                        val usage = json.optJSONObject("usage")
                        usageTokens = usage?.optInt("completion_tokens", 0) ?: 0
                    } else {
                        BufferedReader(InputStreamReader(bodyStream, Charsets.UTF_8)).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                currentCoroutineContext().ensureActive()
                                val trimmed = line?.trim() ?: continue
                                if (trimmed.isEmpty() || trimmed.startsWith(":")) continue

                                val payload = if (trimmed.startsWith("data:")) {
                                    trimmed.removePrefix("data:").trim()
                                } else {
                                    continue
                                }

                                if (payload == "[DONE]") {
                                    break
                                }

                                val chunkJson = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                                val usageObj = chunkJson.optJSONObject("usage")
                                if (usageObj != null) {
                                    val compTok = usageObj.optInt("completion_tokens", 0)
                                    if (compTok > 0) usageTokens = compTok
                                }

                                val choices = chunkJson.optJSONArray("choices") ?: continue
                                if (choices.length() == 0) continue
                                val choice0 = choices.optJSONObject(0) ?: continue
                                val delta = choice0.optJSONObject("delta") ?: choice0.optJSONObject("message") ?: continue

                                val contentDelta = if (delta.isNull("content")) "" else delta.optString("content", "")
                                val reasoningDelta = when {
                                    !delta.isNull("reasoning_content") -> delta.optString("reasoning_content", "")
                                    !delta.isNull("reasoning") -> delta.optString("reasoning", "")
                                    else -> ""
                                }

                                val deltaToolCalls = delta.optJSONArray("tool_calls")
                                var hasToolDelta = false
                                if (deltaToolCalls != null) {
                                    for (i in 0 until deltaToolCalls.length()) {
                                        val tc = deltaToolCalls.optJSONObject(i) ?: continue
                                        val idx = tc.optInt("index", i)
                                        val acc = toolCallsByIndex.getOrPut(idx) { ToolCallAcc() }
                                        val idVal = tc.optString("id", "")
                                        if (idVal.isNotBlank()) acc.id = idVal
                                        val fn = tc.optJSONObject("function")
                                        if (fn != null) {
                                            val namePart = fn.optString("name", "")
                                            if (namePart.isNotBlank()) acc.name += namePart
                                            val argsPart = if (fn.isNull("arguments")) "" else fn.optString("arguments", "")
                                            if (argsPart.isNotEmpty()) acc.argsBuilder.append(argsPart)
                                        }
                                        hasToolDelta = true
                                    }
                                }

                                if (contentDelta.isNotEmpty() || reasoningDelta.isNotEmpty() || hasToolDelta) {
                                    if (firstTokenTimeNs == 0L) {
                                        firstTokenTimeNs = System.nanoTime()
                                    }
                                    chunkCount++
                                    rawContentBuilder.append(contentDelta)
                                    explicitReasoningBuilder.append(reasoningDelta)

                                    val parsed = extractThinkingBlocks(
                                        rawContentBuilder.toString(),
                                        explicitReasoningBuilder.toString()
                                    )
                                    val genElapsedSec = ((System.nanoTime() - firstTokenTimeNs) / 1_000_000_000f)
                                        .coerceAtLeast(0.08f)
                                    val totalTokens = if (usageTokens > 0) usageTokens else chunkCount
                                    val tokPerSec = (totalTokens / genElapsedSec)

                                    onUpdate(
                                        LlmStreamUpdate(
                                            fullContent = parsed.cleanContent,
                                            fullReasoning = parsed.reasoningContent,
                                            deltaContent = contentDelta,
                                            deltaReasoning = reasoningDelta,
                                            tokensPerSec = tokPerSec,
                                            totalTokens = totalTokens,
                                            isDone = false
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                call.cancel()
                throw e
            }

            val finalThinkParsed = extractThinkingBlocks(
                rawContentBuilder.toString(),
                explicitReasoningBuilder.toString()
            )
            // Extract any inline <tool_call>{...}</tool_call> blocks emitted in text content
            val (cleanTextWithoutToolXml, inlineToolCalls) = LlmToolEngine.extractInlineToolCalls(
                finalThinkParsed.cleanContent
            )

            val nativeToolCalls = toolCallsByIndex.values
                .filter { it.name.isNotBlank() }
                .map { acc ->
                    LlmToolCall(
                        id = acc.id.ifBlank { "call_${UUID.randomUUID().toString().take(8)}" },
                        name = acc.name.trim(),
                        argumentsJson = acc.argsBuilder.toString().ifBlank { "{}" }
                    )
                }

            val allToolCalls = (nativeToolCalls + inlineToolCalls).distinctBy { "${it.name}:${it.argumentsJson}" }

            val totalElapsedSec = if (firstTokenTimeNs > 0L) {
                ((System.nanoTime() - firstTokenTimeNs) / 1_000_000_000f).coerceAtLeast(0.08f)
            } else {
                ((System.nanoTime() - startTimeNs) / 1_000_000_000f).coerceAtLeast(0.08f)
            }
            val finalTokens = if (usageTokens > 0) {
                usageTokens
            } else if (chunkCount > 0) {
                chunkCount
            } else {
                ((cleanTextWithoutToolXml.length + finalThinkParsed.reasoningContent.length) / 4).coerceAtLeast(0)
            }
            val finalTokPerSec = if (finalTokens > 0) finalTokens / totalElapsedSec else 0f

            val doneUpdate = LlmStreamUpdate(
                fullContent = cleanTextWithoutToolXml,
                fullReasoning = finalThinkParsed.reasoningContent,
                deltaContent = "",
                deltaReasoning = "",
                tokensPerSec = finalTokPerSec,
                totalTokens = finalTokens,
                isDone = true,
                toolCalls = allToolCalls
            )
            onUpdate(doneUpdate)
            doneUpdate
        }
    }
}
