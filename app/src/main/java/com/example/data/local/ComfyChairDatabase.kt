package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ServerProfileEntity::class,
        WorkflowPresetEntity::class,
        GalleryMediaEntity::class,
        LmLinkNodeEntity::class,
        LlmChatSessionEntity::class,
        LlmChatMessageEntity::class,
        LlmToolEntity::class,
        LlmHubPluginEntity::class,
        ChatterboxTtsConfigEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class ComfyChairDatabase : RoomDatabase() {
    abstract fun serverProfileDao(): ServerProfileDao
    abstract fun workflowPresetDao(): WorkflowPresetDao
    abstract fun galleryMediaDao(): GalleryMediaDao
    abstract fun lmLinkDao(): LmLinkDao

    companion object {
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN backendDialect TEXT NOT NULL DEFAULT 'openai_compatible'"
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN activeTtsProvider TEXT NOT NULL DEFAULT 'KOKORO'"
                )
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN chatterboxBaseUrl TEXT NOT NULL DEFAULT 'http://100.72.60.80:8810'"
                )
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN chatterboxDialect TEXT NOT NULL DEFAULT 'chatterbox_native'"
                )
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN chatterboxApiKey TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN chatterboxModelId TEXT NOT NULL DEFAULT 'chatterbox'"
                )
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN chatterboxVoiceId TEXT NOT NULL DEFAULT 'default'"
                )
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN chatterboxExaggeration REAL NOT NULL DEFAULT 0.5"
                )
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN chatterboxCfgWeight REAL NOT NULL DEFAULT 0.5"
                )
                db.execSQL(
                    "ALTER TABLE kokoro_tts_configs ADD COLUMN chatterboxTemperature REAL NOT NULL DEFAULT 0.8"
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS chatterbox_tts_configs (
                        id INTEGER NOT NULL PRIMARY KEY,
                        baseUrl TEXT NOT NULL,
                        dialect TEXT NOT NULL,
                        apiKey TEXT NOT NULL,
                        modelId TEXT NOT NULL,
                        voiceId TEXT NOT NULL,
                        exaggeration REAL NOT NULL,
                        cfgWeight REAL NOT NULL,
                        temperature REAL NOT NULL,
                        speed REAL NOT NULL,
                        seed INTEGER NOT NULL,
                        responseFormat TEXT NOT NULL,
                        autoSpeakAssistant INTEGER NOT NULL,
                        stripCodeAndMarkdown INTEGER NOT NULL,
                        chunkLongResponses INTEGER NOT NULL,
                        maxChunkChars INTEGER NOT NULL,
                        lastLatencyMs INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO chatterbox_tts_configs (
                        id, baseUrl, dialect, apiKey, modelId, voiceId,
                        exaggeration, cfgWeight, temperature, speed, seed,
                        responseFormat, autoSpeakAssistant, stripCodeAndMarkdown,
                        chunkLongResponses, maxChunkChars, lastLatencyMs, updatedAt
                    )
                    SELECT
                        id,
                        chatterboxBaseUrl,
                        chatterboxDialect,
                        chatterboxApiKey,
                        chatterboxModelId,
                        chatterboxVoiceId,
                        chatterboxExaggeration,
                        chatterboxCfgWeight,
                        chatterboxTemperature,
                        speed,
                        -1,
                        CASE WHEN chatterboxDialect = 'chatterbox_native' THEN 'wav' ELSE responseFormat END,
                        autoSpeakAssistant,
                        stripCodeAndMarkdown,
                        1,
                        320,
                        lastLatencyMs,
                        updatedAt
                    FROM kokoro_tts_configs
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE IF EXISTS kokoro_tts_configs")
                db.execSQL("DELETE FROM llm_tools WHERE name IN ('speak_with_kokoro_tts', 'narrate_with_kokoro_tts')")
                db.execSQL("DELETE FROM llm_hub_plugins WHERE slug = 'comfychair/kokoro-tts-narrator'")
            }
        }

        @Volatile
        private var INSTANCE: ComfyChairDatabase? = null

        fun getInstance(context: Context): ComfyChairDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): ComfyChairDatabase {
            // Starter workflows are seeded exclusively via ComfyChairRepository.ensureStarterWorkflows()
            // under a mutex to eliminate the onCreate vs ViewModel.init race condition (CR v4 E-2).
            return Room.databaseBuilder(
                context,
                ComfyChairDatabase::class.java,
                "comfychair_studio.db"
            )
                .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .fallbackToDestructiveMigration(true)
                .build()
        }
    }
}

