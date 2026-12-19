package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.ComfyChairRepository
import com.example.data.local.ChatterboxTtsConfigEntity
import com.example.data.local.ComfyChairDatabase
import com.example.data.remote.ChatterboxTtsClient
import com.example.domain.ChatterboxTtsEngine
import com.example.domain.LlmToolCall
import com.example.domain.LlmToolEngine
import com.example.ui.ComfyChairViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ChatterboxTtsAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    /** Builds a valid 16-bit mono 24kHz PCM WAV payload so RIFF/WAVE stitching can be verified byte-accurately. */
    private fun validPcmWavBytes(pcmSampleCount: Int = 240, fillByte: Byte = 0x22): ByteArray {
        val sampleRate = 24000
        val numChannels = 1
        val bitsPerSample = 16
        val pcmSize = pcmSampleCount * numChannels * (bitsPerSample / 8)
        val riffSize = 36 + pcmSize
        val out = ByteArrayOutputStream(44 + pcmSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(riffSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(numChannels.toShort())
            putInt(sampleRate)
            putInt(sampleRate * numChannels * (bitsPerSample / 8))
            putShort((numChannels * (bitsPerSample / 8)).toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmSize)
        }
        out.write(header.array())
        out.write(ByteArray(pcmSize) { fillByte })
        return out.toByteArray()
    }

    @Test
    fun chatterbox_nativeDialect_discoversVoicesModelInfoAndSynthesizesWithSeed() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var capturedRequestBody = ""
        var capturedPath = ""

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/get_predefined_voices") { exchange ->
            val json = """[{"display_name":"Emily","filename":"Emily.wav"},{"display_name":"Adrian","filename":"Adrian.wav"}]"""
            val bytes = json.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/get_reference_files") { exchange ->
            val json = """["studio_ref.wav"]"""
            val bytes = json.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/api/model-info") { exchange ->
            val json = """{"model":"chatterbox-turbo","device":"cuda:0"}"""
            val bytes = json.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/tts") { exchange ->
            capturedPath = exchange.requestURI.path
            capturedRequestBody = exchange.requestBody.bufferedReader().readText()
            val wav = validPcmWavBytes()
            exchange.responseHeaders.add("Content-Type", "audio/wav")
            exchange.sendResponseHeaders(200, wav.size.toLong())
            exchange.responseBody.use { it.write(wav) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = ChatterboxTtsClient(context)
            val cfg = ChatterboxTtsConfigEntity(
                baseUrl = baseUrl,
                dialect = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE,
                voiceId = "Emily.wav",
                exaggeration = 0.75f,
                cfgWeight = 0.40f,
                temperature = 0.90f,
                speed = 1.15f,
                seed = 1337,
                responseFormat = "wav"
            )

            val probeRes = client.probeServerAndFetchVoices(cfg)
            assertTrue("Expected Chatterbox probe success, got: ${probeRes.exceptionOrNull()}", probeRes.isSuccess)
            val probe = probeRes.getOrThrow()
            assertEquals(2, probe.predefinedCount)
            assertEquals(1, probe.referenceCount)
            assertTrue("Expected Emily.wav in voices: ${probe.voices}", probe.voices.contains("Emily.wav"))
            assertTrue("Expected clone:studio_ref.wav in voices: ${probe.voices}", probe.voices.contains("clone:studio_ref.wav"))
            assertTrue("Expected model info summary, got: ${probe.modelInfoSummary}", probe.modelInfoSummary.contains("chatterbox-turbo"))

            val synthResult = client.synthesizeSpeechToFile(
                rawText = "Testing Chatterbox server on port 8810.",
                config = cfg
            )
            assertTrue("Expected Chatterbox synthesis success, got: ${synthResult.exceptionOrNull()}", synthResult.isSuccess)
            val synth = synthResult.getOrThrow()
            assertEquals("/tts", capturedPath)
            val payload = JSONObject(capturedRequestBody)
            assertEquals("Testing Chatterbox server on port 8810.", payload.getString("text"))
            assertEquals("predefined", payload.getString("voice_mode"))
            assertEquals("Emily.wav", payload.getString("predefined_voice_id"))
            assertEquals(0.75, payload.getDouble("exaggeration"), 0.01)
            assertEquals(0.40, payload.getDouble("cfg_weight"), 0.01)
            assertEquals(0.90, payload.getDouble("temperature"), 0.01)
            assertEquals(1.15, payload.getDouble("speed_factor"), 0.01)
            assertEquals(1337, payload.getInt("seed"))
            assertTrue("Expected chatterbox_ file prefix: ${synth.audioFilePath}", synth.audioFilePath.contains("chatterbox_"))
            assertTrue("Expected synthesized file on disk", File(synth.audioFilePath).exists())
            assertTrue("Expected Chatterbox engine label", synth.engineLabel.contains("Chatterbox", ignoreCase = true))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun chatterbox_openAiAndFlatDialects_routeCorrectlyAndAutoDetectDialectOn404() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val observedRequests = mutableListOf<String>()

        val chatterboxServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        chatterboxServer.createContext("/v1/audio/voices") { exchange ->
            val json = """{"voices":["Gianna.wav","Emily.wav"]}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, json.size.toLong())
            exchange.responseBody.use { it.write(json) }
        }
        chatterboxServer.createContext("/v1/audio/speech") { exchange ->
            val body = exchange.requestBody.bufferedReader().readText()
            observedRequests.add("POST /v1/audio/speech:$body")
            val wav = validPcmWavBytes()
            exchange.responseHeaders.add("Content-Type", "audio/wav")
            exchange.sendResponseHeaders(200, wav.size.toLong())
            exchange.responseBody.use { it.write(wav) }
        }
        chatterboxServer.createContext("/speak") { exchange ->
            observedRequests.add("GET /speak?${exchange.requestURI.rawQuery}")
            val wav = validPcmWavBytes()
            exchange.responseHeaders.add("Content-Type", "audio/wav")
            exchange.sendResponseHeaders(200, wav.size.toLong())
            exchange.responseBody.use { it.write(wav) }
        }
        chatterboxServer.createContext("/") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        chatterboxServer.start()

        try {
            val cbUrl = "http://127.0.0.1:${chatterboxServer.address.port}"
            val client = ChatterboxTtsClient(context)

            // 1) Auto-detect switches from Native /tts (404) -> OpenAI /v1 (200)
            val nativeCfg = ChatterboxTtsConfigEntity(
                baseUrl = cbUrl,
                dialect = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE,
                voiceId = "Gianna.wav",
                exaggeration = 0.65f
            )
            // Hermetic: disable port-fallback candidates so a locally running Chatterbox/LM Studio on
            // 8810/8345 cannot shadow the mock (port fallback discovery is covered by c6).
            val autoProbe = client.probeServerAndFetchVoices(
                nativeCfg,
                allowDialectAutoDetect = true,
                extraCandidatePorts = emptyList()
            )
            assertTrue("Expected auto-detect probe success: ${autoProbe.exceptionOrNull()}", autoProbe.isSuccess)
            assertEquals(ChatterboxTtsClient.DIALECT_OPENAI_COMPATIBLE, autoProbe.getOrThrow().resolvedDialect)
            assertTrue(autoProbe.getOrThrow().autoDetectedDialect)

            // 2) Chatterbox OpenAI-compatible dialect synthesis
            val openAiCfg = nativeCfg.copy(dialect = ChatterboxTtsClient.DIALECT_OPENAI_COMPATIBLE)
            val openAiRes = client.synthesizeSpeechToFile("Hello OpenAI Chatterbox", openAiCfg)
            assertTrue("OpenAI dialect failed: ${openAiRes.exceptionOrNull()}", openAiRes.isSuccess)
            assertTrue(observedRequests.any { it.startsWith("POST /v1/audio/speech:") && it.contains("Gianna.wav") })

            // 3) Chatterbox Flat /speak dialect synthesis
            val flatCbRes = client.synthesizeSpeechToFile(
                "Hello Flat Chatterbox",
                nativeCfg.copy(dialect = ChatterboxTtsClient.DIALECT_FLAT_CHATTERBOX)
            )
            assertTrue("Flat Chatterbox failed: ${flatCbRes.exceptionOrNull()}", flatCbRes.isSuccess)
            assertTrue(observedRequests.any { it.startsWith("GET /speak?") && it.contains("exaggeration=0.65") })

            // 4) Cache keys vary by prosody and seed
            assertNotEquals(
                ChatterboxTtsEngine.buildCacheKey(openAiCfg, seedOverride = 1),
                ChatterboxTtsEngine.buildCacheKey(openAiCfg, seedOverride = 2)
            )
        } finally {
            chatterboxServer.stop(0)
        }
    }

    @Test
    fun chatterbox_distinguishesHttp404FromUnreachable_withNoSystemTtsFallback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = ChatterboxTtsClient(context)

        // Case A: Server responds HTTP 404 (wrong dialect)
        val server404 = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server404.createContext("/") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server404.start()
        try {
            val cfg404 = ChatterboxTtsConfigEntity(
                baseUrl = "http://127.0.0.1:${server404.address.port}",
                dialect = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE
            )
            val res404 = client.synthesizeSpeechToFile("Hello", cfg404)
            assertTrue(res404.isFailure)
            val msg404 = res404.exceptionOrNull()?.message.orEmpty()
            assertTrue("Expected HTTP 404 in message, got: $msg404", msg404.contains("HTTP 404"))
            assertFalse("Must NOT claim unreachable on HTTP 404: $msg404", msg404.contains("unreachable", ignoreCase = true))
            assertTrue("Expected dialect hint on 404: $msg404", msg404.contains("OpenAI /v1/audio/speech"))
        } finally {
            server404.stop(0)
        }

        // Case B: Unreachable closed port
        val closedPort = ServerSocket(0).use { it.localPort }
        val cfgUnreachable = ChatterboxTtsConfigEntity(
            baseUrl = "http://127.0.0.1:$closedPort",
            dialect = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE
        )
        val resUnreachable = client.synthesizeSpeechToFile("Hello", cfgUnreachable)
        assertTrue(resUnreachable.isFailure)
        val msgUnreachable = resUnreachable.exceptionOrNull()?.message.orEmpty()
        assertTrue("Expected unreachable message, got: $msgUnreachable", msgUnreachable.contains("unreachable", ignoreCase = true))
    }

    @Test
    fun chatterbox_longTextChunking_stitchesMultipleWavChunksAndReportsProgress() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val chunkTextsReceived = mutableListOf<String>()
        val progressEvents = mutableListOf<Pair<Int, Int>>()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/tts") { exchange ->
            val body = JSONObject(exchange.requestBody.bufferedReader().readText())
            chunkTextsReceived.add(body.getString("text"))
            val wav = validPcmWavBytes(pcmSampleCount = 200, fillByte = chunkTextsReceived.size.toByte())
            exchange.responseHeaders.add("Content-Type", "audio/wav")
            exchange.sendResponseHeaders(200, wav.size.toLong())
            exchange.responseBody.use { it.write(wav) }
        }
        server.start()

        try {
            val client = ChatterboxTtsClient(context)
            val cfg = ChatterboxTtsConfigEntity(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                dialect = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE,
                voiceId = "Emily.wav",
                responseFormat = "wav",
                chunkLongResponses = true,
                maxChunkChars = 160
            )
            val longSpeech = buildString {
                append("Chatterbox now operates as a standalone neural voice engine inside ComfyChair with zero Kokoro interference. ")
                append("When assistant answers span multiple sentences, the client cleanly splits text along natural sentence boundaries. ")
                append("Each synthesized PCM WAV chunk is seamlessly stitched together with a gentle inter-sentence pause for gapless cached playback.")
            }

            val res = client.synthesizeSpeechToFile(
                rawText = longSpeech,
                config = cfg,
                onChunkProgress = { idx, total -> progressEvents.add(idx to total) }
            )
            assertTrue("Expected chunked synthesis success: ${res.exceptionOrNull()}", res.isSuccess)
            val result = res.getOrThrow()
            assertTrue("Expected >= 2 synthesized chunks, got ${result.chunkCount}", result.chunkCount >= 2)
            assertEquals(result.chunkCount, chunkTextsReceived.size)
            assertEquals(result.chunkCount, progressEvents.size)
            assertEquals(1 to result.chunkCount, progressEvents.first())
            assertEquals(result.chunkCount to result.chunkCount, progressEvents.last())

            val stitchedFile = File(result.audioFilePath)
            assertTrue("Stitched WAV must exist", stitchedFile.exists())
            val stitchedBytes = stitchedFile.readBytes()
            assertEquals("RIFF", String(stitchedBytes, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(stitchedBytes, 8, 4, Charsets.US_ASCII))
            // Must be larger than a single 44 + 400 byte WAV chunk
            assertTrue("Expected stitched WAV > single chunk, size=${stitchedBytes.size}", stitchedBytes.size > 900)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun chatterbox_cloneVoiceDiscovery_http422AutoFallback_and_errorBodySnippet() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val receivedPayloads = mutableListOf<JSONObject>()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/get_predefined_voices") { exchange ->
            val bytes = """["Emily.wav"]""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/get_reference_files") { exchange ->
            val bytes = """["narrator_ref.wav"]""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/tts") { exchange ->
            val body = JSONObject(exchange.requestBody.bufferedReader().readText())
            receivedPayloads.add(body)
            // Simulate strict FastAPI wrapper rejecting extra split_text field with HTTP 422
            if (body.has("split_text") && body.optString("text").contains("Testing 422")) {
                val err = """{"detail":"extra fields not permitted: split_text"}""".toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(422, err.size.toLong())
                exchange.responseBody.use { it.write(err) }
            } else if (body.optString("text").contains("FORCE_500")) {
                val err = """{"detail":"GPU OOM on Chatterbox 8810"}""".toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(500, err.size.toLong())
                exchange.responseBody.use { it.write(err) }
            } else {
                val wav = validPcmWavBytes()
                exchange.responseHeaders.add("Content-Type", "audio/wav")
                exchange.sendResponseHeaders(200, wav.size.toLong())
                exchange.responseBody.use { it.write(wav) }
            }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val cbClient = ChatterboxTtsClient(context)
            val cfg = ChatterboxTtsConfigEntity(
                baseUrl = baseUrl,
                dialect = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE,
                voiceId = "default",
                responseFormat = "mp3" // auto-mapped to wav for native Chatterbox /tts
            )

            // 1) Discovers both predefined voices and clone reference files
            val ping = cbClient.fetchVoicesAndPing(cfg)
            assertTrue("Expected ping success: ${ping.exceptionOrNull()}", ping.isSuccess)
            val voices = ping.getOrThrow().first
            assertTrue("Expected Emily.wav: $voices", voices.contains("Emily.wav"))
            assertTrue("Expected clone:narrator_ref.wav: $voices", voices.contains("clone:narrator_ref.wav"))

            // 2) HTTP 422 on strict server automatically retries with minimal compatible schema + wav
            val defaultRes = cbClient.synthesizeSpeechToFile("Testing 422 fallback", cfg)
            assertTrue("Expected 422 fallback to succeed: ${defaultRes.exceptionOrNull()}", defaultRes.isSuccess)
            assertEquals(2, receivedPayloads.size)
            assertEquals("wav", receivedPayloads[0].getString("output_format"))
            assertFalse("Fallback retry must omit extra split_text field", receivedPayloads[1].has("split_text"))

            // 3) Clone voice routes voice_mode="clone" + reference_audio_filename
            val cloneRes = cbClient.synthesizeSpeechToFile(
                rawText = "Speaking with cloned voice",
                config = cfg.copy(voiceId = "clone:narrator_ref.wav")
            )
            assertTrue("Expected clone synthesis success: ${cloneRes.exceptionOrNull()}", cloneRes.isSuccess)
            val clonePayload = receivedPayloads.last()
            assertEquals("clone", clonePayload.getString("voice_mode"))
            assertEquals("narrator_ref.wav", clonePayload.getString("reference_audio_filename"))

            // 4) Detailed server error body snippet is surfaced on HTTP 500
            val errRes = cbClient.synthesizeSpeechToFile("FORCE_500", cfg.copy(voiceId = "Emily.wav"))
            assertTrue(errRes.isFailure)
            val errMsg = errRes.exceptionOrNull()?.message.orEmpty()
            assertTrue("Expected HTTP 500 detail in message: $errMsg", errMsg.contains("GPU OOM on Chatterbox 8810"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun chatterbox_inFlightCancellation_and_cacheCleanupIncludingLegacyKokoroDir() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cbClient = ChatterboxTtsClient(context)

        // Seed both chatterbox_tts and legacy kokoro_tts cache files under filesDir
        val cbDir = File(context.filesDir, "chatterbox_tts").apply { mkdirs() }
        val legacyKokoroDir = File(context.filesDir, "kokoro_tts").apply { mkdirs() }
        File(cbDir, "chatterbox_sample.wav").writeBytes(validPcmWavBytes())
        File(legacyKokoroDir, "kokoro_stale.mp3").writeBytes(ByteArray(256) { 0x11 })
        assertTrue(cbClient.getAudioCacheSizeBytes() > 0L)

        val freed = cbClient.clearAudioCache()
        assertTrue("Expected freed bytes > 0, got $freed", freed >= 256L)
        assertEquals(0L, cbClient.getAudioCacheSizeBytes())
        assertFalse("Legacy kokoro_tts directory must be removed", legacyKokoroDir.exists())

        // In-flight cancellation aborts HTTP request promptly
        val slowChatterbox = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        slowChatterbox.createContext("/tts") { exchange ->
            try {
                Thread.sleep(2500)
                val wav = validPcmWavBytes()
                exchange.responseHeaders.add("Content-Type", "audio/wav")
                exchange.sendResponseHeaders(200, wav.size.toLong())
                exchange.responseBody.use { it.write(wav) }
            } catch (_: Exception) {
                exchange.close()
            }
        }
        slowChatterbox.start()

        try {
            val cfg = ChatterboxTtsConfigEntity(
                baseUrl = "http://127.0.0.1:${slowChatterbox.address.port}",
                dialect = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE,
                voiceId = "Emily.wav"
            )
            val startMs = System.currentTimeMillis()
            val cbJob = CoroutineScope(Dispatchers.IO).launch {
                cbClient.synthesizeSpeechToFile("Slow chatterbox request", cfg)
            }
            delay(150)
            cbJob.cancel()
            cbJob.join()
            val elapsedMs = System.currentTimeMillis() - startMs
            assertTrue("Expected cancelled Chatterbox HTTP call to abort promptly (<1500ms), took ${elapsedMs}ms", elapsedMs < 1500L)
        } finally {
            slowChatterbox.stop(0)
        }
    }

    @Test
    fun roomMigration_v7ToV8_migratesChatterboxAndPurgesLegacyKokoroArtifacts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_chatterbox_mig_7_8_${System.currentTimeMillis()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS kokoro_tts_configs (
                            id INTEGER NOT NULL PRIMARY KEY,
                            endpointMode TEXT NOT NULL,
                            backendDialect TEXT NOT NULL,
                            baseUrl TEXT NOT NULL,
                            apiKey TEXT NOT NULL,
                            modelId TEXT NOT NULL,
                            voiceId TEXT NOT NULL,
                            secondaryBlendVoiceId TEXT NOT NULL,
                            primaryBlendWeight REAL NOT NULL,
                            speed REAL NOT NULL,
                            responseFormat TEXT NOT NULL,
                            autoSpeakAssistant INTEGER NOT NULL,
                            stripCodeAndMarkdown INTEGER NOT NULL,
                            onDeviceFallbackEnabled INTEGER NOT NULL,
                            lastLatencyMs INTEGER NOT NULL,
                            updatedAt INTEGER NOT NULL,
                            activeTtsProvider TEXT NOT NULL DEFAULT 'KOKORO',
                            chatterboxBaseUrl TEXT NOT NULL DEFAULT 'http://100.72.60.80:8810',
                            chatterboxDialect TEXT NOT NULL DEFAULT 'chatterbox_native',
                            chatterboxApiKey TEXT NOT NULL DEFAULT '',
                            chatterboxModelId TEXT NOT NULL DEFAULT 'chatterbox',
                            chatterboxVoiceId TEXT NOT NULL DEFAULT 'default',
                            chatterboxExaggeration REAL NOT NULL DEFAULT 0.5,
                            chatterboxCfgWeight REAL NOT NULL DEFAULT 0.5,
                            chatterboxTemperature REAL NOT NULL DEFAULT 0.8
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO kokoro_tts_configs VALUES (
                            1, 'KOKORO_SERVER', 'flat_kokoro', 'http://100.72.60.80:8809',
                            '', 'kokoro', 'af_heart', '', 0.7, 1.12, 'mp3', 1, 1, 0, 42, 1000,
                            'CHATTERBOX', 'http://100.72.60.80:8810', 'chatterbox_native', 'cb-secret',
                            'chatterbox', 'Emily.wav', 0.82, 0.38, 0.91
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE TABLE IF NOT EXISTS llm_tools (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)")
                    db.execSQL("INSERT INTO llm_tools (name) VALUES ('speak_with_kokoro_tts')")
                    db.execSQL("CREATE TABLE IF NOT EXISTS llm_hub_plugins (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, slug TEXT NOT NULL)")
                    db.execSQL("INSERT INTO llm_hub_plugins (slug) VALUES ('comfychair/kokoro-tts-narrator')")
                }

                override fun onUpgrade(
                    db: androidx.sqlite.db.SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int
                ) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        try {
            val db = helper.writableDatabase
            ComfyChairDatabase.MIGRATION_7_8.migrate(db)

            // Migrated Chatterbox row exists with preserved :8810 settings
            db.query("SELECT baseUrl, dialect, apiKey, voiceId, exaggeration, cfgWeight, temperature, speed, autoSpeakAssistant, responseFormat, chunkLongResponses, maxChunkChars FROM chatterbox_tts_configs WHERE id = 1").use { c ->
                assertTrue("Expected migrated chatterbox row", c.moveToFirst())
                assertEquals("http://100.72.60.80:8810", c.getString(0))
                assertEquals("chatterbox_native", c.getString(1))
                assertEquals("cb-secret", c.getString(2))
                assertEquals("Emily.wav", c.getString(3))
                assertEquals(0.82, c.getDouble(4), 0.01)
                assertEquals(0.38, c.getDouble(5), 0.01)
                assertEquals(0.91, c.getDouble(6), 0.01)
                assertEquals(1.12, c.getDouble(7), 0.01)
                assertEquals(1, c.getInt(8))
                assertEquals("wav", c.getString(9)) // native Chatterbox normalized mp3 -> wav
                assertEquals(1, c.getInt(10))
                assertEquals(320, c.getInt(11))
            }

            // Old kokoro_tts_configs table dropped
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='kokoro_tts_configs'").use { c ->
                assertFalse("kokoro_tts_configs table must be dropped", c.moveToFirst())
            }

            // Legacy Kokoro tool & hub plugin purged
            db.query("SELECT COUNT(*) FROM llm_tools WHERE name = 'speak_with_kokoro_tts'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM llm_hub_plugins WHERE slug = 'comfychair/kokoro-tts-narrator'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
        } finally {
            helper.close()
            SQLiteDatabase.deleteDatabase(dbFile)
        }
    }

    @Test
    fun backupExportAndImport_preservesChatterboxSettingsAndSupportsLegacyKokoroBackupMigration() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            ComfyChairDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val repo = ComfyChairRepository(
                context = context,
                db = db,
                prefsRepo = com.example.data.local.UserPreferencesRepository(context),
                api = com.example.data.remote.ComfyUiApiClient()
            )
            val original = ChatterboxTtsConfigEntity(
                baseUrl = "http://100.72.60.80:8810",
                dialect = ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE,
                voiceId = "Emily.wav",
                exaggeration = 0.85f,
                cfgWeight = 0.35f,
                temperature = 0.95f,
                speed = 1.08f,
                seed = 42,
                chunkLongResponses = true,
                maxChunkChars = 280
            )
            repo.saveChatterboxConfig(original)
            val exportedJson = repo.exportFullBackupJson()
            assertTrue(exportedJson.contains("\"chatterboxTtsConfig\""))
            assertFalse("New backups must not export kokoroTtsConfig", exportedJson.contains("\"kokoroTtsConfig\""))

            // Restore from new backup format
            repo.saveChatterboxConfig(ChatterboxTtsConfigEntity())
            val importRes = repo.importFullBackupJson(exportedJson)
            assertTrue("Expected backup import success: ${importRes.exceptionOrNull()}", importRes.isSuccess)
            assertTrue(importRes.getOrThrow().chatterboxRestored)

            val restored = repo.ensureChatterboxConfig()
            assertEquals("http://100.72.60.80:8810", restored.baseUrl)
            assertEquals("Emily.wav", restored.voiceId)
            assertEquals(0.85f, restored.exaggeration, 0.01f)
            assertEquals(0.35f, restored.cfgWeight, 0.01f)
            assertEquals(0.95f, restored.temperature, 0.01f)
            assertEquals(42, restored.seed)
            assertEquals(280, restored.maxChunkChars)

            // Backwards-compatible import of legacy kokoroTtsConfig backup JSON preserves Chatterbox :8810 fields
            val legacyBackup = JSONObject().put(
                "kokoroTtsConfig",
                JSONObject()
                    .put("chatterboxBaseUrl", "http://192.168.1.99:8810")
                    .put("chatterboxDialect", "openai_compatible")
                    .put("chatterboxVoiceId", "Adrian.wav")
                    .put("chatterboxExaggeration", 0.72)
                    .put("chatterboxCfgWeight", 0.44)
                    .put("chatterboxTemperature", 0.88)
            ).toString()
            val legacyRes = repo.importFullBackupJson(legacyBackup)
            assertTrue(legacyRes.isSuccess)
            assertTrue(legacyRes.getOrThrow().chatterboxRestored)
            val migrated = repo.ensureChatterboxConfig()
            assertEquals("http://192.168.1.99:8810", migrated.baseUrl)
            assertEquals("openai_compatible", migrated.dialect)
            assertEquals("Adrian.wav", migrated.voiceId)
        } finally {
            db.close()
        }
    }

    @Test
    fun builtInTools_registerChatterboxToolsWithoutKokoroAndConfigureChatterboxViaTool() = runBlocking {
        val builtInNames = LlmToolEngine.defaultBuiltInTools().map { it.name }.toSet()
        assertTrue("speak_with_chatterbox_tts must be registered", builtInNames.contains("speak_with_chatterbox_tts"))
        assertTrue("configure_chatterbox_tts must be registered", builtInNames.contains("configure_chatterbox_tts"))
        assertFalse("speak_with_kokoro_tts must be removed", builtInNames.contains("speak_with_kokoro_tts"))

        composeRule.waitForIdle()
        val vm = ViewModelProvider(composeRule.activity)[ComfyChairViewModel::class.java]
        val cfgRes = JSONObject(
            vm.executeToolCall(
                LlmToolCall(
                    id = "cb-cfg-1",
                    name = "configure_chatterbox_tts",
                    argumentsJson = """{"action":"configure","preset":"dramatic","voice":"Emily.wav","seed":77,"auto_speak":true}"""
                )
            )
        )
        assertEquals("updated", cfgRes.getString("status"))
        assertEquals("Emily.wav", cfgRes.getString("voice"))
        assertEquals(77, cfgRes.getInt("seed"))
        assertTrue(cfgRes.getBoolean("auto_speak"))
        assertEquals(1.25, cfgRes.getDouble("exaggeration"), 0.01)

        val statusRes = JSONObject(
            vm.executeToolCall(
                LlmToolCall(
                    id = "cb-status-1",
                    name = "configure_chatterbox_tts",
                    argumentsJson = """{"action":"status"}"""
                )
            )
        )
        assertTrue(statusRes.getString("status").isNotBlank())
        assertEquals("Emily.wav", statusRes.getString("voice"))
        assertEquals(77, statusRes.getInt("seed"))
    }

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
    fun chatScreen_showsStandaloneChatterboxStudioAndQuickPresets_withZeroKokoroUi() {
        dismissOnboardingIfShown()

        composeRule.onNodeWithTag("bottom_nav_chat").performClick()
        composeRule.waitForIdle()

        // Only Chatterbox TTS chip exists; legacy Kokoro button is completely gone
        composeRule.onNodeWithTag("open_chatterbox_tts_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("open_kokoro_tts_button").assertDoesNotExist()

        // Open standalone Chatterbox Neural TTS Studio sheet
        composeRule.onNodeWithTag("open_chatterbox_tts_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chatterbox_auto_speak_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_preview_phrase_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_base_url_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_dialect_chatterbox_native").assertExists()
        composeRule.onNodeWithTag("chatterbox_dialect_openai_compatible").assertExists()
        composeRule.onNodeWithTag("chatterbox_dialect_flat_chatterbox").assertExists()
        composeRule.onNodeWithTag("test_chatterbox_server_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_presets_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_preset_expressive").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chatterbox_voice_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_exaggeration_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_seed_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_chunk_long_responses_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chatterbox_clear_cache_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("save_chatterbox_tts_config_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Open Quick Chatterbox Voice & Preset Switcher
        composeRule.onNodeWithTag("toggle_quick_chatterbox_voices_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("quick_chatterbox_voice_default")
                .fetchSemanticsNodes()
                .any { node -> node.boundsInRoot.height > 1f && node.boundsInRoot.width > 1f }
        }
        composeRule.onNodeWithTag("quick_chatterbox_voice_default").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_chatterbox_preset_natural").assertExists()
        composeRule.onNodeWithTag("quick_kokoro_voice_af_heart").assertDoesNotExist()
    }
}
