package com.example.domain

import com.example.data.local.ChatterboxTtsConfigEntity
import com.example.data.remote.ChatterboxTtsClient
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

data class ChatterboxProsodyPreset(
    val id: String,
    val label: String,
    val description: String,
    val exaggeration: Float,
    val cfgWeight: Float,
    val temperature: Float,
    val speed: Float
)

object ChatterboxTtsEngine {

    const val DEFAULT_MAX_CHUNK_CHARS = 320
    const val MIN_CHUNK_CHARS = 160
    const val MAX_CHUNK_CHARS = 600

    fun prosodyPresets(): List<ChatterboxProsodyPreset> = listOf(
        ChatterboxProsodyPreset(
            id = "natural",
            label = "Natural",
            description = "Balanced conversational delivery",
            exaggeration = 0.50f,
            cfgWeight = 0.50f,
            temperature = 0.80f,
            speed = 1.00f
        ),
        ChatterboxProsodyPreset(
            id = "expressive",
            label = "Expressive",
            description = "Warmer emotion and livelier cadence",
            exaggeration = 0.85f,
            cfgWeight = 0.40f,
            temperature = 0.90f,
            speed = 1.02f
        ),
        ChatterboxProsodyPreset(
            id = "dramatic",
            label = "Dramatic",
            description = "Storytelling & theatrical emphasis",
            exaggeration = 1.25f,
            cfgWeight = 0.35f,
            temperature = 0.95f,
            speed = 0.95f
        ),
        ChatterboxProsodyPreset(
            id = "calm",
            label = "Calm",
            description = "Measured, steady, clear narration",
            exaggeration = 0.25f,
            cfgWeight = 0.65f,
            temperature = 0.60f,
            speed = 0.96f
        ),
        ChatterboxProsodyPreset(
            id = "fast",
            label = "Fast Assistant",
            description = "Crisp, brisk replies for chat",
            exaggeration = 0.45f,
            cfgWeight = 0.55f,
            temperature = 0.75f,
            speed = 1.18f
        )
    )

    fun findPreset(idOrLabel: String): ChatterboxProsodyPreset? {
        val needle = idOrLabel.trim().lowercase(Locale.US)
        if (needle.isBlank()) return null
        return prosodyPresets().firstOrNull {
            it.id.equals(needle, ignoreCase = true) ||
                it.label.equals(needle, ignoreCase = true) ||
                it.label.lowercase(Locale.US).startsWith(needle)
        }
    }

    fun applyPreset(
        config: ChatterboxTtsConfigEntity,
        preset: ChatterboxProsodyPreset
    ): ChatterboxTtsConfigEntity = config.copy(
        exaggeration = preset.exaggeration,
        cfgWeight = preset.cfgWeight,
        temperature = preset.temperature,
        speed = preset.speed
    )

    fun isCloneVoice(voiceId: String): Boolean =
        voiceId.trim().startsWith(ChatterboxTtsClient.CLONE_VOICE_PREFIX, ignoreCase = true)

    fun formatVoiceLabel(voiceId: String): String {
        val raw = voiceId.trim()
        if (raw.isBlank() || raw.equals("default", ignoreCase = true)) return "Default"
        val isClone = isCloneVoice(raw)
        val stripped = raw
            .removePrefix(ChatterboxTtsClient.CLONE_VOICE_PREFIX)
            .removePrefix("CLONE:")
            .substringAfterLast('/')
            .replace(Regex("\\.(wav|mp3|flac|ogg|opus)$", RegexOption.IGNORE_CASE), "")
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { "Default" }
        return if (isClone) "$stripped (Clone)" else stripped
    }

    fun activeVoiceId(config: ChatterboxTtsConfigEntity): String =
        config.voiceId.trim().ifBlank { "default" }

    fun buildCacheKey(
        config: ChatterboxTtsConfigEntity,
        voiceIdOverride: String? = null,
        speedOverride: Float? = null,
        exaggerationOverride: Float? = null,
        cfgWeightOverride: Float? = null,
        temperatureOverride: Float? = null,
        seedOverride: Int? = null
    ): String {
        val voice = voiceIdOverride?.trim()?.ifBlank { null } ?: activeVoiceId(config)
        val spd = String.format(Locale.US, "%.2f", (speedOverride ?: config.speed).coerceIn(0.5f, 2.0f))
        val exag = String.format(Locale.US, "%.2f", (exaggerationOverride ?: config.exaggeration).coerceIn(0.0f, 2.0f))
        val cfg = String.format(Locale.US, "%.2f", (cfgWeightOverride ?: config.cfgWeight).coerceIn(0.0f, 1.0f))
        val temp = String.format(Locale.US, "%.2f", (temperatureOverride ?: config.temperature).coerceIn(0.1f, 1.5f))
        val seed = seedOverride ?: config.seed
        val seedTag = if (seed >= 0) "|s=$seed" else ""
        return "chatterbox|$voice|spd=$spd|e=$exag|c=$cfg|t=$temp$seedTag"
    }

