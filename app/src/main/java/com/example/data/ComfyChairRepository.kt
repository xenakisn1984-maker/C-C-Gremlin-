package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.data.local.AppPreferences
import com.example.data.local.ChatterboxTtsConfigEntity
import com.example.data.local.ComfyChairDatabase
import com.example.data.local.GalleryMediaEntity
import com.example.data.local.LlmChatMessageEntity
import com.example.data.local.LlmChatSessionEntity
import com.example.data.local.LlmHubPluginEntity
import com.example.data.local.LlmToolEntity
import com.example.data.local.LmLinkNodeEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.WorkflowPresetEntity
import com.example.data.remote.ChatterboxServerProbeResult
import com.example.data.remote.ChatterboxSynthesisResult
import com.example.data.remote.ChatterboxTtsClient
import com.example.data.remote.ComfyUiApiClient
import com.example.data.remote.ComfyWsEvent
import com.example.data.remote.GeneratedOutputFile
import com.example.data.remote.LlmStreamUpdate
import com.example.data.remote.LmStudioApiClient
import com.example.data.remote.LmStudioModelInfo
import com.example.data.remote.QueueState
import com.example.data.remote.ServerCapabilities
import com.example.data.remote.SystemStats
import com.example.domain.ChangeRequestArtifact
import com.example.domain.ChangeRequestEngine
import com.example.domain.ClonedHubPluginBundle
import com.example.domain.LlmToolEngine
import com.example.domain.LmHubPluginCatalog
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID

