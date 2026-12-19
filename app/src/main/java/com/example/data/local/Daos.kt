package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerProfileDao {
    @Query("SELECT * FROM server_profiles ORDER BY isActive DESC, id ASC")
    fun observeServers(): Flow<List<ServerProfileEntity>>

    @Query("SELECT * FROM server_profiles")
    suspend fun getAllServersOnce(): List<ServerProfileEntity>

    @Query("SELECT * FROM server_profiles WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveServer(): ServerProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertServer(server: ServerProfileEntity): Long

    @Update
    suspend fun updateServer(server: ServerProfileEntity)

    @Query("UPDATE server_profiles SET isActive = CASE WHEN id = :serverId THEN 1 ELSE 0 END")
    suspend fun setActiveServer(serverId: Long)

    @Query("DELETE FROM server_profiles WHERE id = :serverId")
    suspend fun deleteServer(serverId: Long)
}

@Dao
interface WorkflowPresetDao {
    @Query("SELECT * FROM workflow_presets ORDER BY isBuiltIn ASC, updatedAt DESC")
    fun observeWorkflows(): Flow<List<WorkflowPresetEntity>>

    @Query("SELECT * FROM workflow_presets")
    suspend fun getAllWorkflowsOnce(): List<WorkflowPresetEntity>

    @Query("SELECT * FROM workflow_presets WHERE id = :id LIMIT 1")
    suspend fun getWorkflowById(id: Long): WorkflowPresetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkflow(workflow: WorkflowPresetEntity): Long

    @Update
    suspend fun updateWorkflow(workflow: WorkflowPresetEntity)

    @Query("DELETE FROM workflow_presets WHERE id = :id")
    suspend fun deleteWorkflow(id: Long)
}

@Dao
interface GalleryMediaDao {
    @Query("SELECT * FROM gallery_media WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun observeMedia(): Flow<List<GalleryMediaEntity>>

    @Query("SELECT * FROM gallery_media ORDER BY id ASC")
    suspend fun getAllMediaOnce(): List<GalleryMediaEntity>

    @Query("SELECT * FROM gallery_media WHERE promptId = :promptId AND fileName = :fileName LIMIT 1")
    suspend fun getMediaByPromptAndFile(promptId: String, fileName: String): GalleryMediaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedia(media: GalleryMediaEntity): Long

    @Query("UPDATE gallery_media SET isDeleted = 1 WHERE id = :id")
    suspend fun softDelete(id: Long)

    @Query("UPDATE gallery_media SET isDeleted = 0 WHERE id = :id")
    suspend fun restoreMedia(id: Long)

    @Query("DELETE FROM gallery_media WHERE id = :id")
    suspend fun hardDelete(id: Long)
}

@Dao
interface LmLinkDao {
    @Query("SELECT * FROM lm_link_nodes ORDER BY isActive DESC, id ASC")
    fun observeLmNodes(): Flow<List<LmLinkNodeEntity>>

    @Query("SELECT * FROM lm_link_nodes")
    suspend fun getAllLmNodesOnce(): List<LmLinkNodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLmNode(node: LmLinkNodeEntity): Long

    @Update
    suspend fun updateLmNode(node: LmLinkNodeEntity)

    @Query("UPDATE lm_link_nodes SET systemPrompt = :systemPrompt, temperature = :temperature, maxTokens = :maxTokens, topP = :topP WHERE id = :nodeId")
    suspend fun updateLmNodeTuning(
        nodeId: Long,
        systemPrompt: String,
        temperature: Float,
        maxTokens: Int,
        topP: Float
    )

    @Query("UPDATE lm_link_nodes SET preferredModelId = :preferredModelId, lastLatencyMs = :lastLatencyMs, lastConnectedAt = :lastConnectedAt WHERE id = :nodeId")
    suspend fun updateLmNodeSyncMetadata(
        nodeId: Long,
        preferredModelId: String,
        lastLatencyMs: Long,
        lastConnectedAt: Long
    )

    @Query("UPDATE lm_link_nodes SET preferredModelId = :preferredModelId WHERE id = :nodeId")
    suspend fun updateLmNodePreferredModel(nodeId: Long, preferredModelId: String)

    @Query("UPDATE lm_link_nodes SET isActive = CASE WHEN id = :nodeId THEN 1 ELSE 0 END")
    suspend fun setActiveLmNode(nodeId: Long)

    @Query("DELETE FROM lm_link_nodes WHERE id = :nodeId")
    suspend fun deleteLmNode(nodeId: Long)

    @Query("SELECT * FROM llm_chat_sessions ORDER BY updatedAt DESC")
    fun observeChatSessions(): Flow<List<LlmChatSessionEntity>>

    @Query("SELECT * FROM llm_chat_sessions ORDER BY updatedAt DESC")
    suspend fun getAllChatSessionsOnce(): List<LlmChatSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatSession(session: LlmChatSessionEntity): Long

    @Update
    suspend fun updateChatSession(session: LlmChatSessionEntity)

    @Query("DELETE FROM llm_chat_sessions WHERE id = :sessionId")
    suspend fun deleteChatSession(sessionId: Long)

    @Query("SELECT * FROM llm_chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
    fun observeMessagesForSession(sessionId: Long): Flow<List<LlmChatMessageEntity>>

    @Query("SELECT * FROM llm_chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
    suspend fun getMessagesForSessionOnce(sessionId: Long): List<LlmChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: LlmChatMessageEntity): Long

    @Update
    suspend fun updateMessage(message: LlmChatMessageEntity)

    @Query("DELETE FROM llm_chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: Long)

    @Query("DELETE FROM llm_chat_messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: Long)

    @Query("SELECT * FROM llm_tools ORDER BY isBuiltIn DESC, name ASC")
    fun observeTools(): Flow<List<LlmToolEntity>>

    @Query("SELECT * FROM llm_tools ORDER BY isBuiltIn DESC, name ASC")
    suspend fun getAllToolsOnce(): List<LlmToolEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTool(tool: LlmToolEntity): Long

    @Update
    suspend fun updateTool(tool: LlmToolEntity)

    @Query("UPDATE llm_tools SET isEnabled = :enabled WHERE id = :toolId")
    suspend fun setToolEnabled(toolId: Long, enabled: Boolean)

    @Query("DELETE FROM llm_tools WHERE id = :toolId AND isBuiltIn = 0")
    suspend fun deleteCustomTool(toolId: Long)

    @Query("DELETE FROM llm_tools WHERE pluginSlug = :slug")
    suspend fun deleteToolsByPluginSlug(slug: String)

    @Query("UPDATE llm_tools SET isEnabled = :enabled WHERE pluginSlug = :slug")
    suspend fun setToolsEnabledByPluginSlug(slug: String, enabled: Boolean)

    @Query("SELECT * FROM llm_hub_plugins ORDER BY clonedAt DESC, id DESC")
    fun observeHubPlugins(): Flow<List<LlmHubPluginEntity>>

    @Query("SELECT * FROM llm_hub_plugins ORDER BY clonedAt DESC, id DESC")
    suspend fun getAllHubPluginsOnce(): List<LlmHubPluginEntity>

    @Query("SELECT * FROM llm_hub_plugins WHERE slug = :slug LIMIT 1")
    suspend fun getHubPluginBySlug(slug: String): LlmHubPluginEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHubPlugin(plugin: LlmHubPluginEntity): Long

    @Update
    suspend fun updateHubPlugin(plugin: LlmHubPluginEntity)

    @Query("UPDATE llm_hub_plugins SET isEnabled = :enabled WHERE id = :pluginId")
    suspend fun setHubPluginEnabled(pluginId: Long, enabled: Boolean)

    @Query("DELETE FROM llm_hub_plugins WHERE id = :pluginId")
    suspend fun deleteHubPlugin(pluginId: Long)

    @Query("SELECT * FROM chatterbox_tts_configs WHERE id = 1 LIMIT 1")
    fun observeChatterboxConfig(): Flow<ChatterboxTtsConfigEntity?>

    @Query("SELECT * FROM chatterbox_tts_configs WHERE id = 1 LIMIT 1")
    suspend fun getChatterboxConfigOnce(): ChatterboxTtsConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatterboxConfig(config: ChatterboxTtsConfigEntity): Long

    @Query("DELETE FROM llm_tools WHERE name = :toolName")
    suspend fun deleteToolByName(toolName: String)
}