    /**
     * Strips reasoning tags, XML tool calls, fenced code blocks, URLs, and markdown syntax
     * so Chatterbox speaks natural prose instead of punctuation noise.
     */
    fun sanitizeChatTextForSpeech(
        rawText: String,
        stripCodeAndMarkdown: Boolean = true
    ): String {
        var text = rawText
            .replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<tool_call>[\\s\\S]*?</tool_call>", RegexOption.IGNORE_CASE), " ")
            .trim()

        if (stripCodeAndMarkdown) {
            text = text
                .replace(Regex("```[\\s\\S]*?```"), " ")
                .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), " ")
                .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
                .replace(Regex("https?://\\S+"), " ")
                .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
                .replace(Regex("(?m)^\\s*>\\s?"), "")
                .replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
                .replace(Regex("`([^`]*)`"), "$1")
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                .replace(Regex("__([^_]+)__"), "$1")
                .replace(Regex("\\*([^*]+)\\*"), "$1")
                .replace(Regex("~~([^~]+)~~"), "$1")
                .replace("|", " ")
        }

        return text
            .replace(Regex("[\\r\\n]+"), "\n")
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("\\n{2,}"), "\n\n")
            .trim()
    }

    /**
     * Splits long chat responses along paragraph and sentence boundaries so Chatterbox
     * stays within optimal neural context length, prevents drift/OOM, and starts speaking faster.
     */
    fun chunkTextForChatterbox(
        cleanText: String,
        maxChunkChars: Int = DEFAULT_MAX_CHUNK_CHARS
    ): List<String> {
        val normalized = cleanText.trim()
        if (normalized.isEmpty()) return emptyList()
        val limit = maxChunkChars.coerceIn(MIN_CHUNK_CHARS, MAX_CHUNK_CHARS)
        if (normalized.length <= limit) return listOf(normalized)

        val chunks = mutableListOf<String>()
        val paragraphs = normalized.split(Regex("\\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }

        for (para in paragraphs) {
            val singleLine = para.replace(Regex("\\s+"), " ").trim()
            if (singleLine.length <= limit) {
                appendOrMergeChunk(chunks, singleLine, limit)
                continue
            }

            // Split paragraph by sentence endings
            val sentences = singleLine.split(Regex("(?<=[.!?…])\\s+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            for (sentence in sentences) {
                if (sentence.length <= limit) {
                    appendOrMergeChunk(chunks, sentence, limit)
                } else {
                    // Split overly long sentence on commas/semicolons/colons first, then words
                    val clauses = sentence.split(Regex("(?<=[,;:])\\s+"))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    for (clause in clauses) {
                        if (clause.length <= limit) {
                            appendOrMergeChunk(chunks, clause, limit)
                        } else {
                            splitByWords(clause, limit).forEach { part ->
                                appendOrMergeChunk(chunks, part, limit)
                            }
                        }
                    }
                }
            }
        }

        return chunks.filter { it.isNotBlank() }
    }

    private fun appendOrMergeChunk(chunks: MutableList<String>, piece: String, limit: Int) {
        if (chunks.isEmpty()) {
            chunks.add(piece)
            return
        }
        val last = chunks.last()
        if (last.length + 1 + piece.length <= limit) {
            chunks[chunks.lastIndex] = "$last $piece"
        } else {
            chunks.add(piece)
        }
    }

    private fun splitByWords(text: String, limit: Int): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            if (word.length > limit) {
                if (current.isNotEmpty()) {
                    result.add(current.toString())
                    current.clear()
                }
                var idx = 0
                while (idx < word.length) {
                    result.add(word.substring(idx, minOf(idx + limit, word.length)))
                    idx += limit
                }
                continue
            }
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= limit) {
                current.append(' ').append(word)
            } else {
                result.add(current.toString())
                current.clear()
                current.append(word)
            }
        }
        if (current.isNotEmpty()) {
            result.add(current.toString())
        }
        return result
    }

    private data class ParsedWav(
        val audioFormat: Int,
        val numChannels: Int,
        val sampleRate: Int,
        val bitsPerSample: Int,
        val fmtChunkBytes: ByteArray,
        val pcmData: ByteArray
    )

    private fun parseWav(bytes: ByteArray): ParsedWav? {
        if (bytes.size < 44) return null
        if (bytes[0].toInt().toChar() != 'R' || bytes[1].toInt().toChar() != 'I' ||
            bytes[2].toInt().toChar() != 'F' || bytes[3].toInt().toChar() != 'F'
        ) return null
        if (bytes[8].toInt().toChar() != 'W' || bytes[9].toInt().toChar() != 'A' ||
            bytes[10].toInt().toChar() != 'V' || bytes[11].toInt().toChar() != 'E'
        ) return null

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var fmtChunk: ByteArray? = null
        var audioFormat = 0
        var numChannels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var dataChunk: ByteArray? = null

        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4)
            val dataStart = pos + 8
            if (chunkSize < 0 || dataStart + chunkSize > bytes.size) break
            when (id) {
                "fmt " -> {
                    if (chunkSize >= 16) {
                        audioFormat = buf.getShort(dataStart).toInt() and 0xFFFF
                        numChannels = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                        sampleRate = buf.getInt(dataStart + 4)
                        bitsPerSample = buf.getShort(dataStart + 14).toInt() and 0xFFFF
                        fmtChunk = bytes.copyOfRange(dataStart, dataStart + chunkSize)
                    }
                }
                "data" -> {
                    dataChunk = bytes.copyOfRange(dataStart, dataStart + chunkSize)
                }
            }
            pos = dataStart + chunkSize + (chunkSize and 1)
        }

        val fmt = fmtChunk ?: return null
        val pcm = dataChunk ?: return null
        if (numChannels <= 0 || sampleRate <= 0 || bitsPerSample <= 0) return null
        return ParsedWav(
            audioFormat = audioFormat,
            numChannels = numChannels,
            sampleRate = sampleRate,
            bitsPerSample = bitsPerSample,
            fmtChunkBytes = fmt,
            pcmData = pcm
        )
    }

    /**
     * Stitches multiple matching PCM/IEEE-float WAV chunks into a single valid WAV file
     * with a tiny natural silence pause between chunks so cached replays are gapless.
     */
    fun concatenateWavChunks(
        chunks: List<ByteArray>,
        interChunkSilenceMs: Int = 90
    ): ByteArray? {
        if (chunks.isEmpty()) return null
        if (chunks.size == 1) return chunks.first()

        val parsed = chunks.map { parseWav(it) ?: return null }
        val first = parsed.first()
        if (parsed.any {
                it.audioFormat != first.audioFormat ||
                    it.numChannels != first.numChannels ||
                    it.sampleRate != first.sampleRate ||
                    it.bitsPerSample != first.bitsPerSample
            }
        ) {
            return null
        }

        val bytesPerSample = (first.bitsPerSample / 8).coerceAtLeast(1)
        val frameAlign = bytesPerSample * first.numChannels
        val silenceSamples = ((first.sampleRate * interChunkSilenceMs) / 1000).coerceAtLeast(0)
        val silenceBytes = ByteArray(silenceSamples * frameAlign)

        val pcmStream = ByteArrayOutputStream()
        parsed.forEachIndexed { idx, wav ->
            pcmStream.write(wav.pcmData)
            if (idx < parsed.lastIndex && silenceBytes.isNotEmpty()) {
                pcmStream.write(silenceBytes)
            }
        }
        val mergedPcm = pcmStream.toByteArray()
        val fmtChunkSize = first.fmtChunkBytes.size
        val riffChunkSize = 4 + (8 + fmtChunkSize) + (8 + mergedPcm.size)

        val out = ByteArrayOutputStream(8 + riffChunkSize)
        val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(riffChunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
        }
        out.write(header.array())

        val fmtHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(fmtChunkSize)
        }
        out.write(fmtHeader.array())
        out.write(first.fmtChunkBytes)

        val dataHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(mergedPcm.size)
        }
        out.write(dataHeader.array())
        out.write(mergedPcm)
        return out.toByteArray()
    }

    fun formatCacheSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        return if (kb < 1024.0) {
            String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        } else {
            String.format(Locale.US, "%.1f MB", kb / 1024.0)
        }
    }
}
