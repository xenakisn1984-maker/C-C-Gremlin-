package com.example.data.remote

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.data.local.ChatterboxTtsConfigEntity
import com.example.data.local.LmLinkNodeEntity
import com.example.domain.ChatterboxTtsEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ChatterboxSynthesisResult(
    val audioFilePath: String,
    val voiceId: String,
    val spokenText: String,
    val latencyMs: Long,
    val chunkCount: Int = 1,
    val resolvedDialect: String = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE,
    val serverUrl: String = "",
    val engineLabel: String = "Chatterbox (:8810)"
)

data class ChatterboxServerProbeResult(
    val voices: List<String>,
    val predefinedCount: Int,
    val referenceCount: Int,
    val latencyMs: Long,
    val resolvedDialect: String,
    val autoDetectedDialect: Boolean = false,
    val modelInfoSummary: String = "",
    val resolvedBaseUrl: String = "",
    val autoDiscoveredUrl: Boolean = false
)

/**
 * Dedicated, standalone Chatterbox Neural TTS client (`:8810`) owning all network synthesis,
 * dialect auto-detection, long-text chunking + WAV stitching, cache management, and
 * synchronized speech-attributed MediaPlayer playback.
 */
class ChatterboxTtsClient(
    private val context: Context,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playbackLock = Any()
    private var mediaPlayer: MediaPlayer? = null
    private var playbackSessionCounter: Long = 0L

    private fun buildRequest(url: String, apiKey: String): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "ComfyChair-Chatterbox-TTS/2.0")
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        return builder
    }

    private fun extractHostPortLabel(url: String): String {
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        val host = parsed?.host?.takeIf { it.isNotBlank() } ?: return url
        val port = parsed.port
        return if (port > 0) "$host:$port" else host
    }

    /**
     * Strictly probes the configured Chatterbox dialect — reports HTTP 404/405 as
     * "server responded, route not found (HTTP ...)" and connection failures as "server unreachable".
     */
    suspend fun fetchVoicesAndPing(
        config: ChatterboxTtsConfigEntity,
        activeLmNode: LmLinkNodeEntity? = null,
        extraCandidatePorts: List<Int> = CANDIDATE_PORTS
    ): Result<Pair<List<String>, Long>> {
        return probeServerAndFetchVoices(
            config = config,
            activeLmNode = activeLmNode,
            allowDialectAutoDetect = false,
            extraCandidatePorts = extraCandidatePorts
        ).map { it.voices to it.latencyMs }
    }

    /**
     * Probes the Chatterbox server, discovers both predefined voices and cloned reference files,
     * optionally reads `/api/model-info`, and when `allowDialectAutoDetect` is true, automatically
     * falls back to the other Chatterbox dialects if the configured dialect returns HTTP 404/405.
     *
     * `extraCandidatePorts` controls which same-host port fallbacks are tried after the primary URL
     * fails (default: [CANDIDATE_PORTS]). Pass an empty list for hermetic probes that must only hit
     * the configured URL - e.g. unit tests running on a machine where a local Chatterbox/LM Studio
     * instance is already listening on 8810/8345.
     */
    suspend fun probeServerAndFetchVoices(
        config: ChatterboxTtsConfigEntity,
        activeLmNode: LmLinkNodeEntity? = null,
        allowDialectAutoDetect: Boolean = true,
        extraCandidatePorts: List<Int> = CANDIDATE_PORTS
    ): Result<ChatterboxServerProbeResult> = withContext(Dispatchers.IO) {
        val preferredDialect = normalizeDialect(config.dialect)
        val dialectsToTry = if (allowDialectAutoDetect) {
            listOf(
                preferredDialect,
                DIALECT_CHATTERBOX_NATIVE,
                DIALECT_OPENAI_COMPATIBLE,
                DIALECT_FLAT_CHATTERBOX
            ).distinct()
        } else {
            listOf(preferredDialect)
        }

        val candidates = resolveCandidateBaseUrls(
            config,
            activeLmNode,
            includePortFallbacks = true,
            extraCandidatePorts = extraCandidatePorts
        )
        val probeClient = okHttpClient.newBuilder()
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(6000, TimeUnit.MILLISECONDS)
            .build()
        val startMs = System.currentTimeMillis()
        var firstDialectFailure: Exception? = null

        for ((dialectIdx, dialect) in dialectsToTry.withIndex()) {
            val attempt = probeSingleDialect(
                dialect = dialect,
                candidates = candidates,
                apiKey = config.apiKey,
                startMs = startMs,
                probeClient = probeClient
            )
            if (attempt.isSuccess) {
                val res = attempt.getOrThrow()
                return@withContext Result.success(
                    res.copy(autoDetectedDialect = dialectIdx > 0)
                )
            }
            val err = attempt.exceptionOrNull() as? Exception
            if (dialectIdx == 0) {
                firstDialectFailure = err
            }
            // If the server itself is unreachable (connection refused / timeout), don't waste time trying other dialects
            if (err?.message?.contains("unreachable", ignoreCase = true) == true) {
                break
            }
        }

        Result.failure(
            firstDialectFailure ?: IOException("Chatterbox TTS server unreachable.")
        )
    }

    private fun probeSingleDialect(
        dialect: String,
        candidates: List<String>,
        apiKey: String,
        startMs: Long,
        probeClient: OkHttpClient = okHttpClient
    ): Result<ChatterboxServerProbeResult> {
        val probePaths = when (dialect) {
            DIALECT_CHATTERBOX_NATIVE -> listOf("/get_predefined_voices", "/api/model-info")
            DIALECT_FLAT_CHATTERBOX -> listOf("/health", "/voices")
            else -> listOf("/v1/audio/voices", "/v1/models")
        }

        var lastHttpFailure: Pair<String, Int>? = null
        var lastConnFailure: Pair<String, String>? = null
        val primaryCandidate = candidates.firstOrNull().orEmpty()

        for (base in candidates) {
            var reachableBase = false
            val predefined = mutableListOf<String>()
            val references = mutableListOf<String>()
            var modelInfoSummary = ""

            for (path in probePaths) {
                try {
                    val req = buildRequest("$base$path", apiKey).get().build()
                    probeClient.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            reachableBase = true
                            if (path == "/api/model-info") {
                                modelInfoSummary = parseModelInfoSummary(body)
                            } else {
                                predefined.addAll(parseVoicesResponse(body))
                            }
                        } else {
                            lastHttpFailure = "$base$path" to resp.code
                        }
                    }
                } catch (e: Exception) {
                    lastConnFailure = "$base$path" to describeConnectionError(e)
                    // Connection failure on this host:port — skip remaining paths on this dead candidate
                    break
                }
            }

            if (reachableBase && dialect == DIALECT_CHATTERBOX_NATIVE) {
                // Discover zero-shot cloned reference audio files
                runCatching {
                    val refReq = buildRequest("$base/get_reference_files", apiKey).get().build()
                    probeClient.newCall(refReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val refs = parseVoicesResponse(resp.body?.string().orEmpty())
                                .map { name ->
                                    if (name.startsWith(CLONE_VOICE_PREFIX, ignoreCase = true)) {
                                        name
                                    } else {
                                        "$CLONE_VOICE_PREFIX$name"
                                    }
                                }
                            references.addAll(refs)
                        }
                    }
                }
                if (modelInfoSummary.isBlank()) {
                    runCatching {
                        val infoReq = buildRequest("$base/api/model-info", apiKey).get().build()
                        probeClient.newCall(infoReq).execute().use { resp ->
                            if (resp.isSuccessful) {
                                modelInfoSummary = parseModelInfoSummary(resp.body?.string().orEmpty())
                            }
                        }
                    }
                }
            }

            if (reachableBase) {
                val distinctPredefined = predefined.distinct()
                val distinctRefs = references.distinct()
                val combined = (distinctPredefined + distinctRefs).distinct().ifEmpty { listOf("default") }
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                return Result.success(
                    ChatterboxServerProbeResult(
                        voices = combined,
                        predefinedCount = distinctPredefined.size,
                        referenceCount = distinctRefs.size,
                        latencyMs = latency,
                        resolvedDialect = dialect,
                        autoDetectedDialect = false,
                        modelInfoSummary = modelInfoSummary,
                        resolvedBaseUrl = base,
                        autoDiscoveredUrl = primaryCandidate.isNotBlank() && !base.equals(primaryCandidate, ignoreCase = true)
                    )
                )
            }
        }

        if (lastHttpFailure != null) {
            val (failedUrl, code) = lastHttpFailure
            return Result.failure(
                IOException(
                    formatHttpFailureMessage(
                        serverName = "Chatterbox TTS",
                        failedUrl = failedUrl,
                        httpCode = code,
                        dialectHint = "Try switching Chatterbox dialect (Native /tts, OpenAI /v1/audio/speech, or Flat /speak)."
                    )
                )
            )
        }

        val detail = lastConnFailure?.let { "${it.first}: ${it.second}" } ?: "no reachable endpoint"
        return Result.failure(
            IOException(
                "Chatterbox TTS server unreachable ($detail). Start your Chatterbox TTS server on port 8810."
            )
        )
    }

    /**
     * Synthesizes speech via Chatterbox TTS (`:8810`).
     * For long responses when `config.chunkLongResponses` is enabled, splits along sentence boundaries,
     * synthesizes each chunk cleanly, and stitches PCM WAV chunks into one cached audio file.
     */
    suspend fun synthesizeSpeechToFile(
        rawText: String,
        config: ChatterboxTtsConfigEntity,
        activeLmNode: LmLinkNodeEntity? = null,
        overrideVoiceId: String? = null,
        overrideSpeed: Float? = null,
        overrideExaggeration: Float? = null,
        overrideCfgWeight: Float? = null,
        overrideTemperature: Float? = null,
        overrideSeed: Int? = null,
        onChunkProgress: ((Int, Int) -> Unit)? = null
    ): Result<ChatterboxSynthesisResult> = withContext(Dispatchers.IO) {
        val spokenText = ChatterboxTtsEngine.sanitizeChatTextForSpeech(
            rawText = rawText,
            stripCodeAndMarkdown = config.stripCodeAndMarkdown
        )
        if (spokenText.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("No speakable text found in message.")
            )
        }

        val voiceId = overrideVoiceId?.trim()?.ifBlank { null }
            ?: config.voiceId.trim().ifBlank { "default" }
        val speed = (overrideSpeed ?: config.speed).coerceIn(0.5f, 2.0f)
        val exaggeration = (overrideExaggeration ?: config.exaggeration).coerceIn(0.0f, 2.0f)
        val cfgWeight = (overrideCfgWeight ?: config.cfgWeight).coerceIn(0.0f, 1.0f)
        val temperature = (overrideTemperature ?: config.temperature).coerceIn(0.1f, 1.5f)
        val seed = overrideSeed ?: config.seed
        val dialect = normalizeDialect(config.dialect)
        val format = when (dialect) {
            DIALECT_CHATTERBOX_NATIVE -> config.responseFormat.lowercase(Locale.US)
                .takeIf { it in setOf("wav", "opus") } ?: "wav"
            DIALECT_FLAT_CHATTERBOX -> "wav"
            else -> config.responseFormat.lowercase(Locale.US)
                .takeIf { it in setOf("wav", "mp3", "opus", "flac") } ?: "wav"
        }

        val chunks = if (config.chunkLongResponses && spokenText.length > config.maxChunkChars) {
            ChatterboxTtsEngine.chunkTextForChatterbox(spokenText, config.maxChunkChars)
        } else {
            listOf(spokenText)
        }

        val startMs = System.currentTimeMillis()
        val chunkAudioBytes = mutableListOf<ByteArray>()
        var lastExt = format
        var resolvedBaseUrl = ""

        for ((index, chunkText) in chunks.withIndex()) {
            currentCoroutineContext().ensureActive()
            onChunkProgress?.invoke(index + 1, chunks.size)

            val singleResult = synthesizeSingleChunkBytes(
                chunkText = chunkText,
                config = config,
                activeLmNode = activeLmNode,
                dialect = dialect,
                voiceId = voiceId,
                speed = speed,
                exaggeration = exaggeration,
                cfgWeight = cfgWeight,
                temperature = temperature,
                seed = seed,
                format = format
            )
            if (singleResult.isFailure) {
                return@withContext Result.failure(
                    singleResult.exceptionOrNull() ?: IOException("Chatterbox TTS synthesis failed.")
                )
            }
            val (bytes, ext, baseUrlUsed) = singleResult.getOrThrow()
            chunkAudioBytes.add(bytes)
            lastExt = ext
            resolvedBaseUrl = baseUrlUsed
        }

        val finalBytes = if (chunkAudioBytes.size == 1) {
            chunkAudioBytes.first()
        } else {
            ChatterboxTtsEngine.concatenateWavChunks(chunkAudioBytes)
                ?: chunkAudioBytes.fold(ByteArray(0)) { acc, arr -> acc + arr }
        }

        val outFile = writeAudioBytesToCache(
            bytes = finalBytes,
            voiceId = voiceId,
            extension = lastExt
        )
        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val hostLabel = extractHostPortLabel(resolvedBaseUrl)

        Result.success(
            ChatterboxSynthesisResult(
                audioFilePath = outFile.absolutePath,
                voiceId = voiceId,
                spokenText = spokenText,
                latencyMs = latency,
                chunkCount = chunks.size,
                resolvedDialect = dialect,
                serverUrl = resolvedBaseUrl,
                engineLabel = "Chatterbox ($hostLabel)"
            )
        )
    }

    /**
     * Synthesizes a single text chunk to raw audio bytes + detected file extension + resolved base URL.
     * Public so the ViewModel can also stream chunk-by-chunk playback for ultra-low time-to-first-audio.
     */
    suspend fun synthesizeSingleChunkToFile(
        chunkText: String,
        config: ChatterboxTtsConfigEntity,
        activeLmNode: LmLinkNodeEntity? = null,
        overrideVoiceId: String? = null,
        overrideSpeed: Float? = null,
        overrideExaggeration: Float? = null,
        overrideCfgWeight: Float? = null,
        overrideTemperature: Float? = null,
        overrideSeed: Int? = null
    ): Result<Pair<File, ByteArray>> = withContext(Dispatchers.IO) {
        val voiceId = overrideVoiceId?.trim()?.ifBlank { null }
            ?: config.voiceId.trim().ifBlank { "default" }
        val speed = (overrideSpeed ?: config.speed).coerceIn(0.5f, 2.0f)
        val exaggeration = (overrideExaggeration ?: config.exaggeration).coerceIn(0.0f, 2.0f)
        val cfgWeight = (overrideCfgWeight ?: config.cfgWeight).coerceIn(0.0f, 1.0f)
        val temperature = (overrideTemperature ?: config.temperature).coerceIn(0.1f, 1.5f)
        val seed = overrideSeed ?: config.seed
        val dialect = normalizeDialect(config.dialect)
        val format = when (dialect) {
            DIALECT_CHATTERBOX_NATIVE -> config.responseFormat.lowercase(Locale.US)
                .takeIf { it in setOf("wav", "opus", "mp3") } ?: "wav"
            DIALECT_FLAT_CHATTERBOX -> "wav"
            else -> config.responseFormat.lowercase(Locale.US)
                .takeIf { it in setOf("wav", "mp3", "opus", "flac") } ?: "wav"
        }

        val res = synthesizeSingleChunkBytes(
            chunkText = chunkText,
            config = config,
            activeLmNode = activeLmNode,
            dialect = dialect,
            voiceId = voiceId,
            speed = speed,
            exaggeration = exaggeration,
            cfgWeight = cfgWeight,
            temperature = temperature,
            seed = seed,
            format = format
        )
        res.map { (bytes, ext, _) ->
            val file = writeAudioBytesToCache(bytes, voiceId, ext)
            file to bytes
        }
    }

    fun writeAudioBytesToCache(bytes: ByteArray, voiceId: String, extension: String = "wav"): File {
        val dir = File(context.filesDir, CACHE_DIR_NAME).apply { mkdirs() }
        val safeTag = voiceId.replace(Regex("[^a-zA-Z0-9_]+"), "_").take(24).ifBlank { "default" }
        val cleanExt = extension.trim().lowercase(Locale.US).ifBlank { "wav" }
        val outFile = File(dir, "chatterbox_${safeTag}_${UUID.randomUUID().toString().take(8)}.$cleanExt")
        outFile.writeBytes(bytes)
        return outFile
    }

    private suspend fun executeCancellable(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = okHttpClient.newCall(request)
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        runCatching { response.close() }
                    }
                }
            })
        }

    private suspend fun synthesizeSingleChunkBytes(
        chunkText: String,
        config: ChatterboxTtsConfigEntity,
        activeLmNode: LmLinkNodeEntity?,
        dialect: String,
        voiceId: String,
        speed: Float,
        exaggeration: Float,
        cfgWeight: Float,
        temperature: Float,
        seed: Int,
        format: String
    ): Result<Triple<ByteArray, String, String>> {
        val candidates = resolveCandidateBaseUrls(config, activeLmNode, includePortFallbacks = false)
        var lastHttpFailure: Triple<String, Int, String>? = null
        var lastConnFailure: Pair<String, String>? = null

        for (base in candidates) {
            currentCoroutineContext().ensureActive()
            val requestVariants = buildSynthesisRequests(
                base = base,
                dialect = dialect,
                spokenText = chunkText,
                voiceId = voiceId,
                modelId = config.modelId.ifBlank { "chatterbox" },
                speed = speed,
                exaggeration = exaggeration,
                cfgWeight = cfgWeight,
                temperature = temperature,
                seed = seed,
                format = format,
                apiKey = config.apiKey
            )

            for ((targetUrl, req) in requestVariants) {
                currentCoroutineContext().ensureActive()
                try {
                    executeCancellable(req).use { resp ->
                        if (resp.isSuccessful) {
                            val bytes = resp.body?.bytes()
                            if (bytes != null && bytes.size > 32) {
                                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                                val ext = detectAudioExtension(bytes, contentType, format)
                                return Result.success(Triple(bytes, ext, base))
                            } else {
                                lastHttpFailure = Triple(targetUrl, resp.code, "Empty audio response")
                            }
                        } else {
                            val errSnippet = resp.body?.string().orEmpty().take(180).trim()
                            lastHttpFailure = Triple(targetUrl, resp.code, errSnippet)
                            // Only fall back to minimal payload on HTTP 400 / 422 schema mismatch
                            if (resp.code != 400 && resp.code != 422) {
                                break
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastConnFailure = targetUrl to describeConnectionError(e)
                    break
                }
            }
        }

        if (lastHttpFailure != null) {
            val (failedUrl, code, bodySnippet) = lastHttpFailure
            val extra = if (bodySnippet.isNotBlank()) " [$bodySnippet]" else ""
            return Result.failure(
                IOException(
                    formatHttpFailureMessage(
                        serverName = "Chatterbox TTS",
                        failedUrl = failedUrl,
                        httpCode = code,
                        dialectHint = "Try switching Chatterbox dialect (Native /tts, OpenAI /v1/audio/speech, or Flat /speak).$extra"
                    )
                )
            )
        }

        val detail = lastConnFailure?.let { "${it.first}: ${it.second}" } ?: "no reachable endpoint"
        return Result.failure(
            IOException(
                "Chatterbox TTS server unreachable ($detail). Start your Chatterbox TTS server on port 8810."
            )
        )
    }

    private fun buildSynthesisRequests(
        base: String,
        dialect: String,
        spokenText: String,
        voiceId: String,
        modelId: String,
        speed: Float,
        exaggeration: Float,
        cfgWeight: Float,
        temperature: Float,
        seed: Int,
        format: String,
        apiKey: String
    ): List<Pair<String, Request>> {
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        return when (dialect) {
            DIALECT_CHATTERBOX_NATIVE -> {
                val targetUrl = "$base/tts"
                val isClone = voiceId.startsWith(CLONE_VOICE_PREFIX, ignoreCase = true)
                val cleanVoice = voiceId
                    .removePrefix(CLONE_VOICE_PREFIX)
                    .removePrefix("CLONE:")
                    .trim()

                val fullPayload = JSONObject().apply {
                    put("text", spokenText)
                    put("exaggeration", exaggeration.toDouble())
                    put("cfg_weight", cfgWeight.toDouble())
                    put("temperature", temperature.toDouble())
                    put("speed_factor", speed.toDouble())
                    put("output_format", format)
                    put("split_text", true)
                    put("chunk_size", ChatterboxTtsEngine.DEFAULT_MAX_CHUNK_CHARS)
                    if (seed >= 0) {
                        put("seed", seed)
                    }
                    if (isClone && cleanVoice.isNotBlank()) {
                        put("voice_mode", "clone")
                        put("reference_audio_filename", cleanVoice)
                    } else if (cleanVoice.isNotBlank() && !cleanVoice.equals("default", ignoreCase = true)) {
                        put("voice_mode", "predefined")
                        put("predefined_voice_id", cleanVoice)
                    }
                }

                // Minimal fallback payload for custom Chatterbox FastAPI wrappers rejecting extra Pydantic fields
                val minimalPayload = JSONObject().apply {
                    put("text", spokenText)
                    put("exaggeration", exaggeration.toDouble())
                    put("cfg_weight", cfgWeight.toDouble())
                    if (cleanVoice.isNotBlank() && !cleanVoice.equals("default", ignoreCase = true)) {
                        put("voice", cleanVoice)
                    }
                }

                listOf(
                    targetUrl to buildRequest(targetUrl, apiKey)
                        .post(fullPayload.toString().toRequestBody(jsonMedia))
                        .build(),
                    targetUrl to buildRequest(targetUrl, apiKey)
                        .post(minimalPayload.toString().toRequestBody(jsonMedia))
                        .build()
                )
            }

            DIALECT_FLAT_CHATTERBOX -> {
                val encodedText = Uri.encode(spokenText)
                val encodedVoice = Uri.encode(voiceId)
                val targetUrl = "$base/speak?text=$encodedText&voice=$encodedVoice&speed=$speed" +
                    "&exaggeration=$exaggeration&cfg_weight=$cfgWeight&temperature=$temperature"
                listOf(
                    targetUrl to buildRequest(targetUrl, apiKey).get().build()
                )
            }

            else -> {
                val targetUrl = "$base/v1/audio/speech"
                val cleanVoice = voiceId
                    .removePrefix(CLONE_VOICE_PREFIX)
                    .removePrefix("CLONE:")
                    .trim()
                    .ifBlank { "default" }
                val payload = JSONObject().apply {
                    put("model", modelId)
                    put("input", spokenText)
                    put("voice", cleanVoice)
                    put("response_format", format)
                    put("speed", speed.toDouble())
                    put("exaggeration", exaggeration.toDouble())
                    put("cfg_weight", cfgWeight.toDouble())
                    put("temperature", temperature.toDouble())
                    if (seed >= 0) {
                        put("seed", seed)
                    }
                }
                val minimalOpenAi = JSONObject().apply {
                    put("model", modelId)
                    put("input", spokenText)
                    put("voice", cleanVoice)
                    put("response_format", format)
                    put("speed", speed.toDouble())
                }
                listOf(
                    targetUrl to buildRequest(targetUrl, apiKey)
                        .post(payload.toString().toRequestBody(jsonMedia))
                        .build(),
                    targetUrl to buildRequest(targetUrl, apiKey)
                        .post(minimalOpenAi.toString().toRequestBody(jsonMedia))
                        .build()
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Synchronized Speech-Attributed MediaPlayer Playback
    // -------------------------------------------------------------------------

    fun playAudioFile(
        filePath: String,
        onCompletion: () -> Unit,
        onError: (String) -> Unit
    ) {
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) {
            mainHandler.post { onError("Audio file missing on disk.") }
            return
        }

        val sessionId: Long
        synchronized(playbackLock) {
            stopPlaybackLocked()
            playbackSessionCounter++
            sessionId = playbackSessionCounter
        }

        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener { mp ->
                    var shouldNotify = false
                    synchronized(playbackLock) {
                        if (mediaPlayer === mp) {
                            runCatching { mp.release() }
                            mediaPlayer = null
                            shouldNotify = (sessionId == playbackSessionCounter)
                        } else {
                            runCatching { mp.release() }
                        }
                    }
                    if (shouldNotify) {
                        mainHandler.post { onCompletion() }
                    }
                }
                setOnErrorListener { mp, what, extra ->
                    var shouldNotify = false
                    synchronized(playbackLock) {
                        if (mediaPlayer === mp) {
                            runCatching { mp.release() }
                            mediaPlayer = null
                            shouldNotify = (sessionId == playbackSessionCounter)
                        } else {
                            runCatching { mp.release() }
                        }
                    }
                    if (shouldNotify) {
                        mainHandler.post { onError("Audio player error ($what/$extra)") }
                    }
                    true
                }
                prepare()
                start()
            }

            synchronized(playbackLock) {
                if (sessionId != playbackSessionCounter) {
                    // Stopped while preparing
                    runCatching {
                        if (player.isPlaying) player.stop()
                        player.release()
                    }
                } else {
                    mediaPlayer = player
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Chatterbox playback failed", e)
            synchronized(playbackLock) {
                stopPlaybackLocked()
            }
            mainHandler.post { onError(e.message ?: "Audio playback failed") }
        }
    }

    fun stopPlayback() {
        synchronized(playbackLock) {
            playbackSessionCounter++
            stopPlaybackLocked()
        }
    }

    private fun stopPlaybackLocked() {
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
    }

    fun shutdown() {
        stopPlayback()
    }

    // -------------------------------------------------------------------------
    // Audio Cache Management (including legacy Kokoro cache cleanup)
    // -------------------------------------------------------------------------

    fun getAudioCacheSizeBytes(): Long {
        val dir = File(context.filesDir, CACHE_DIR_NAME)
        if (!dir.exists() || !dir.isDirectory) return 0L
        return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    fun clearAudioCache(): Long {
        stopPlayback()
        var freed = 0L
        listOf(CACHE_DIR_NAME, LEGACY_KOKORO_CACHE_DIR_NAME).forEach { dirName ->
            val dir = File(context.filesDir, dirName)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile) {
                        freed += f.length()
                        runCatching { f.delete() }
                    }
                }
                if (dirName == LEGACY_KOKORO_CACHE_DIR_NAME) {
                    runCatching { dir.deleteRecursively() }
                }
            }
        }
        return freed
    }

    // -------------------------------------------------------------------------
    // Response Parsing & Diagnostics
    // -------------------------------------------------------------------------

    private fun detectAudioExtension(bytes: ByteArray, contentType: String, fallbackFormat: String): String {
        if (bytes.size >= 4 &&
            bytes[0].toInt().toChar() == 'R' &&
            bytes[1].toInt().toChar() == 'I' &&
            bytes[2].toInt().toChar() == 'F' &&
            bytes[3].toInt().toChar() == 'F'
        ) {
            return "wav"
        }
        if (bytes.size >= 4 &&
            bytes[0].toInt().toChar() == 'O' &&
            bytes[1].toInt().toChar() == 'g' &&
            bytes[2].toInt().toChar() == 'g' &&
            bytes[3].toInt().toChar() == 'S'
        ) {
            return "ogg"
        }
        if (bytes.size >= 3 &&
            bytes[0].toInt().toChar() == 'I' &&
            bytes[1].toInt().toChar() == 'D' &&
            bytes[2].toInt().toChar() == '3'
        ) {
            return "mp3"
        }
        return when {
            contentType.contains("wav") -> "wav"
            contentType.contains("ogg") || contentType.contains("opus") -> "ogg"
            contentType.contains("flac") -> "flac"
            contentType.contains("mpeg") || contentType.contains("mp3") -> "mp3"
            else -> fallbackFormat
        }
    }

    private fun parseModelInfoSummary(rawJson: String): String {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return ""
        return runCatching {
            val obj = JSONObject(trimmed)
            val modelType = obj.optString("model_type", "").ifBlank {
                obj.optString("model_name", "").ifBlank { obj.optString("model", "") }
            }
            val device = obj.optString("device", "")
            listOf(modelType, device)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        }.getOrDefault("")
    }

    private fun parseVoicesResponse(rawJson: String): List<String> {
        val out = mutableListOf<String>()
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return out

        runCatching {
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                extractVoicesFromArray(arr, out)
            } else if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                listOf("voices", "predefined_voices", "files", "data", "models").forEach { key ->
                    val arr = root.optJSONArray(key)
                    if (arr != null) extractVoicesFromArray(arr, out)
                }
            }
        }
        return out.filter { it.isNotBlank() }.distinct()
    }

    private fun extractVoicesFromArray(arr: JSONArray, out: MutableList<String>) {
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> if (item.isNotBlank()) out.add(item.trim())
                is JSONObject -> {
                    val v = item.optString("filename", "")
                        .ifBlank { item.optString("id", "") }
                        .ifBlank { item.optString("voice_id", "") }
                        .ifBlank { item.optString("name", "") }
                        .ifBlank { item.optString("display_name", "") }
                    if (v.isNotBlank()) out.add(v.trim())
                }
            }
        }
    }

    private fun describeConnectionError(e: Exception): String = when (e) {
        is UnknownHostException -> "host not found"
        is ConnectException -> "connection refused"
        is SocketTimeoutException -> "timed out"
        else -> e.message?.take(120) ?: e.javaClass.simpleName
    }

    companion object {
        private const val TAG = "ChatterboxTtsClient"
        const val CACHE_DIR_NAME = "chatterbox_tts"
        private const val LEGACY_KOKORO_CACHE_DIR_NAME = "kokoro_tts"

        const val DEFAULT_PORT = 8810
        val CANDIDATE_PORTS = listOf(8810, 8345)
        const val DEFAULT_BASE_URL = "http://100.72.60.80:8810"
        const val CLONE_VOICE_PREFIX = "clone:"

        const val DIALECT_CHATTERBOX_NATIVE = "chatterbox_native"
        const val DIALECT_OPENAI_COMPATIBLE = "openai_compatible"
        const val DIALECT_FLAT_CHATTERBOX = "flat_chatterbox"

        fun normalizeDialect(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
            DIALECT_OPENAI_COMPATIBLE, "openai", "v1" -> DIALECT_OPENAI_COMPATIBLE
            DIALECT_FLAT_CHATTERBOX, "flat", "speak" -> DIALECT_FLAT_CHATTERBOX
            else -> DIALECT_CHATTERBOX_NATIVE
        }

        fun dialectDisplayName(dialect: String): String = when (normalizeDialect(dialect)) {
            DIALECT_OPENAI_COMPATIBLE -> "OpenAI (/v1/audio/speech)"
            DIALECT_FLAT_CHATTERBOX -> "Flat (/speak)"
            else -> "Native (/tts)"
        }

        fun formatHttpFailureMessage(
            serverName: String,
            failedUrl: String,
            httpCode: Int,
            dialectHint: String
        ): String = when (httpCode) {
            404, 405 -> "$serverName server responded, route not found (HTTP $httpCode) at $failedUrl. $dialectHint"
            401, 403 -> "$serverName server responded, authentication failed (HTTP $httpCode) at $failedUrl. Check your API key."
            else -> "$serverName server responded with HTTP $httpCode at $failedUrl. $dialectHint"
        }

        fun normalizeBaseUrl(rawUrl: String): String {
            var trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return DEFAULT_BASE_URL
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed = "http://$trimmed"
            }
            val parsed = runCatching { Uri.parse(trimmed) }.getOrNull()
            if (parsed != null && !parsed.host.isNullOrBlank()) {
                val scheme = parsed.scheme?.lowercase(Locale.US)?.ifBlank { "http" } ?: "http"
                val host = parsed.host!!
                val port = if (parsed.port != -1) parsed.port else DEFAULT_PORT
                return "$scheme://$host:$port"
            }
            return trimmed
                .removeSuffix("/")
                .removeSuffix("/v1/audio/speech")
                .removeSuffix("/v1")
                .removeSuffix("/tts")
                .removeSuffix("/speak")
                .removeSuffix("/")
        }

        fun resolveCandidateBaseUrls(
            config: ChatterboxTtsConfigEntity,
            activeLmNode: LmLinkNodeEntity? = null,
            includePortFallbacks: Boolean = true,
            extraCandidatePorts: List<Int> = CANDIDATE_PORTS
        ): List<String> {
            val normalizedPrimary = normalizeBaseUrl(config.baseUrl)
            val candidates = linkedSetOf(normalizedPrimary)

            val parsedPrimary = runCatching { Uri.parse(normalizedPrimary) }.getOrNull()
            val primaryScheme = parsedPrimary?.scheme?.lowercase(Locale.US)?.ifBlank { "http" } ?: "http"
            val primaryHost = parsedPrimary?.host?.lowercase(Locale.US).orEmpty()
            val primaryPort = parsedPrimary?.port?.takeIf { it > 0 } ?: DEFAULT_PORT

            if (includePortFallbacks && primaryHost.isNotBlank()) {
                for (port in extraCandidatePorts) {
                    if (port > 0 && port != primaryPort) {
                        candidates.add("$primaryScheme://$primaryHost:$port")
                    }
                }
            }

            if (primaryHost == "127.0.0.1" || primaryHost == "localhost") {
                candidates.add("http://10.0.2.2:$primaryPort")
            }

            // Never automatically hop to a different LAN/Tailscale host unless the primary URL is loopback.
            if (primaryHost == "127.0.0.1" || primaryHost == "localhost") {
                activeLmNode?.baseUrl?.takeIf { it.isNotBlank() }?.let { lmUrl ->
                    val lmParsed = runCatching { Uri.parse(LmStudioApiClient.normalizeBaseUrl(lmUrl)) }.getOrNull()
                    val lmHost = lmParsed?.host?.takeIf { it.isNotBlank() }
                    val lmScheme = lmParsed?.scheme?.ifBlank { "http" } ?: "http"
                    if (lmHost != null && lmHost != "127.0.0.1" && lmHost != "localhost") {
                        candidates.add("$lmScheme://$lmHost:$primaryPort")
                    }
                }
            }
            return candidates.toList()
        }
    }
}