class ComfyChairRepository(
    private val context: Context,
    private val db: ComfyChairDatabase,
    private val prefsRepo: UserPreferencesRepository,
    private val api: ComfyUiApiClient,
    private val lmApi: LmStudioApiClient = LmStudioApiClient(),
    private val chatterboxClient: ChatterboxTtsClient = ChatterboxTtsClient(context)
) {
    val serversFlow: Flow<List<ServerProfileEntity>> = db.serverProfileDao().observeServers()
    val workflowsFlow: Flow<List<WorkflowPresetEntity>> = db.workflowPresetDao().observeWorkflows()
    val galleryFlow: Flow<List<GalleryMediaEntity>> = db.galleryMediaDao().observeMedia()
    val preferencesFlow: Flow<AppPreferences> = prefsRepo.preferencesFlow

    // LM Link, LLM Chat, Tool Registry, Cloned LM Studio Hub Plugins & Chatterbox TTS Flows
    val lmNodesFlow: Flow<List<LmLinkNodeEntity>> = db.lmLinkDao().observeLmNodes()
    val chatSessionsFlow: Flow<List<LlmChatSessionEntity>> = db.lmLinkDao().observeChatSessions()
    val llmToolsFlow: Flow<List<LlmToolEntity>> = db.lmLinkDao().observeTools()
    val hubPluginsFlow: Flow<List<LlmHubPluginEntity>> = db.lmLinkDao().observeHubPlugins()
    val chatterboxConfigFlow: Flow<ChatterboxTtsConfigEntity?> = db.lmLinkDao().observeChatterboxConfig()

    fun observeChatMessages(sessionId: Long): Flow<List<LlmChatMessageEntity>> =
        db.lmLinkDao().observeMessagesForSession(sessionId)

    suspend fun ensureClientId(): String = prefsRepo.ensureClientId()
    suspend fun setOnboardingCompleted(completed: Boolean) = prefsRepo.setOnboardingCompleted(completed)
    suspend fun setThemePreference(theme: ThemePreference) = prefsRepo.setThemePreference(theme)
    suspend fun setDynamicColor(enabled: Boolean) = prefsRepo.setDynamicColor(enabled)
    suspend fun setCacheMediaOffline(enabled: Boolean) = prefsRepo.setCacheMediaOffline(enabled)
    suspend fun setChatTuningPreferences(
        systemPrompt: String,
        temperature: Float,
        maxTokens: Int,
        topP: Float
    ) = prefsRepo.setChatTuning(systemPrompt, temperature, maxTokens, topP)

    suspend fun setSavedSystemPrompts(prompts: List<com.example.ui.components.CustomAiPersona>) =
        prefsRepo.setSavedSystemPrompts(prompts)

    private val serverPersistenceMutex = Mutex()
    private val workflowPersistenceMutex = Mutex()
    private val galleryPersistenceMutex = Mutex()
    private val lmNodePersistenceMutex = Mutex()

    data class StartupDeduplicationReport(
        val collapsedServers: Int = 0,
        val collapsedWorkflows: Int = 0,
        val collapsedGalleryItems: Int = 0,
        val collapsedLmNodes: Int = 0
    ) {
        val totalCollapsed: Int
            get() = collapsedServers + collapsedWorkflows + collapsedGalleryItems + collapsedLmNodes
    }

    /**
     * CR v4 E-2: Startup deduplication pass. Collapses pre-existing duplicate rows across
     * ServerProfileEntity, WorkflowPresetEntity, GalleryMediaEntity, and LmLinkNodeEntity,
     * preserving the oldest (lowest) ID and logging a clear summary.
     */
    suspend fun deduplicateExistingEntitiesOnStartup(): StartupDeduplicationReport = withContext(Dispatchers.IO) {
        var collapsedServers = 0
        var collapsedWorkflows = 0
        var collapsedGallery = 0
        var collapsedLmNodes = 0

        // 1. Deduplicate ComfyUI servers by normalized baseUrl (keep oldest ID, enforce single active)
        serverPersistenceMutex.withLock {
            val allServers = db.serverProfileDao().getAllServersOnce().sortedBy { it.id }
            val byKey = allServers.groupBy { normalizeServerUrlKey(it.baseUrl) }
            var activeServerIdToEnsure: Long? = null
            for ((_, group) in byKey) {
                if (group.size > 1) {
                    val keeper = group.first()
                    val anyActive = group.any { it.isActive }
                    if (anyActive && activeServerIdToEnsure == null) {
                        activeServerIdToEnsure = keeper.id
                    }
                    group.drop(1).forEach { dup ->
                        db.serverProfileDao().deleteServer(dup.id)
                        collapsedServers++
                    }
                } else if (group.first().isActive && activeServerIdToEnsure == null) {
                    activeServerIdToEnsure = group.first().id
                }
            }
            // Also guarantee at most ONE active server even if distinct URLs both had isActive=true
            val remaining = db.serverProfileDao().getAllServersOnce().sortedBy { it.id }
            val activeServers = remaining.filter { it.isActive }
            if (activeServers.size > 1) {
                db.serverProfileDao().setActiveServer(activeServerIdToEnsure ?: activeServers.first().id)
            } else if (activeServerIdToEnsure != null && activeServers.isEmpty()) {
                db.serverProfileDao().setActiveServer(activeServerIdToEnsure)
            }
        }

        // 2. Deduplicate workflows by natural key (name + category, case-insensitive; keep oldest ID)
        workflowPersistenceMutex.withLock {
            val allWorkflows = db.workflowPresetDao().getAllWorkflowsOnce().sortedBy { it.id }
            val byKey = allWorkflows.groupBy { normalizeWorkflowKey(it.name, it.category) }
            for ((_, group) in byKey) {
                if (group.size > 1) {
                    group.drop(1).forEach { dup ->
                        db.workflowPresetDao().deleteWorkflow(dup.id)
                        collapsedWorkflows++
                    }
                }
            }
        }

        // 3. Deduplicate gallery media by natural key (promptId + fileName, or fileName + subfolder when promptId blank)
        galleryPersistenceMutex.withLock {
            val allMedia = db.galleryMediaDao().getAllMediaOnce().sortedBy { it.id }
            val byKey = allMedia.groupBy { normalizeGalleryKey(it.promptId, it.fileName, it.remoteSubfolder) }
            for ((_, group) in byKey) {
                if (group.size > 1) {
                    group.drop(1).forEach { dup ->
                        db.galleryMediaDao().hardDelete(dup.id)
                        collapsedGallery++
                    }
                }
            }
        }

        // 4. Deduplicate LM Link nodes by normalized baseUrl (keep oldest ID, enforce single active)
        lmNodePersistenceMutex.withLock {
            val allNodes = db.lmLinkDao().getAllLmNodesOnce().sortedBy { it.id }
            val byKey = allNodes.groupBy { normalizeLmNodeUrlKey(it.baseUrl) }
            var activeNodeId: Long? = null
            for ((_, group) in byKey) {
                if (group.size > 1) {
                    val keeper = group.first()
                    if (group.any { it.isActive } && activeNodeId == null) {
                        activeNodeId = keeper.id
                    }
                    group.drop(1).forEach { dup ->
                        db.lmLinkDao().deleteLmNode(dup.id)
                        collapsedLmNodes++
                    }
                } else if (group.first().isActive && activeNodeId == null) {
                    activeNodeId = group.first().id
                }
            }
            val remainingNodes = db.lmLinkDao().getAllLmNodesOnce().sortedBy { it.id }
            val activeNodes = remainingNodes.filter { it.isActive }
            if (activeNodes.size > 1) {
                db.lmLinkDao().setActiveLmNode(activeNodeId ?: activeNodes.first().id)
            }
        }

        val report = StartupDeduplicationReport(
            collapsedServers = collapsedServers,
            collapsedWorkflows = collapsedWorkflows,
            collapsedGalleryItems = collapsedGallery,
            collapsedLmNodes = collapsedLmNodes
        )
        if (report.totalCollapsed > 0) {
            Log.i(
                "ComfyChairPersistence",
                "Startup deduplication collapsed ${report.totalCollapsed} duplicate rows " +
                    "(servers=${report.collapsedServers}, workflows=${report.collapsedWorkflows}, " +
                    "gallery=${report.collapsedGalleryItems}, lmNodes=${report.collapsedLmNodes})"
            )
        }
        report
    }

    private fun normalizeServerUrlKey(rawUrl: String): String {
        val normalized = runCatching { ComfyUiApiClient.normalizeBaseUrl(rawUrl) }
            .getOrDefault(rawUrl.trim())
        return normalized.trim().trimEnd('/').lowercase(Locale.US)
    }

    private fun normalizeLmNodeUrlKey(rawUrl: String): String {
        val normalized = runCatching { LmStudioApiClient.normalizeBaseUrl(rawUrl) }
            .getOrDefault(rawUrl.trim())
        return normalized.trim().trimEnd('/').lowercase(Locale.US)
    }

    private fun normalizeWorkflowKey(name: String, category: String): String {
        return "${name.trim().lowercase(Locale.US)}|${category.trim().uppercase(Locale.US)}"
    }

    private fun normalizeGalleryKey(promptId: String, fileName: String, subfolder: String): String {
        val cleanFile = fileName.trim().lowercase(Locale.US)
        return if (promptId.isNotBlank()) {
            "prompt:${promptId.trim().lowercase(Locale.US)}|$cleanFile"
        } else {
            "file:${subfolder.trim().lowercase(Locale.US)}|$cleanFile"
        }
    }

    suspend fun ensureStarterWorkflows() = withContext(Dispatchers.IO) {
        workflowPersistenceMutex.withLock {
            val existing = db.workflowPresetDao().getAllWorkflowsOnce()
            val existingKeys = existing.map { normalizeWorkflowKey(it.name, it.category) }.toSet()
            val defaults = com.example.data.local.StarterWorkflows.defaultPresets()
            if (existing.isEmpty()) {
                defaults.forEach { preset ->
                    val key = normalizeWorkflowKey(preset.name, preset.category)
                    if (key !in existingKeys) {
                        db.workflowPresetDao().insertWorkflow(preset)
                    }
                }
            } else {
                // Backfill newly introduced Anima & MOSS-Image split-component presets on existing installs
                defaults.filter {
                    it.name == "Anima 2B Studio (UNET + Qwen)" || it.name == "MOSS-Image DiT Studio"
                }.forEach { preset ->
                    val key = normalizeWorkflowKey(preset.name, preset.category)
                    if (key !in existingKeys) {
                        db.workflowPresetDao().insertWorkflow(preset)
                    }
                }
            }
        }
    }

    suspend fun ensureBuiltInTools() = withContext(Dispatchers.IO) {
        // Purge removed legacy Kokoro TTS tools if present from prior installs
        db.lmLinkDao().deleteToolByName("speak_with_kokoro_tts")
        db.lmLinkDao().deleteToolByName("narrate_with_kokoro_tts")
        val existingByName = db.lmLinkDao().getAllToolsOnce().associateBy { it.name.lowercase() }
        LlmToolEngine.defaultBuiltInTools().forEach { builtIn ->
            val current = existingByName[builtIn.name.lowercase()]
            if (current == null) {
                db.lmLinkDao().insertTool(builtIn)
            } else {
                db.lmLinkDao().updateTool(
                    current.copy(
                        displayName = builtIn.displayName,
                        description = builtIn.description,
                        parametersSchemaJson = builtIn.parametersSchemaJson,
                        executionType = builtIn.executionType,
                        httpMethod = builtIn.httpMethod,
                        endpointOrTemplate = builtIn.endpointOrTemplate,
                        headersJson = builtIn.headersJson,
                        pluginSlug = builtIn.pluginSlug,
                        isBuiltIn = builtIn.isBuiltIn
                    )
                )
            }
        }
    }

    fun invalidateSamplerCache() = api.invalidateSamplerCache()

    fun getLastDiscardedSamplers(): List<String> = api.getLastDiscardedSamplers()

    suspend fun pingComfyHeartbeat(server: ServerProfileEntity): Result<SystemStats> =
        api.pingSystemStatsHeartbeat(server)

    suspend fun fetchExtendedModelInventory(server: ServerProfileEntity): Map<String, List<String>> =
        api.fetchExtendedModelInventory(server)

    fun executeProjectFile(action: String, path: String): String =
        com.example.domain.ProjectFileToolEngine.execute(context.assets, action, path)

    suspend fun fetchLiveSamplers(
        server: ServerProfileEntity,
        forceRefresh: Boolean = false
    ): Result<List<String>> = api.fetchLiveSamplers(server, forceRefresh)

    suspend fun fetchLiveCheckpointsForLoader(server: ServerProfileEntity): Result<List<String>> =
        api.fetchLiveCheckpointsForLoader(server)

    suspend fun fetchLiveLorasForLoader(server: ServerProfileEntity): Result<List<String>> =
        api.fetchLiveLorasForLoader(server)

    suspend fun executeScopedComfyApi(
        server: ServerProfileEntity,
        method: String,
        rawPath: String,
        bodyJsonString: String?
    ): String = api.executeScopedComfyApi(server, method, rawPath, bodyJsonString)

    suspend fun executeWikipediaSearch(query: String): Result<String> =
        lmApi.executeWikipediaSearch(query)

    suspend fun executeWebSearchInstant(query: String): Result<String> =
        lmApi.executeWebSearchInstant(query)

    fun executeSubmitChange(args: JSONObject): String =
        ChangeRequestEngine.submitChange(context, context.assets, args)

    fun listChangeRequests(): List<ChangeRequestArtifact> =
        ChangeRequestEngine.listChangeRequests(context)

    fun deleteChangeRequest(id: String): Boolean =
        ChangeRequestEngine.deleteChangeRequest(context, id)

    suspend fun ensureChatterboxConfig(): ChatterboxTtsConfigEntity = withContext(Dispatchers.IO) {
        val existing = db.lmLinkDao().getChatterboxConfigOnce()
        if (existing != null) {
            val sanitizedDialect = ChatterboxTtsClient.normalizeDialect(existing.dialect)
            val sanitizedUrl = ChatterboxTtsClient.normalizeBaseUrl(existing.baseUrl)
            val sanitizedChunkChars = existing.maxChunkChars.coerceIn(
                com.example.domain.ChatterboxTtsEngine.MIN_CHUNK_CHARS,
                com.example.domain.ChatterboxTtsEngine.MAX_CHUNK_CHARS
            )
            if (existing.dialect != sanitizedDialect ||
                existing.baseUrl != sanitizedUrl ||
                existing.maxChunkChars != sanitizedChunkChars
            ) {
                val updated = existing.copy(
                    dialect = sanitizedDialect,
                    baseUrl = sanitizedUrl,
                    maxChunkChars = sanitizedChunkChars
                )
                db.lmLinkDao().upsertChatterboxConfig(updated)
                updated
            } else {
                existing
            }
        } else {
            val defaultCfg = ChatterboxTtsConfigEntity()
            db.lmLinkDao().upsertChatterboxConfig(defaultCfg)
            defaultCfg
        }
    }

    suspend fun saveChatterboxConfig(config: ChatterboxTtsConfigEntity) = withContext(Dispatchers.IO) {
        val normalized = config.copy(
            id = 1L,
            baseUrl = ChatterboxTtsClient.normalizeBaseUrl(config.baseUrl),
            dialect = ChatterboxTtsClient.normalizeDialect(config.dialect),
            modelId = config.modelId.trim().ifBlank { "chatterbox" },
            voiceId = config.voiceId.trim().ifBlank { "default" },
            exaggeration = config.exaggeration.coerceIn(0.0f, 2.0f),
            cfgWeight = config.cfgWeight.coerceIn(0.0f, 1.0f),
            temperature = config.temperature.coerceIn(0.1f, 1.5f),
            speed = config.speed.coerceIn(0.5f, 2.0f),
            seed = config.seed.coerceAtLeast(-1),
            responseFormat = config.responseFormat.trim().lowercase(Locale.US)
                .takeIf { it in setOf("wav", "opus", "mp3", "flac") } ?: "wav",
            maxChunkChars = config.maxChunkChars.coerceIn(
                com.example.domain.ChatterboxTtsEngine.MIN_CHUNK_CHARS,
                com.example.domain.ChatterboxTtsEngine.MAX_CHUNK_CHARS
            ),
            updatedAt = System.currentTimeMillis()
        )
        db.lmLinkDao().upsertChatterboxConfig(normalized)
    }

    suspend fun probeChatterboxServer(
        config: ChatterboxTtsConfigEntity,
        activeNode: LmLinkNodeEntity?,
        allowDialectAutoDetect: Boolean = true
    ): Result<ChatterboxServerProbeResult> {
        val res = chatterboxClient.probeServerAndFetchVoices(
            config = config,
            activeLmNode = activeNode,
            allowDialectAutoDetect = allowDialectAutoDetect
        )
        res.onSuccess { probe ->
            val current = db.lmLinkDao().getChatterboxConfigOnce() ?: config
            val resolvedUrl = ChatterboxTtsClient.normalizeBaseUrl(
                probe.resolvedBaseUrl.ifBlank { config.baseUrl }
            )
            db.lmLinkDao().upsertChatterboxConfig(
                current.copy(
                    baseUrl = resolvedUrl,
                    dialect = probe.resolvedDialect,
                    lastLatencyMs = probe.latencyMs,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return res
    }

    suspend fun synthesizeChatterboxSpeech(
        rawText: String,
        config: ChatterboxTtsConfigEntity,
        activeNode: LmLinkNodeEntity? = null,
        overrideVoiceId: String? = null,
        overrideSpeed: Float? = null,
        overrideExaggeration: Float? = null,
        overrideCfgWeight: Float? = null,
        overrideTemperature: Float? = null,
        overrideSeed: Int? = null,
        onChunkProgress: ((Int, Int) -> Unit)? = null
    ): Result<ChatterboxSynthesisResult> = chatterboxClient.synthesizeSpeechToFile(
        rawText = rawText,
        config = config,
        activeLmNode = activeNode,
        overrideVoiceId = overrideVoiceId,
        overrideSpeed = overrideSpeed,
        overrideExaggeration = overrideExaggeration,
        overrideCfgWeight = overrideCfgWeight,
        overrideTemperature = overrideTemperature,
        overrideSeed = overrideSeed,
        onChunkProgress = onChunkProgress
    )

    suspend fun synthesizeChatterboxSingleChunk(
        chunkText: String,
        config: ChatterboxTtsConfigEntity,
        activeNode: LmLinkNodeEntity? = null,
        overrideVoiceId: String? = null,
        overrideSpeed: Float? = null,
        overrideExaggeration: Float? = null,
        overrideCfgWeight: Float? = null,
        overrideTemperature: Float? = null,
        overrideSeed: Int? = null
    ): Result<Pair<File, ByteArray>> = chatterboxClient.synthesizeSingleChunkToFile(
        chunkText = chunkText,
        config = config,
        activeLmNode = activeNode,
        overrideVoiceId = overrideVoiceId,
        overrideSpeed = overrideSpeed,
        overrideExaggeration = overrideExaggeration,
        overrideCfgWeight = overrideCfgWeight,
        overrideTemperature = overrideTemperature,
        overrideSeed = overrideSeed
    )

    fun writeChatterboxCachedAudio(bytes: ByteArray, voiceId: String, extension: String = "wav"): File =
        chatterboxClient.writeAudioBytesToCache(bytes, voiceId, extension)

    fun playChatterboxAudioFile(
        filePath: String,
        onCompletion: () -> Unit,
        onError: (String) -> Unit
    ) = chatterboxClient.playAudioFile(filePath, onCompletion, onError)

    fun stopChatterboxPlayback() = chatterboxClient.stopPlayback()

    fun clearChatterboxAudioCache(): Long = chatterboxClient.clearAudioCache()

    fun getChatterboxAudioCacheBytes(): Long = chatterboxClient.getAudioCacheSizeBytes()

    fun shutdownChatterboxTts() = chatterboxClient.shutdown()

    suspend fun ensureInitialChatSession(): Long = withContext(Dispatchers.IO) {
        val sessions = db.lmLinkDao().getAllChatSessionsOnce()
        if (sessions.isNotEmpty()) {
            sessions.first().id
        } else {
            db.lmLinkDao().insertChatSession(
                LlmChatSessionEntity(
                    title = "Studio Agent & Prompt Chat",
                    lastMessagePreview = "Ask your LM Studio model or invoke Studio tools..."
                )
            )
        }
    }

    // LLM Tool Registry & Custom Tool Management
    suspend fun saveLlmTool(tool: LlmToolEntity): Long = withContext(Dispatchers.IO) {
        val safeName = LlmToolEngine.sanitizeToolName(tool.name)
        val existingByName = db.lmLinkDao().getAllToolsOnce().firstOrNull {
            it.name.equals(safeName, ignoreCase = true)
        }
        val effectiveId = when {
            tool.id != 0L -> tool.id
            existingByName != null && !existingByName.isBuiltIn -> existingByName.id
            else -> 0L
        }
        db.lmLinkDao().insertTool(
            tool.copy(
                id = effectiveId,
                name = safeName,
                displayName = tool.displayName.ifBlank { safeName }
            )
        )
    }

    suspend fun setLlmToolEnabled(toolId: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        db.lmLinkDao().setToolEnabled(toolId, enabled)
    }

    suspend fun getAllLlmToolsOnce(): List<LlmToolEntity> = withContext(Dispatchers.IO) {
        db.lmLinkDao().getAllToolsOnce()
    }

    suspend fun deleteCustomLlmTool(toolId: Long) = withContext(Dispatchers.IO) {
        db.lmLinkDao().deleteCustomTool(toolId)
    }

    suspend fun executeHttpTool(tool: LlmToolEntity, argumentsJson: String): Result<String> =
        lmApi.executeHttpToolRequest(tool, argumentsJson)

    // LM Studio Hub Plugin Cloner & Registry Management
    suspend fun cloneAndInstallHubPlugin(
        rawHubInput: String,
        activeNode: LmLinkNodeEntity? = null
    ): Result<ClonedHubPluginBundle> = withContext(Dispatchers.IO) {
        val res = lmApi.cloneHubPluginFromRemote(rawHubInput, activeNode)
        res.map { bundle ->
            val existing = db.lmLinkDao().getHubPluginBySlug(bundle.plugin.slug)
            db.lmLinkDao().deleteToolsByPluginSlug(bundle.plugin.slug)
            val currentTools = db.lmLinkDao().getAllToolsOnce()
            val builtInByName = currentTools.filter { it.isBuiltIn }.associateBy { it.name.lowercase() }
            val customByName = currentTools.filter { !it.isBuiltIn }.associateBy { it.name.lowercase() }

            val savedTools = bundle.tools.map { tool ->
                val safeName = LlmToolEngine.sanitizeToolName(tool.name)
                val existingBuiltIn = builtInByName[safeName.lowercase()]
                if (existingBuiltIn != null) {
                    // Preserve built-in tool without creating a duplicate row with the same name
                    val desiredEnabled = existing?.isEnabled ?: true
                    db.lmLinkDao().setToolEnabled(existingBuiltIn.id, desiredEnabled)
                    existingBuiltIn.copy(isEnabled = desiredEnabled)
                } else {
                    val existingCustom = customByName[safeName.lowercase()]
                    val toInsert = tool.copy(
                        id = existingCustom?.id ?: 0L,
                        name = safeName,
                        displayName = tool.displayName.ifBlank { safeName },
                        pluginSlug = bundle.plugin.slug,
                        isEnabled = existing?.isEnabled ?: true
                    )
                    val toolId = db.lmLinkDao().insertTool(toInsert)
                    toInsert.copy(id = if (toInsert.id != 0L) toInsert.id else toolId)
                }
            }
            val pluginToSave = bundle.plugin.copy(
                id = existing?.id ?: 0L,
                isEnabled = existing?.isEnabled ?: true,
                toolNamesCsv = savedTools.joinToString(",") { it.name },
                clonedAt = System.currentTimeMillis()
            )
            val pluginId = db.lmLinkDao().insertHubPlugin(pluginToSave)
            val finalPlugin = pluginToSave.copy(id = if (pluginToSave.id != 0L) pluginToSave.id else pluginId)
            ClonedHubPluginBundle(plugin = finalPlugin, tools = savedTools)
        }
    }

    suspend fun toggleHubPluginEnabled(plugin: LlmHubPluginEntity, enabled: Boolean) =
        withContext(Dispatchers.IO) {
            db.lmLinkDao().setHubPluginEnabled(plugin.id, enabled)
            db.lmLinkDao().setToolsEnabledByPluginSlug(plugin.slug, enabled)
        }

    suspend fun updateHubPluginConfig(
        plugin: LlmHubPluginEntity,
        newConfigJson: String,
        newPromptHook: String
    ) = withContext(Dispatchers.IO) {
        db.lmLinkDao().updateHubPlugin(
            plugin.copy(
                configJson = newConfigJson,
                promptPreprocessorHook = newPromptHook
            )
        )
    }

    suspend fun uninstallHubPlugin(plugin: LlmHubPluginEntity) = withContext(Dispatchers.IO) {
        db.lmLinkDao().deleteToolsByPluginSlug(plugin.slug)
        db.lmLinkDao().deleteHubPlugin(plugin.id)
    }

    // LM Link Node Management (idempotent by normalized baseUrl)
    suspend fun saveLmNode(node: LmLinkNodeEntity): Long = withContext(Dispatchers.IO) {
        lmNodePersistenceMutex.withLock {
            val normalizedUrl = LmStudioApiClient.normalizeBaseUrl(node.baseUrl)
            val urlKey = normalizeLmNodeUrlKey(normalizedUrl)
            val allNodes = db.lmLinkDao().getAllLmNodesOnce().sortedBy { it.id }
            val existingById = if (node.id != 0L) allNodes.firstOrNull { it.id == node.id } else null
            val existingByUrl = allNodes.firstOrNull { normalizeLmNodeUrlKey(it.baseUrl) == urlKey }
            val existing = existingById ?: existingByUrl
            val resolvedId = when {
                node.id != 0L -> node.id
                existingByUrl != null -> existingByUrl.id
                else -> 0L
            }
            // Preserve existing customized systemPrompt & sampling if a node profile edit/re-save carries only defaults
            val preserveExistingTuning = existing != null &&
                node.systemPrompt == LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT &&
                existing.systemPrompt != LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT
            val normalized = node.copy(
                id = resolvedId,
                baseUrl = normalizedUrl,
                systemPrompt = if (preserveExistingTuning) existing!!.systemPrompt else node.systemPrompt,
                temperature = if (preserveExistingTuning) existing!!.temperature else node.temperature,
                maxTokens = if (preserveExistingTuning) existing!!.maxTokens else node.maxTokens,
                topP = if (preserveExistingTuning) existing!!.topP else node.topP
            )
            val insertedId = db.lmLinkDao().insertLmNode(normalized)
            val effectiveId = if (resolvedId == 0L) insertedId else resolvedId
            if (normalized.isActive) {
                db.lmLinkDao().setActiveLmNode(effectiveId)
            }
            effectiveId
        }
    }

    suspend fun updateLmNode(node: LmLinkNodeEntity) = withContext(Dispatchers.IO) {
        db.lmLinkDao().updateLmNode(node)
    }

    suspend fun updateLmNodeTuning(
        nodeId: Long,
        systemPrompt: String,
        temperature: Float,
        maxTokens: Int,
        topP: Float
    ) = withContext(Dispatchers.IO) {
        db.lmLinkDao().updateLmNodeTuning(
            nodeId = nodeId,
            systemPrompt = systemPrompt,
            temperature = temperature,
            maxTokens = maxTokens,
            topP = topP
        )
    }

    suspend fun updateLmNodePreferredModel(nodeId: Long, modelId: String) = withContext(Dispatchers.IO) {
        db.lmLinkDao().updateLmNodePreferredModel(nodeId, modelId)
    }

    suspend fun setActiveLmNode(id: Long) = withContext(Dispatchers.IO) {
        db.lmLinkDao().setActiveLmNode(id)
    }

    suspend fun deleteLmNode(id: Long) = withContext(Dispatchers.IO) {
        db.lmLinkDao().deleteLmNode(id)
    }

    suspend fun testAndSyncLmNode(node: LmLinkNodeEntity): Result<Pair<List<LmStudioModelInfo>, Long>> {
        val normalized = node.copy(baseUrl = LmStudioApiClient.normalizeBaseUrl(node.baseUrl))
        val res = lmApi.fetchModels(normalized)
        res.onSuccess { (models, latencyMs) ->
            if (normalized.id != 0L) {
                val chosenModel = when {
                    normalized.preferredModelId.isNotBlank() && models.any { it.id == normalized.preferredModelId } ->
                        normalized.preferredModelId
                    else -> models.firstOrNull { it.state.equals("loaded", ignoreCase = true) }?.id
                        ?: models.firstOrNull()?.id.orEmpty()
                }
                if (normalized.preferredModelId != chosenModel || normalized.lastConnectedAt == 0L) {
                    // Targeted metadata-only update so syncs NEVER clobber systemPrompt or sampling tuning
                    db.lmLinkDao().updateLmNodeSyncMetadata(
                        nodeId = normalized.id,
                        preferredModelId = chosenModel,
                        lastLatencyMs = latencyMs,
                        lastConnectedAt = if (normalized.lastConnectedAt == 0L) System.currentTimeMillis() else normalized.lastConnectedAt
                    )
                }
            }
        }
        return res
    }

    suspend fun loadLmModel(node: LmLinkNodeEntity, modelId: String): Result<Unit> =
        lmApi.loadModel(node, modelId)

    suspend fun unloadLmModel(node: LmLinkNodeEntity, modelId: String): Result<Unit> =
        lmApi.unloadModel(node, modelId)

    // Chat Sessions & Messages
    suspend fun createChatSession(title: String, nodeId: Long?, modelId: String): Long =
        withContext(Dispatchers.IO) {
            db.lmLinkDao().insertChatSession(
                LlmChatSessionEntity(
                    title = title.ifBlank { "New LM Link Chat" },
                    nodeId = nodeId,
                    modelId = modelId
                )
            )
        }

    suspend fun updateChatSession(session: LlmChatSessionEntity) = withContext(Dispatchers.IO) {
        db.lmLinkDao().updateChatSession(session)
    }

    suspend fun deleteChatSession(sessionId: Long) = withContext(Dispatchers.IO) {
        db.lmLinkDao().deleteMessagesForSession(sessionId)
        db.lmLinkDao().deleteChatSession(sessionId)
    }

    suspend fun clearChatSessionMessages(sessionId: Long) = withContext(Dispatchers.IO) {
        db.lmLinkDao().deleteMessagesForSession(sessionId)
    }

    suspend fun insertChatMessage(message: LlmChatMessageEntity): Long = withContext(Dispatchers.IO) {
        db.lmLinkDao().insertMessage(message)
    }

    suspend fun updateChatMessage(message: LlmChatMessageEntity) = withContext(Dispatchers.IO) {
        db.lmLinkDao().updateMessage(message)
    }

    suspend fun deleteChatMessage(messageId: Long) = withContext(Dispatchers.IO) {
        db.lmLinkDao().deleteMessage(messageId)
    }

    suspend fun getMessagesForSessionOnce(sessionId: Long): List<LlmChatMessageEntity> =
        withContext(Dispatchers.IO) {
            db.lmLinkDao().getMessagesForSessionOnce(sessionId)
        }

    suspend fun encodeUriToBase64Jpeg(uriStr: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(uriStr)
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching null
            val maxDim = 1024
            val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    suspend fun streamLmChat(
        node: LmLinkNodeEntity,
        modelId: String,
        history: List<LlmChatMessageEntity>,
        enabledTools: List<LlmToolEntity> = emptyList(),
        activePluginHooks: List<String> = emptyList(),
        onUpdate: suspend (LlmStreamUpdate) -> Unit
    ): Result<LlmStreamUpdate> {
        val base64Map = mutableMapOf<Long, String>()
        for (msg in history) {
            val attached = msg.attachedImagePath
            if (!attached.isNullOrBlank() && msg.role == "user") {
                val b64 = encodeUriToBase64Jpeg(attached)
                if (b64 != null) {
                    base64Map[msg.id] = b64
                }
            }
        }
        return lmApi.streamChatCompletion(
            node = node,
            modelId = modelId,
            history = history,
            enabledTools = enabledTools,
            activePluginHooks = activePluginHooks,
            imageBase64ByMessageId = base64Map,
            onUpdate = onUpdate
        )
    }

    // ComfyUI Server Management (CR v4 E-2: mutex-guarded, idempotent by normalized baseUrl)
    suspend fun saveServer(server: ServerProfileEntity): Long = withContext(Dispatchers.IO) {
        serverPersistenceMutex.withLock {
            val normalizedUrl = runCatching { ComfyUiApiClient.normalizeBaseUrl(server.baseUrl) }
                .getOrDefault(server.baseUrl.trim())
            val urlKey = normalizeServerUrlKey(normalizedUrl)
            val existingByUrl = db.serverProfileDao().getAllServersOnce()
                .sortedBy { it.id }
                .firstOrNull { normalizeServerUrlKey(it.baseUrl) == urlKey }
            val resolvedId = when {
                server.id != 0L -> server.id
                existingByUrl != null -> existingByUrl.id
                else -> 0L
            }
            val normalized = server.copy(
                id = resolvedId,
                baseUrl = normalizedUrl
            )
            val insertedId = db.serverProfileDao().insertServer(normalized)
            val effectiveId = if (resolvedId == 0L) insertedId else resolvedId
            if (normalized.isActive) {
                db.serverProfileDao().setActiveServer(effectiveId)
            }
            effectiveId
        }
    }

    suspend fun setActiveServer(id: Long) = db.serverProfileDao().setActiveServer(id)
    suspend fun deleteServer(id: Long) = db.serverProfileDao().deleteServer(id)

    suspend fun testAndSyncServer(server: ServerProfileEntity): Result<Pair<SystemStats, ServerCapabilities>> {
        val normalizedUrl = runCatching { ComfyUiApiClient.normalizeBaseUrl(server.baseUrl) }
            .getOrDefault(server.baseUrl.trim())
        val normalizedServer = server.copy(baseUrl = normalizedUrl)
        val statsResult = api.fetchSystemStats(normalizedServer)
        if (statsResult.isFailure) {
            return Result.failure(statsResult.exceptionOrNull() ?: Exception("Connection failed"))
        }
        val stats = statsResult.getOrThrow()
        val firstGpu = stats.devices.firstOrNull()
        if (normalizedServer.id != 0L) {
            val resolvedGpuName = firstGpu?.name.orEmpty()
            val resolvedVramTotal = firstGpu?.vramTotalMb ?: 0
            if (normalizedServer.gpuName != resolvedGpuName ||
                normalizedServer.vramTotalMb != resolvedVramTotal ||
                normalizedServer.comfyVersion != stats.comfyuiVersion ||
                normalizedServer.lastConnectedAt == 0L
            ) {
                db.serverProfileDao().updateServer(
                    normalizedServer.copy(
                        lastConnectedAt = if (normalizedServer.lastConnectedAt == 0L) System.currentTimeMillis() else normalizedServer.lastConnectedAt,
                        gpuName = resolvedGpuName,
                        vramTotalMb = resolvedVramTotal,
                        vramFreeMb = firstGpu?.vramFreeMb ?: 0,
                        comfyVersion = stats.comfyuiVersion
                    )
                )
            }
        }
        val caps = api.fetchServerCapabilities(normalizedServer).getOrElse { ServerCapabilities() }
        return Result.success(stats to caps)
    }

    suspend fun probeAndDetectComfyServer(
        extraHosts: List<String> = emptyList(),
        trustSelfSigned: Boolean = false
    ): Result<Pair<String, SystemStats>> {
        val candidates = ComfyUiApiClient.buildCandidateUrls(extraHosts)
        return api.probeCandidateUrls(candidates, trustSelfSigned)
    }

    suspend fun probeAndDetectLmNode(
        extraHosts: List<String> = emptyList(),
        apiKey: String = ""
    ): Result<Triple<String, List<LmStudioModelInfo>, Long>> {
        val candidates = LmStudioApiClient.buildCandidateUrls(extraHosts)
        return lmApi.probeCandidateNodes(candidates, apiKey)
    }

    suspend fun fetchQueue(server: ServerProfileEntity): Result<QueueState> = api.fetchQueue(server)
    suspend fun deleteQueueItems(server: ServerProfileEntity, ids: List<String>): Result<Unit> =
        api.deleteQueueItems(server, ids)
    suspend fun clearQueue(server: ServerProfileEntity): Result<Unit> = api.clearQueue(server)
    suspend fun interrupt(server: ServerProfileEntity): Result<Unit> = api.interrupt(server)

    suspend fun uploadImageBytes(server: ServerProfileEntity, bytes: ByteArray, fileName: String): Result<String> =
        api.uploadImage(server, bytes, fileName, overwrite = true)

    suspend fun ensureInitImageInInput(server: ServerProfileEntity, fileName: String): String =
        api.ensureInitImageInInput(server, fileName)

    suspend fun readUriBytes(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
    }

    suspend fun queuePrompt(server: ServerProfileEntity, clientId: String, workflowJson: String): Result<String> =
        api.queuePrompt(server, clientId, workflowJson)

    suspend fun fetchHistoryOutputs(server: ServerProfileEntity, promptId: String): Result<List<GeneratedOutputFile>> =
        api.fetchHistoryOutputs(server, promptId)

    suspend fun cacheOutputToGallery(
        server: ServerProfileEntity,
        file: GeneratedOutputFile,
        promptId: String,
        promptText: String,
        negativePrompt: String,
        modelName: String,
        width: Int,
        height: Int,
        seed: Long,
        steps: Int,
        cfg: Float,
        sampler: String,
        scheduler: String,
        workflowJson: String
    ): GalleryMediaEntity? = withContext(Dispatchers.IO) {
        // CR v4 E-2: Mutex-guarded idempotent check+insert prevents concurrent WS Executed & Executing(null) double-saves
        galleryPersistenceMutex.withLock {
            val targetKey = normalizeGalleryKey(promptId, file.filename, file.subfolder)
            val existing = if (promptId.isNotBlank()) {
                db.galleryMediaDao().getMediaByPromptAndFile(promptId, file.filename)
            } else {
                db.galleryMediaDao().getAllMediaOnce().firstOrNull {
                    normalizeGalleryKey(it.promptId, it.fileName, it.remoteSubfolder) == targetKey
                }
            }
            if (existing != null) return@withLock existing

            val bytes = api.downloadMediaBytes(server, file).getOrNull() ?: return@withLock null
            val galleryDir = File(context.filesDir, "gallery").apply { mkdirs() }
            val safeName = "${System.currentTimeMillis()}_${file.filename.replace("/", "_")}"
            val outFile = File(galleryDir, safeName)
            outFile.writeBytes(bytes)

            val entity = GalleryMediaEntity(
                promptId = promptId,
                fileName = file.filename,
                localFilePath = outFile.absolutePath,
                remoteSubfolder = file.subfolder,
                mediaType = if (file.isVideo) "VIDEO" else "IMAGE",
                promptText = promptText,
                negativePrompt = negativePrompt,
                modelName = modelName,
                width = width,
                height = height,
                seed = seed,
                steps = steps,
                cfg = cfg,
                sampler = sampler,
                scheduler = scheduler,
                serverName = server.name,
                workflowJson = workflowJson
            )
            val id = db.galleryMediaDao().insertMedia(entity)
            entity.copy(id = id)
        }
    }

    suspend fun softDeleteMedia(id: Long) = db.galleryMediaDao().softDelete(id)
    suspend fun restoreMedia(id: Long) = db.galleryMediaDao().restoreMedia(id)

    /**
     * CR v4 E-2: Idempotent workflow save — reuses existing ID when saving the same
     * (name, category) natural key with id == 0L so repeated saves never create duplicates.
     */
    suspend fun saveWorkflow(workflow: WorkflowPresetEntity): Long = withContext(Dispatchers.IO) {
        workflowPersistenceMutex.withLock {
            val key = normalizeWorkflowKey(workflow.name, workflow.category)
            val existingMatch = if (workflow.id == 0L) {
                db.workflowPresetDao().getAllWorkflowsOnce()
                    .sortedBy { it.id }
                    .firstOrNull { normalizeWorkflowKey(it.name, it.category) == key }
            } else {
                null
            }
            val resolvedId = if (workflow.id != 0L) workflow.id else (existingMatch?.id ?: 0L)
            val toSave = workflow.copy(
                id = resolvedId,
                updatedAt = System.currentTimeMillis()
            )
            val insertedId = db.workflowPresetDao().insertWorkflow(toSave)
            if (resolvedId == 0L) insertedId else resolvedId
        }
    }

    suspend fun deleteWorkflow(id: Long) = db.workflowPresetDao().deleteWorkflow(id)

    fun openWebSocket(
        server: ServerProfileEntity,
        clientId: String,
        onEvent: (ComfyWsEvent) -> Unit
    ): WebSocket? = api.openWebSocket(server, clientId, onEvent)

    suspend fun exportFullBackupJson(): String = withContext(Dispatchers.IO) {
        val servers = db.serverProfileDao().getAllServersOnce()
        val workflows = db.workflowPresetDao().getAllWorkflowsOnce().filter { !it.isBuiltIn }
        val lmNodes = db.lmLinkDao().getAllLmNodesOnce()
        val customTools = db.lmLinkDao().getAllToolsOnce().filter { !it.isBuiltIn }
        val hubPlugins = db.lmLinkDao().getAllHubPluginsOnce()
        val root = JSONObject()
        root.put("app", "ComfyChair")
        root.put("version", 4)
        root.put("exportedAt", System.currentTimeMillis())

        val serversArr = JSONArray()
        servers.forEach { s ->
            serversArr.put(
                JSONObject()
                    .put("name", s.name)
                    .put("baseUrl", s.baseUrl)
                    .put("authType", s.authType)
                    .put("username", s.username)
                    .put("trustSelfSigned", s.trustSelfSigned)
                    .put("isActive", s.isActive)
            )
        }
        root.put("servers", serversArr)

        val wfArr = JSONArray()
        workflows.forEach { w ->
            wfArr.put(
                JSONObject()
                    .put("name", w.name)
                    .put("category", w.category)
                    .put("description", w.description)
                    .put("workflowJson", w.workflowJson)
                    .put("notesMarkdown", w.notesMarkdown)
            )
        }
        root.put("workflows", wfArr)

        val lmArr = JSONArray()
        lmNodes.forEach { node ->
            lmArr.put(
                JSONObject()
                    .put("name", node.name)
                    .put("baseUrl", node.baseUrl)
                    .put("connectionMode", node.connectionMode)
                    .put("meshHostLabel", node.meshHostLabel)
                    .put("preferredModelId", node.preferredModelId)
                    .put("systemPrompt", node.systemPrompt)
                    .put("temperature", node.temperature.toDouble())
                    .put("maxTokens", node.maxTokens)
                    .put("topP", node.topP.toDouble())
                    .put("isActive", node.isActive)
            )
        }
        root.put("lmLinkNodes", lmArr)

        val toolsArr = JSONArray()
        customTools.forEach { tool ->
            toolsArr.put(
                JSONObject()
                    .put("name", tool.name)
                    .put("displayName", tool.displayName)
                    .put("description", tool.description)
                    .put("parametersSchemaJson", tool.parametersSchemaJson)
                    .put("executionType", tool.executionType)
                    .put("httpMethod", tool.httpMethod)
                    .put("endpointOrTemplate", tool.endpointOrTemplate)
                    .put("headersJson", tool.headersJson)
                    .put("pluginSlug", tool.pluginSlug)
                    .put("isEnabled", tool.isEnabled)
            )
        }
        root.put("customTools", toolsArr)

        val pluginsArr = JSONArray()
        hubPlugins.forEach { plugin ->
            pluginsArr.put(
                JSONObject()
                    .put("slug", plugin.slug)
                    .put("owner", plugin.owner)
                    .put("name", plugin.name)
                    .put("displayName", plugin.displayName)
                    .put("description", plugin.description)
                    .put("version", plugin.version)
                    .put("sourceUrl", plugin.sourceUrl)
                    .put("hasToolsProvider", plugin.hasToolsProvider)
                    .put("hasPromptPreprocessor", plugin.hasPromptPreprocessor)
                    .put("promptPreprocessorHook", plugin.promptPreprocessorHook)
                    .put("configJson", plugin.configJson)
                    .put("rawManifestJson", plugin.rawManifestJson)
                    .put("toolNamesCsv", plugin.toolNamesCsv)
                    .put("isEnabled", plugin.isEnabled)
            )
        }
        root.put("hubPlugins", pluginsArr)

        val chatterboxCfg = db.lmLinkDao().getChatterboxConfigOnce()
        if (chatterboxCfg != null) {
            root.put(
                "chatterboxTtsConfig",
                JSONObject()
                    .put("baseUrl", ChatterboxTtsClient.normalizeBaseUrl(chatterboxCfg.baseUrl))
                    .put("dialect", ChatterboxTtsClient.normalizeDialect(chatterboxCfg.dialect))
                    .put("modelId", chatterboxCfg.modelId)
                    .put("voiceId", chatterboxCfg.voiceId)
                    .put("exaggeration", chatterboxCfg.exaggeration.toDouble())
                    .put("cfgWeight", chatterboxCfg.cfgWeight.toDouble())
                    .put("temperature", chatterboxCfg.temperature.toDouble())
                    .put("speed", chatterboxCfg.speed.toDouble())
                    .put("seed", chatterboxCfg.seed)
                    .put("responseFormat", chatterboxCfg.responseFormat)
                    .put("autoSpeakAssistant", chatterboxCfg.autoSpeakAssistant)
                    .put("stripCodeAndMarkdown", chatterboxCfg.stripCodeAndMarkdown)
                    .put("chunkLongResponses", chatterboxCfg.chunkLongResponses)
                    .put("maxChunkChars", chatterboxCfg.maxChunkChars)
            )
        }
        root.toString(2)
    }

    data class BackupImportSummary(
        val servers: Int,
        val workflows: Int,
        val lmNodes: Int,
        val customTools: Int,
        val hubPlugins: Int,
        val chatterboxRestored: Boolean
    )

    suspend fun importFullBackupJson(rawJson: String): Result<BackupImportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(rawJson)
            var importedServers = 0
            var importedWorkflows = 0
            var importedLmNodes = 0
            var importedTools = 0
            var importedPlugins = 0
            var chatterboxRestored = false

            val serversArr = root.optJSONArray("servers") ?: JSONArray()
            for (i in 0 until serversArr.length()) {
                val s = serversArr.optJSONObject(i) ?: continue
                val url = s.optString("baseUrl")
                if (url.isNotBlank()) {
                    saveServer(
                        ServerProfileEntity(
                            name = s.optString("name", "Imported Server"),
                            baseUrl = url,
                            authType = s.optString("authType", "NONE"),
                            username = s.optString("username", ""),
                            trustSelfSigned = s.optBoolean("trustSelfSigned", false),
                            isActive = s.optBoolean("isActive", false)
                        )
                    )
                    importedServers++
                }
            }

            val wfArr = root.optJSONArray("workflows") ?: JSONArray()
            for (i in 0 until wfArr.length()) {
                val w = wfArr.optJSONObject(i) ?: continue
                val wfJson = w.optString("workflowJson")
                if (wfJson.isNotBlank()) {
                    saveWorkflow(
                        WorkflowPresetEntity(
                            name = w.optString("name", "Imported Workflow"),
                            category = w.optString("category", "CUSTOM"),
                            description = w.optString("description", "Restored from backup"),
                            workflowJson = wfJson,
                            notesMarkdown = w.optString("notesMarkdown", "")
                        )
                    )
                    importedWorkflows++
                }
            }

            val lmArr = root.optJSONArray("lmLinkNodes") ?: JSONArray()
            for (i in 0 until lmArr.length()) {
                val n = lmArr.optJSONObject(i) ?: continue
                val url = n.optString("baseUrl")
                if (url.isNotBlank()) {
                    saveLmNode(
                        LmLinkNodeEntity(
                            name = n.optString("name", "Imported LM Link Node"),
                            baseUrl = LmStudioApiClient.normalizeBaseUrl(url),
                            connectionMode = n.optString("connectionMode", "LM_LINK"),
                            meshHostLabel = n.optString("meshHostLabel", ""),
                            preferredModelId = n.optString("preferredModelId", ""),
                            systemPrompt = n.optString("systemPrompt", ""),
                            temperature = n.optDouble("temperature", 0.7).toFloat(),
                            maxTokens = n.optInt("maxTokens", 2048),
                            topP = n.optDouble("topP", 0.95).toFloat(),
                            isActive = n.optBoolean("isActive", false)
                        )
                    )
                    importedLmNodes++
                }
            }

            val existingToolsByName = db.lmLinkDao().getAllToolsOnce().associateBy { it.name.lowercase() }
            val toolsArr = root.optJSONArray("customTools") ?: JSONArray()
            for (i in 0 until toolsArr.length()) {
                val t = toolsArr.optJSONObject(i) ?: continue
                val name = t.optString("name")
                if (name.isNotBlank()) {
                    val safeName = LlmToolEngine.sanitizeToolName(name)
                    val existing = existingToolsByName[safeName.lowercase()]
                    if (existing == null || !existing.isBuiltIn) {
                        db.lmLinkDao().insertTool(
                            LlmToolEntity(
                                id = existing?.id ?: 0L,
                                name = safeName,
                                displayName = t.optString("displayName", name),
                                description = t.optString("description", "Restored custom tool"),
                                parametersSchemaJson = t.optString("parametersSchemaJson", "{\"type\":\"object\",\"properties\":{}}"),
                                executionType = t.optString("executionType", "TEMPLATE_TRANSFORM"),
                                httpMethod = t.optString("httpMethod", "GET"),
                                endpointOrTemplate = t.optString("endpointOrTemplate", ""),
                                headersJson = t.optString("headersJson", "{}"),
                                pluginSlug = t.optString("pluginSlug", ""),
                                isEnabled = t.optBoolean("isEnabled", true),
                                isBuiltIn = false
                            )
                        )
                        importedTools++
                    }
                }
            }

            val pluginsArr = root.optJSONArray("hubPlugins") ?: JSONArray()
            for (i in 0 until pluginsArr.length()) {
                val p = pluginsArr.optJSONObject(i) ?: continue
                val slug = p.optString("slug")
                if (slug.isNotBlank()) {
                    val existingPlugin = db.lmLinkDao().getHubPluginBySlug(slug)
                    db.lmLinkDao().insertHubPlugin(
                        LlmHubPluginEntity(
                            id = existingPlugin?.id ?: 0L,
                            slug = slug,
                            owner = p.optString("owner", slug.substringBefore("/")),
                            name = p.optString("name", slug.substringAfter("/")),
                            displayName = p.optString("displayName", slug),
                            description = p.optString("description", "Restored LM Studio Hub plugin"),
                            version = p.optString("version", "1.0.0"),
                            sourceUrl = p.optString("sourceUrl", "https://lmstudio.ai/$slug"),
                            hasToolsProvider = p.optBoolean("hasToolsProvider", true),
                            hasPromptPreprocessor = p.optBoolean("hasPromptPreprocessor", false),
                            promptPreprocessorHook = p.optString("promptPreprocessorHook", ""),
                            configJson = p.optString("configJson", "{}"),
                            rawManifestJson = p.optString("rawManifestJson", "{}"),
                            toolNamesCsv = p.optString("toolNamesCsv", ""),
                            isEnabled = p.optBoolean("isEnabled", true)
                        )
                    )
                    importedPlugins++
                }
            }
            val cbObj = root.optJSONObject("chatterboxTtsConfig")
            val legacyTtsObj = root.optJSONObject("kokoroTtsConfig")
            if (cbObj != null) {
                db.lmLinkDao().upsertChatterboxConfig(
                    ChatterboxTtsConfigEntity(
                        id = 1L,
                        baseUrl = ChatterboxTtsClient.normalizeBaseUrl(
                            cbObj.optString("baseUrl", ChatterboxTtsClient.DEFAULT_BASE_URL)
                        ),
                        dialect = ChatterboxTtsClient.normalizeDialect(
                            cbObj.optString("dialect", ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE)
                        ),
                        modelId = cbObj.optString("modelId", "chatterbox"),
                        voiceId = cbObj.optString("voiceId", "default"),
                        exaggeration = cbObj.optDouble("exaggeration", 0.5).toFloat().coerceIn(0.0f, 2.0f),
                        cfgWeight = cbObj.optDouble("cfgWeight", 0.5).toFloat().coerceIn(0.0f, 1.0f),
                        temperature = cbObj.optDouble("temperature", 0.8).toFloat().coerceIn(0.1f, 1.5f),
                        speed = cbObj.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2.0f),
                        seed = cbObj.optInt("seed", -1).coerceAtLeast(-1),
                        responseFormat = cbObj.optString("responseFormat", "wav"),
                        autoSpeakAssistant = cbObj.optBoolean("autoSpeakAssistant", false),
                        stripCodeAndMarkdown = cbObj.optBoolean("stripCodeAndMarkdown", true),
                        chunkLongResponses = cbObj.optBoolean("chunkLongResponses", true),
                        maxChunkChars = cbObj.optInt("maxChunkChars", 320).coerceIn(
                            com.example.domain.ChatterboxTtsEngine.MIN_CHUNK_CHARS,
                            com.example.domain.ChatterboxTtsEngine.MAX_CHUNK_CHARS
                        )
                    )
                )
                chatterboxRestored = true
            } else if (legacyTtsObj != null) {
                // Backwards-compatible migration from pre-v8 backup JSON files
                db.lmLinkDao().upsertChatterboxConfig(
                    ChatterboxTtsConfigEntity(
                        id = 1L,
                        baseUrl = ChatterboxTtsClient.normalizeBaseUrl(
                            legacyTtsObj.optString("chatterboxBaseUrl", ChatterboxTtsClient.DEFAULT_BASE_URL)
                        ),
                        dialect = ChatterboxTtsClient.normalizeDialect(
                            legacyTtsObj.optString("chatterboxDialect", ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE)
                        ),
                        modelId = legacyTtsObj.optString("chatterboxModelId", "chatterbox"),
                        voiceId = legacyTtsObj.optString("chatterboxVoiceId", "default"),
                        exaggeration = legacyTtsObj.optDouble("chatterboxExaggeration", 0.5).toFloat().coerceIn(0.0f, 2.0f),
                        cfgWeight = legacyTtsObj.optDouble("chatterboxCfgWeight", 0.5).toFloat().coerceIn(0.0f, 1.0f),
                        temperature = legacyTtsObj.optDouble("chatterboxTemperature", 0.8).toFloat().coerceIn(0.1f, 1.5f),
                        speed = legacyTtsObj.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2.0f),
                        seed = -1,
                        responseFormat = "wav",
                        autoSpeakAssistant = legacyTtsObj.optBoolean("autoSpeakAssistant", false),
                        stripCodeAndMarkdown = legacyTtsObj.optBoolean("stripCodeAndMarkdown", true),
                        chunkLongResponses = true,
                        maxChunkChars = 320
                    )
                )
                chatterboxRestored = true
            }
            BackupImportSummary(
                servers = importedServers,
                workflows = importedWorkflows,
                lmNodes = importedLmNodes,
                customTools = importedTools,
                hubPlugins = importedPlugins,
                chatterboxRestored = chatterboxRestored
            )
        }
    }

    suspend fun saveMaskBytesToCache(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "masks").apply { mkdirs() }
        val file = File(dir, "mask_${UUID.randomUUID()}.png")
        file.writeBytes(bytes)
        file.absolutePath
    }
}
