package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "server_profiles")
data class ServerProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val baseUrl: String,
    val authType: String = "NONE", // NONE, BASIC, BEARER
    val username: String = "",
    val secret: String = "",
    val trustSelfSigned: Boolean = false,
    val isActive: Boolean = false,
    val lastConnectedAt: Long = 0L,
    val gpuName: String = "",
    val vramTotalMb: Int = 0,
    val vramFreeMb: Int = 0,
    val comfyVersion: String = ""
)

@Entity(tableName = "workflow_presets")
data class WorkflowPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String, // IMAGE, VIDEO, INPAINT, CUSTOM
    val description: String,
    val workflowJson: String,
    val notesMarkdown: String = "",
    val mappedFieldsJson: String = "[]",
    val isBuiltIn: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "gallery_media")
data class GalleryMediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val promptId: String,
    val fileName: String,
    val localFilePath: String,
    val remoteSubfolder: String = "",
    val mediaType: String = "IMAGE", // IMAGE, VIDEO
    val promptText: String = "",
    val negativePrompt: String = "",
    val modelName: String = "",
    val width: Int = 1024,
    val height: Int = 1024,
    val seed: Long = 0L,
    val steps: Int = 20,
    val cfg: Float = 7.0f,
    val sampler: String = "euler",
    val scheduler: String = "normal",
    val serverName: String = "",
    val workflowJson: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false
)

@Entity(tableName = "lm_link_nodes")
data class LmLinkNodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val baseUrl: String,
    val connectionMode: String = "LM_LINK", // LM_LINK (Tailscale/Mesh/Tunnel) or LAN
    val meshHostLabel: String = "",
    val apiKey: String = "",
    val preferredModelId: String = "",
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 2048,
    val topP: Float = 0.95f,
    val isActive: Boolean = false,
    val lastLatencyMs: Long = 0L,
    val lastConnectedAt: Long = 0L
) {
    companion object {
        const val DEFAULT_SYSTEM_PROMPT =
            "You are an expert creative AI assistant and ComfyUI workflow & prompt architect connected via LM Link. Provide clear, vivid responses."
    }
}

@Entity(tableName = "llm_chat_sessions")
data class LlmChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val nodeId: Long? = null,
    val modelId: String = "",
    val systemPrompt: String = LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT,
    val lastMessagePreview: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "llm_chat_messages")
data class LlmChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val role: String, // "user", "assistant", "system", "tool"
    val content: String,
    val reasoningContent: String = "",
    val attachedImagePath: String? = null,
    val modelId: String = "",
    val tokensPerSec: Float = 0f,
    val totalTokens: Int = 0,
    val latencyMs: Long = 0L,
    val isError: Boolean = false,
    val toolCallsJson: String = "", // JSON array of tool calls requested or executed
    val toolCallId: String = "",    // For role == "tool" responses
    val toolName: String = "",      // For role == "tool" responses
    val ttsAudioFilePath: String? = null, // Cached Chatterbox synthesized audio file path
    val ttsVoiceId: String = "",          // Chatterbox voice & prosody cache key
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "llm_tools")
data class LlmToolEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String, // snake_case function name, e.g. "configure_image_studio"
    val displayName: String,
    val description: String,
    val parametersSchemaJson: String, // OpenAI JSON Schema object for "parameters"
    val executionType: String = "BUILTIN_STUDIO", // "BUILTIN_STUDIO", "HTTP_REQUEST", "TEMPLATE_TRANSFORM", "STUDIO_ACTION"
    val httpMethod: String = "GET", // "GET" or "POST" for HTTP_REQUEST
    val endpointOrTemplate: String = "", // URL template or output/prompt template with {{arg}} placeholders
    val headersJson: String = "{}",
    val pluginSlug: String = "", // Non-empty if installed via LM Studio Hub Plugin Cloner (e.g. "lmstudio/wikipedia")
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val requiresConfirmation: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "llm_hub_plugins")
data class LlmHubPluginEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slug: String, // e.g. "lmstudio/wikipedia" or "owner/plugin-name"
    val owner: String,
    val name: String,
    val displayName: String,
    val description: String,
    val sourceUrl: String, // e.g. "https://lmstudio.ai/lmstudio/wikipedia" or GitHub repo URL
    val version: String = "1.0.0",
    val hasToolsProvider: Boolean = true,
    val hasPromptPreprocessor: Boolean = false,
    val promptPreprocessorHook: String = "", // Injected into system/user prompt context when plugin is active
    val configJson: String = "{}", // User-editable plugin parameters (e.g. language, max_results, default_style)
    val toolNamesCsv: String = "", // Comma-separated tool names registered by this plugin
    val rawManifestJson: String = "{}",
    val isEnabled: Boolean = true,
    val clonedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chatterbox_tts_configs")
data class ChatterboxTtsConfigEntity(
    @PrimaryKey val id: Long = 1L,
    val baseUrl: String = "http://100.72.60.80:8810",
    val dialect: String = "chatterbox_native", // "chatterbox_native", "openai_compatible", "flat_chatterbox"
    val apiKey: String = "",
    val modelId: String = "chatterbox",
    val voiceId: String = "default",
    val exaggeration: Float = 0.5f,
    val cfgWeight: Float = 0.5f,
    val temperature: Float = 0.8f,
    val speed: Float = 1.0f,
    val seed: Int = -1, // -1 = random seed; >= 0 = deterministic generation
    val responseFormat: String = "wav", // "wav", "opus", "mp3"
    val autoSpeakAssistant: Boolean = false,
    val stripCodeAndMarkdown: Boolean = true,
    val chunkLongResponses: Boolean = true,
    val maxChunkChars: Int = 320,
    val lastLatencyMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

