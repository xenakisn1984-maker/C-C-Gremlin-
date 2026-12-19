package com.example.data.remote

import com.example.data.local.ServerProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class ComfyUiApiClient {

    private val standardClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val insecureClient: OkHttpClient by lazy {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        }
        standardClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    private data class CachedSamplerInventory(
        val serverBaseUrl: String,
        val samplers: List<String>,
        val fetchedAtMs: Long
    )

    @Volatile
    private var samplerCache: CachedSamplerInventory? = null

    @Volatile
    private var lastDiscardedSamplers: List<String> = emptyList()

    fun getLastDiscardedSamplers(): List<String> = lastDiscardedSamplers

    fun invalidateSamplerCache() {
        samplerCache = null
    }

    companion object {
        const val SAMPLER_CACHE_TTL_MS = 60_000L
        const val MODEL_INVENTORY_CATEGORY_CAP = 50
        const val COMFY_API_MAX_POST_BODY_BYTES = 64 * 1024
        const val COMFY_API_MAX_OUTPUT_CHARS = 100 * 1024

        // CR v3 A-1: Case-sensitive lowercase snake_case regex + socket-token blocklist
        val SAMPLER_TOKEN_REGEX = Regex("^[a-z0-9_]+$")
        val SAMPLER_BLOCKLIST = setOf(
            "sampler", "sigmas", "model", "latent", "guider", "noise"
        )

        /**
         * Validates and deduplicates raw sampler enum tokens from ComfyUI `/object_info`.
         * Discards whitespace-only values, any token failing case-sensitive `^[a-z0-9_]+$`
         * (e.g., `"SAMPLER"`, `"{}"`), or tokens in [SAMPLER_BLOCKLIST].
         */
        fun filterAndValidateSamplers(
            rawTokens: Collection<String>,
            discardedOut: MutableList<String>? = null
        ): List<String> {
            val valid = linkedSetOf<String>()
            for (raw in rawTokens) {
                val trimmed = raw.trim()
                val isValid = trimmed.isNotEmpty() &&
                    SAMPLER_TOKEN_REGEX.matches(trimmed) &&
                    trimmed !in SAMPLER_BLOCKLIST
                if (isValid) {
                    valid.add(trimmed)
                } else {
                    discardedOut?.add(raw)
                    runCatching {
                        android.util.Log.w(
                            "ComfyChairPlugin",
                            "Discarded malformed sampler enum entry: '$raw'"
                        )
                    }
                }
            }
            return valid.toList()
        }

        fun parseModelListJson(rawJson: String): List<String> {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()
            val collected = linkedSetOf<String>()
            runCatching {
                if (trimmed.startsWith("[")) {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotEmpty()) collected.add(v)
                    }
                } else {
                    val obj = JSONObject(trimmed)
                    val arr = obj.optJSONArray("models")
                        ?: obj.optJSONArray("items")
                        ?: obj.optJSONArray("data")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val v = arr.optString(i).trim()
                            if (v.isNotEmpty()) collected.add(v)
                        }
                    }
                }
            }
            return collected.toList()
        }

        val COMFY_API_ALLOWED_PREFIXES = listOf(
            "/object_info/*",
            "/history/*",
            "/view/*",
            "/prompt",
            "/queue*",
            "/system_stats",
            "/models/*",
            "/experiment/*",
            "/upload/image",
            "/interrupt",
            "/free",
            "/revisions"
        )

        private const val COMFY_API_MAX_UPLOAD_BODY_BYTES = 4 * 1024 * 1024 // 4MB for base64 multipart upload

        // Enforces the P3-1 + C3/C5 server-side path allowlist for comfy_api.
        fun isComfyApiPathAllowed(rawPath: String): Boolean {
            val trimmed = rawPath.trim()
            if (trimmed.isEmpty()) return false
            if (!trimmed.startsWith("/")) return false
            if (trimmed.startsWith("//") ||
                trimmed.contains("://") ||
                trimmed.contains("..") ||
                trimmed.contains("\\") ||
                trimmed.contains("@") ||
                trimmed.any { it.isWhitespace() }
            ) {
                return false
            }
            val pathOnly = trimmed.substringBefore('?').substringBefore('#')
            return pathOnly == "/object_info" ||
                pathOnly.startsWith("/object_info/") ||
                pathOnly == "/history" ||
                pathOnly.startsWith("/history/") ||
                pathOnly == "/view" ||
                pathOnly.startsWith("/view/") ||
                pathOnly == "/prompt" ||
                pathOnly.startsWith("/queue") ||
                pathOnly == "/system_stats" ||
                pathOnly == "/models" ||
                pathOnly.startsWith("/models/") ||
                pathOnly == "/experiment" ||
                pathOnly.startsWith("/experiment/") ||
                pathOnly == "/upload/image" ||
                pathOnly == "/interrupt" ||
                pathOnly == "/free" ||
                pathOnly == "/revisions" ||
                pathOnly.startsWith("/revisions/")
        }

        /**
         * Extracts option/enum string lists from ComfyUI `/object_info/{NodeClass}` JSON responses,
         * supporting both standard ComfyUI `input.required.{key}[0]` and schema-style `inputs.{key}.enum` / `inputs.class_type.enum`.
         */
        fun parseNodeOptionListFromObjectInfo(
            rawJson: String,
            nodeClass: String,
            fieldKeys: List<String>
        ): List<String> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val nodeObj = root.optJSONObject(nodeClass) ?: root
            val collected = linkedSetOf<String>()

            fun addFromJsonArray(arr: JSONArray?) {
                if (arr == null) return
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) collected.add(v)
                }
            }

            // 1. Standard ComfyUI format: nodeObj.input.required.{fieldKey}[0] or nodeObj.input.optional.{fieldKey}[0]
            val inputObj = nodeObj.optJSONObject("input")
            if (inputObj != null) {
                listOf("required", "optional").forEach { bucket ->
                    val bucketObj = inputObj.optJSONObject(bucket) ?: return@forEach
                    fieldKeys.forEach { key ->
                        val fieldArr = bucketObj.optJSONArray(key)
                        if (fieldArr != null) {
                            val firstElem = fieldArr.optJSONArray(0)
                            val v3ComboOptions = fieldArr.optJSONObject(1)?.optJSONArray("options")
                            when {
                                firstElem != null -> addFromJsonArray(firstElem)
                                v3ComboOptions != null -> addFromJsonArray(v3ComboOptions)
                                fieldArr.optString(0) != "COMBO" -> addFromJsonArray(fieldArr)
                            }
                        }
                        val fieldObj = bucketObj.optJSONObject(key)
                        if (fieldObj != null) {
                            addFromJsonArray(fieldObj.optJSONArray("enum"))
                            addFromJsonArray(fieldObj.optJSONArray("options"))
                        }
                    }
                }
            }

            // 2. Schema-style format: nodeObj.inputs.class_type.enum or nodeObj.inputs.{fieldKey}.enum
            val inputsObj = nodeObj.optJSONObject("inputs")
            if (inputsObj != null) {
                (fieldKeys + "class_type").distinct().forEach { key ->
                    val keyObj = inputsObj.optJSONObject(key)
                    if (keyObj != null) {
                        addFromJsonArray(keyObj.optJSONArray("enum"))
                        addFromJsonArray(keyObj.optJSONArray("options"))
                    }
                    addFromJsonArray(inputsObj.optJSONArray(key))
                }
            }

            return collected.toList()
        }

        private val TUNNEL_DOMAINS = listOf(
            ".ngrok",
            ".trycloudflare.com",
            ".gradio.live",
            ".run.app",
            ".loca.lt",
            ".tail"
        )

        fun normalizeBaseUrl(rawUrl: String): String {
            var trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return "http://10.0.2.2:8188"

            trimmed = when {
                trimmed.startsWith("wss://", ignoreCase = true) ->
                    "https://" + trimmed.substring(6)
                trimmed.startsWith("ws://", ignoreCase = true) ->
                    "http://" + trimmed.substring(5)
                !trimmed.startsWith("http://", ignoreCase = true) &&
                    !trimmed.startsWith("https://", ignoreCase = true) ->
                    "http://$trimmed"
                else -> trimmed
            }

            trimmed = trimmed.trimEnd('/')
            val suffixes = listOf(
                "/system_stats",
                "/object_info",
                "/prompt",
                "/queue",
                "/history",
                "/ws",
                "/api",
                "/v1"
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
                val pathPart = hostAndPath.substringAfter('/', "")
                val isTunnelDomain = TUNNEL_DOMAINS.any { hostPart.lowercase().contains(it) }
                if (!hostPart.contains(':') && scheme == "http" && !isTunnelDomain) {
                    trimmed = if (pathPart.isEmpty()) {
                        "$scheme://$hostPart:8188"
                    } else {
                        "$scheme://$hostPart:8188/$pathPart"
                    }
                }
            }

            val parsed = trimmed.toHttpUrlOrNull() ?: error("Invalid ComfyUI server URL: $rawUrl")
            return parsed.toString().removeSuffix("/")
        }

        fun extractHost(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            val normalized = runCatching { normalizeBaseUrl(trimmed) }.getOrDefault(trimmed)
            return normalized.toHttpUrlOrNull()?.host
                ?: trimmed.substringAfter("://").substringBefore('/').substringBefore(':').trim()
        }

        fun buildCandidateUrls(extraHosts: List<String> = emptyList()): List<String> {
            val hosts = linkedSetOf<String>()
            extraHosts.map { extractHost(it) }.filter { it.isNotBlank() }.forEach { hosts.add(it) }
            hosts.add("10.0.2.2")
            hosts.add("127.0.0.1")
            hosts.add("localhost")

            val urls = linkedSetOf<String>()
            for (host in hosts) {
                urls.add("http://$host:8188")
                urls.add("http://$host:8000")
            }
            return urls.toList()
        }

        fun formatConnectionError(baseUrl: String, error: Throwable): String {
            val msg = error.message.orEmpty()
            val className = error.javaClass.simpleName
            return when {
                error is java.net.ConnectException || msg.contains("ECONNREFUSED", ignoreCase = true) ||
                    msg.contains("Failed to connect", ignoreCase = true) ->
                    "Connection refused at $baseUrl. Ensure ComfyUI is running with '--listen 0.0.0.0 --port 8188' (or use 10.0.2.2:8188 inside the Android Emulator)."
                error is java.net.SocketTimeoutException || msg.contains("timed out", ignoreCase = true) ->
                    "Timed out reaching $baseUrl. Check that your device and ComfyUI PC are on the same Wi-Fi/Tailscale network and firewall port 8188 is open."
                error is java.net.UnknownHostException || msg.contains("Unable to resolve host", ignoreCase = true) ->
                    "Could not resolve hostname in $baseUrl. Check the IP address or domain name."
                error is javax.net.ssl.SSLException || className.contains("SSL", ignoreCase = true) ->
                    "TLS/SSL handshake failed for $baseUrl. Enable 'Trust Self-Signed TLS' in Server Settings if using a local HTTPS certificate."
                msg.contains("CLEARTEXT", ignoreCase = true) ->
                    "Cleartext HTTP blocked for $baseUrl."
                else -> msg.ifBlank { "Unable to reach ComfyUI server at $baseUrl ($className)" }
            }
        }
    }

    private fun clientFor(server: ServerProfileEntity): OkHttpClient =
        if (server.trustSelfSigned) insecureClient else standardClient

    private fun normalizedBaseUrl(rawUrl: String): String = normalizeBaseUrl(rawUrl)

    private fun Request.Builder.applyAuth(server: ServerProfileEntity): Request.Builder {
        when (server.authType) {
            "BASIC" -> {
                if (server.username.isNotBlank() || server.secret.isNotBlank()) {
                    header("Authorization", Credentials.basic(server.username, server.secret))
                }
            }
            "BEARER" -> {
                if (server.secret.isNotBlank()) {
                    header("Authorization", "Bearer ${server.secret}")
                    header("X-API-Key", server.secret)
                }
            }
        }
        return this
    }

    suspend fun fetchSystemStats(server: ServerProfileEntity): Result<SystemStats> = withContext(Dispatchers.IO) {
        val base = runCatching { normalizedBaseUrl(server.baseUrl) }.getOrElse {
            return@withContext Result.failure(IllegalArgumentException(it.message ?: "Invalid server URL"))
        }
        runCatching {
            fetchSystemStatsWithClient(clientFor(server), server.copy(baseUrl = base))
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { err ->
                Result.failure(IllegalStateException(formatConnectionError(base, err), err))
            }
        )
    }

    /**
     * CR v3 A-2: Dedicated foreground heartbeat ping (`GET /system_stats`, 5s connect / 5s read timeout).
     * Does NOT fall back to cached values; failure immediately signals a dropped connection.
     */
    suspend fun pingSystemStatsHeartbeat(server: ServerProfileEntity): Result<SystemStats> =
        withContext(Dispatchers.IO) {
            val base = runCatching { normalizedBaseUrl(server.baseUrl) }.getOrElse {
                return@withContext Result.failure(IllegalArgumentException(it.message ?: "Invalid server URL"))
            }
            val heartbeatClient = clientFor(server).newBuilder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .build()
            runCatching {
                val request = Request.Builder()
                    .url("$base/system_stats")
                    .applyAuth(server)
                    .get()
                    .build()
                heartbeatClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Heartbeat HTTP ${response.code}: ${response.message}")
                    }
                    val bodyStr = response.body?.string().orEmpty()
                    val json = JSONObject(bodyStr)
                    val system = json.optJSONObject("system") ?: JSONObject()
                    val devicesArr = json.optJSONArray("devices") ?: JSONArray()
                    val devices = buildList {
                        for (i in 0 until devicesArr.length()) {
                            val d = devicesArr.optJSONObject(i) ?: continue
                            val totalBytes = d.optLong("vram_total", 0L)
                            val freeBytes = d.optLong("vram_free", 0L)
                            add(
                                GpuDeviceStats(
                                    name = d.optString("name", "GPU $i"),
                                    type = d.optString("type", "cuda"),
                                    vramTotalMb = (totalBytes / (1024 * 1024)).toInt(),
                                    vramFreeMb = (freeBytes / (1024 * 1024)).toInt()
                                )
                            )
                        }
                    }
                    SystemStats(
                        comfyuiVersion = system.optString("comfyui_version", "ComfyUI"),
                        pythonVersion = system.optString("python_version", "").substringBefore(" "),
                        pytorchVersion = system.optString("pytorch_version", ""),
                        devices = devices
                    )
                }
            }
        }

    private fun fetchSystemStatsWithClient(
        httpClient: OkHttpClient,
        server: ServerProfileEntity
    ): SystemStats {
        val base = normalizedBaseUrl(server.baseUrl)
        val request = Request.Builder()
            .url("$base/system_stats")
            .applyAuth(server)
            .get()
            .build()
        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val bodyStr = response.body?.string().orEmpty()
                    val json = JSONObject(bodyStr)
                    val system = json.optJSONObject("system") ?: JSONObject()
                    val devicesArr = json.optJSONArray("devices") ?: JSONArray()
                    val devices = buildList {
                        for (i in 0 until devicesArr.length()) {
                            val d = devicesArr.optJSONObject(i) ?: continue
                            val totalBytes = d.optLong("vram_total", 0L)
                            val freeBytes = d.optLong("vram_free", 0L)
                            add(
                                GpuDeviceStats(
                                    name = d.optString("name", "GPU $i"),
                                    type = d.optString("type", "cuda"),
                                    vramTotalMb = (totalBytes / (1024 * 1024)).toInt(),
                                    vramFreeMb = (freeBytes / (1024 * 1024)).toInt()
                                )
                            )
                        }
                    }
                    return SystemStats(
                        comfyuiVersion = system.optString("comfyui_version", "ComfyUI"),
                        pythonVersion = system.optString("python_version", "").substringBefore(" "),
                        pytorchVersion = system.optString("pytorch_version", ""),
                        devices = devices
                    )
                } else if (response.code == 401 || response.code == 403) {
                    error("Authentication required (HTTP ${response.code}). Check your Basic Auth or Bearer token.")
                }
            }
        } catch (e: Exception) {
            if (e.message?.contains("Authentication required") == true) throw e
            // Fall through to /queue fallback check in case /system_stats is disabled by a reverse proxy
        }

        // Fallback: probe /queue to confirm ComfyUI is reachable even if /system_stats is unavailable
        val fallbackReq = Request.Builder()
            .url("$base/queue")
            .applyAuth(server)
            .get()
            .build()
        httpClient.newCall(fallbackReq).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code}: ${response.message}")
            }
            return SystemStats(
                comfyuiVersion = "ComfyUI",
                pythonVersion = "",
                pytorchVersion = "",
                devices = emptyList()
            )
        }
    }

    suspend fun probeCandidateUrls(
        candidates: List<String>,
        trustSelfSigned: Boolean = false
    ): Result<Pair<String, SystemStats>> = withContext(Dispatchers.IO) {
        val baseClient = if (trustSelfSigned) insecureClient else standardClient
        val fastClient = baseClient.newBuilder()
            .connectTimeout(2200, TimeUnit.MILLISECONDS)
            .readTimeout(3000, TimeUnit.MILLISECONDS)
            .build()

        var lastErr: Throwable? = null
        for (rawCandidate in candidates) {
            val normalized = runCatching { normalizeBaseUrl(rawCandidate) }.getOrNull() ?: continue
            val tempProfile = ServerProfileEntity(
                name = "Probe",
                baseUrl = normalized,
                trustSelfSigned = trustSelfSigned
            )
            try {
                val stats = fetchSystemStatsWithClient(fastClient, tempProfile)
                return@withContext Result.success(normalized to stats)
            } catch (e: Throwable) {
                lastErr = e
            }
        }
        Result.failure(
            IllegalStateException(
                "No active ComfyUI server responded on tested endpoints (${candidates.take(3).joinToString(", ")}). " +
                    "Start ComfyUI with '--listen 0.0.0.0 --port 8188' or enter your workstation's LAN/Tailscale IP.",
                lastErr
            )
        )
    }

    suspend fun fetchServerCapabilities(server: ServerProfileEntity): Result<ServerCapabilities> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizedBaseUrl(server.baseUrl)
                val request = Request.Builder()
                    .url("$base/object_info")
                    .applyAuth(server)
                    .get()
                    .build()
                clientFor(server).newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code}: ${response.message}")
                    }
                    val root = JSONObject(response.body?.string().orEmpty())

                    fun extractOptions(nodeName: String, inputKey: String): List<String> {
                        val node = root.optJSONObject(nodeName) ?: return emptyList()
                        val inputObj = node.optJSONObject("input") ?: return emptyList()
                        val fieldArr = inputObj.optJSONObject("required")?.optJSONArray(inputKey)
                            ?: inputObj.optJSONObject("optional")?.optJSONArray(inputKey)
                            ?: return emptyList()
                        val optionsArr = fieldArr.optJSONArray(0)
                            ?: fieldArr.optJSONObject(1)?.optJSONArray("options")
                            ?: return emptyList()
                        return buildList {
                            for (i in 0 until optionsArr.length()) {
                                val v = optionsArr.optString(i)
                                if (v.isNotBlank()) add(v)
                            }
                        }
                    }

                    val checkpointNodePairs = listOf(
                        "CheckpointLoaderSimple" to "ckpt_name",
                        "CheckpointLoader" to "ckpt_name",
                        "CheckpointLoaderNF4" to "ckpt_name",
                        "CheckpointLoaderFP8" to "ckpt_name",
                        "CheckpointLoaderKJ" to "ckpt_name",
                        "ImageOnlyCheckpointLoader" to "ckpt_name",
                        "MossCheckpointLoader" to "ckpt_name",
                        "MossCheckpointLoader" to "moss_ckpt",
                        "CheckpointLoaderMoss" to "ckpt_name",
                        "MOSSLoader" to "ckpt_name"
                    )
                    val unetNodePairs = listOf(
                        "UNETLoader" to "unet_name",
                        "DiffusionModelLoader" to "unet_name",
                        "LoadDiffusionModel" to "unet_name",
                        "MossDiffusionLoader" to "unet_name",
                        "AnimaLoader" to "unet_name",
                        "AnimaUNETLoader" to "unet_name"
                    )
                    val ggufUnetNodePairs = listOf(
                        "UnetLoaderGGUF" to "unet_name",
                        "UNETLoaderGGUF" to "unet_name",
                        "UnetLoaderGGUFAdvanced" to "unet_name"
                    )

                    val discoveredCheckpoints = linkedSetOf<String>()
                    checkpointNodePairs.forEach { (nodeName, key) ->
                        discoveredCheckpoints.addAll(extractOptions(nodeName, key))
                    }

                    val discoveredUnets = linkedSetOf<String>()
                    unetNodePairs.forEach { (nodeName, key) ->
                        discoveredUnets.addAll(extractOptions(nodeName, key))
                    }

                    val discoveredGgufUnets = linkedSetOf<String>()
                    ggufUnetNodePairs.forEach { (nodeName, key) ->
                        val items = extractOptions(nodeName, key)
                        discoveredGgufUnets.addAll(items)
                        discoveredUnets.addAll(items)
                    }

                    val availableNodeClasses = linkedSetOf<String>()
                    // Dynamic scan across any third-party/custom loader node exposing ckpt_name or unet_name
                    val scanKeys = root.keys()
                    while (scanKeys.hasNext()) {
                        val nodeName = scanKeys.next()
                        availableNodeClasses.add(nodeName)
                        if (nodeName.contains("Checkpoint", ignoreCase = true) ||
                            nodeName.contains("Moss", ignoreCase = true)
                        ) {
                            discoveredCheckpoints.addAll(extractOptions(nodeName, "ckpt_name"))
                        }
                        if (nodeName.contains("UNET", ignoreCase = true) ||
                            nodeName.contains("Diffusion", ignoreCase = true) ||
                            nodeName.contains("GGUF", ignoreCase = true) ||
                            nodeName.contains("Moss", ignoreCase = true) ||
                            nodeName.contains("Anima", ignoreCase = true)
                        ) {
                            val found = extractOptions(nodeName, "unet_name")
                            discoveredUnets.addAll(found)
                            if (nodeName.contains("GGUF", ignoreCase = true)) {
                                discoveredGgufUnets.addAll(found)
                            }
                        }
                    }

                    val checkpoints = discoveredCheckpoints.toList()
                    val unets = discoveredUnets.toList()
                    val ggufUnets = discoveredGgufUnets.toList()
                    val loras = (
                        extractOptions("LoraLoader", "lora_name") +
                            extractOptions("LoraLoaderModelOnly", "lora_name")
                        ).distinct()
                    val vaes = extractOptions("VAELoader", "vae_name")
                    val clips = (
                        extractOptions("CLIPLoader", "clip_name") +
                            extractOptions("CLIPLoaderGGUF", "clip_name") +
                            extractOptions("DualCLIPLoader", "clip_name1") +
                            extractOptions("DualCLIPLoader", "clip_name2") +
                            extractOptions("DualCLIPLoaderGGUF", "clip_name1") +
                            extractOptions("DualCLIPLoaderGGUF", "clip_name2")
                        ).distinct()
                    val clipTypes = (
                        extractOptions("CLIPLoader", "type") +
                            extractOptions("CLIPLoaderGGUF", "type") +
                            extractOptions("DualCLIPLoader", "type")
                        ).distinct()
                    val weightDtypes = extractOptions("UNETLoader", "weight_dtype")
                    val rawSamplers = (
                        extractOptions("KSampler", "sampler_name") +
                            extractOptions("SamplerCustom", "sampler_name") +
                            extractOptions("SamplerCustom", "sampler")
                        )
                    val discardedCaps = mutableListOf<String>()
                    val samplers = filterAndValidateSamplers(rawSamplers, discardedCaps)
                        .ifEmpty { ServerCapabilities.DEFAULT_SAMPLERS }
                    if (discardedCaps.isNotEmpty()) {
                        lastDiscardedSamplers = discardedCaps.toList()
                    }
                    samplerCache = CachedSamplerInventory(
                        serverBaseUrl = base,
                        samplers = samplers,
                        fetchedAtMs = System.currentTimeMillis()
                    )
                    val schedulers = extractOptions("KSampler", "scheduler")
                        .ifEmpty { ServerCapabilities.DEFAULT_SCHEDULERS }
                    val cachedInputs = extractOptions("LoadImage", "image")
                    val controlnets = extractOptions("ControlNetLoader", "control_net_name")
                    val upscaleModels = extractOptions("UpscaleModelLoader", "model_name")

                    val catalog = buildList {
                        val keys = root.keys()
                        while (keys.hasNext()) {
                            val classType = keys.next()
                            val obj = root.optJSONObject(classType) ?: continue
                            val displayName = obj.optString("display_name", classType).ifBlank { classType }
                            val category = obj.optString("category", "misc")
                            val description = obj.optString("description", "")
                            val inputObj = obj.optJSONObject("input")
                            val parsedInputs = mutableListOf<NodeInputSpec>()
                            listOf("required" to true, "optional" to false).forEach { (bucket, req) ->
                                val bucketObj = inputObj?.optJSONObject(bucket) ?: return@forEach
                                val inputKeys = bucketObj.keys()
                                while (inputKeys.hasNext()) {
                                    val inName = inputKeys.next()
                                    val arr = bucketObj.optJSONArray(inName) ?: continue
                                    val first = arr.opt(0)
                                    val opts = mutableListOf<String>()
                                    val meta = arr.optJSONObject(1)
                                    val typeStr = when (first) {
                                        is JSONArray -> {
                                            for (idx in 0 until first.length()) {
                                                opts.add(first.optString(idx))
                                            }
                                            "COMBO"
                                        }
                                        is String -> {
                                            if (first == "COMBO") {
                                                val v3Opts = meta?.optJSONArray("options")
                                                if (v3Opts != null) {
                                                    for (idx in 0 until v3Opts.length()) {
                                                        opts.add(v3Opts.optString(idx))
                                                    }
                                                }
                                            }
                                            first
                                        }
                                        else -> "ANY"
                                    }
                                    val defaultVal = meta?.opt("default")?.toString().orEmpty()
                                    parsedInputs.add(
                                        NodeInputSpec(
                                            name = inName,
                                            type = typeStr,
                                            isRequired = req,
                                            defaultValue = defaultVal,
                                            options = opts
                                        )
                                    )
                                }
                            }
                            val outArr = obj.optJSONArray("output") ?: JSONArray()
                            val outputs = buildList {
                                for (i in 0 until outArr.length()) {
                                    add(outArr.optString(i))
                                }
                            }
                            add(
                                NodeDefinition(
                                    classType = classType,
                                    displayName = displayName,
                                    category = category,
                                    description = description,
                                    inputs = parsedInputs,
                                    outputs = outputs
                                )
                            )
                        }
                    }.sortedBy { it.displayName }

                    ServerCapabilities(
                        checkpoints = checkpoints,
                        unets = unets,
                        ggufUnets = ggufUnets,
                        loras = loras,
                        vaes = vaes,
                        clips = clips,
                        clipTypes = clipTypes,
                        weightDtypes = weightDtypes,
                        controlnets = controlnets,
                        upscaleModels = upscaleModels,
                        samplers = samplers,
                        schedulers = schedulers,
                        cachedInputImages = cachedInputs,
                        availableNodeClasses = availableNodeClasses,
                        nodeCatalog = catalog
                    )
                }
            }
        }

    /**
     * P1-3: Live fetches sampler inventory from:
     * - `GET {server_url}/object_info/KSampler`
     * - `GET {server_url}/object_info/SamplerCustom` (if present)
     * Merges both, deduplicates, and caches for max 60s (busted on connection-state change).
     */
    suspend fun fetchLiveSamplers(
        server: ServerProfileEntity,
        forceRefresh: Boolean = false
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val now = System.currentTimeMillis()
            val cached = samplerCache
            if (!forceRefresh &&
                cached != null &&
                cached.serverBaseUrl == base &&
                (now - cached.fetchedAtMs) < SAMPLER_CACHE_TTL_MS &&
                cached.samplers.isNotEmpty()
            ) {
                return@runCatching cached.samplers
            }

            val httpClient = clientFor(server)
            val merged = linkedSetOf<String>()

            // 1. GET {server_url}/object_info/KSampler
            val ksamplerReq = Request.Builder()
                .url("$base/object_info/KSampler")
                .applyAuth(server)
                .get()
                .build()
            httpClient.newCall(ksamplerReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code} fetching /object_info/KSampler")
                }
                val body = resp.body?.string().orEmpty()
                merged.addAll(
                    parseNodeOptionListFromObjectInfo(
                        rawJson = body,
                        nodeClass = "KSampler",
                        fieldKeys = listOf("sampler_name", "class_type", "sampler")
                    )
                )
            }

            // 2. GET {server_url}/object_info/SamplerCustom (optional extended samplers)
            runCatching {
                val customReq = Request.Builder()
                    .url("$base/object_info/SamplerCustom")
                    .applyAuth(server)
                    .get()
                    .build()
                httpClient.newCall(customReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        merged.addAll(
                            parseNodeOptionListFromObjectInfo(
                                rawJson = body,
                                nodeClass = "SamplerCustom",
                                fieldKeys = listOf("sampler_name", "sampler", "class_type")
                            )
                        )
                    }
                }
            }

            val discarded = mutableListOf<String>()
            val validated = filterAndValidateSamplers(merged, discarded)
            lastDiscardedSamplers = discarded.toList()
            val finalSamplers = validated.ifEmpty { ServerCapabilities.DEFAULT_SAMPLERS }
            samplerCache = CachedSamplerInventory(
                serverBaseUrl = base,
                samplers = finalSamplers,
                fetchedAtMs = System.currentTimeMillis()
            )
            finalSamplers
        }
    }

    /**
     * CR v3 A-3: Queries extended model inventory categories from ComfyUI:
     * `/models/vae`, `/models/clip`, `/models/controlnet`, `/models/upscale_models`.
     * Categories returning HTTP 404 (or unreachable) are cleanly skipped.
     */
    suspend fun fetchExtendedModelInventory(
        server: ServerProfileEntity
    ): Map<String, List<String>> = withContext(Dispatchers.IO) {
        val base = runCatching { normalizedBaseUrl(server.baseUrl) }.getOrNull() ?: return@withContext emptyMap()
        val httpClient = clientFor(server).newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        val categories = listOf(
            "vae" to "/models/vae",
            "clip" to "/models/clip",
            "text_encoders" to "/models/text_encoders",
            "diffusion_models" to "/models/diffusion_models",
            "controlnet" to "/models/controlnet",
            "upscale_models" to "/models/upscale_models"
        )
        val result = linkedMapOf<String, List<String>>()
        for ((key, path) in categories) {
            runCatching {
                val req = Request.Builder()
                    .url("$base$path")
                    .applyAuth(server)
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 404) return@use
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        result[key] = parseModelListJson(body)
                    }
                }
            }
        }
        result
    }

    /**
     * P2-1: Live fetches available checkpoints from `GET /object_info/CheckpointLoaderSimple`
     * (and `MossCheckpointLoader` if present on server) for live validation in `switch_image_model`.
     */
    suspend fun fetchLiveCheckpointsForLoader(
        server: ServerProfileEntity
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val httpClient = clientFor(server)
            val discovered = linkedSetOf<String>()

            val req = Request.Builder()
                .url("$base/object_info/CheckpointLoaderSimple")
                .applyAuth(server)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code} fetching /object_info/CheckpointLoaderSimple")
                }
                val body = resp.body?.string().orEmpty()
                discovered.addAll(
                    parseNodeOptionListFromObjectInfo(
                        rawJson = body,
                        nodeClass = "CheckpointLoaderSimple",
                        fieldKeys = listOf("ckpt_name", "class_type")
                    )
                )
            }

            val extraLoaders = listOf(
                "UNETLoader" to listOf("unet_name", "class_type"),
                "UnetLoaderGGUF" to listOf("unet_name", "class_type"),
                "UNETLoaderGGUF" to listOf("unet_name", "class_type"),
                "MossCheckpointLoader" to listOf("ckpt_name", "moss_ckpt")
            )
            for ((nodeClass, keys) in extraLoaders) {
                runCatching {
                    val extraReq = Request.Builder()
                        .url("$base/object_info/$nodeClass")
                        .applyAuth(server)
                        .get()
                        .build()
                    httpClient.newCall(extraReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            discovered.addAll(
                                parseNodeOptionListFromObjectInfo(
                                    rawJson = body,
                                    nodeClass = nodeClass,
                                    fieldKeys = keys
                                )
                            )
                        }
                    }
                }
            }

            discovered.toList()
        }
    }

    /**
     * P2-1: Live fetches available LoRA names from `GET /object_info/LoadLoRA` and `GET /object_info/LoraLoader`
     * for validating the LoRA stack in `switch_image_model`.
     */
    suspend fun fetchLiveLorasForLoader(
        server: ServerProfileEntity
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val httpClient = clientFor(server)
            val discovered = linkedSetOf<String>()

            for (nodeClass in listOf("LoraLoader", "LoadLoRA", "LoraLoaderModelOnly")) {
                runCatching {
                    val req = Request.Builder()
                        .url("$base/object_info/$nodeClass")
                        .applyAuth(server)
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            discovered.addAll(
                                parseNodeOptionListFromObjectInfo(
                                    rawJson = body,
                                    nodeClass = nodeClass,
                                    fieldKeys = listOf("lora_name", "class_type")
                                )
                            )
                        }
                    }
                }
            }

            discovered.toList()
        }
    }

    // P3-1: Generic scoped ComfyUI API proxy (comfy_api) enforcing base URL, path allowlist,
    // 64KB POST body limit, 15s timeout, and 100KB output truncation.
    suspend fun executeScopedComfyApi(
        server: ServerProfileEntity,
        method: String,
        rawPath: String,
        bodyJsonString: String? = null
    ): String = withContext(Dispatchers.IO) {
        val upperMethod = method.trim().uppercase()
        if (upperMethod != "GET" && upperMethod != "POST") {
            return@withContext JSONObject().apply {
                put("error", "Invalid HTTP method '$method'. Allowed methods: GET, POST")
                put("status", 405)
            }.toString(2)
        }

        val cleanPath = rawPath.trim()
        if (!isComfyApiPathAllowed(cleanPath)) {
            return@withContext JSONObject().apply {
                put("error", "Forbidden: path '$rawPath' is not permitted by the ComfyUI API allowlist")
                put("status", 403)
                put("allowed_prefixes", JSONArray(COMFY_API_ALLOWED_PREFIXES))
            }.toString(2)
        }

        val pathOnly = cleanPath.substringBefore('?').substringBefore('#')
        val isUploadImagePost = upperMethod == "POST" && pathOnly == "/upload/image"
        val maxPostBytes = if (isUploadImagePost) COMFY_API_MAX_UPLOAD_BODY_BYTES else COMFY_API_MAX_POST_BODY_BYTES

        val serializedBody = if (upperMethod == "POST") {
            val bodyStr = bodyJsonString?.takeIf { it.isNotBlank() && it != "null" } ?: "{}"
            val bodyBytes = bodyStr.toByteArray(Charsets.UTF_8)
            if (bodyBytes.size > maxPostBytes) {
                val capLabel = if (isUploadImagePost) "4MB" else "64KB"
                return@withContext JSONObject().apply {
                    put("error", "POST body exceeds $capLabel maximum (${bodyBytes.size} bytes)")
                    put("status", 413)
                }.toString(2)
            }
            bodyStr
        } else {
            null
        }

        if (server.baseUrl.isBlank()) {
            return@withContext JSONObject().apply {
                put("error", "No ComfyUI server configured")
                put("status", 503)
            }.toString(2)
        }

        val base = runCatching { normalizedBaseUrl(server.baseUrl) }.getOrElse { err ->
            return@withContext JSONObject().apply {
                put("error", err.message ?: "Invalid configured ComfyUI server URL")
                put("status", 500)
            }.toString(2)
        }
        val baseHttpUrl = base.toHttpUrlOrNull()
            ?: return@withContext JSONObject().apply {
                put("error", "Invalid configured ComfyUI base URL")
                put("status", 500)
            }.toString(2)

        val targetUrlStr = "$base$cleanPath"
        val targetHttpUrl = targetUrlStr.toHttpUrlOrNull()
        if (targetHttpUrl == null ||
            targetHttpUrl.host != baseHttpUrl.host ||
            targetHttpUrl.port != baseHttpUrl.port ||
            targetHttpUrl.scheme != baseHttpUrl.scheme
        ) {
            return@withContext JSONObject().apply {
                put("error", "Forbidden: host override or malformed path rejected")
                put("status", 403)
            }.toString(2)
        }

        val reqBuilder = Request.Builder()
            .url(targetHttpUrl)
            .applyAuth(server)

        if (isUploadImagePost && serializedBody != null) {
            val bodyObj = runCatching { JSONObject(serializedBody) }.getOrNull()
            val rawBase64 = bodyObj?.optString("image_base64", "")
                ?.ifBlank { bodyObj.optString("base64", "") }
                ?.ifBlank { bodyObj.optString("data", "") }
                ?.ifBlank { bodyObj.optString("image", "") }
                .orEmpty()
                .trim()
            if (rawBase64.isNotEmpty()) {
                val strippedMime = if (rawBase64.startsWith("data:", ignoreCase = true) && rawBase64.contains(";base64,")) {
                    rawBase64.substringAfter("data:").substringBefore(";base64,").ifBlank { "image/png" }
                } else {
                    bodyObj?.optString("content_type", "image/png")?.ifBlank { "image/png" } ?: "image/png"
                }
                val cleanB64 = if (rawBase64.contains(",")) rawBase64.substringAfter(",") else rawBase64
                val decodedBytes = runCatching {
                    android.util.Base64.decode(cleanB64.trim(), android.util.Base64.DEFAULT)
                }.getOrNull()
                if (decodedBytes == null || decodedBytes.isEmpty()) {
                    return@withContext JSONObject().apply {
                        put("error", "Invalid base64 image payload for POST /upload/image")
                        put("status", 400)
                    }.toString(2)
                }
                val fileName = bodyObj?.optString("filename", "")
                    ?.ifBlank { bodyObj.optString("name", "") }
                    ?.trim()
                    ?.ifBlank { "agent_upload.png" }
                    ?: "agent_upload.png"
                val overwrite = bodyObj?.optBoolean("overwrite", true) ?: true
                val subfolder = bodyObj?.optString("subfolder", "")?.trim().orEmpty()
                val uploadType = bodyObj?.optString("type", "input")?.trim()?.ifBlank { "input" } ?: "input"

                val multipartBuilder = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart(
                        "image",
                        fileName,
                        decodedBytes.toRequestBody(strippedMime.toMediaType())
                    )
                    .addFormDataPart("overwrite", overwrite.toString())
                    .addFormDataPart("type", uploadType)
                if (subfolder.isNotEmpty()) {
                    multipartBuilder.addFormDataPart("subfolder", subfolder)
                }
                reqBuilder.post(multipartBuilder.build())
            } else {
                reqBuilder.post(serializedBody.toRequestBody("application/json".toMediaType()))
            }
        } else if (upperMethod == "POST" && serializedBody != null) {
            reqBuilder.post(serializedBody.toRequestBody("application/json".toMediaType()))
        } else {
            reqBuilder.get()
        }

        val proxyClient = clientFor(server).newBuilder()
            .callTimeout(15, TimeUnit.SECONDS)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        try {
            proxyClient.newCall(reqBuilder.build()).execute().use { response ->
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.startsWith("image/", ignoreCase = true) ||
                    contentType.startsWith("video/", ignoreCase = true) ||
                    contentType.startsWith("application/octet-stream", ignoreCase = true)
                ) {
                    val byteLen = response.body?.bytes()?.size ?: 0
                    return@withContext JSONObject().apply {
                        put("status", response.code)
                        put("content_type", contentType)
                        put("byte_length", byteLen)
                        put("path", cleanPath)
                    }.toString(2)
                }

                val rawBody = response.body?.string().orEmpty()
                if (rawBody.length > COMFY_API_MAX_OUTPUT_CHARS) {
                    return@withContext JSONObject().apply {
                        put("truncated", true)
                        put("hint", "Use scoped endpoints e.g. /object_info/{NodeClass} instead of full dumps")
                        put("status", response.code)
                        put("total_chars", rawBody.length)
                        put("preview", rawBody.take(COMFY_API_MAX_OUTPUT_CHARS))
                    }.toString(2)
                }

                if (!response.isSuccessful) {
                    return@withContext JSONObject().apply {
                        put("error", "ComfyUI HTTP ${response.code}")
                        put("status", response.code)
                        if (rawBody.isNotBlank()) put("details", rawBody.take(4000))
                    }.toString(2)
                }

                rawBody.ifBlank {
                    JSONObject().apply {
                        put("status", response.code)
                        put("ok", true)
                    }.toString(2)
                }
            }
        } catch (e: java.net.SocketTimeoutException) {
            JSONObject().apply {
                put("error", "timeout")
            }.toString()
        } catch (e: java.io.InterruptedIOException) {
            JSONObject().apply {
                put("error", "timeout")
            }.toString()
        } catch (e: Exception) {
            if (e.message?.contains("timeout", ignoreCase = true) == true ||
                e.message?.contains("timed out", ignoreCase = true) == true
            ) {
                JSONObject().apply {
                    put("error", "timeout")
                }.toString()
            } else {
                JSONObject().apply {
                    put("error", e.message ?: "Request failed")
                }.toString(2)
            }
        }
    }

    suspend fun fetchQueue(server: ServerProfileEntity): Result<QueueState> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val request = Request.Builder()
                .url("$base/queue")
                .applyAuth(server)
                .get()
                .build()
            clientFor(server).newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val json = JSONObject(response.body?.string().orEmpty())

                fun parseJobs(arr: JSONArray?, isRunning: Boolean): List<QueueJob> {
                    if (arr == null) return emptyList()
                    return buildList {
                        for (i in 0 until arr.length()) {
                            val row = arr.optJSONArray(i) ?: continue
                            val num = row.optInt(0, i + 1)
                            val promptId = row.optString(1, "")
                            val promptGraph = row.optJSONObject(2)
                            val nodeCount = promptGraph?.length() ?: 0
                            add(
                                QueueJob(
                                    number = num,
                                    promptId = promptId,
                                    isRunning = isRunning,
                                    summary = "$nodeCount nodes"
                                )
                            )
                        }
                    }
                }

                QueueState(
                    running = parseJobs(json.optJSONArray("queue_running"), isRunning = true),
                    pending = parseJobs(json.optJSONArray("queue_pending"), isRunning = false)
                )
            }
        }
    }

    suspend fun deleteQueueItems(server: ServerProfileEntity, promptIds: List<String>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizedBaseUrl(server.baseUrl)
                val payload = JSONObject().put("delete", JSONArray(promptIds)).toString()
                val req = Request.Builder()
                    .url("$base/queue")
                    .applyAuth(server)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                clientFor(server).newCall(req).execute().use {
                    if (!it.isSuccessful) error("HTTP ${it.code}")
                }
            }
        }

    suspend fun clearQueue(server: ServerProfileEntity): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val payload = JSONObject().put("clear", true).toString()
            val req = Request.Builder()
                .url("$base/queue")
                .applyAuth(server)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            clientFor(server).newCall(req).execute().use {
                if (!it.isSuccessful) error("HTTP ${it.code}")
            }
        }
    }

    suspend fun interrupt(server: ServerProfileEntity): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val req = Request.Builder()
                .url("$base/interrupt")
                .applyAuth(server)
                .post("{}".toRequestBody("application/json".toMediaType()))
                .build()
            clientFor(server).newCall(req).execute().use {
                if (!it.isSuccessful) error("HTTP ${it.code}")
            }
        }
    }

    suspend fun uploadImage(
        server: ServerProfileEntity,
        bytes: ByteArray,
        fileName: String,
        overwrite: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "image",
                    fileName,
                    bytes.toRequestBody("image/png".toMediaType())
                )
                .addFormDataPart("overwrite", overwrite.toString())
                .build()
            val req = Request.Builder()
                .url("$base/upload/image")
                .applyAuth(server)
                .post(multipart)
                .build()
            clientFor(server).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Upload HTTP ${resp.code}")
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("name", fileName)
            }
        }
    }

    /**
     * Ensures [fileName] is readable by ComfyUI's `LoadImage` node (which reads from `input/`).
     * If [fileName] already exists in `input/`, returns it immediately; if it exists in `output/`
     * (e.g. from a prior render), fetches its bytes via `/view?type=output` and uploads it to `input/`
     * via `POST /upload/image`. Falls back cleanly to [fileName] if `/view` is unavailable.
     */
    suspend fun ensureInitImageInInput(
        server: ServerProfileEntity,
        fileName: String
    ): String = withContext(Dispatchers.IO) {
        val cleanName = fileName.trim()
        if (cleanName.isBlank()) return@withContext cleanName
        val base = runCatching { normalizedBaseUrl(server.baseUrl) }.getOrNull() ?: return@withContext cleanName
        val fastClient = clientFor(server).newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        val encodedName = java.net.URLEncoder.encode(cleanName, "UTF-8").replace("+", "%20")

        // 1. Check if already present in ComfyUI input/
        val alreadyInInput = runCatching {
            val checkReq = Request.Builder()
                .url("$base/view?filename=$encodedName&type=input")
                .applyAuth(server)
                .get()
                .build()
            fastClient.newCall(checkReq).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        if (alreadyInInput) return@withContext cleanName

        // 2. Otherwise check if it's a prior render in output/ and promote it to input/
        val outputBytes = runCatching {
            val outReq = Request.Builder()
                .url("$base/view?filename=$encodedName&type=output")
                .applyAuth(server)
                .get()
                .build()
            fastClient.newCall(outReq).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.bytes()?.takeIf { it.isNotEmpty() } else null
            }
        }.getOrNull()

        if (outputBytes != null) {
            val uploadName = cleanName.substringAfterLast('/')
            return@withContext uploadImage(server, outputBytes, uploadName, overwrite = true)
                .getOrDefault(cleanName)
        }

        cleanName
    }

    suspend fun queuePrompt(
        server: ServerProfileEntity,
        clientId: String,
        workflowJson: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val promptObj = JSONObject(workflowJson)
            val payload = JSONObject()
                .put("prompt", promptObj)
                .put("client_id", clientId)
                .toString()
            val req = Request.Builder()
                .url("$base/prompt")
                .applyAuth(server)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            clientFor(server).newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: $body")
                }
                val json = JSONObject(body)
                json.optString("prompt_id").ifBlank { error("Missing prompt_id in server response") }
            }
        }
    }

    suspend fun fetchHistoryOutputs(
        server: ServerProfileEntity,
        promptId: String
    ): Result<List<GeneratedOutputFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val req = Request.Builder()
                .url("$base/history/$promptId")
                .applyAuth(server)
                .get()
                .build()
            clientFor(server).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val root = JSONObject(resp.body?.string().orEmpty())
                val entry = root.optJSONObject(promptId) ?: return@use emptyList()
                val outputs = entry.optJSONObject("outputs") ?: return@use emptyList()
                val collected = mutableListOf<GeneratedOutputFile>()
                val nodeKeys = outputs.keys()
                while (nodeKeys.hasNext()) {
                    val nodeOut = outputs.optJSONObject(nodeKeys.next()) ?: continue
                    listOf("images" to false, "gifs" to true, "videos" to true).forEach { (key, isVid) ->
                        val arr = nodeOut.optJSONArray(key) ?: return@forEach
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val fn = item.optString("filename")
                            if (fn.isNotBlank()) {
                                val videoExt = fn.endsWith(".mp4", true) ||
                                    fn.endsWith(".webm", true) ||
                                    fn.endsWith(".webp", true) ||
                                    fn.endsWith(".gif", true)
                                collected.add(
                                    GeneratedOutputFile(
                                        filename = fn,
                                        subfolder = item.optString("subfolder", ""),
                                        type = item.optString("type", "output"),
                                        isVideo = isVid || videoExt
                                    )
                                )
                            }
                        }
                    }
                }
                collected
            }
        }
    }

    suspend fun downloadMediaBytes(
        server: ServerProfileEntity,
        file: GeneratedOutputFile
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizedBaseUrl(server.baseUrl)
            val url = "$base/view".toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("filename", file.filename)
                ?.addQueryParameter("subfolder", file.subfolder)
                ?.addQueryParameter("type", file.type)
                ?.build()
                ?: error("Invalid URL")
            val req = Request.Builder().url(url).applyAuth(server).get().build()
            clientFor(server).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                resp.body?.bytes() ?: error("Empty body")
            }
        }
    }

    fun openWebSocket(
        server: ServerProfileEntity,
        clientId: String,
        onEvent: (ComfyWsEvent) -> Unit
    ): WebSocket? {
        val base = runCatching { normalizedBaseUrl(server.baseUrl) }.getOrElse { err ->
            onEvent(ComfyWsEvent.ConnectionState(connected = false, error = err.message))
            return null
        }
        val wsUrl = when {
            base.startsWith("https://") -> "wss://${base.removePrefix("https://")}/ws?clientId=$clientId"
            base.startsWith("http://") -> "ws://${base.removePrefix("http://")}/ws?clientId=$clientId"
            else -> return null
        }
        val request = runCatching {
            Request.Builder()
                .url(wsUrl)
                .applyAuth(server)
                .build()
        }.getOrElse { err ->
            onEvent(ComfyWsEvent.ConnectionState(connected = false, error = err.message))
            return null
        }

        return clientFor(server).newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onEvent(ComfyWsEvent.ConnectionState(connected = true))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val json = JSONObject(text)
                    val type = json.optString("type")
                    val data = json.optJSONObject("data") ?: JSONObject()
                    when (type) {
                        "status" -> {
                            val rem = data.optJSONObject("status")
                                ?.optJSONObject("exec_info")
                                ?.optInt("queue_remaining", 0) ?: 0
                            onEvent(ComfyWsEvent.Status(rem))
                        }
                        "executing" -> {
                            val promptId = data.optString("prompt_id")
                            val node = if (data.isNull("node")) null else data.optString("node")
                            onEvent(ComfyWsEvent.Executing(promptId, node))
                        }
                        "progress" -> {
                            onEvent(
                                ComfyWsEvent.Progress(
                                    promptId = data.optString("prompt_id"),
                                    value = data.optInt("value", 0),
                                    max = data.optInt("max", 0)
                                )
                            )
                        }
                        "executed" -> {
                            val promptId = data.optString("prompt_id")
                            val nodeId = data.optString("node")
                            val outObj = data.optJSONObject("output") ?: JSONObject()
                            val files = mutableListOf<GeneratedOutputFile>()
                            listOf("images" to false, "gifs" to true, "videos" to true).forEach { (k, vid) ->
                                val arr = outObj.optJSONArray(k) ?: return@forEach
                                for (i in 0 until arr.length()) {
                                    val item = arr.optJSONObject(i) ?: continue
                                    val fn = item.optString("filename")
                                    if (fn.isNotBlank()) {
                                        files.add(
                                            GeneratedOutputFile(
                                                filename = fn,
                                                subfolder = item.optString("subfolder", ""),
                                                type = item.optString("type", "output"),
                                                isVideo = vid
                                            )
                                        )
                                    }
                                }
                            }
                            onEvent(ComfyWsEvent.Executed(promptId, nodeId, files))
                        }
                        "execution_error" -> {
                            val msg = data.optString("exception_message", "Execution error")
                            onEvent(ComfyWsEvent.ExecutionError(data.optString("prompt_id"), msg))
                        }
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                // ComfyUI binary preview frames begin with 8-byte header (event type + image format)
                val raw = bytes.toByteArray()
                if (raw.size > 8) {
                    onEvent(ComfyWsEvent.PreviewFrame(raw.copyOfRange(8, raw.size)))
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onEvent(ComfyWsEvent.ConnectionState(connected = false))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onEvent(ComfyWsEvent.ConnectionState(connected = false, error = t.message))
            }
        })
    }
}
