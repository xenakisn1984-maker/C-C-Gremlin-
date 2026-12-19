package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ComfyChairRepository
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
import com.example.data.local.StarterWorkflows
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.WorkflowPresetEntity
import com.example.data.remote.ChatterboxTtsClient
import com.example.data.remote.ComfyUiApiClient
import com.example.data.remote.ComfyWsEvent
import com.example.data.remote.ExecutionProgress
import com.example.data.remote.LmLinkStatus
import com.example.data.remote.LmStudioApiClient
import com.example.data.remote.LmStudioModelInfo
import com.example.data.remote.LoraStackItem
import com.example.data.remote.QueueState
import com.example.data.remote.ServerCapabilities
import com.example.data.remote.SystemStats
import com.example.domain.ChangeRequestArtifact
import com.example.domain.ChatterboxTtsEngine
import com.example.domain.CheckpointIntelligenceEngine
import com.example.domain.GenerationParams
import com.example.domain.GraphNode
import com.example.domain.LlmToolCall
import com.example.domain.LlmToolEngine
import com.example.domain.LlmToolForgeEngine
import com.example.domain.LmHubPluginCatalog
import com.example.domain.ResearchToolsEngine
import com.example.domain.WorkflowGraphEngine
import com.example.ui.components.UiComponentCaptureManager
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.WebSocket
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

enum class ImageMode(val label: String) {
    TXT2IMG("Text to Image"),
    IMG2IMG("Img2Img"),
    INPAINT("Inpaint")
}

enum class VideoMode(val label: String) {
    TXT2VID("Text to Video"),
    IMG2VID("Image to Video"),
    UPSCALE("Restyle / Upscale")
}

data class ImageTabState(
    val mode: ImageMode = ImageMode.TXT2IMG,
    val selectedWorkflowId: Long? = null,
    val params: GenerationParams = WorkflowGraphEngine.extractParams(StarterWorkflows.sdxlTxt2ImgJson),
    val lockSeed: Boolean = false,
    val loras: List<LoraStackItem> = emptyList(),
    val sourceImageUri: String? = null,
    val sourceServerFilename: String? = null,
    val maskFilePath: String? = null
)

data class VideoTabState(
    val mode: VideoMode = VideoMode.TXT2VID,
    val selectedWorkflowId: Long? = null,
    val params: GenerationParams = WorkflowGraphEngine.extractParams(StarterWorkflows.wanTxt2VidJson),
    val lockSeed: Boolean = false,
    val loras: List<LoraStackItem> = emptyList(),
    val keyframeImageUri: String? = null,
    val keyframeServerFilename: String? = null
)

data class GraphEditorState(
    val workflowId: Long? = null,
    val workflowName: String = "Untitled Workflow",
    val category: String = "IMAGE",
    val notesMarkdown: String = "",
    val nodes: List<GraphNode> = emptyList(),
    val selectedNodeId: String? = null,
    val isDirty: Boolean = false
)

data class UiVisibilitySnapshot(
    val activeTab: String = "IMAGE",
    val openDialogs: List<String> = emptyList(),
    val visibleToasts: List<DeduplicatedToastState> = emptyList(),
    val overflowToastCount: Int = 0
)

data class ServerConnectionStatus(
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val stats: SystemStats? = null,
    val capabilities: ServerCapabilities = ServerCapabilities(),
    val errorMessage: String? = null,
    val lastSeenEpochMs: Long = 0L,
    val lastSeenIso: String = "",
    val lastHeartbeatFailed: Boolean = false
) {
    fun isStale(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (lastHeartbeatFailed) return true
        if (lastSeenEpochMs <= 0L) return !isConnected
        return (nowMs - lastSeenEpochMs) > HEARTBEAT_STALE_THRESHOLD_MS
    }

    companion object {
        const val HEARTBEAT_INTERVAL_MS = 30_000L
        const val HEARTBEAT_STALE_THRESHOLD_MS = 60_000L

        fun formatIsoTimestamp(epochMs: Long): String {
            if (epochMs <= 0L) return ""
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return sdf.format(Date(epochMs))
        }
    }
}

data class LlmChatUiState(
    val isStreaming: Boolean = false,
    val streamingMessageId: Long? = null,
    val streamingContent: String = "",
    val streamingReasoning: String = "",
    val liveTokensPerSec: Float = 0f,
    val liveTotalTokens: Int = 0,
    val attachedImageUri: String? = null,
    val isLoadingModelAction: Boolean = false,
    // Persistent Chat System Prompt & Sampling Configuration
    val systemPrompt: String = LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 2048,
    val topP: Float = 0.95f,
    // Tool Use, Hub Plugins & Autonomous Loop State
    val toolUseEnabled: Boolean = true,
    val autonomousMode: Boolean = true,
    val maxAutonomousSteps: Int = 6,
    val currentAutonomousStep: Int = 0,
    val activeToolExecutionName: String? = null,
    val pendingApprovalCalls: List<LlmToolCall> = emptyList(),
    val isCloningHubPlugin: Boolean = false,
    // Chatterbox Neural Text-to-Speech (:8810) Chat State
    val isSynthesizingTts: Boolean = false,
    val synthesizingTtsMessageId: Long? = null,
    val speakingMessageId: Long? = null,
    val speakingVoiceId: String = "",
    val speakingChunkIndex: Int = 0,
    val speakingChunkTotal: Int = 0,
    val isTestingChatterboxServer: Boolean = false,
    val chatterboxServerOnline: Boolean = false,
    val chatterboxLatencyMs: Long = 0L,
    val chatterboxAvailableVoices: List<String> = listOf("default"),
    val chatterboxPredefinedCount: Int = 0,
    val chatterboxReferenceCount: Int = 0,
    val chatterboxModelInfo: String = "",
    val chatterboxStatusNote: String? = null,
    val chatterboxLastConnectionError: String? = null,
    val chatterboxCacheBytes: Long = 0L
)

data class DeduplicatedToastState(
    val message: String,
    val count: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ToastQueueState(
    val banners: List<DeduplicatedToastState> = emptyList(),
    val overflowCount: Int = 0
)

class ComfyChairViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        /**
         * CR v4 Tier 1 (D-3): Verbatim standing autonomy directive injected into every
         * LM Link session's persistent preprocessed context block.
         */
        const val STANDING_OPERATING_PROTOCOL =
            "Standing operating protocol: When diagnosing an issue or fulfilling a technical request, " +
                "proactively inspect live state (comfy_api, get_comfy_server_status, project_file, capture_ui) " +
                "and verify hypotheses via web_search / fetch_url before asking the user to test or confirm. " +
                "Only ask the user for decisions, preferences, or actions that require physical access. " +
                "When proposing code changes, use submit_change with concrete acceptance tests."

        const val SESSION_STANDING_OPERATING_PROTOCOL =
            "Standing operating protocol for ComfyChair sessions:\n" +
                "1. After any published version change, proactively run full acceptance testing " +
                "without being asked; report a pass/fail table with evidence.\n" +
                "2. Maintain a running list of control gaps discovered via project_file / " +
                "export_workflow_graph / capture_ui — capabilities present in the UI but not " +
                "exposed as LLM tools. Surface the top gap plus a proposed tool spec " +
                "(schema + handler outline) at the end of each work session.\n" +
                "3. When diagnosing, prefer primary sources: read actual code over description " +
                "strings; verify claims against live state before asserting them."

        const val MAX_VISIBLE_TOAST_BANNERS = 3
        private val LATENCY_TOKEN_REGEX = Regex("\\b\\d+ms\\b")

        fun toastDeduplicationKey(message: String): String =
            message.trim().replace(LATENCY_TOKEN_REGEX, "<ms>")
    }

    private val repository = ComfyChairRepository(
        context = application,
        db = ComfyChairDatabase.getInstance(application),
        prefsRepo = UserPreferencesRepository(application),
        api = ComfyUiApiClient()
    )

    private val _optimisticOnboardingDone = MutableStateFlow(false)

    val preferences: StateFlow<AppPreferences> = combine(
        repository.preferencesFlow,
        _optimisticOnboardingDone
    ) { prefs, localDone ->
        if (localDone) prefs.copy(hasCompletedOnboarding = true) else prefs
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppPreferences()
    )

    private val _optimisticSavedSystemPrompts =
        MutableStateFlow<List<com.example.ui.components.CustomAiPersona>?>(null)

    val savedSystemPrompts: StateFlow<List<com.example.ui.components.CustomAiPersona>> = combine(
        repository.preferencesFlow,
        _optimisticSavedSystemPrompts
    ) { prefs, optimistic ->
        optimistic ?: prefs.savedSystemPrompts
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val _optimisticServers = MutableStateFlow<List<ServerProfileEntity>>(emptyList())

    val servers: StateFlow<List<ServerProfileEntity>> = combine(
        repository.serversFlow,
        _optimisticServers
    ) { dbList, optList ->
        if (dbList.isNotEmpty()) dbList else optList
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val _isAutoDetectingServers = MutableStateFlow(false)
    val isAutoDetectingServers: StateFlow<Boolean> = _isAutoDetectingServers.asStateFlow()

    private val fallbackWorkflows: List<WorkflowPresetEntity> =
        StarterWorkflows.defaultPresets().mapIndexed { idx, preset ->
            preset.copy(id = (idx + 1).toLong())
        }

    val workflows: StateFlow<List<WorkflowPresetEntity>> = repository.workflowsFlow
        .combine(MutableStateFlow(Unit)) { list, _ ->
            list.ifEmpty { fallbackWorkflows }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = fallbackWorkflows
        )

    val galleryMedia: StateFlow<List<GalleryMediaEntity>> = repository.galleryFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _testOverrideServer = MutableStateFlow<ServerProfileEntity?>(null)

    val activeServer: StateFlow<ServerProfileEntity?> = combine(
        servers,
        _testOverrideServer
    ) { list, override ->
        override ?: list.firstOrNull { it.isActive } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _connectionStatus = MutableStateFlow(ServerConnectionStatus())
    val connectionStatus: StateFlow<ServerConnectionStatus> = _connectionStatus.asStateFlow()

    private val _queueState = MutableStateFlow(QueueState())
    val queueState: StateFlow<QueueState> = _queueState.asStateFlow()

    private val _executionProgress = MutableStateFlow(ExecutionProgress())
    val executionProgress: StateFlow<ExecutionProgress> = _executionProgress.asStateFlow()

    private val _imageState = MutableStateFlow(ImageTabState())
    val imageState: StateFlow<ImageTabState> = _imageState.asStateFlow()

    private val _videoState = MutableStateFlow(VideoTabState())
    val videoState: StateFlow<VideoTabState> = _videoState.asStateFlow()

    private val _graphEditorState = MutableStateFlow(GraphEditorState())
    val graphEditorState: StateFlow<GraphEditorState> = _graphEditorState.asStateFlow()

    private val _uiVisibilitySnapshot = MutableStateFlow(UiVisibilitySnapshot())
    val uiVisibilitySnapshot: StateFlow<UiVisibilitySnapshot> = _uiVisibilitySnapshot.asStateFlow()

    fun updateUiVisibilitySnapshot(activeTab: String, openDialogs: List<String>) {
        _uiVisibilitySnapshot.update { current ->
            current.copy(activeTab = activeTab, openDialogs = openDialogs)
        }
    }

    fun recordVisibleToast(message: String) {
        val trimmed = message.trim()
        if (trimmed.isBlank()) return
        val key = toastDeduplicationKey(trimmed)
        val now = System.currentTimeMillis()
        val updated = _allToastBanners.value.toMutableList()
        val existingIdx = updated.indexOfFirst { toastDeduplicationKey(it.message) == key }
        if (existingIdx >= 0) {
            val existing = updated.removeAt(existingIdx)
            updated.add(existing.copy(message = trimmed, count = existing.count + 1, updatedAt = now))
        } else {
            updated.add(DeduplicatedToastState(message = trimmed, count = 1, updatedAt = now))
        }
        syncToastStates(updated)
    }

    fun updateConnectionStatusForTest(status: ServerConnectionStatus) {
        _connectionStatus.value = status
    }

    fun setOptimisticOnboardingForTest(done: Boolean) {
        _optimisticOnboardingDone.value = done
    }

    fun setActiveServerForTest(server: ServerProfileEntity?) {
        _testOverrideServer.value = server
        _optimisticServers.value = listOfNotNull(server)
    }

    // LM Link, Tool Registry & Standalone LLM Chat State
    private val _optimisticLmNodes = MutableStateFlow<List<LmLinkNodeEntity>>(emptyList())

    val lmNodes: StateFlow<List<LmLinkNodeEntity>> = combine(
        repository.lmNodesFlow,
        _optimisticLmNodes
    ) { dbList, optList ->
        if (dbList.isNotEmpty()) dbList else optList
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val activeLmNode: StateFlow<LmLinkNodeEntity?> = lmNodes
        .combine(MutableStateFlow(Unit)) { list, _ -> list.firstOrNull { it.isActive } ?: list.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val fallbackTools: List<LlmToolEntity> =
        LlmToolEngine.defaultBuiltInTools().mapIndexed { idx, t -> t.copy(id = (idx + 1).toLong()) }

    private val _optimisticCustomTools = MutableStateFlow<List<LlmToolEntity>>(emptyList())

    val llmTools: StateFlow<List<LlmToolEntity>> = combine(
        repository.llmToolsFlow,
        _optimisticCustomTools
    ) { dbTools, optCustom ->
        val base = dbTools.ifEmpty { fallbackTools }
        val existingNames = base.map { it.name.lowercase() }.toSet()
        (base + optCustom.filter { it.name.lowercase() !in existingNames })
            .distinctBy { it.name.lowercase() }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = fallbackTools
    )

    private val _optimisticHubPlugins = MutableStateFlow<List<LlmHubPluginEntity>>(emptyList())

    val hubPlugins: StateFlow<List<LlmHubPluginEntity>> = combine(
        repository.hubPluginsFlow,
        _optimisticHubPlugins
    ) { dbPlugins, optPlugins ->
        val existingSlugs = dbPlugins.map { it.slug }.toSet()
        dbPlugins + optPlugins.filter { it.slug !in existingSlugs }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val _optimisticChatterboxConfig = MutableStateFlow<ChatterboxTtsConfigEntity?>(null)

    val chatterboxConfig: StateFlow<ChatterboxTtsConfigEntity> = combine(
        repository.chatterboxConfigFlow,
        _optimisticChatterboxConfig
    ) { dbCfg, optCfg ->
        optCfg ?: dbCfg ?: ChatterboxTtsConfigEntity()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ChatterboxTtsConfigEntity()
    )

    private val _lmLinkStatus = MutableStateFlow(LmLinkStatus())
    val lmLinkStatus: StateFlow<LmLinkStatus> = _lmLinkStatus.asStateFlow()

    val chatSessions: StateFlow<List<LlmChatSessionEntity>> = repository.chatSessionsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val _activeChatSessionId = MutableStateFlow<Long?>(null)
    val activeChatSessionId: StateFlow<Long?> = _activeChatSessionId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeChatMessages: StateFlow<List<LlmChatMessageEntity>> = _activeChatSessionId
        .flatMapLatest { sessionId ->
            if (sessionId == null) flowOf(emptyList())
            else repository.observeChatMessages(sessionId)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _llmChatUiState = MutableStateFlow(LlmChatUiState())
    val llmChatUiState: StateFlow<LlmChatUiState> = _llmChatUiState.asStateFlow()

    private var activeChatStreamJob: Job? = null

    private class ToastEventChannel(
        private val onEmit: (String) -> Unit
    ) {
        private val flow = MutableSharedFlow<String>(extraBufferCapacity = 16)
        fun asSharedFlow() = flow.asSharedFlow()
        fun tryEmit(message: String): Boolean {
            onEmit(message)
            return flow.tryEmit(message)
        }
    }

    private val _allToastBanners = MutableStateFlow<List<DeduplicatedToastState>>(emptyList())

    private val _toastQueueState = MutableStateFlow(ToastQueueState())
    val toastQueueState: StateFlow<ToastQueueState> = _toastQueueState.asStateFlow()

    private val _deduplicatedToast = MutableStateFlow<DeduplicatedToastState?>(null)
    val deduplicatedToast: StateFlow<DeduplicatedToastState?> = _deduplicatedToast.asStateFlow()

    private val _changeRequests = MutableStateFlow<List<ChangeRequestArtifact>>(emptyList())
    val changeRequests: StateFlow<List<ChangeRequestArtifact>> = _changeRequests.asStateFlow()

    private fun syncToastStates(allEntries: List<DeduplicatedToastState>) {
        _allToastBanners.value = allEntries
        val visible = allEntries.takeLast(MAX_VISIBLE_TOAST_BANNERS)
        val overflow = (allEntries.size - MAX_VISIBLE_TOAST_BANNERS).coerceAtLeast(0)
        _toastQueueState.value = ToastQueueState(banners = visible, overflowCount = overflow)
        _deduplicatedToast.value = visible.lastOrNull()
        _uiVisibilitySnapshot.update { current ->
            current.copy(visibleToasts = visible, overflowToastCount = overflow)
        }
    }

    private val _snackbarEvents = ToastEventChannel { rawMsg ->
        recordVisibleToast(rawMsg)
    }
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    fun notifyToast(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun dismissToastBanner(message: String? = null) {
        if (message == null) {
            syncToastStates(emptyList())
        } else {
            val targetKey = toastDeduplicationKey(message)
            val remaining = _allToastBanners.value.filterNot { toastDeduplicationKey(it.message) == targetKey }
            syncToastStates(remaining)
        }
    }

    fun refreshChangeRequests() {
        _changeRequests.value = repository.listChangeRequests()
    }

    fun deleteChangeRequest(id: String) {
        val deleted = repository.deleteChangeRequest(id)
        refreshChangeRequests()
        if (deleted) {
            _snackbarEvents.tryEmit("Deleted change request")
        }
    }

    suspend fun deduplicateEntitiesNow(): ComfyChairRepository.StartupDeduplicationReport {
        return repository.deduplicateExistingEntitiesOnStartup()
    }

    private var activeWebSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var lastSubmittedMeta: Triple<String, GenerationParams, String>? = null
    private var lastConnectedServerKey: String? = null
    private var lastConnectedLmNodeKey: String? = null
    private var lastSyncedTuningNodeId: Long? = null
    private var hasUserModifiedChatTuningInSession: Boolean = false

    init {
        refreshChangeRequests()
        viewModelScope.launch {
            repository.preferencesFlow.collect { prefs ->
                if (!hasUserModifiedChatTuningInSession && prefs.activeSystemPrompt != null) {
                    _llmChatUiState.update { state ->
                        state.copy(
                            systemPrompt = prefs.activeSystemPrompt,
                            temperature = prefs.activeTemperature ?: state.temperature,
                            maxTokens = prefs.activeMaxTokens ?: state.maxTokens,
                            topP = prefs.activeTopP ?: state.topP
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            // CR v4 E-2: Collapse any pre-existing duplicates before seeding starter workflows
            repository.deduplicateExistingEntitiesOnStartup()
            repository.ensureStarterWorkflows()
            repository.ensureBuiltInTools()
            repository.ensureChatterboxConfig()
            refreshChatterboxCacheSize()
            val initialSessionId = repository.ensureInitialChatSession()
            if (_activeChatSessionId.value == null) {
                _activeChatSessionId.value = initialSessionId
            }
            val clientId = repository.ensureClientId()
            activeServer.collect { server ->
                if (server != null) {
                    val serverKey = "${server.id}|${server.baseUrl.trim()}|${server.authType}|${server.username}|${server.secret}|${server.trustSelfSigned}"
                    if (serverKey != lastConnectedServerKey) {
                        lastConnectedServerKey = serverKey
                        repository.invalidateSamplerCache()
                        connectToServer(server, clientId)
                    }
                } else {
                    val hadActiveServer = lastConnectedServerKey != null || activeWebSocket != null
                    lastConnectedServerKey = null
                    heartbeatJob?.cancel()
                    heartbeatJob = null
                    repository.invalidateSamplerCache()
                    activeWebSocket?.close(1000, "No server")
                    activeWebSocket = null
                    if (hadActiveServer) {
                        _connectionStatus.value = ServerConnectionStatus(isConnected = false)
                    }
                }
            }
        }
        viewModelScope.launch {
            activeLmNode.collect { node ->
                if (node != null) {
                    if (node.id != lastSyncedTuningNodeId) {
                        lastSyncedTuningNodeId = node.id
                        val persistedPrompt = preferences.value.activeSystemPrompt
                        val shouldAdoptNodeTuning = !hasUserModifiedChatTuningInSession &&
                            (persistedPrompt == null || node.systemPrompt != LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT)
                        if (shouldAdoptNodeTuning) {
                            _llmChatUiState.update {
                                it.copy(
                                    systemPrompt = node.systemPrompt,
                                    temperature = node.temperature,
                                    maxTokens = node.maxTokens,
                                    topP = node.topP
                                )
                            }
                        }
                    }
                    val nodeKey = "${node.id}|${node.baseUrl.trim()}|${node.apiKey}|${node.connectionMode}"
                    if (nodeKey != lastConnectedLmNodeKey) {
                        lastConnectedLmNodeKey = nodeKey
                        connectToLmLinkNode(node)
                    } else if (node.preferredModelId.isNotBlank() && _lmLinkStatus.value.activeModelId != node.preferredModelId) {
                        _lmLinkStatus.update { it.copy(activeModelId = node.preferredModelId) }
                    }
                } else {
                    lastConnectedLmNodeKey = null
                    lastSyncedTuningNodeId = null
                    _lmLinkStatus.value = LmLinkStatus(isConnected = false)
                }
            }
        }
        viewModelScope.launch {
            chatSessions.collect { list ->
                if (list.isNotEmpty() && (_activeChatSessionId.value == null || list.none { it.id == _activeChatSessionId.value })) {
                    _activeChatSessionId.value = list.first().id
                }
            }
        }
        viewModelScope.launch {
            workflows.collect { list ->
                if (list.isNotEmpty()) {
                    if (_imageState.value.selectedWorkflowId == null) {
                        val imgDefault = list.firstOrNull { it.category == "IMAGE" } ?: list.first()
                        selectImageWorkflow(imgDefault)
                    }
                    if (_videoState.value.selectedWorkflowId == null) {
                        val vidDefault = list.firstOrNull { it.category == "VIDEO" } ?: list.first()
                        selectVideoWorkflow(vidDefault)
                    }
                }
            }
        }
    }

    // Chatterbox Neural Text-to-Speech (:8810) Concurrency Guards
    private val ttsRequestSeq = AtomicLong(0L)
    private var activeTtsJob: Job? = null
    private var chatterboxPingJob: Job? = null

    private fun sanitizeChatterboxConfig(config: ChatterboxTtsConfigEntity): ChatterboxTtsConfigEntity =
        config.copy(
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
                ChatterboxTtsEngine.MIN_CHUNK_CHARS,
                ChatterboxTtsEngine.MAX_CHUNK_CHARS
            )
        )

    fun refreshChatterboxCacheSize() {
        val bytes = repository.getChatterboxAudioCacheBytes()
        _llmChatUiState.update { it.copy(chatterboxCacheBytes = bytes) }
    }

    fun clearChatterboxAudioCache() {
        stopChatterboxSpeech()
        viewModelScope.launch {
            val freed = repository.clearChatterboxAudioCache()
            _llmChatUiState.update { it.copy(chatterboxCacheBytes = 0L) }
            _snackbarEvents.tryEmit(
                if (freed > 0L) {
                    "Cleared Chatterbox audio cache (${ChatterboxTtsEngine.formatCacheSize(freed)} freed)"
                } else {
                    "Chatterbox audio cache is already empty"
                }
            )
        }
    }

    fun saveChatterboxConfig(config: ChatterboxTtsConfigEntity, emitSnackbar: Boolean = true) {
        val sanitized = sanitizeChatterboxConfig(config)
        val oldCfg = chatterboxConfig.value
        val oldKey = ChatterboxTtsEngine.buildCacheKey(oldCfg)
        val newKey = ChatterboxTtsEngine.buildCacheKey(sanitized)
        _optimisticChatterboxConfig.value = sanitized
        if (oldKey != newKey &&
            (_llmChatUiState.value.isSynthesizingTts ||
                (_llmChatUiState.value.speakingMessageId != null &&
                    _llmChatUiState.value.speakingMessageId != -1L))
        ) {
            stopChatterboxSpeech()
        }
        viewModelScope.launch {
            repository.saveChatterboxConfig(sanitized)
            if (emitSnackbar) {
                _snackbarEvents.tryEmit(
                    "Active Chatterbox voice: ${ChatterboxTtsEngine.formatVoiceLabel(sanitized.voiceId)}"
                )
            }
        }
    }

    fun selectChatterboxVoice(voiceId: String) {
        val cleaned = voiceId.trim().ifBlank { return }
        saveChatterboxConfig(chatterboxConfig.value.copy(voiceId = cleaned))
    }

    fun applyChatterboxProsodyPreset(presetId: String) {
        val preset = ChatterboxTtsEngine.findPreset(presetId) ?: return
        val updated = ChatterboxTtsEngine.applyPreset(chatterboxConfig.value, preset)
        _optimisticChatterboxConfig.value = updated
        viewModelScope.launch {
            repository.saveChatterboxConfig(updated)
            _snackbarEvents.tryEmit(
                "Chatterbox preset: ${preset.label} (Exag ${String.format(Locale.US, "%.2f", preset.exaggeration)} · CFG ${String.format(Locale.US, "%.2f", preset.cfgWeight)})"
            )
        }
    }

    fun toggleChatterboxAutoSpeak(enabled: Boolean) {
        val updated = chatterboxConfig.value.copy(autoSpeakAssistant = enabled)
        _optimisticChatterboxConfig.value = updated
        viewModelScope.launch {
            repository.saveChatterboxConfig(updated)
            val msg = if (enabled) {
                "Chatterbox Auto-Speak ON (${ChatterboxTtsEngine.formatVoiceLabel(updated.voiceId)})"
            } else {
                "Chatterbox Auto-Speak OFF"
            }
            _snackbarEvents.tryEmit(msg)
        }
    }

    fun testChatterboxServerConnection(draftConfig: ChatterboxTtsConfigEntity = chatterboxConfig.value) {
        val sanitized = sanitizeChatterboxConfig(draftConfig)
        chatterboxPingJob?.cancel()
        _llmChatUiState.update {
            it.copy(
                isTestingChatterboxServer = true,
                chatterboxStatusNote = "Connecting to Chatterbox (${sanitized.baseUrl})…"
            )
        }
        chatterboxPingJob = viewModelScope.launch {
            try {
                val res = repository.probeChatterboxServer(
                    config = sanitized,
                    activeNode = activeLmNode.value,
                    allowDialectAutoDetect = true
                )
                res.onSuccess { probe ->
                    val merged = (listOf("default") + probe.voices).distinct()
                    val resolvedUrl = ChatterboxTtsClient.normalizeBaseUrl(
                        probe.resolvedBaseUrl.ifBlank { sanitized.baseUrl }
                    )
                    val updatedCfg = sanitized.copy(
                        baseUrl = resolvedUrl,
                        dialect = probe.resolvedDialect,
                        lastLatencyMs = probe.latencyMs
                    )
                    if (resolvedUrl != sanitized.baseUrl ||
                        (probe.autoDetectedDialect && probe.resolvedDialect != sanitized.dialect)
                    ) {
                        _optimisticChatterboxConfig.value = updatedCfg
                    }
                    val urlNote = if (probe.autoDiscoveredUrl) {
                        " · Discovered $resolvedUrl"
                    } else ""
                    val dialectNote = if (probe.autoDetectedDialect) {
                        " · Auto-detected ${ChatterboxTtsClient.dialectDisplayName(probe.resolvedDialect)}"
                    } else {
                        ""
                    }
                    val modelPart = if (probe.modelInfoSummary.isNotBlank()) {
                        " · ${probe.modelInfoSummary}"
                    } else ""
                    val voiceBreakdown = if (probe.referenceCount > 0) {
                        "${probe.predefinedCount} voices + ${probe.referenceCount} clone(s)"
                    } else {
                        "${merged.size} voice(s)"
                    }
                    _llmChatUiState.update { state ->
                        state.copy(
                            isTestingChatterboxServer = false,
                            chatterboxServerOnline = true,
                            chatterboxLatencyMs = probe.latencyMs,
                            chatterboxAvailableVoices = merged,
                            chatterboxPredefinedCount = probe.predefinedCount,
                            chatterboxReferenceCount = probe.referenceCount,
                            chatterboxModelInfo = probe.modelInfoSummary,
                            chatterboxStatusNote = "Chatterbox Online · ${probe.latencyMs}ms · $voiceBreakdown$modelPart$urlNote$dialectNote",
                            chatterboxLastConnectionError = null
                        )
                    }
                    _snackbarEvents.tryEmit(
                        "Chatterbox Ready (${probe.latencyMs}ms · $voiceBreakdown)$urlNote$dialectNote"
                    )
                }.onFailure { err ->
                    val detail = err.message?.takeIf { it.isNotBlank() }
                        ?: "Chatterbox TTS server unreachable"
                    _llmChatUiState.update {
                        it.copy(
                            isTestingChatterboxServer = false,
                            chatterboxServerOnline = false,
                            chatterboxStatusNote = detail,
                            chatterboxLastConnectionError = detail
                        )
                    }
                    _snackbarEvents.tryEmit(detail)
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun stopChatterboxSpeech() {
        ttsRequestSeq.incrementAndGet()
        activeTtsJob?.cancel()
        activeTtsJob = null
        repository.stopChatterboxPlayback()
        _llmChatUiState.update {
            it.copy(
                isSynthesizingTts = false,
                synthesizingTtsMessageId = null,
                speakingMessageId = null,
                speakingVoiceId = "",
                speakingChunkIndex = 0,
                speakingChunkTotal = 0
            )
        }
    }

    fun previewChatterboxVoice(
        draftConfig: ChatterboxTtsConfigEntity = chatterboxConfig.value,
        sampleText: String = "Chatterbox neural text to speech is linked with ComfyChair LM Studio chat."
    ) {
        val sanitized = sanitizeChatterboxConfig(draftConfig)
        _optimisticChatterboxConfig.value = sanitized
        viewModelScope.launch {
            repository.saveChatterboxConfig(sanitized)
        }
        speakRawTextWithChatterbox(
            messageId = -1L,
            rawText = sampleText.ifBlank {
                "Chatterbox neural text to speech is linked with ComfyChair LM Studio chat."
            },
            config = sanitized,
            overrideVoiceId = ChatterboxTtsEngine.activeVoiceId(sanitized),
            overrideSpeed = sanitized.speed,
            overrideExaggeration = sanitized.exaggeration,
            overrideCfgWeight = sanitized.cfgWeight,
            overrideTemperature = sanitized.temperature,
            overrideSeed = sanitized.seed
        )
    }

    fun speakChatMessageWithChatterbox(
        message: LlmChatMessageEntity,
        overrideVoiceId: String? = null
    ) {
        if (_llmChatUiState.value.speakingMessageId == message.id ||
            _llmChatUiState.value.synthesizingTtsMessageId == message.id
        ) {
            stopChatterboxSpeech()
            return
        }

        val cfg = chatterboxConfig.value
        val desiredVoice = overrideVoiceId?.trim()?.ifBlank { null }
            ?: ChatterboxTtsEngine.activeVoiceId(cfg)
        val desiredCacheKey = ChatterboxTtsEngine.buildCacheKey(cfg, voiceIdOverride = desiredVoice)
        val existingPath = message.ttsAudioFilePath
        val cachedMatches = message.ttsVoiceId.equals(desiredCacheKey, ignoreCase = true) &&
            !existingPath.isNullOrBlank() &&
            File(existingPath).exists()

        if (cachedMatches && existingPath != null) {
            val requestToken = ttsRequestSeq.incrementAndGet()
            activeTtsJob?.cancel()
            activeTtsJob = null
            repository.stopChatterboxPlayback()
            _llmChatUiState.update {
                it.copy(
                    isSynthesizingTts = false,
                    synthesizingTtsMessageId = null,
                    speakingMessageId = message.id,
                    speakingVoiceId = desiredVoice,
                    speakingChunkIndex = 1,
                    speakingChunkTotal = 1
                )
            }
            repository.playChatterboxAudioFile(
                filePath = existingPath,
                onCompletion = {
                    if (requestToken == ttsRequestSeq.get()) {
                        _llmChatUiState.update { state ->
                            if (state.speakingMessageId == message.id) {
                                state.copy(
                                    speakingMessageId = null,
                                    speakingVoiceId = "",
                                    speakingChunkIndex = 0,
                                    speakingChunkTotal = 0
                                )
                            } else state
                        }
                    }
                },
                onError = {
                    if (requestToken == ttsRequestSeq.get()) {
                        speakRawTextWithChatterbox(
                            messageId = message.id,
                            rawText = message.content,
                            config = cfg,
                            overrideVoiceId = desiredVoice,
                            messageEntityToUpdate = message
                        )
                    }
                }
            )
            return
        }

        speakRawTextWithChatterbox(
            messageId = message.id,
            rawText = message.content,
            config = cfg,
            overrideVoiceId = desiredVoice,
            messageEntityToUpdate = message
        )
    }

    private fun speakRawTextWithChatterbox(
        messageId: Long,
        rawText: String,
        config: ChatterboxTtsConfigEntity = chatterboxConfig.value,
        overrideVoiceId: String? = null,
        overrideSpeed: Float? = null,
        overrideExaggeration: Float? = null,
        overrideCfgWeight: Float? = null,
        overrideTemperature: Float? = null,
        overrideSeed: Int? = null,
        messageEntityToUpdate: LlmChatMessageEntity? = null
    ) {
        val requestToken = ttsRequestSeq.incrementAndGet()
        activeTtsJob?.cancel()
        activeTtsJob = null
        repository.stopChatterboxPlayback()

        val sanitizedCfg = sanitizeChatterboxConfig(config)
        val effectiveVoice = overrideVoiceId?.trim()?.ifBlank { null }
            ?: ChatterboxTtsEngine.activeVoiceId(sanitizedCfg)

        _llmChatUiState.update {
            it.copy(
                isSynthesizingTts = true,
                synthesizingTtsMessageId = messageId,
                speakingMessageId = null,
                speakingVoiceId = effectiveVoice,
                speakingChunkIndex = 0,
                speakingChunkTotal = 0
            )
        }

        activeTtsJob = viewModelScope.launch {
            try {
                val synthRes = repository.synthesizeChatterboxSpeech(
                    rawText = rawText,
                    config = sanitizedCfg,
                    activeNode = activeLmNode.value,
                    overrideVoiceId = effectiveVoice,
                    overrideSpeed = overrideSpeed,
                    overrideExaggeration = overrideExaggeration,
                    overrideCfgWeight = overrideCfgWeight,
                    overrideTemperature = overrideTemperature,
                    overrideSeed = overrideSeed,
                    onChunkProgress = { idx, total ->
                        if (requestToken == ttsRequestSeq.get()) {
                            _llmChatUiState.update { state ->
                                state.copy(
                                    speakingChunkIndex = idx,
                                    speakingChunkTotal = total
                                )
                            }
                        }
                    }
                )

                if (requestToken != ttsRequestSeq.get()) {
                    return@launch
                }

                synthRes.onSuccess { result ->
                    val cacheKey = ChatterboxTtsEngine.buildCacheKey(
                        config = sanitizedCfg,
                        voiceIdOverride = result.voiceId,
                        speedOverride = overrideSpeed,
                        exaggerationOverride = overrideExaggeration,
                        cfgWeightOverride = overrideCfgWeight,
                        temperatureOverride = overrideTemperature,
                        seedOverride = overrideSeed
                    )
                    if (messageEntityToUpdate != null && messageId > 0L) {
                        repository.updateChatMessage(
                            messageEntityToUpdate.copy(
                                ttsAudioFilePath = result.audioFilePath,
                                ttsVoiceId = cacheKey
                            )
                        )
                    }
                    if (requestToken != ttsRequestSeq.get()) {
                        return@onSuccess
                    }
                    val chunkTag = if (result.chunkCount > 1) " · ${result.chunkCount} chunks" else ""
                    val statusLine = "${result.engineLabel} · ${ChatterboxTtsEngine.formatVoiceLabel(result.voiceId)} · ${result.latencyMs}ms$chunkTag"
                    val cacheBytes = repository.getChatterboxAudioCacheBytes()
                    _llmChatUiState.update { state ->
                        state.copy(
                            isSynthesizingTts = false,
                            synthesizingTtsMessageId = null,
                            speakingMessageId = messageId,
                            speakingVoiceId = result.voiceId,
                            speakingChunkIndex = result.chunkCount,
                            speakingChunkTotal = result.chunkCount,
                            chatterboxServerOnline = true,
                            chatterboxLatencyMs = result.latencyMs,
                            chatterboxStatusNote = statusLine,
                            chatterboxLastConnectionError = null,
                            chatterboxCacheBytes = cacheBytes
                        )
                    }
                    repository.playChatterboxAudioFile(
                        filePath = result.audioFilePath,
                        onCompletion = {
                            if (requestToken == ttsRequestSeq.get()) {
                                _llmChatUiState.update { state ->
                                    if (state.speakingMessageId == messageId) {
                                        state.copy(
                                            speakingMessageId = null,
                                            speakingVoiceId = "",
                                            speakingChunkIndex = 0,
                                            speakingChunkTotal = 0
                                        )
                                    } else state
                                }
                            }
                        },
                        onError = { errMsg ->
                            if (requestToken == ttsRequestSeq.get()) {
                                _llmChatUiState.update {
                                    it.copy(
                                        speakingMessageId = null,
                                        speakingVoiceId = "",
                                        speakingChunkIndex = 0,
                                        speakingChunkTotal = 0
                                    )
                                }
                                _snackbarEvents.tryEmit("Chatterbox playback error: $errMsg")
                            }
                        }
                    )
                }.onFailure { err ->
                    if (requestToken != ttsRequestSeq.get()) {
                        return@onFailure
                    }
                    val detail = err.message?.takeIf { it.isNotBlank() }
                        ?: "Chatterbox TTS server unreachable."
                    _llmChatUiState.update { state ->
                        state.copy(
                            isSynthesizingTts = false,
                            synthesizingTtsMessageId = null,
                            speakingMessageId = null,
                            speakingVoiceId = "",
                            speakingChunkIndex = 0,
                            speakingChunkTotal = 0,
                            chatterboxServerOnline = false,
                            chatterboxStatusNote = detail,
                            chatterboxLastConnectionError = detail
                        )
                    }
                    _snackbarEvents.tryEmit(detail)
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    // Tool Use, Tool Creation, Cloned LM Studio Hub Plugins & Autonomous Agent Controls
    fun setToolUseEnabled(enabled: Boolean) {
        _llmChatUiState.update { it.copy(toolUseEnabled = enabled) }
    }

    fun setAutonomousMode(enabled: Boolean) {
        _llmChatUiState.update { it.copy(autonomousMode = enabled) }
    }

    fun setMaxAutonomousSteps(steps: Int) {
        _llmChatUiState.update { it.copy(maxAutonomousSteps = steps.coerceIn(1, 12)) }
    }

    fun saveLlmTool(tool: LlmToolEntity) {
        val safeName = LlmToolEngine.sanitizeToolName(tool.name)
        val optimistic = tool.copy(
            id = if (tool.id == 0L) (llmTools.value.maxOfOrNull { it.id } ?: 10L) + 1L else tool.id,
            name = safeName,
            displayName = tool.displayName.ifBlank { safeName }
        )
        _optimisticCustomTools.update { list ->
            list.filterNot { it.name == safeName } + optimistic
        }
        viewModelScope.launch {
            repository.saveLlmTool(optimistic)
            _snackbarEvents.tryEmit("Saved tool \"${optimistic.displayName}\" (${optimistic.name})")
        }
    }

    fun toggleLlmToolEnabled(tool: LlmToolEntity, enabled: Boolean) {
        _optimisticCustomTools.update { list ->
            list.map { if (it.id == tool.id || it.name == tool.name) it.copy(isEnabled = enabled) else it }
        }
        viewModelScope.launch {
            repository.setLlmToolEnabled(tool.id, enabled)
        }
    }

    fun deleteCustomLlmTool(tool: LlmToolEntity) {
        if (tool.isBuiltIn) return
        _optimisticCustomTools.update { list -> list.filterNot { it.id == tool.id || it.name == tool.name } }
        viewModelScope.launch {
            repository.deleteCustomLlmTool(tool.id)
            _snackbarEvents.tryEmit("Deleted custom tool \"${tool.name}\"")
        }
    }

    // LM Studio Hub Plugin Cloning & Lifecycle Actions
    fun cloneHubPlugin(rawSlugOrUrl: String) {
        val cleaned = rawSlugOrUrl.trim()
        if (cleaned.isEmpty()) {
            _snackbarEvents.tryEmit("Enter an LM Studio Hub plugin slug (e.g. lmstudio/wikipedia)")
            return
        }
        val ref = LmHubPluginCatalog.normalizeHubReference(cleaned)
        val optimisticBundle = LmHubPluginCatalog.buildPluginBundle(ref)
        val nextPluginId = (hubPlugins.value.maxOfOrNull { it.id } ?: 0L) + 1L
        val optPlugin = optimisticBundle.plugin.copy(id = nextPluginId)
        val baseToolId = (llmTools.value.maxOfOrNull { it.id } ?: 20L) + 1L
        val optTools = optimisticBundle.tools.mapIndexed { idx, t ->
            t.copy(id = baseToolId + idx, pluginSlug = optPlugin.slug)
        }

        _optimisticHubPlugins.update { list ->
            list.filterNot { it.slug == optPlugin.slug } + optPlugin
        }
        _optimisticCustomTools.update { list ->
            list.filterNot { it.pluginSlug == optPlugin.slug } + optTools
        }

        _llmChatUiState.update { it.copy(isCloningHubPlugin = true) }
        viewModelScope.launch {
            repository.cloneAndInstallHubPlugin(cleaned, activeLmNode.value)
                .onSuccess { installed ->
                    _snackbarEvents.tryEmit(
                        "Cloned LM Studio Hub plugin \"${installed.plugin.slug}\" (${installed.tools.size} tool(s))"
                    )
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit("Failed to clone Hub plugin: ${err.message}")
                }
            _llmChatUiState.update { it.copy(isCloningHubPlugin = false) }
        }
    }

    fun toggleHubPluginEnabled(plugin: LlmHubPluginEntity, enabled: Boolean) {
        _optimisticHubPlugins.update { list ->
            list.map { if (it.slug == plugin.slug) it.copy(isEnabled = enabled) else it }
        }
        _optimisticCustomTools.update { list ->
            list.map { if (it.pluginSlug == plugin.slug) it.copy(isEnabled = enabled) else it }
        }
        viewModelScope.launch {
            repository.toggleHubPluginEnabled(plugin, enabled)
            val status = if (enabled) "Enabled" else "Paused"
            _snackbarEvents.tryEmit("$status Hub plugin \"${plugin.slug}\"")
        }
    }

    fun updateHubPluginConfig(
        plugin: LlmHubPluginEntity,
        newConfigJson: String,
        newPromptHook: String
    ) {
        _optimisticHubPlugins.update { list ->
            list.map {
                if (it.slug == plugin.slug) {
                    it.copy(configJson = newConfigJson, promptPreprocessorHook = newPromptHook)
                } else {
                    it
                }
            }
        }
        viewModelScope.launch {
            repository.updateHubPluginConfig(plugin, newConfigJson, newPromptHook)
            _snackbarEvents.tryEmit("Updated configuration for \"${plugin.slug}\"")
        }
    }

    fun uninstallHubPlugin(plugin: LlmHubPluginEntity) {
        _optimisticHubPlugins.update { list -> list.filterNot { it.slug == plugin.slug } }
        _optimisticCustomTools.update { list -> list.filterNot { it.pluginSlug == plugin.slug } }
        viewModelScope.launch {
            repository.uninstallHubPlugin(plugin)
            _snackbarEvents.tryEmit("Uninstalled Hub plugin \"${plugin.slug}\"")
        }
    }

    /**
     * Executes a single tool call (built-in Studio tool, autonomous forged tool, or user-created custom tool)
     * and returns a structured JSON/text result.
     */
    suspend fun executeToolCall(call: LlmToolCall, pipelineDepth: Int = 0): String {
        val freshDbTools = runCatching { repository.getAllLlmToolsOnce() }.getOrDefault(emptyList())
        val tool = freshDbTools.firstOrNull { it.name.equals(call.name, ignoreCase = true) }
            ?: llmTools.value.firstOrNull { it.name.equals(call.name, ignoreCase = true) }
        val argsObj = runCatching { JSONObject(call.argumentsJson) }.getOrElse { JSONObject() }

        return when (call.name.lowercase()) {
            LlmToolForgeEngine.FORGE_TOOL_NAME -> handleForgeToolCall(argsObj, freshDbTools.ifEmpty { llmTools.value }, pipelineDepth)

            "search_wikipedia" -> {
                val query = argsObj.optString("query", "").trim()
                repository.executeWikipediaSearch(query).getOrElse { err ->
                    JSONObject().apply {
                        put("error", err.message ?: "Wikipedia lookup failed")
                        put("query", query)
                    }.toString(2)
                }
            }

            "web_search_instant" -> {
                val query = argsObj.optString("query", "").trim()
                repository.executeWebSearchInstant(query).getOrElse { err ->
                    JSONObject().apply {
                        put("found", false)
                        put("query", query)
                        put("relatedTopics", JSONArray())
                        put("note", "No instant answer for this query (${err.message ?: "offline"})")
                    }.toString(2)
                }
            }

            "get_comfy_server_status" -> {
                val srv = activeServer.value
                val conn = _connectionStatus.value
                val q = _queueState.value
                val includeModels = argsObj.optBoolean("include_models", true)
                val liveSamplers = if (srv != null) {
                    repository.fetchLiveSamplers(srv).onSuccess { fetched ->
                        if (fetched.isNotEmpty() && fetched != conn.capabilities.samplers) {
                            _connectionStatus.update { state ->
                                state.copy(capabilities = state.capabilities.copy(samplers = fetched))
                            }
                        }
                    }.getOrElse {
                        conn.capabilities.samplers.ifEmpty { ServerCapabilities.DEFAULT_SAMPLERS }
                    }
                } else {
                    conn.capabilities.samplers.ifEmpty { ServerCapabilities.DEFAULT_SAMPLERS }
                }

                val extendedModels = if (includeModels && srv != null) {
                    repository.fetchExtendedModelInventory(srv)
                } else {
                    emptyMap()
                }
                val discardedSamplers = repository.getLastDiscardedSamplers()

                JSONObject().apply {
                    put("server_configured", srv != null)
                    put("server_name", srv?.name ?: "None")
                    put("server_url", srv?.baseUrl ?: "")
                    put("is_connected", conn.isConnected)
                    put("last_seen", conn.lastSeenIso.ifBlank { "never" })
                    put("stale", conn.isStale())
                    put("gpu_name", conn.stats?.devices?.firstOrNull()?.name ?: srv?.gpuName.orEmpty())
                    put("vram_total_mb", conn.stats?.devices?.firstOrNull()?.vramTotalMb ?: srv?.vramTotalMb ?: 0)
                    put("vram_free_mb", conn.stats?.devices?.firstOrNull()?.vramFreeMb ?: srv?.vramFreeMb ?: 0)
                    put("queue_running_jobs", q.running.size)
                    put("queue_pending_jobs", q.pending.size)
                    if (discardedSamplers.isNotEmpty()) {
                        put("discarded_samplers", JSONArray(discardedSamplers))
                    }
                    if (includeModels) {
                        val cap = ComfyUiApiClient.MODEL_INVENTORY_CATEGORY_CAP
                        val truncationSummary = JSONObject()
                        fun putCappedCategory(key: String, items: List<String>) {
                            if (items.size > cap) {
                                put(key, JSONArray(items.take(cap)))
                                val meta = JSONObject().apply {
                                    put("truncated", true)
                                    put("total_count", items.size)
                                }
                                put("${key}_meta", meta)
                                truncationSummary.put(key, meta)
                            } else {
                                put(key, JSONArray(items))
                            }
                        }

                        putCappedCategory("checkpoints", conn.capabilities.checkpoints)
                        val diffusionModels = (
                            extendedModels["diffusion_models"].orEmpty() +
                                conn.capabilities.unets +
                                conn.capabilities.ggufUnets
                            ).distinct()
                        if (diffusionModels.isNotEmpty()) {
                            putCappedCategory("diffusion_models", diffusionModels)
                        }
                        putCappedCategory("loras", conn.capabilities.loras)
                        put("samplers", JSONArray(liveSamplers))

                        // CR v3 A-3: Extended model inventory categories (skip 404 categories gracefully)
                        val vaeItems = extendedModels["vae"]
                            ?: conn.capabilities.vaes.takeIf { it.isNotEmpty() }
                        if (vaeItems != null) putCappedCategory("vae", vaeItems)

                        val clipItems = (
                            extendedModels["clip"].orEmpty() +
                                extendedModels["text_encoders"].orEmpty()
                            ).distinct().takeIf { it.isNotEmpty() }
                            ?: conn.capabilities.clips.takeIf { it.isNotEmpty() }
                        if (clipItems != null) putCappedCategory("clip", clipItems)

                        val controlnetItems = extendedModels["controlnet"]
                            ?: conn.capabilities.controlnets.takeIf { it.isNotEmpty() }
                        if (controlnetItems != null) putCappedCategory("controlnet", controlnetItems)

                        val upscaleItems = extendedModels["upscale_models"]
                            ?: conn.capabilities.upscaleModels.takeIf { it.isNotEmpty() }
                        if (upscaleItems != null) putCappedCategory("upscale_models", upscaleItems)

                        if (truncationSummary.length() > 0) {
                            put("models_truncation", truncationSummary)
                        }
                    }
                }.toString(2)
            }

            "switch_image_model" -> {
                val srv = activeServer.value
                val conn = _connectionStatus.value
                val rawCheckpoint = argsObj.optString("checkpoint", "").trim()
                val lorasArr = argsObj.optJSONArray("loras")
                val queueNow = argsObj.optBoolean("queue_immediately", false)

                val liveCheckpoints = if (srv != null && conn.isConnected) {
                    repository.fetchLiveCheckpointsForLoader(srv).getOrNull().orEmpty()
                } else {
                    emptyList()
                }
                val availableCheckpoints = (
                    liveCheckpoints +
                        conn.capabilities.checkpoints +
                        conn.capabilities.unets +
                        conn.capabilities.ggufUnets +
                        CheckpointIntelligenceEngine.curatedCheckpoints().map { it.fileName }
                    ).filter { it.isNotBlank() }.distinct()

                if (rawCheckpoint.isBlank()) {
                    return JSONObject().apply {
                        put("error", "Missing required 'checkpoint' parameter")
                        put("available", JSONArray(availableCheckpoints))
                    }.toString(2)
                }

                val requestedStem = rawCheckpoint.substringBeforeLast('.')
                val matchedCheckpoint = availableCheckpoints.firstOrNull { candidate ->
                    candidate.equals(rawCheckpoint, ignoreCase = true) ||
                        candidate.substringBeforeLast('.').equals(requestedStem, ignoreCase = true)
                }

                if (matchedCheckpoint == null) {
                    return JSONObject().apply {
                        put("error", "Model '$rawCheckpoint' not found in CheckpointLoaderSimple / UNETLoader / UnetLoaderGGUF")
                        put("available", JSONArray(availableCheckpoints))
                    }.toString(2)
                }

                val liveLoras = if (srv != null && conn.isConnected) {
                    repository.fetchLiveLorasForLoader(srv).getOrNull().orEmpty()
                } else {
                    emptyList()
                }
                val availableLoras = (liveLoras + conn.capabilities.loras)
                    .filter { it.isNotBlank() }
                    .distinct()

                val parsedLoraStack = mutableListOf<LoraStackItem>()
                if (lorasArr != null) {
                    for (i in 0 until lorasArr.length()) {
                        val itemObj = lorasArr.optJSONObject(i) ?: continue
                        val rawLoraName = itemObj.optString("name", "").trim()
                        val strength = itemObj.optDouble("strength", 1.0).toFloat().coerceIn(-4.0f, 4.0f)
                        if (rawLoraName.isBlank()) {
                            return JSONObject().apply {
                                put("error", "LoRA entry at index $i is missing 'name'")
                                put("available", JSONArray(availableLoras))
                            }.toString(2)
                        }
                        val resolvedLoraName = if (availableLoras.isNotEmpty()) {
                            val loraStem = rawLoraName.substringBeforeLast('.')
                            val found = availableLoras.firstOrNull { candidate ->
                                candidate.equals(rawLoraName, ignoreCase = true) ||
                                    candidate.substringBeforeLast('.').equals(loraStem, ignoreCase = true)
                            }
                            if (found == null) {
                                return JSONObject().apply {
                                    put("error", "LoRA '$rawLoraName' not found in LoadLoRA")
                                    put("available", JSONArray(availableLoras))
                                }.toString(2)
                            }
                            found
                        } else {
                            rawLoraName
                        }
                        parsedLoraStack.add(
                            LoraStackItem(
                                id = UUID.randomUUID().toString(),
                                loraName = resolvedLoraName,
                                modelStrength = strength,
                                clipStrength = strength
                            )
                        )
                    }
                }

                val profile = CheckpointIntelligenceEngine.analyzeCheckpoint(matchedCheckpoint)
                val compatibility = CheckpointIntelligenceEngine.resolveModelCompatibility(
                    modelName = matchedCheckpoint,
                    capabilities = conn.capabilities,
                    params = _imageState.value.params.copy(
                        modelName = matchedCheckpoint,
                        clipName = "",
                        clipType = "",
                        vaeName = "",
                        weightDtype = ""
                    )
                )
                _imageState.update { current ->
                    current.copy(
                        params = current.params.copy(
                            modelName = matchedCheckpoint,
                            moss = if (profile.isMossFamily) true else current.params.moss,
                            sampler = compatibility.resolvedSampler,
                            scheduler = compatibility.resolvedScheduler,
                            clipName = if (compatibility.usesSplitComponents) compatibility.clipName else "",
                            clipType = if (compatibility.usesSplitComponents) compatibility.clipType else "",
                            vaeName = if (compatibility.usesSplitComponents) compatibility.vaeName else "",
                            weightDtype = if (compatibility.usesSplitComponents) compatibility.weightDtype else ""
                        ),
                        loras = if (lorasArr != null) parsedLoraStack else current.loras
                    )
                }

                // Sync active graph editor nodes if currently inspecting an image workflow
                val currentEditor = _graphEditorState.value
                if (currentEditor.nodes.isNotEmpty() && currentEditor.category != "VIDEO") {
                    val baseJson = WorkflowGraphEngine.serializeGraph(currentEditor.nodes)
                    val (updatedJson, _) = WorkflowGraphEngine.adaptWorkflowForCheckpoint(
                        baseWorkflowJson = baseJson,
                        params = _imageState.value.params,
                        loras = _imageState.value.loras,
                        capabilities = conn.capabilities
                    )
                    _graphEditorState.update {
                        it.copy(nodes = WorkflowGraphEngine.parseGraph(updatedJson), isDirty = true)
                    }
                }

                val actionStatus = if (queueNow && srv != null && conn.isConnected) {
                    queueImageGeneration()
                    "Switched model to '$matchedCheckpoint' (${compatibility.unetLoaderNodeClass}) & queued render on ${srv.name}"
                } else if (queueNow) {
                    "Model & LoRA stack updated in Image Studio (ComfyUI server disconnected — queue skipped)"
                } else {
                    "Model & LoRA stack updated in Image Studio (${compatibility.unetLoaderNodeClass})"
                }

                val resultingState = _imageState.value
                val echoLoras = JSONArray().apply {
                    resultingState.loras.forEach { l ->
                        put(
                            JSONObject().apply {
                                put("name", l.loraName)
                                put("strength", l.modelStrength.toDouble())
                            }
                        )
                    }
                }

                JSONObject().apply {
                    put("status", "success")
                    put("action", actionStatus)
                    put("checkpoint", resultingState.params.modelName)
                    put("requested_checkpoint", rawCheckpoint)
                    put("architecture_family", profile.family.displayName)
                    put("loader_node", profile.loaderKind.primaryNodeClass)
                    put("moss", resultingState.params.moss)
                    put("seed", resultingState.params.seed)
                    put("loras", echoLoras)
                    put("lora_count", resultingState.loras.size)
                    put("resolution", "${resultingState.params.width}x${resultingState.params.height}")
                    put("steps", resultingState.params.steps)
                    put("cfg", resultingState.params.cfg.toDouble())
                    put("sampler", resultingState.params.sampler)
                    put("scheduler", resultingState.params.scheduler)
                }.toString(2)
            }

            "configure_image_studio" -> {
                val currentState = _imageState.value
                val currentParams = currentState.params
                val pos = argsObj.optString("positive_prompt", currentParams.positivePrompt)
                val neg = argsObj.optString("negative_prompt", currentParams.negativePrompt)
                val w = argsObj.optInt("width", currentParams.width).coerceIn(256, 2048)
                val h = argsObj.optInt("height", currentParams.height).coerceIn(256, 2048)
                val steps = argsObj.optInt("steps", currentParams.steps).coerceIn(1, 150)
                val cfg = argsObj.optDouble("cfg", currentParams.cfg.toDouble()).toFloat().coerceIn(1f, 30f)
                val sampler = argsObj.optString("sampler", currentParams.sampler)
                    .ifBlank { currentParams.sampler }
                val mossVal = if (argsObj.has("moss")) {
                    argsObj.optBoolean("moss", false)
                } else {
                    currentParams.moss
                }
                val seedVal = if (argsObj.has("seed")) {
                    val rawSeed = argsObj.optLong("seed", -1L)
                    if (rawSeed < 0L) -1L else rawSeed
                } else {
                    currentParams.seed
                }
                val lockSeedVal = if (argsObj.has("seed")) {
                    seedVal >= 0L
                } else {
                    currentState.lockSeed
                }

                val hasInitImageArg = argsObj.has("init_image_path")
                val newSourceServerFilename: String? = if (hasInitImageArg) {
                    argsObj.optString("init_image_path", "").trim().takeIf { it.isNotEmpty() }
                } else {
                    currentState.sourceServerFilename
                }
                val newSourceImageUri: String? = if (hasInitImageArg) null else currentState.sourceImageUri
                val newMode = when {
                    hasInitImageArg && newSourceServerFilename != null -> ImageMode.IMG2IMG
                    hasInitImageArg && newSourceServerFilename == null -> ImageMode.TXT2IMG
                    else -> currentState.mode
                }
                val denoiseVal = if (argsObj.has("denoise")) {
                    argsObj.optDouble("denoise", 1.0).toFloat().coerceIn(0.0f, 1.0f)
                } else if (hasInitImageArg && newSourceServerFilename == null) {
                    1.0f
                } else {
                    currentParams.denoise
                }
                val batchSizeVal = if (argsObj.has("batch_size")) {
                    argsObj.optInt("batch_size", 1).coerceIn(1, 8)
                } else {
                    currentParams.batchSize
                }
                val queueNow = argsObj.optBoolean("queue_immediately", false)

                _imageState.update { state ->
                    state.copy(
                        mode = newMode,
                        sourceImageUri = newSourceImageUri,
                        sourceServerFilename = newSourceServerFilename,
                        params = state.params.copy(
                            positivePrompt = pos,
                            negativePrompt = neg,
                            width = w,
                            height = h,
                            steps = steps,
                            cfg = cfg,
                            sampler = sampler,
                            moss = mossVal,
                            seed = seedVal,
                            denoise = denoiseVal,
                            batchSize = batchSizeVal
                        ),
                        lockSeed = lockSeedVal
                    )
                }

                val hasActiveServer = activeServer.value?.baseUrl?.isNotBlank() == true
                var queuedPromptId: String? = null
                var queueError: String? = null
                val queuedStatus = if (queueNow && hasActiveServer) {
                    val queueRes = submitImageGenerationJob()
                    queueRes.fold(
                        onSuccess = { (pid, _) ->
                            queuedPromptId = pid
                            "Queued on ${activeServer.value?.name}"
                        },
                        onFailure = { err ->
                            queueError = err.message ?: "Queue failed"
                            "Queue failed: ${err.message}"
                        }
                    )
                } else if (queueNow) {
                    "Parameters applied in Image Studio (configure a ComfyUI server to queue)"
                } else {
                    "Parameters updated in Image Studio"
                }

                val updated = _imageState.value
                JSONObject().apply {
                    put("status", if (queueError != null) "error" else "success")
                    put("action", queuedStatus)
                    if (queuedPromptId != null) put("prompt_id", queuedPromptId)
                    if (queueError != null) put("error", queueError)
                    put("mode", updated.mode.name)
                    put("checkpoint", updated.params.modelName)
                    put("positive_prompt", updated.params.positivePrompt)
                    put("negative_prompt", updated.params.negativePrompt)
                    put("resolution", "${updated.params.width}x${updated.params.height}")
                    put("steps", updated.params.steps)
                    put("cfg", updated.params.cfg.toDouble())
                    put("sampler", updated.params.sampler)
                    put("scheduler", updated.params.scheduler)
                    put("moss", updated.params.moss)
                    put("seed", updated.params.seed)
                    put("init_image_path", updated.sourceServerFilename ?: JSONObject.NULL)
                    put("denoise", updated.params.denoise.toDouble())
                    put("batch_size", updated.params.batchSize)
                }.toString(2)
            }

            "configure_video_studio" -> {
                val currentParams = _videoState.value.params
                val pos = argsObj.optString("positive_prompt", currentParams.positivePrompt)
                val neg = argsObj.optString("negative_prompt", currentParams.negativePrompt)
                val w = argsObj.optInt("width", currentParams.width).coerceIn(256, 1920)
                val h = argsObj.optInt("height", currentParams.height).coerceIn(256, 1920)
                val frames = argsObj.optInt("frame_count", currentParams.frameCount).coerceIn(9, 241)
                val fps = argsObj.optInt("fps", currentParams.fps).coerceIn(8, 60)
                val steps = argsObj.optInt("steps", currentParams.steps).coerceIn(1, 150)
                val cfg = argsObj.optDouble("cfg", currentParams.cfg.toDouble()).toFloat().coerceIn(1f, 30f)
                val seedVal = if (argsObj.has("seed")) {
                    val rawSeed = argsObj.optLong("seed", -1L)
                    if (rawSeed < 0L) -1L else rawSeed
                } else {
                    currentParams.seed
                }
                val lockSeedVal = if (argsObj.has("seed")) {
                    seedVal >= 0L
                } else {
                    _videoState.value.lockSeed
                }
                val queueNow = argsObj.optBoolean("queue_immediately", false)

                _videoState.update { state ->
                    state.copy(
                        params = state.params.copy(
                            positivePrompt = pos,
                            negativePrompt = neg,
                            width = w,
                            height = h,
                            frameCount = frames,
                            fps = fps,
                            steps = steps,
                            cfg = cfg,
                            seed = seedVal
                        ),
                        lockSeed = lockSeedVal
                    )
                }

                val isConnected = activeServer.value != null && _connectionStatus.value.isConnected
                val queuedStatus = if (queueNow && isConnected) {
                    queueVideoGeneration()
                    "Queued video job on ${activeServer.value?.name}"
                } else if (queueNow) {
                    "Parameters applied in Video Studio (connect a ComfyUI server to queue)"
                } else {
                    "Parameters updated in Video Studio"
                }

                val updated = _videoState.value
                JSONObject().apply {
                    put("status", "success")
                    put("action", queuedStatus)
                    put("positive_prompt", updated.params.positivePrompt)
                    put("negative_prompt", updated.params.negativePrompt)
                    put("resolution", "${updated.params.width}x${updated.params.height}")
                    put("frame_count", updated.params.frameCount)
                    put("fps", updated.params.fps)
                    put("steps", updated.params.steps)
                    put("cfg", updated.params.cfg.toDouble())
                    put("seed", updated.params.seed)
                }.toString(2)
            }

            "comfy_api" -> {
                val method = argsObj.optString("method", "GET")
                val path = argsObj.optString("path", "")
                val bodyVal = if (argsObj.has("body") && !argsObj.isNull("body")) argsObj.opt("body") else null
                val bodyJsonString = when (bodyVal) {
                    null -> null
                    is JSONObject -> bodyVal.toString()
                    is JSONArray -> bodyVal.toString()
                    is String -> bodyVal
                    else -> bodyVal.toString()
                }
                val srv = activeServer.value ?: ServerProfileEntity(name = "Unconfigured", baseUrl = "")
                repository.executeScopedComfyApi(
                    server = srv,
                    method = method,
                    rawPath = path,
                    bodyJsonString = bodyJsonString
                )
            }

            "list_workflows_and_gallery" -> {
                val filter = argsObj.optString("category_filter", "ALL").uppercase()
                val wfList = workflows.value.filter { filter == "ALL" || it.category.equals(filter, ignoreCase = true) }
                val wfArr = JSONArray()
                wfList.forEach { wf ->
                    wfArr.put(
                        JSONObject().apply {
                            put("id", wf.id)
                            put("name", wf.name)
                            put("category", wf.category)
                            put("description", wf.description)
                        }
                    )
                }
                val galArr = JSONArray()
                galleryMedia.value.take(8).forEach { media ->
                    galArr.put(
                        JSONObject().apply {
                            put("id", media.id)
                            put("fileName", media.fileName)
                            put("mediaType", media.mediaType)
                            put("promptText", media.promptText.take(100))
                            put("resolution", "${media.width}x${media.height}")
                        }
                    )
                }
                JSONObject().apply {
                    put("workflow_count", wfList.size)
                    put("workflows", wfArr)
                    put("gallery_total_cached", galleryMedia.value.size)
                    put("recent_gallery_items", galArr)
                }.toString(2)
            }

            "calculate_studio_math" -> {
                LlmToolEngine.executeStudioMathTool(call.argumentsJson)
            }

            "speak_with_chatterbox_tts" -> {
                val textToSpeak = argsObj.optString("text", "").trim()
                val requestedVoice = argsObj.optString("voice", "").trim()
                val requestedPreset = argsObj.optString("preset", "").trim()
                var cfg = chatterboxConfig.value
                ChatterboxTtsEngine.findPreset(requestedPreset)?.let { preset ->
                    cfg = ChatterboxTtsEngine.applyPreset(cfg, preset)
                }
                val effectiveVoice = requestedVoice.ifBlank { ChatterboxTtsEngine.activeVoiceId(cfg) }
                val effectiveSpeed = if (argsObj.has("speed")) {
                    argsObj.optDouble("speed", cfg.speed.toDouble()).toFloat().coerceIn(0.5f, 2.0f)
                } else cfg.speed
                val effectiveExag = if (argsObj.has("exaggeration")) {
                    argsObj.optDouble("exaggeration", cfg.exaggeration.toDouble()).toFloat().coerceIn(0.0f, 2.0f)
                } else cfg.exaggeration
                val effectiveCfgWeight = if (argsObj.has("cfg_weight")) {
                    argsObj.optDouble("cfg_weight", cfg.cfgWeight.toDouble()).toFloat().coerceIn(0.0f, 1.0f)
                } else cfg.cfgWeight
                val effectiveTemp = if (argsObj.has("temperature")) {
                    argsObj.optDouble("temperature", cfg.temperature.toDouble()).toFloat().coerceIn(0.1f, 1.5f)
                } else cfg.temperature
                val effectiveSeed = if (argsObj.has("seed")) {
                    argsObj.optInt("seed", cfg.seed).coerceAtLeast(-1)
                } else cfg.seed

                if (textToSpeak.isNotEmpty()) {
                    speakRawTextWithChatterbox(
                        messageId = -2L,
                        rawText = textToSpeak,
                        config = cfg,
                        overrideVoiceId = effectiveVoice,
                        overrideSpeed = effectiveSpeed,
                        overrideExaggeration = effectiveExag,
                        overrideCfgWeight = effectiveCfgWeight,
                        overrideTemperature = effectiveTemp,
                        overrideSeed = effectiveSeed
                    )
                }

                JSONObject().apply {
                    put("status", "success")
                    put("engine", "Chatterbox Neural TTS")
                    put("base_url", cfg.baseUrl)
                    put("dialect", cfg.dialect)
                    put("voice", effectiveVoice)
                    put("speed", effectiveSpeed.toDouble())
                    put("exaggeration", effectiveExag.toDouble())
                    put("cfg_weight", effectiveCfgWeight.toDouble())
                    put("temperature", effectiveTemp.toDouble())
                    put("seed", effectiveSeed)
                    if (requestedPreset.isNotBlank()) put("preset", requestedPreset)
                    put("spoken_text", textToSpeak)
                }.toString(2)
            }

            "configure_chatterbox_tts" -> {
                val action = argsObj.optString("action", "status").trim().lowercase(Locale.US)
                when (action) {
                    "clear_cache" -> {
                        val freed = repository.clearChatterboxAudioCache()
                        _llmChatUiState.update { it.copy(chatterboxCacheBytes = 0L) }
                        JSONObject().apply {
                            put("status", "success")
                            put("action", "clear_cache")
                            put("freed_bytes", freed)
                            put("freed_human", ChatterboxTtsEngine.formatCacheSize(freed))
                        }.toString(2)
                    }

                    "ping" -> {
                        val targetCfg = chatterboxConfig.value.let { cur ->
                            val customUrl = argsObj.optString("base_url", "").trim()
                            val customDialect = argsObj.optString("dialect", "").trim()
                            sanitizeChatterboxConfig(
                                cur.copy(
                                    baseUrl = customUrl.ifBlank { cur.baseUrl },
                                    dialect = customDialect.ifBlank { cur.dialect }
                                )
                            )
                        }
                        val probeRes = repository.probeChatterboxServer(
                            config = targetCfg,
                            activeNode = activeLmNode.value,
                            allowDialectAutoDetect = true
                        )
                        probeRes.fold(
                            onSuccess = { probe ->
                                val mergedVoices = (listOf("default") + probe.voices).distinct()
                                val resolvedUrl = ChatterboxTtsClient.normalizeBaseUrl(
                                    probe.resolvedBaseUrl.ifBlank { targetCfg.baseUrl }
                                )
                                val persistedCfg = targetCfg.copy(
                                    baseUrl = resolvedUrl,
                                    dialect = probe.resolvedDialect,
                                    lastLatencyMs = probe.latencyMs
                                )
                                _optimisticChatterboxConfig.value = persistedCfg
                                _llmChatUiState.update {
                                    it.copy(
                                        chatterboxServerOnline = true,
                                        chatterboxLatencyMs = probe.latencyMs,
                                        chatterboxAvailableVoices = mergedVoices,
                                        chatterboxPredefinedCount = probe.predefinedCount,
                                        chatterboxReferenceCount = probe.referenceCount,
                                        chatterboxModelInfo = probe.modelInfoSummary,
                                        chatterboxStatusNote = "Chatterbox Online · $resolvedUrl · ${probe.latencyMs}ms",
                                        chatterboxLastConnectionError = null
                                    )
                                }
                                JSONObject().apply {
                                    put("status", "healthy")
                                    put("online", true)
                                    put("base_url", resolvedUrl)
                                    put("auto_discovered_url", probe.autoDiscoveredUrl)
                                    put("resolved_dialect", probe.resolvedDialect)
                                    put("auto_detected_dialect", probe.autoDetectedDialect)
                                    put("latency_ms", probe.latencyMs)
                                    put("predefined_count", probe.predefinedCount)
                                    put("reference_clone_count", probe.referenceCount)
                                    put("model_info", probe.modelInfoSummary)
                                    put("last_connection_error", JSONObject.NULL)
                                    put("voices", JSONArray(mergedVoices))
                                }.toString(2)
                            },
                            onFailure = { err ->
                                val errMsg = err.message?.takeIf { it.isNotBlank() }
                                    ?: "Chatterbox TTS server unreachable"
                                _llmChatUiState.update {
                                    it.copy(
                                        chatterboxServerOnline = false,
                                        chatterboxStatusNote = errMsg,
                                        chatterboxLastConnectionError = errMsg
                                    )
                                }
                                JSONObject().apply {
                                    put("status", "offline")
                                    put("online", false)
                                    put("base_url", targetCfg.baseUrl)
                                    put("dialect", targetCfg.dialect)
                                    put("last_connection_error", errMsg)
                                    put("error", errMsg)
                                }.toString(2)
                            }
                        )
                    }

                    "configure" -> {
                        var updated = chatterboxConfig.value
                        val presetName = argsObj.optString("preset", "").trim()
                        ChatterboxTtsEngine.findPreset(presetName)?.let { p ->
                            updated = ChatterboxTtsEngine.applyPreset(updated, p)
                        }
                        if (argsObj.has("base_url") && argsObj.optString("base_url").isNotBlank()) {
                            updated = updated.copy(baseUrl = argsObj.optString("base_url"))
                        }
                        if (argsObj.has("dialect") && argsObj.optString("dialect").isNotBlank()) {
                            updated = updated.copy(dialect = argsObj.optString("dialect"))
                        }
                        if (argsObj.has("voice") && argsObj.optString("voice").isNotBlank()) {
                            updated = updated.copy(voiceId = argsObj.optString("voice"))
                        }
                        if (argsObj.has("exaggeration")) {
                            updated = updated.copy(exaggeration = argsObj.optDouble("exaggeration", updated.exaggeration.toDouble()).toFloat())
                        }
                        if (argsObj.has("cfg_weight")) {
                            updated = updated.copy(cfgWeight = argsObj.optDouble("cfg_weight", updated.cfgWeight.toDouble()).toFloat())
                        }
                        if (argsObj.has("temperature")) {
                            updated = updated.copy(temperature = argsObj.optDouble("temperature", updated.temperature.toDouble()).toFloat())
                        }
                        if (argsObj.has("speed")) {
                            updated = updated.copy(speed = argsObj.optDouble("speed", updated.speed.toDouble()).toFloat())
                        }
                        if (argsObj.has("seed")) {
                            updated = updated.copy(seed = argsObj.optInt("seed", updated.seed))
                        }
                        if (argsObj.has("auto_speak")) {
                            updated = updated.copy(autoSpeakAssistant = argsObj.optBoolean("auto_speak", updated.autoSpeakAssistant))
                        }
                        if (argsObj.has("chunk_long_responses")) {
                            updated = updated.copy(chunkLongResponses = argsObj.optBoolean("chunk_long_responses", updated.chunkLongResponses))
                        }
                        val sanitized = sanitizeChatterboxConfig(updated)
                        _optimisticChatterboxConfig.value = sanitized
                        repository.saveChatterboxConfig(sanitized)
                        JSONObject().apply {
                            put("status", "updated")
                            put("base_url", sanitized.baseUrl)
                            put("dialect", sanitized.dialect)
                            put("voice", sanitized.voiceId)
                            put("exaggeration", sanitized.exaggeration.toDouble())
                            put("cfg_weight", sanitized.cfgWeight.toDouble())
                            put("temperature", sanitized.temperature.toDouble())
                            put("speed", sanitized.speed.toDouble())
                            put("seed", sanitized.seed)
                            put("auto_speak", sanitized.autoSpeakAssistant)
                            put("chunk_long_responses", sanitized.chunkLongResponses)
                        }.toString(2)
                    }

                    else -> {
                        val cfg = chatterboxConfig.value
                        val ui = _llmChatUiState.value
                        val lastErr = ui.chatterboxLastConnectionError
                        val healthStatus = when {
                            ui.chatterboxServerOnline -> "healthy"
                            !lastErr.isNullOrBlank() -> "offline"
                            else -> "untested"
                        }
                        JSONObject().apply {
                            put("status", healthStatus)
                            put("online", ui.chatterboxServerOnline)
                            put("last_connection_error", lastErr ?: JSONObject.NULL)
                            put("base_url", cfg.baseUrl)
                            put("dialect", cfg.dialect)
                            put("voice", cfg.voiceId)
                            put("exaggeration", cfg.exaggeration.toDouble())
                            put("cfg_weight", cfg.cfgWeight.toDouble())
                            put("temperature", cfg.temperature.toDouble())
                            put("speed", cfg.speed.toDouble())
                            put("seed", cfg.seed)
                            put("auto_speak", cfg.autoSpeakAssistant)
                            put("chunk_long_responses", cfg.chunkLongResponses)
                            put("max_chunk_chars", cfg.maxChunkChars)
                            put("latency_ms", ui.chatterboxLatencyMs)
                            put("model_info", ui.chatterboxModelInfo)
                            put("cache_bytes", repository.getChatterboxAudioCacheBytes())
                            put("available_voices", JSONArray(ui.chatterboxAvailableVoices))
                            put("presets", JSONArray(ChatterboxTtsEngine.prosodyPresets().map { it.id }))
                        }.toString(2)
                    }
                }
            }

            "roll_dice" -> {
                LmHubPluginCatalog.executeDiceRollTool(call.argumentsJson)
            }

            "analyze_comfy_checkpoint" -> {
                val requestedName = argsObj.optString("checkpoint_name", "").trim()
                    .ifBlank { _imageState.value.params.modelName }
                val autoApply = argsObj.optBoolean("auto_apply_to_image", false)
                val caps = _connectionStatus.value.capabilities
                val profile = CheckpointIntelligenceEngine.analyzeCheckpoint(requestedName)
                val compatibility = CheckpointIntelligenceEngine.resolveModelCompatibility(
                    modelName = requestedName,
                    capabilities = caps,
                    params = _imageState.value.params.copy(modelName = requestedName)
                )
                if (autoApply) {
                    updateImageParams { current ->
                        CheckpointIntelligenceEngine.applyRecommendedSettingsToParams(
                            current = current,
                            descriptor = profile,
                            capabilities = caps
                        )
                    }
                }
                JSONObject().apply {
                    put("status", "success")
                    put("checkpoint_file", profile.fileName)
                    put("display_name", profile.displayTitle)
                    put("architecture_family", profile.family.displayName)
                    put("architecture_badge", profile.family.badge)
                    put("is_anima_family", profile.isAnimaFamily)
                    put("is_moss_family", profile.isMossFamily)
                    put("loader_node", compatibility.unetLoaderNodeClass)
                    put("uses_split_components", compatibility.usesSplitComponents)
                    if (compatibility.usesSplitComponents) {
                        put("recommended_clip", compatibility.clipName)
                        put("recommended_clip_type", compatibility.clipType)
                        put("recommended_vae", compatibility.vaeName)
                        put("recommended_weight_dtype", compatibility.weightDtype)
                    }
                    put("latent_node", compatibility.latentNodeClass)
                    put("precision", profile.precision.badge)
                    put("estimated_vram", profile.precision.vramHint)
                    put("recommended_resolution", "${profile.family.defaultWidth}x${profile.family.defaultHeight}")
                    put("recommended_steps", profile.family.defaultSteps)
                    put("recommended_cfg", profile.family.defaultCfg.toDouble())
                    put("recommended_sampler", compatibility.resolvedSampler)
                    put("recommended_scheduler", compatibility.resolvedScheduler)
                    put("compatibility_warnings", JSONArray(compatibility.warnings))
                    put("prompt_style_hint", profile.recommendedPromptPrefix.ifBlank { profile.summary })
                    put("auto_applied_to_image_studio", autoApply)
                }.toString(2)
            }

            "inspect_active_node_graph" -> {
                val targetTab = argsObj.optString("target_tab", "").trim().uppercase()
                val filter = argsObj.optString("node_filter", "").trim().lowercase()
                val editorNodes = _graphEditorState.value.nodes

                val (inspectedWorkflowName, activeNodes) = when (targetTab) {
                    "IMAGE" -> {
                        val wfId = _imageState.value.selectedWorkflowId
                        val wf = workflows.value.firstOrNull { it.id == wfId }
                            ?: workflows.value.firstOrNull { it.category == "IMAGE" }
                        val wfJson = wf?.workflowJson ?: StarterWorkflows.sdxlTxt2ImgJson
                        (wf?.name ?: "Image Studio Workflow") to WorkflowGraphEngine.parseGraph(wfJson)
                    }
                    "VIDEO" -> {
                        val wfId = _videoState.value.selectedWorkflowId
                        val wf = workflows.value.firstOrNull { it.id == wfId }
                            ?: workflows.value.firstOrNull { it.category == "VIDEO" }
                        val wfJson = wf?.workflowJson ?: StarterWorkflows.wanTxt2VidJson
                        (wf?.name ?: "Video Studio Workflow") to WorkflowGraphEngine.parseGraph(wfJson)
                    }
                    else -> {
                        if (editorNodes.isNotEmpty()) {
                            _graphEditorState.value.workflowName to editorNodes
                        } else {
                            val wfId = _imageState.value.selectedWorkflowId
                            val wf = workflows.value.firstOrNull { it.id == wfId }
                            val wfJson = wf?.workflowJson ?: StarterWorkflows.sdxlTxt2ImgJson
                            (wf?.name ?: _graphEditorState.value.workflowName) to WorkflowGraphEngine.parseGraph(wfJson)
                        }
                    }
                }

                val filteredNodes = if (filter.isEmpty()) {
                    activeNodes
                } else {
                    activeNodes.filter {
                        it.classType.lowercase().contains(filter) ||
                            it.title.lowercase().contains(filter)
                    }
                }
                val nodesArr = JSONArray()
                filteredNodes.forEach { n ->
                    nodesArr.put(
                        JSONObject().apply {
                            put("id", n.id)
                            put("class_type", n.classType)
                            put("title", n.title)
                            val inputsObj = JSONObject()
                            n.widgetInputs.forEach { w -> inputsObj.put(w.name, w.value) }
                            put("widget_inputs", inputsObj)
                            val linksObj = JSONObject()
                            n.linkInputs.forEach { l -> linksObj.put(l.name, "${l.sourceNodeId}:${l.sourceOutputIndex}") }
                            put("upstream_links", linksObj)
                        }
                    )
                }
                JSONObject().apply {
                    put("status", "success")
                    put("plugin", "comfychair/node-graph-inspector")
                    put("workflow_name", inspectedWorkflowName)
                    put("total_nodes", activeNodes.size)
                    put("matched_nodes", filteredNodes.size)
                    put("nodes", nodesArr)
                }.toString(2)
            }

            "capture_ui" -> {
                val requestedPanel = argsObj.optString("panel", "FULL_APP").trim().uppercase().ifBlank { "FULL_APP" }
                if (requestedPanel !in UiComponentCaptureManager.AVAILABLE_PANELS) {
                    return JSONObject().apply {
                        put("error", "panel_not_found")
                        put("panel", requestedPanel)
                        put("available_panels", JSONArray(UiComponentCaptureManager.AVAILABLE_PANELS))
                    }.toString(2)
                }
                val (scrollSpec, scrollErrorJson) = UiComponentCaptureManager.parseScrollArguments(argsObj)
                if (scrollErrorJson != null || scrollSpec == null) {
                    return scrollErrorJson ?: JSONObject().put("error", "invalid_scroll_offset").toString(2)
                }
                val rawMode = argsObj.optString("mode", "both").trim().lowercase().ifBlank { "both" }
                val mode = if (rawMode in setOf("screenshot", "state", "both")) rawMode else "both"

                val (stateObj, panelSummary) = buildPanelStateAndSummary(requestedPanel)
                if (mode == "state") {
                    UiComponentCaptureManager.assembleCapturePayload(
                        mode = "state",
                        panel = requestedPanel,
                        stateObj = stateObj,
                        panelSummary = panelSummary,
                        captureOutcome = null
                    )
                } else {
                    val outcome = UiComponentCaptureManager.capturePanelOffscreen(
                        panel = requestedPanel,
                        viewModel = this,
                        scrollSpec = scrollSpec
                    )
                    UiComponentCaptureManager.assembleCapturePayload(
                        mode = mode,
                        panel = requestedPanel,
                        stateObj = stateObj,
                        panelSummary = panelSummary,
                        captureOutcome = outcome
                    )
                }
            }

            "project_file" -> {
                val action = argsObj.optString("action", "list").trim()
                val path = argsObj.optString("path", "").trim()
                repository.executeProjectFile(action, path)
            }

            "fetch_url" -> {
                val url = argsObj.optString("url", "").trim()
                ResearchToolsEngine.fetchUrl(url)
            }

            "web_search" -> {
                val query = argsObj.optString("query", "").trim()
                ResearchToolsEngine.webSearch(query)
            }

            "submit_change" -> {
                val resultJson = repository.executeSubmitChange(argsObj)
                refreshChangeRequests()
                resultJson
            }

            "export_workflow_graph" -> {
                val availableWorkflows = workflows.value.ifEmpty {
                    StarterWorkflows.defaultPresets().mapIndexed { idx, wf -> wf.copy(id = (idx + 1).toLong()) }
                }
                val wfId = when {
                    !argsObj.has("workflow_id") -> -1L
                    else -> {
                        val raw = argsObj.opt("workflow_id")
                        when (raw) {
                            is Number -> raw.toLong()
                            is String -> raw.trim().toLongOrNull() ?: -1L
                            else -> -1L
                        }
                    }
                }
                val targetWf = availableWorkflows.firstOrNull { it.id == wfId }
                if (targetWf == null) {
                    JSONObject().apply {
                        put("error", "workflow_not_found")
                        put("workflow_id", wfId)
                        put("available_ids", JSONArray(availableWorkflows.map { it.id }))
                    }.toString(2)
                } else {
                    WorkflowGraphEngine.exportStructuredWorkflowGraph(
                        workflowId = targetWf.id,
                        workflowName = targetWf.name,
                        category = targetWf.category,
                        workflowJson = targetWf.workflowJson
                    )
                }
            }

            else -> {
                if (tool == null) {
                    return JSONObject().apply {
                        put("error", "Unknown tool '${call.name}'")
                    }.toString()
                }
                val extraCtx = mutableMapOf(
                    "active_model" to _lmLinkStatus.value.activeModelId,
                    "active_server" to (activeServer.value?.name ?: "Offline"),
                    "image_prompt" to _imageState.value.params.positivePrompt,
                    "video_prompt" to _videoState.value.params.positivePrompt
                )
                if (tool.pluginSlug.isNotBlank()) {
                    val parentPlugin = hubPlugins.value.firstOrNull { it.slug == tool.pluginSlug }
                    if (parentPlugin != null) {
                        val cfgObj = runCatching { JSONObject(parentPlugin.configJson) }.getOrNull()
                        if (cfgObj != null) {
                            val keys = cfgObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = cfgObj.opt(k)?.toString().orEmpty()
                                extraCtx["config.$k"] = v
                                extraCtx[k] = v
                            }
                        }
                    }
                }
                when (tool.executionType) {
                    "HTTP_REQUEST" -> {
                        repository.executeHttpTool(tool, call.argumentsJson)
                            .getOrElse { err ->
                                JSONObject().apply {
                                    put("error", err.message ?: "HTTP tool request failed")
                                }.toString()
                            }
                    }

                    "STUDIO_ACTION" -> {
                        val rendered = LlmToolEngine.substituteTemplatePlaceholders(
                            template = tool.endpointOrTemplate,
                            argsJson = call.argumentsJson,
                            extraContext = extraCtx
                        )
                        if (rendered.startsWith("video:", ignoreCase = true)) {
                            val cleanPrompt = rendered.removePrefix("video:").removePrefix("VIDEO:").trim()
                            updateVideoParams { it.copy(positivePrompt = cleanPrompt) }
                            JSONObject().apply {
                                put("status", "success")
                                put("studio_target", "VIDEO")
                                put("applied_prompt", cleanPrompt)
                            }.toString(2)
                        } else {
                            val cleanPrompt = rendered.removePrefix("image:").removePrefix("IMAGE:").trim()
                            updateImageParams { it.copy(positivePrompt = cleanPrompt) }
                            JSONObject().apply {
                                put("status", "success")
                                put("studio_target", "IMAGE")
                                put("applied_prompt", cleanPrompt)
                            }.toString(2)
                        }
                    }

                    LlmToolForgeEngine.EXEC_TOOL_PIPELINE -> {
                        LlmToolForgeEngine.executeToolPipeline(
                            toolName = tool.name,
                            pipelineSpecJson = tool.endpointOrTemplate,
                            argsJson = call.argumentsJson,
                            extraContext = extraCtx,
                            currentDepth = pipelineDepth,
                            invokeChildTool = { childCall, nextDepth ->
                                executeToolCall(childCall, nextDepth)
                            }
                        )
                    }

                    LlmToolForgeEngine.EXEC_EXPR_CALCULATOR -> {
                        LlmToolForgeEngine.executeExprCalculator(
                            toolName = tool.name,
                            script = tool.endpointOrTemplate,
                            argsJson = call.argumentsJson
                        )
                    }

                    else -> {
                        LlmToolForgeEngine.executeTemplateTransform(
                            toolName = tool.name,
                            pluginSlug = tool.pluginSlug,
                            templateOrSpec = tool.endpointOrTemplate,
                            argsJson = call.argumentsJson,
                            extraContext = extraCtx
                        )
                    }
                }
            }
        }
    }

    private suspend fun handleForgeToolCall(
        argsObj: JSONObject,
        currentTools: List<LlmToolEntity>,
        pipelineDepth: Int
    ): String {
        if (pipelineDepth > 0) {
            return JSONObject().apply {
                put("status", "error")
                put("error", "forge_tool cannot be invoked from inside a TOOL_PIPELINE.")
            }.toString(2)
        }
        val action = argsObj.optString("action", "list").trim().lowercase(Locale.US)
        return when (action) {
            "list" -> {
                val aiForged = JSONArray()
                val custom = JSONArray()
                val builtIn = JSONArray()
                currentTools.distinctBy { it.name.lowercase(Locale.US) }.forEach { t ->
                    val entry = JSONObject().apply {
                        put("name", t.name)
                        put("display_name", t.displayName)
                        put("execution_type", t.executionType)
                        put("enabled", t.isEnabled)
                        put("description", t.description.take(160))
                    }
                    when {
                        t.isBuiltIn -> builtIn.put(entry)
                        LlmToolForgeEngine.isAiForgedTool(t) -> aiForged.put(entry)
                        else -> custom.put(entry)
                    }
                }
                JSONObject().apply {
                    put("status", "ok")
                    put("ai_forged_count", aiForged.length())
                    put("ai_forged_tools", aiForged)
                    put("custom_tools", custom)
                    put("builtin_count", builtIn.length())
                }.toString(2)
            }

            "inspect" -> {
                val targetName = LlmToolEngine.sanitizeToolName(argsObj.optString("name", ""))
                val found = currentTools.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
                    ?: return JSONObject().apply {
                        put("status", "error")
                        put("error", "Tool '$targetName' not found.")
                    }.toString(2)
                JSONObject().apply {
                    put("status", "ok")
                    put("name", found.name)
                    put("display_name", found.displayName)
                    put("description", found.description)
                    put("execution_type", found.executionType)
                    put("http_method", found.httpMethod)
                    put("endpoint_or_template", found.endpointOrTemplate)
                    put("headers_json", found.headersJson)
                    put("parameters_schema", runCatching { JSONObject(found.parametersSchemaJson) }.getOrDefault(found.parametersSchemaJson))
                    put("is_builtin", found.isBuiltIn)
                    put("is_ai_forged", LlmToolForgeEngine.isAiForgedTool(found))
                    put("enabled", found.isEnabled)
                    put("requires_confirmation", found.requiresConfirmation)
                }.toString(2)
            }

            "delete" -> {
                val targetName = LlmToolEngine.sanitizeToolName(argsObj.optString("name", ""))
                val found = currentTools.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
                    ?: return JSONObject().apply {
                        put("status", "error")
                        put("error", "Tool '$targetName' not found.")
                    }.toString(2)
                if (found.isBuiltIn) {
                    return JSONObject().apply {
                        put("status", "error")
                        put("error", "Cannot delete built-in ComfyChair tool '${found.name}'.")
                    }.toString(2)
                }
                _optimisticCustomTools.update { list -> list.filterNot { it.id == found.id || it.name.equals(found.name, ignoreCase = true) } }
                repository.deleteCustomLlmTool(found.id)
                notifyToast("Removed AI tool: ${found.displayName} (${found.name})")
                JSONObject().apply {
                    put("status", "deleted")
                    put("name", found.name)
                }.toString(2)
            }

            "test" -> {
                val targetName = LlmToolEngine.sanitizeToolName(argsObj.optString("name", ""))
                val found = currentTools.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
                    ?: return JSONObject().apply {
                        put("status", "error")
                        put("error", "Tool '$targetName' not found.")
                    }.toString(2)
                if (found.name.equals(LlmToolForgeEngine.FORGE_TOOL_NAME, ignoreCase = true)) {
                    return JSONObject().apply {
                        put("status", "error")
                        put("error", "Cannot recursively test forge_tool.")
                    }.toString(2)
                }
                val testArgs = when (val raw = argsObj.opt("test_arguments")) {
                    is JSONObject -> raw.toString()
                    is String -> raw.ifBlank { "{}" }
                    else -> "{}"
                }
                val resultOut = executeToolCall(
                    LlmToolCall(id = "forge_test_${found.name}", name = found.name, argumentsJson = testArgs),
                    pipelineDepth = pipelineDepth + 1
                )
                JSONObject().apply {
                    put("status", "tested")
                    put("name", found.name)
                    put("test_arguments", runCatching { JSONObject(testArgs) }.getOrDefault(testArgs))
                    put("result", runCatching { JSONObject(resultOut) }.getOrDefault(resultOut))
                }.toString(2)
            }

            "create", "update" -> {
                val isUpdate = action == "update"
                val builtRes = LlmToolForgeEngine.validateAndBuildTool(
                    argsObj = argsObj,
                    existingTools = currentTools,
                    isUpdate = isUpdate
                )
                builtRes.fold(
                    onSuccess = { candidate ->
                        val insertedId = repository.saveLlmTool(candidate)
                        val persisted = candidate.copy(
                            id = if (candidate.id != 0L) candidate.id else insertedId
                        )
                        _optimisticCustomTools.update { list ->
                            list.filterNot { it.name.equals(persisted.name, ignoreCase = true) } + persisted
                        }
                        notifyToast(
                            if (isUpdate) "AI updated tool: ${persisted.displayName} (${persisted.name})"
                            else "AI forged tool: ${persisted.displayName} (${persisted.name})"
                        )

                        val shouldInvokeNow = argsObj.optBoolean("invoke_immediately", false) ||
                            (argsObj.has("test_arguments") && argsObj.opt("test_arguments") != JSONObject.NULL)
                        val invocationOutput = if (shouldInvokeNow) {
                            val testArgs = when (val raw = argsObj.opt("test_arguments")) {
                                is JSONObject -> raw.toString()
                                is String -> raw.ifBlank { "{}" }
                                else -> "{}"
                            }
                            executeToolCall(
                                LlmToolCall(
                                    id = "forge_run_${persisted.name}",
                                    name = persisted.name,
                                    argumentsJson = testArgs
                                ),
                                pipelineDepth = pipelineDepth + 1
                            )
                        } else {
                            null
                        }

                        JSONObject().apply {
                            put("status", if (isUpdate) "updated" else "created")
                            put("name", persisted.name)
                            put("display_name", persisted.displayName)
                            put("execution_type", persisted.executionType)
                            put("plugin_slug", persisted.pluginSlug)
                            put("callable_immediately", true)
                            put("parameters_schema", runCatching { JSONObject(persisted.parametersSchemaJson) }.getOrDefault(persisted.parametersSchemaJson))
                            if (invocationOutput != null) {
                                put("invocation_result", runCatching { JSONObject(invocationOutput) }.getOrDefault(invocationOutput))
                            } else {
                                put("next_step_hint", "Tool '${persisted.name}' is now registered and active in your OpenAI tools list; invoke '${persisted.name}' directly to complete the user's request.")
                            }
                        }.toString(2)
                    },
                    onFailure = { err ->
                        JSONObject().apply {
                            put("status", "error")
                            put("error", err.message ?: "Failed to forge tool")
                        }.toString(2)
                    }
                )
            }

            else -> JSONObject().apply {
                put("status", "error")
                put("error", "Unsupported forge_tool action '$action'. Use create, update, list, inspect, test, or delete.")
            }.toString(2)
        }
    }

    /**
     * Allows testing any built-in or user-created tool directly inside the Tool Studio sheet.
     */
    fun runManualToolInvocation(toolName: String, argumentsJson: String) {
        viewModelScope.launch {
            val sessionId = _activeChatSessionId.value ?: repository.ensureInitialChatSession().also {
                _activeChatSessionId.value = it
            }
            val call = LlmToolCall(
                id = "manual_${UUID.randomUUID().toString().take(6)}",
                name = toolName,
                argumentsJson = argumentsJson.ifBlank { "{}" }
            )
            _llmChatUiState.update { it.copy(activeToolExecutionName = toolName) }
            val resultText = executeToolCall(call)
            _llmChatUiState.update { it.copy(activeToolExecutionName = null) }

            repository.insertChatMessage(
                LlmChatMessageEntity(
                    sessionId = sessionId,
                    role = "assistant",
                    content = "Invoked tool `$toolName`",
                    toolCallsJson = LlmToolEngine.serializeToolCalls(listOf(call)),
                    modelId = "Manual Tool Runner"
                )
            )
            repository.insertChatMessage(
                LlmChatMessageEntity(
                    sessionId = sessionId,
                    role = "tool",
                    content = resultText,
                    toolCallId = call.id,
                    toolName = call.name,
                    modelId = "Tool Output"
                )
            )
            _snackbarEvents.tryEmit("Executed tool \"$toolName\"")
        }
    }

    // LM Link Connection & Actions
    private fun connectToLmLinkNode(node: LmLinkNodeEntity) {
        val nodeKey = "${node.id}|${node.baseUrl.trim()}|${node.apiKey}|${node.connectionMode}"
        val alreadyConnectedToSameNode = _lmLinkStatus.value.isConnected && lastConnectedLmNodeKey == nodeKey
        lastConnectedLmNodeKey = nodeKey
        _lmLinkStatus.update {
            it.copy(
                isConnecting = !alreadyConnectedToSameNode,
                errorMessage = null,
                activeModelId = node.preferredModelId.ifBlank { it.activeModelId }
            )
        }
        viewModelScope.launch {
            val res = repository.testAndSyncLmNode(node)
            res.onSuccess { (models, latencyMs) ->
                val resolvedModel = when {
                    node.preferredModelId.isNotBlank() && models.any { it.id == node.preferredModelId } ->
                        node.preferredModelId
                    else -> models.firstOrNull { it.state.equals("loaded", ignoreCase = true) }?.id
                        ?: models.firstOrNull()?.id.orEmpty()
                }
                _lmLinkStatus.value = LmLinkStatus(
                    isConnected = true,
                    isConnecting = false,
                    latencyMs = latencyMs,
                    models = models,
                    activeModelId = resolvedModel,
                    errorMessage = null
                )
            }.onFailure { err ->
                _lmLinkStatus.value = LmLinkStatus(
                    isConnected = false,
                    isConnecting = false,
                    latencyMs = 0L,
                    models = emptyList(),
                    activeModelId = node.preferredModelId,
                    errorMessage = err.message ?: "Unable to reach LM Studio via LM Link"
                )
            }
        }
    }

    fun refreshLmLink() {
        val node = activeLmNode.value ?: return
        connectToLmLinkNode(node)
    }

    fun saveLmNode(
        node: LmLinkNodeEntity,
        makeActive: Boolean = true,
        pairComfyUiOnSameHost: Boolean = false
    ) {
        val normalizedUrl = LmStudioApiClient.normalizeBaseUrl(node.baseUrl)
        val uiTuning = _llmChatUiState.value
        val carryForwardUiTuning = node.id == 0L && node.systemPrompt == LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT
        val nodeToSave = node.copy(
            baseUrl = normalizedUrl,
            systemPrompt = if (carryForwardUiTuning) uiTuning.systemPrompt else node.systemPrompt,
            temperature = if (carryForwardUiTuning) uiTuning.temperature else node.temperature,
            maxTokens = if (carryForwardUiTuning) uiTuning.maxTokens else node.maxTokens,
            topP = if (carryForwardUiTuning) uiTuning.topP else node.topP,
            isActive = makeActive
        )
        val optimisticNode = nodeToSave.copy(id = if (nodeToSave.id == 0L) 1L else nodeToSave.id)
        _optimisticLmNodes.value = listOf(optimisticNode)
        viewModelScope.launch {
            val id = repository.saveLmNode(nodeToSave)
            if (makeActive) {
                repository.setActiveLmNode(id)
            }
            if (pairComfyUiOnSameHost) {
                val host = LmStudioApiClient.extractHost(normalizedUrl)
                if (host.isNotBlank() && servers.value.none { ComfyUiApiClient.extractHost(it.baseUrl) == host }) {
                    val pairedServer = ServerProfileEntity(
                        name = "${node.name} (ComfyUI)",
                        baseUrl = "http://$host:8188",
                        isActive = servers.value.isEmpty()
                    )
                    _optimisticServers.value = listOf(pairedServer.copy(id = 1L))
                    repository.saveServer(pairedServer)
                }
            }
            _snackbarEvents.tryEmit(
                if (pairComfyUiOnSameHost) {
                    "Saved LM Link node \"${node.name}\" & paired ComfyUI (:8188)"
                } else {
                    "Saved LM Link node \"${node.name}\""
                }
            )
        }
    }

    fun activateLmNode(nodeId: Long) {
        viewModelScope.launch {
            repository.setActiveLmNode(nodeId)
        }
    }

    fun deleteLmNode(nodeId: Long) {
        _optimisticLmNodes.update { list -> list.filterNot { it.id == nodeId } }
        viewModelScope.launch {
            repository.deleteLmNode(nodeId)
            _snackbarEvents.tryEmit("Removed LM Link node")
        }
    }

    suspend fun testLmNodeDraft(node: LmLinkNodeEntity): Result<Pair<List<LmStudioModelInfo>, Long>> {
        return repository.testAndSyncLmNode(node)
    }

    suspend fun autoDetectLmNodeDraft(
        extraHostHint: String = "",
        apiKey: String = ""
    ): Result<Triple<String, List<LmStudioModelInfo>, Long>> {
        val extraHosts = listOfNotNull(
            extraHostHint.takeIf { it.isNotBlank() },
            activeServer.value?.baseUrl,
            activeLmNode.value?.baseUrl
        )
        return repository.probeAndDetectLmNode(extraHosts, apiKey)
    }

    fun selectActiveLmModel(modelId: String) {
        _lmLinkStatus.update { it.copy(activeModelId = modelId) }
        val node = activeLmNode.value ?: return
        viewModelScope.launch {
            repository.updateLmNodePreferredModel(node.id, modelId)
            _snackbarEvents.tryEmit("Active LM Studio model: $modelId")
        }
    }

    fun loadRemoteLmModel(modelId: String) {
        val node = activeLmNode.value ?: return
        _llmChatUiState.update { it.copy(isLoadingModelAction = true) }
        viewModelScope.launch {
            repository.loadLmModel(node, modelId)
                .onSuccess {
                    _snackbarEvents.tryEmit("Loaded $modelId on ${node.name}")
                    selectActiveLmModel(modelId)
                    connectToLmLinkNode(node.copy(preferredModelId = modelId))
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit("Model load error: ${err.message}")
                }
            _llmChatUiState.update { it.copy(isLoadingModelAction = false) }
        }
    }

    fun unloadRemoteLmModel(modelId: String) {
        val node = activeLmNode.value ?: return
        _llmChatUiState.update { it.copy(isLoadingModelAction = true) }
        viewModelScope.launch {
            repository.unloadLmModel(node, modelId)
                .onSuccess {
                    _snackbarEvents.tryEmit("Unloaded $modelId from VRAM")
                    connectToLmLinkNode(node)
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit("Model unload error: ${err.message}")
                }
            _llmChatUiState.update { it.copy(isLoadingModelAction = false) }
        }
    }

    fun updateLmNodeTuning(
        temperature: Float,
        maxTokens: Int,
        topP: Float,
        systemPrompt: String
    ) {
        val cleanTemp = temperature.coerceIn(0f, 2f)
        val cleanMaxTokens = maxTokens.coerceIn(64, 32768)
        val cleanTopP = topP.coerceIn(0.05f, 1f)
        hasUserModifiedChatTuningInSession = true

        _llmChatUiState.update {
            it.copy(
                systemPrompt = systemPrompt,
                temperature = cleanTemp,
                maxTokens = cleanMaxTokens,
                topP = cleanTopP
            )
        }

        val currentNode = activeLmNode.value
        if (currentNode != null) {
            val updatedNode = currentNode.copy(
                temperature = cleanTemp,
                maxTokens = cleanMaxTokens,
                topP = cleanTopP,
                systemPrompt = systemPrompt
            )
            _optimisticLmNodes.update { list ->
                val baseList = list.ifEmpty { lmNodes.value }
                baseList.map { if (it.id == currentNode.id) updatedNode else it }
            }
        }

        viewModelScope.launch {
            repository.setChatTuningPreferences(
                systemPrompt = systemPrompt,
                temperature = cleanTemp,
                maxTokens = cleanMaxTokens,
                topP = cleanTopP
            )
            if (currentNode != null) {
                repository.updateLmNodeTuning(
                    nodeId = currentNode.id,
                    systemPrompt = systemPrompt,
                    temperature = cleanTemp,
                    maxTokens = cleanMaxTokens,
                    topP = cleanTopP
                )
            }
            _snackbarEvents.tryEmit("Saved System Prompt & LLM sampling")
        }
    }

    fun saveCustomSystemPrompt(
        persona: com.example.ui.components.CustomAiPersona,
        applyImmediately: Boolean = true
    ) {
        val cleanTitle = persona.title.trim().ifBlank { "Saved Prompt ${savedSystemPrompts.value.size + 1}" }
        val cleanPrompt = persona.systemPrompt.trim()
        if (cleanPrompt.isBlank()) return

        val existing = savedSystemPrompts.value
        val existingMatch = existing.firstOrNull { it.title.equals(cleanTitle, ignoreCase = true) }
        val normalized = persona.copy(
            id = existingMatch?.id ?: persona.id.ifBlank { "sysprompt_${System.currentTimeMillis()}" },
            title = cleanTitle,
            badge = "Saved",
            systemPrompt = cleanPrompt,
            temperature = persona.temperature.coerceIn(0f, 2f)
        )
        val updated = listOf(normalized) + existing.filterNot {
            it.id == normalized.id || it.title.equals(cleanTitle, ignoreCase = true)
        }
        _optimisticSavedSystemPrompts.value = updated
        viewModelScope.launch {
            repository.setSavedSystemPrompts(updated)
        }
        if (applyImmediately) {
            val currentState = _llmChatUiState.value
            updateLmNodeTuning(
                temperature = normalized.temperature,
                maxTokens = currentState.maxTokens,
                topP = currentState.topP,
                systemPrompt = normalized.systemPrompt
            )
        } else {
            _snackbarEvents.tryEmit("Saved system prompt \"$cleanTitle\"")
        }
    }

    fun deleteCustomSystemPrompt(id: String) {
        val updated = savedSystemPrompts.value.filterNot { it.id == id }
        _optimisticSavedSystemPrompts.value = updated
        viewModelScope.launch {
            repository.setSavedSystemPrompts(updated)
            _snackbarEvents.tryEmit("Deleted saved system prompt")
        }
    }

    // Standalone LLM Chat Session & Autonomous Tool Loop Actions
    fun createNewChatSession(title: String = "New LM Link Chat") {
        stopChatterboxSpeech()
        val node = activeLmNode.value
        val modelId = _lmLinkStatus.value.activeModelId.ifBlank { node?.preferredModelId.orEmpty() }
        viewModelScope.launch {
            val id = repository.createChatSession(
                title = title,
                nodeId = node?.id,
                modelId = modelId
            )
            _activeChatSessionId.value = id
        }
    }

    fun selectChatSession(sessionId: Long) {
        if (_activeChatSessionId.value != sessionId) {
            stopChatterboxSpeech()
        }
        _activeChatSessionId.value = sessionId
    }

    fun deleteChatSession(sessionId: Long) {
        stopChatterboxSpeech()
        viewModelScope.launch {
            repository.deleteChatSession(sessionId)
            val remaining = chatSessions.value.filterNot { it.id == sessionId }
            if (remaining.isEmpty()) {
                val newId = repository.ensureInitialChatSession()
                _activeChatSessionId.value = newId
            } else if (_activeChatSessionId.value == sessionId) {
                _activeChatSessionId.value = remaining.first().id
            }
        }
    }

    fun clearActiveChatHistory() {
        val sessionId = _activeChatSessionId.value ?: return
        stopChatterboxSpeech()
        viewModelScope.launch {
            repository.clearChatSessionMessages(sessionId)
            _llmChatUiState.update { it.copy(pendingApprovalCalls = emptyList()) }
            _snackbarEvents.tryEmit("Cleared conversation messages")
        }
    }

    fun deleteChatMessage(message: LlmChatMessageEntity) {
        if (_llmChatUiState.value.speakingMessageId == message.id ||
            _llmChatUiState.value.synthesizingTtsMessageId == message.id
        ) {
            stopChatterboxSpeech()
        }
        viewModelScope.launch {
            message.ttsAudioFilePath?.let { path ->
                runCatching { File(path).delete() }
            }
            repository.deleteChatMessage(message.id)
            refreshChatterboxCacheSize()
            _snackbarEvents.tryEmit("Deleted message")
        }
    }

    fun editChatMessage(
        message: LlmChatMessageEntity,
        newContent: String,
        resendIfUser: Boolean = false
    ) {
        val cleaned = newContent.trim()
        if (cleaned.isEmpty()) {
            _snackbarEvents.tryEmit("Message cannot be empty")
            return
        }
        if (_llmChatUiState.value.speakingMessageId == message.id ||
            _llmChatUiState.value.synthesizingTtsMessageId == message.id
        ) {
            stopChatterboxSpeech()
        }
        if (resendIfUser && _llmChatUiState.value.isStreaming) {
            stopChatStreaming()
        }

        val updatedMsg = message.copy(
            content = cleaned,
            ttsAudioFilePath = null,
            ttsVoiceId = ""
        )

        if (!resendIfUser || message.role != "user") {
            viewModelScope.launch {
                message.ttsAudioFilePath?.let { path -> runCatching { File(path).delete() } }
                repository.updateChatMessage(updatedMsg)
                _snackbarEvents.tryEmit("Updated message")
            }
            return
        }

        val node = activeLmNode.value
        if (node == null) {
            viewModelScope.launch {
                repository.updateChatMessage(updatedMsg)
                _snackbarEvents.tryEmit("Updated message (connect an LM Studio node to resend)")
            }
            return
        }

        activeChatStreamJob = viewModelScope.launch {
            message.ttsAudioFilePath?.let { path -> runCatching { File(path).delete() } }
            repository.updateChatMessage(updatedMsg)
            val allInSession = repository.getMessagesForSessionOnce(message.sessionId)
            val subsequent = allInSession.filter { it.id > message.id }
            for (msg in subsequent) {
                msg.ttsAudioFilePath?.let { path -> runCatching { File(path).delete() } }
                repository.deleteChatMessage(msg.id)
            }
            _llmChatUiState.update { it.copy(pendingApprovalCalls = emptyList()) }

            val modelId = _lmLinkStatus.value.activeModelId.ifBlank { node.preferredModelId }
            val currentSession = chatSessions.value.firstOrNull { it.id == message.sessionId }
            val autoTitle = currentSession?.title ?: cleaned.take(38)

            try {
                val uiTuning = _llmChatUiState.value
                val effectiveNode = node.copy(
                    systemPrompt = uiTuning.systemPrompt,
                    temperature = uiTuning.temperature,
                    maxTokens = uiTuning.maxTokens,
                    topP = uiTuning.topP
                )
                runAutonomousTurnLoop(
                    sessionId = message.sessionId,
                    node = effectiveNode,
                    modelId = modelId,
                    autoTitle = autoTitle,
                    startingStep = 0
                )
            } finally {
                _llmChatUiState.update {
                    it.copy(
                        isStreaming = false,
                        streamingMessageId = null,
                        activeToolExecutionName = null,
                        currentAutonomousStep = 0
                    )
                }
            }
        }
    }

    fun regenerateChatMessage(targetMessage: LlmChatMessageEntity) {
        val node = activeLmNode.value
        if (node == null) {
            _snackbarEvents.tryEmit("Connect an LM Link / LM Studio node first")
            return
        }
        stopChatterboxSpeech()
        if (_llmChatUiState.value.isStreaming) {
            stopChatStreaming()
        }

        activeChatStreamJob = viewModelScope.launch {
            val sessionId = targetMessage.sessionId
            val allInSession = repository.getMessagesForSessionOnce(sessionId)
            val anchorUserMsg = if (targetMessage.role == "user") {
                targetMessage
            } else {
                allInSession.lastOrNull { it.role == "user" && it.id <= targetMessage.id }
                    ?: allInSession.lastOrNull { it.role == "user" }
            }

            if (anchorUserMsg == null) {
                _snackbarEvents.tryEmit("No user prompt found to regenerate from")
                return@launch
            }

            val toRemove = allInSession.filter { it.id > anchorUserMsg.id }
            for (msg in toRemove) {
                msg.ttsAudioFilePath?.let { path -> runCatching { File(path).delete() } }
                repository.deleteChatMessage(msg.id)
            }
            _llmChatUiState.update { it.copy(pendingApprovalCalls = emptyList()) }

            val modelId = _lmLinkStatus.value.activeModelId.ifBlank { node.preferredModelId }
            val currentSession = chatSessions.value.firstOrNull { it.id == sessionId }
            val autoTitle = currentSession?.title ?: anchorUserMsg.content.take(38)

            try {
                val uiTuning = _llmChatUiState.value
                val effectiveNode = node.copy(
                    systemPrompt = uiTuning.systemPrompt,
                    temperature = uiTuning.temperature,
                    maxTokens = uiTuning.maxTokens,
                    topP = uiTuning.topP
                )
                runAutonomousTurnLoop(
                    sessionId = sessionId,
                    node = effectiveNode,
                    modelId = modelId,
                    autoTitle = autoTitle,
                    startingStep = 0
                )
            } finally {
                _llmChatUiState.update {
                    it.copy(
                        isStreaming = false,
                        streamingMessageId = null,
                        activeToolExecutionName = null,
                        currentAutonomousStep = 0
                    )
                }
            }
        }
    }

    fun setChatAttachedImageUri(uri: Uri?) {
        _llmChatUiState.update { it.copy(attachedImageUri = uri?.toString()) }
    }

    fun stopChatStreaming() {
        activeChatStreamJob?.cancel()
        activeChatStreamJob = null
        _llmChatUiState.update {
            it.copy(
                isStreaming = false,
                streamingMessageId = null,
                activeToolExecutionName = null,
                currentAutonomousStep = 0
            )
        }
    }

    fun approvePendingToolCalls() {
        val pending = _llmChatUiState.value.pendingApprovalCalls
        if (pending.isEmpty()) return
        val node = activeLmNode.value ?: return
        val sessionId = _activeChatSessionId.value ?: return
        val modelId = _lmLinkStatus.value.activeModelId.ifBlank { node.preferredModelId }

        _llmChatUiState.update { it.copy(pendingApprovalCalls = emptyList()) }
        activeChatStreamJob = viewModelScope.launch {
            try {
                for (toolCall in pending) {
                    _llmChatUiState.update {
                        it.copy(
                            isStreaming = true,
                            activeToolExecutionName = toolCall.name,
                            currentAutonomousStep = 1
                        )
                    }
                    val resultText = executeToolCall(toolCall)
                    repository.insertChatMessage(
                        LlmChatMessageEntity(
                            sessionId = sessionId,
                            role = "tool",
                            content = resultText,
                            toolCallId = toolCall.id,
                            toolName = toolCall.name,
                            modelId = modelId
                        )
                    )
                }
                _llmChatUiState.update { it.copy(activeToolExecutionName = null) }
                runAutonomousTurnLoop(
                    sessionId = sessionId,
                    node = node,
                    modelId = modelId,
                    autoTitle = chatSessions.value.firstOrNull { it.id == sessionId }?.title ?: "LM Link Chat",
                    startingStep = 1
                )
            } finally {
                _llmChatUiState.update {
                    it.copy(
                        isStreaming = false,
                        streamingMessageId = null,
                        activeToolExecutionName = null,
                        currentAutonomousStep = 0
                    )
                }
            }
        }
    }

    fun dismissPendingToolCalls() {
        _llmChatUiState.update { it.copy(pendingApprovalCalls = emptyList()) }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        val attachedUri = _llmChatUiState.value.attachedImageUri
        if (text.isEmpty() && attachedUri == null) return

        val node = activeLmNode.value
        if (node == null) {
            _snackbarEvents.tryEmit("Connect an LM Link / LM Studio node first")
            return
        }

        if (_llmChatUiState.value.isStreaming) {
            stopChatStreaming()
        }

        activeChatStreamJob = viewModelScope.launch {
            val sessionId = _activeChatSessionId.value ?: repository.ensureInitialChatSession().also {
                _activeChatSessionId.value = it
            }
            val modelId = _lmLinkStatus.value.activeModelId.ifBlank { node.preferredModelId }

            val promptContent = if (text.isNotEmpty()) text else "Analyze this image and describe it in detail for a ComfyUI workflow."
            val userMsg = LlmChatMessageEntity(
                sessionId = sessionId,
                role = "user",
                content = promptContent,
                modelId = modelId,
                attachedImagePath = attachedUri
            )
            repository.insertChatMessage(userMsg)
            _llmChatUiState.update { it.copy(attachedImageUri = null, pendingApprovalCalls = emptyList()) }

            val historySnapshot = repository.getMessagesForSessionOnce(sessionId)
            val currentSession = chatSessions.value.firstOrNull { it.id == sessionId }
            val autoTitle = if (historySnapshot.size <= 1) {
                promptContent.take(38).let { if (promptContent.length > 38) "$it…" else it }
            } else {
                currentSession?.title ?: "LM Link Chat"
            }

            try {
                val uiTuning = _llmChatUiState.value
                val effectiveNode = node.copy(
                    systemPrompt = uiTuning.systemPrompt,
                    temperature = uiTuning.temperature,
                    maxTokens = uiTuning.maxTokens,
                    topP = uiTuning.topP
                )
                runAutonomousTurnLoop(
                    sessionId = sessionId,
                    node = effectiveNode,
                    modelId = modelId,
                    autoTitle = autoTitle,
                    startingStep = 0
                )
            } finally {
                _llmChatUiState.update {
                    it.copy(
                        isStreaming = false,
                        streamingMessageId = null,
                        activeToolExecutionName = null,
                        currentAutonomousStep = 0
                    )
                }
            }
        }
    }

    /**
     * Executes up to `maxAutonomousSteps` rounds of LLM streaming -> tool invocation -> tool output feedback.
     */
    private suspend fun runAutonomousTurnLoop(
        sessionId: Long,
        node: LmLinkNodeEntity,
        modelId: String,
        autoTitle: String,
        startingStep: Int
    ) {
        val maxSteps = if (_llmChatUiState.value.autonomousMode) {
            _llmChatUiState.value.maxAutonomousSteps.coerceIn(1, 12)
        } else {
            1
        }
        var step = startingStep

        while (step <= maxSteps) {
            val placeholderAssistant = LlmChatMessageEntity(
                sessionId = sessionId,
                role = "assistant",
                content = "",
                reasoningContent = "",
                modelId = modelId
            )
            val assistantMsgId = repository.insertChatMessage(placeholderAssistant)

            _llmChatUiState.update {
                it.copy(
                    isStreaming = true,
                    streamingMessageId = assistantMsgId,
                    streamingContent = "",
                    streamingReasoning = "",
                    liveTokensPerSec = 0f,
                    liveTotalTokens = 0,
                    currentAutonomousStep = step
                )
            }

            val historyForTurn = repository.getMessagesForSessionOnce(sessionId)
                .filterNot { it.id == assistantMsgId }
            val activeTools = if (_llmChatUiState.value.toolUseEnabled && step < maxSteps) {
                val freshDb = runCatching { repository.getAllLlmToolsOnce() }.getOrDefault(emptyList())
                val merged = if (freshDb.isNotEmpty()) {
                    val dbNames = freshDb.map { it.name.lowercase(Locale.US) }.toSet()
                    freshDb + _optimisticCustomTools.value.filter { it.name.lowercase(Locale.US) !in dbNames }
                } else {
                    llmTools.value
                }
                merged
                    .filter { it.isEnabled }
                    .distinctBy { it.name.lowercase(Locale.US) }
            } else {
                emptyList()
            }
            val activeHooks = buildPersistentContextHooks()

            try {
                val result = repository.streamLmChat(
                    node = node,
                    modelId = modelId,
                    history = historyForTurn,
                    enabledTools = activeTools,
                    activePluginHooks = activeHooks
                ) { update ->
                    _llmChatUiState.update { state ->
                        state.copy(
                            streamingContent = update.fullContent,
                            streamingReasoning = update.fullReasoning,
                            liveTokensPerSec = update.tokensPerSec,
                            liveTotalTokens = update.totalTokens
                        )
                    }
                }

                var shouldContinueAutonomousLoop = false

                result.onSuccess { finalUpdate ->
                    val toolCalls = finalUpdate.toolCalls
                    val serializedCalls = LlmToolEngine.serializeToolCalls(toolCalls)
                    val displayContent = when {
                        finalUpdate.fullContent.isNotBlank() -> finalUpdate.fullContent
                        toolCalls.isNotEmpty() -> "Calling ${toolCalls.joinToString { "`${it.name}`" }}…"
                        else -> "(Empty response from model)"
                    }

                    val updatedAssistantMessage = placeholderAssistant.copy(
                        id = assistantMsgId,
                        content = displayContent,
                        reasoningContent = finalUpdate.fullReasoning,
                        tokensPerSec = finalUpdate.tokensPerSec,
                        totalTokens = finalUpdate.totalTokens,
                        toolCallsJson = serializedCalls,
                        modelId = modelId
                    )
                    repository.updateChatMessage(updatedAssistantMessage)

                    val currentSession = chatSessions.value.firstOrNull { it.id == sessionId }
                    if (currentSession != null) {
                        repository.updateChatSession(
                            currentSession.copy(
                                title = autoTitle,
                                nodeId = node.id,
                                modelId = modelId,
                                lastMessagePreview = displayContent.take(80),
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }

                    if (toolCalls.isNotEmpty() && _llmChatUiState.value.toolUseEnabled) {
                        val anyRequiresManualApproval = !_llmChatUiState.value.autonomousMode ||
                            toolCalls.any { tc ->
                                llmTools.value.firstOrNull { it.name.equals(tc.name, ignoreCase = true) }
                                    ?.requiresConfirmation == true
                            }

                        if (anyRequiresManualApproval) {
                            _llmChatUiState.update { it.copy(pendingApprovalCalls = toolCalls) }
                            shouldContinueAutonomousLoop = false
                        } else if (step < maxSteps) {
                            for (tc in toolCalls) {
                                _llmChatUiState.update {
                                    it.copy(
                                        activeToolExecutionName = tc.name,
                                        currentAutonomousStep = step + 1
                                    )
                                }
                                val toolOutput = executeToolCall(tc)
                                repository.insertChatMessage(
                                    LlmChatMessageEntity(
                                        sessionId = sessionId,
                                        role = "tool",
                                        content = toolOutput,
                                        toolCallId = tc.id,
                                        toolName = tc.name,
                                        modelId = modelId
                                    )
                                )
                            }
                            _llmChatUiState.update { it.copy(activeToolExecutionName = null) }
                            shouldContinueAutonomousLoop = true
                        }
                    }

                    if (!shouldContinueAutonomousLoop &&
                        chatterboxConfig.value.autoSpeakAssistant &&
                        finalUpdate.fullContent.isNotBlank()
                    ) {
                        speakChatMessageWithChatterbox(updatedAssistantMessage)
                    }
                }.onFailure { err ->
                    val partialContent = _llmChatUiState.value.streamingContent
                    val partialReasoning = _llmChatUiState.value.streamingReasoning
                    val errorNote = if (partialContent.isNotBlank()) {
                        "$partialContent\n\n[Stream interrupted: ${err.message}]"
                    } else {
                        "LM Link error: ${err.message ?: "Connection failed"}. Verify LM Studio server is running (`lms server start` / `lms link enable`)."
                    }
                    repository.updateChatMessage(
                        placeholderAssistant.copy(
                            id = assistantMsgId,
                            content = errorNote,
                            reasoningContent = partialReasoning,
                            isError = true
                        )
                    )
                    _snackbarEvents.tryEmit("LM Link error: ${err.message}")
                    shouldContinueAutonomousLoop = false
                }

                if (!shouldContinueAutonomousLoop) {
                    break
                }
                step++
            } catch (ce: CancellationException) {
                val partialContent = _llmChatUiState.value.streamingContent
                val partialReasoning = _llmChatUiState.value.streamingReasoning
                repository.updateChatMessage(
                    placeholderAssistant.copy(
                        id = assistantMsgId,
                        content = if (partialContent.isNotBlank()) "$partialContent … [Stopped]" else "[Generation stopped]",
                        reasoningContent = partialReasoning,
                        tokensPerSec = _llmChatUiState.value.liveTokensPerSec,
                        totalTokens = _llmChatUiState.value.liveTotalTokens
                    )
                )
                throw ce
            }
        }
    }

    /**
     * Builds a live snapshot of ComfyChair's Image Studio, Video Studio, Checkpoint Intelligence,
     * and ComfyUI server state so LocalMind LLM always has real-time context of the studio.
     */
    fun buildLiveStudioContextHook(nowMs: Long = System.currentTimeMillis()): String {
        val server = activeServer.value
        val conn = _connectionStatus.value
        val img = _imageState.value.params
        val vid = _videoState.value.params
        val ckpt = CheckpointIntelligenceEngine.analyzeCheckpoint(img.modelName)
        val lastSeenLabel = conn.lastSeenIso.ifBlank { "never" }
        val staleFlag = conn.isStale(nowMs)
        val serverSummary = if (server != null) {
            "${server.name} (${server.baseUrl}, connected=${conn.isConnected}, last_seen=$lastSeenLabel, stale=$staleFlag, queue=${_queueState.value.totalCount})"
        } else {
            "No ComfyUI server active (last_seen=$lastSeenLabel, stale=$staleFlag)"
        }
        return buildString {
            append("[ComfyChair Live Studio Context] ")
            append("Server: $serverSummary | ")
            append("Image Studio: mode=${_imageState.value.mode.label}, ")
            append("checkpoint=${ckpt.fileName} (${ckpt.family.displayName}, loader=${ckpt.loaderKind.primaryNodeClass}, moss=${img.moss || ckpt.isMossFamily}), ")
            append("loras=${_imageState.value.loras.size}, seed=${img.seed}, ")
            append("res=${img.width}x${img.height}, steps=${img.steps}, cfg=${img.cfg}, sampler=${img.sampler}/${img.scheduler}, ")
            append("prompt=\"${img.positivePrompt.take(140)}\" | ")
            append("Checkpoint Prompt Style Hint: ${ckpt.recommendedPromptPrefix.ifBlank { ckpt.summary }} | ")
            append("Video Studio: mode=${_videoState.value.mode.label}, model=${vid.modelName}, ")
            append("seed=${vid.seed}, res=${vid.width}x${vid.height}, frames=${vid.frameCount}@${vid.fps}fps, ")
            append("prompt=\"${vid.positivePrompt.take(120)}\"")
        }
    }

    /**
     * CR v4 D-3: Builds the persistent LM Link preprocessed context hooks injected into every chat session,
     * always starting with the verbatim standing operating protocol directive followed by live studio state.
     */
    fun buildPersistentContextHooks(nowMs: Long = System.currentTimeMillis()): List<String> = buildList {
        add(STANDING_OPERATING_PROTOCOL)
        add(SESSION_STANDING_OPERATING_PROTOCOL)
        add(buildLiveStudioContextHook(nowMs))
        hubPlugins.value
            .filter { it.isEnabled && it.promptPreprocessorHook.isNotBlank() }
            .forEach { add("[${it.slug}] ${it.promptPreprocessorHook}") }
    }

    /**
     * CR v3 Section B: Builds live ViewModel-backed state JSON and a single-line human-readable
     * `panel_summary` for `capture_ui` without mutating the user's active tab.
     */
    fun buildPanelStateAndSummary(panel: String): Pair<JSONObject, String> {
        val vis = _uiVisibilitySnapshot.value
        val srv = activeServer.value
        val conn = _connectionStatus.value
        val img = _imageState.value
        val vid = _videoState.value
        val media = galleryMedia.value
        val graph = _graphEditorState.value
        val allWfs = workflows.value.ifEmpty {
            StarterWorkflows.defaultPresets().mapIndexed { idx, wf -> wf.copy(id = (idx + 1).toLong()) }
        }
        val prefs = preferences.value

        fun buildVisibleToastsJsonArray(): JSONArray = JSONArray().apply {
            vis.visibleToasts.forEach { toast ->
                put(
                    JSONObject().apply {
                        put("message", toast.message)
                        put("count", toast.count)
                    }
                )
            }
        }

        fun buildImageObj(): JSONObject {
            val p = img.params
            val ckpt = CheckpointIntelligenceEngine.analyzeCheckpoint(p.modelName)
            val lorasArr = JSONArray().apply {
                img.loras.forEach { lora ->
                    put(
                        JSONObject().apply {
                            put("name", lora.loraName)
                            put("model_strength", lora.modelStrength.toDouble())
                            put("clip_strength", lora.clipStrength.toDouble())
                        }
                    )
                }
            }
            return JSONObject().apply {
                put("mode", img.mode.name)
                put("mode_label", img.mode.label)
                put("model", p.modelName)
                put("checkpoint_family", ckpt.family.displayName)
                put("loader_kind", ckpt.loaderKind.primaryNodeClass)
                put("moss", p.moss)
                put("seed", p.seed)
                put("lock_seed", img.lockSeed)
                put("width", p.width)
                put("height", p.height)
                put("steps", p.steps)
                put("cfg", p.cfg.toDouble())
                put("sampler", p.sampler)
                put("scheduler", p.scheduler)
                put("denoise", p.denoise.toDouble())
                put("positive_prompt", p.positivePrompt)
                put("negative_prompt", p.negativePrompt)
                put("loras", lorasArr)
                put("source_image_attached", img.sourceImageUri != null || img.sourceServerFilename != null)
                put("mask_attached", img.maskFilePath != null)
                put("selected_workflow_id", img.selectedWorkflowId ?: JSONObject.NULL)
                put("is_generating", _executionProgress.value.isRunning)
                put("active_tab", vis.activeTab)
                put("open_dialogs", JSONArray(vis.openDialogs))
                put("visible_toasts", buildVisibleToastsJsonArray())
                put("visible_toasts_overflow", vis.overflowToastCount)
            }
        }

        fun buildVideoObj(): JSONObject {
            val p = vid.params
            val lorasArr = JSONArray().apply {
                vid.loras.forEach { lora ->
                    put(
                        JSONObject().apply {
                            put("name", lora.loraName)
                            put("model_strength", lora.modelStrength.toDouble())
                            put("clip_strength", lora.clipStrength.toDouble())
                        }
                    )
                }
            }
            return JSONObject().apply {
                put("mode", vid.mode.name)
                put("mode_label", vid.mode.label)
                put("model", p.modelName)
                put("seed", p.seed)
                put("lock_seed", vid.lockSeed)
                put("width", p.width)
                put("height", p.height)
                put("frame_count", p.frameCount)
                put("fps", p.fps)
                put("steps", p.steps)
                put("cfg", p.cfg.toDouble())
                put("sampler", p.sampler)
                put("scheduler", p.scheduler)
                put("positive_prompt", p.positivePrompt)
                put("negative_prompt", p.negativePrompt)
                put("loras", lorasArr)
                put("keyframe_attached", vid.keyframeImageUri != null || vid.keyframeServerFilename != null)
                put("selected_workflow_id", vid.selectedWorkflowId ?: JSONObject.NULL)
                put("active_tab", vis.activeTab)
                put("open_dialogs", JSONArray(vis.openDialogs))
                put("visible_toasts", buildVisibleToastsJsonArray())
                put("visible_toasts_overflow", vis.overflowToastCount)
            }
        }

        return when (panel) {
            "IMAGE_STUDIO" -> {
                val p = img.params
                val summary = "IMAGE_STUDIO: ${img.mode.label} · ${p.modelName.ifBlank { "default" }} · " +
                    "${p.width}x${p.height} · ${p.steps} steps · cfg ${p.cfg} · ${p.sampler}/${p.scheduler} · " +
                    "moss ${if (p.moss) "on" else "off"} · seed ${p.seed} · ${img.loras.size} LoRA(s)"
                buildImageObj() to summary
            }

            "VIDEO_STUDIO" -> {
                val p = vid.params
                val summary = "VIDEO_STUDIO: ${vid.mode.label} · ${p.modelName.ifBlank { "default" }} · " +
                    "${p.width}x${p.height} · ${p.frameCount}f@${p.fps}fps · seed ${p.seed} · ${vid.loras.size} LoRA(s)"
                buildVideoObj() to summary
            }

            "GALLERY" -> {
                val imageCount = media.count { it.mediaType.equals("IMAGE", ignoreCase = true) }
                val videoCount = media.count { it.mediaType.equals("VIDEO", ignoreCase = true) }
                val recentArr = JSONArray().apply {
                    media.take(10).forEach { item ->
                        put(
                            JSONObject().apply {
                                put("id", item.id)
                                put("file_name", item.fileName)
                                put("media_type", item.mediaType)
                                put("model_name", item.modelName)
                                put("width", item.width)
                                put("height", item.height)
                                put("seed", item.seed)
                            }
                        )
                    }
                }
                val obj = JSONObject().apply {
                    put("total_items", media.size)
                    put("image_count", imageCount)
                    put("video_count", videoCount)
                    put("recent_items", recentArr)
                    put("active_tab", vis.activeTab)
                    put("open_dialogs", JSONArray(vis.openDialogs))
                    put("visible_toasts", buildVisibleToastsJsonArray())
                    put("visible_toasts_overflow", vis.overflowToastCount)
                }
                obj to "GALLERY: ${media.size} cached item(s) ($imageCount image, $videoCount video)"
            }

            "WORKFLOWS" -> {
                val obj = JSONObject().apply {
                    put("workflow_id", graph.workflowId ?: JSONObject.NULL)
                    put("workflow_name", graph.workflowName)
                    put("category", graph.category)
                    put("node_count", graph.nodes.size)
                    put("selected_node_id", graph.selectedNodeId ?: JSONObject.NULL)
                    put("is_dirty", graph.isDirty)
                    put("saved_workflows_count", allWfs.size)
                    put("saved_workflow_ids", JSONArray(allWfs.map { it.id }))
                    put("active_tab", vis.activeTab)
                    put("open_dialogs", JSONArray(vis.openDialogs))
                    put("visible_toasts", buildVisibleToastsJsonArray())
                    put("visible_toasts_overflow", vis.overflowToastCount)
                }
                obj to "WORKFLOWS: \"${graph.workflowName}\" (${graph.nodes.size} nodes open, ${allWfs.size} preset(s))"
            }

            "SETTINGS" -> {
                val obj = JSONObject().apply {
                    put("active_server_name", srv?.name ?: "None")
                    put("active_server_url", srv?.baseUrl ?: "")
                    put("is_connected", conn.isConnected)
                    put("last_seen", conn.lastSeenIso.ifBlank { "never" })
                    put("stale", conn.isStale())
                    put("servers_count", servers.value.size)
                    put("lm_nodes_count", lmNodes.value.size)
                    put("active_lm_model", _lmLinkStatus.value.activeModelId)
                    put("theme", prefs.themePreference.name)
                    put("dynamic_color", prefs.dynamicColor)
                    put("cache_media_offline", prefs.cacheMediaOffline)
                    put("active_tab", vis.activeTab)
                    put("open_dialogs", JSONArray(vis.openDialogs))
                    put("visible_toasts", buildVisibleToastsJsonArray())
                    put("visible_toasts_overflow", vis.overflowToastCount)
                }
                obj to "SETTINGS: server=${srv?.name ?: "None"} (connected=${conn.isConnected}, stale=${conn.isStale()}) · " +
                    "${servers.value.size} ComfyUI server(s) · ${lmNodes.value.size} LM node(s)"
            }

            else -> { // FULL_APP
                val obj = JSONObject().apply {
                    put("active_tab", vis.activeTab)
                    put("open_dialogs", JSONArray(vis.openDialogs))
                    put("visible_toasts", buildVisibleToastsJsonArray())
                    put("visible_toasts_overflow", vis.overflowToastCount)
                    put(
                        "server",
                        JSONObject().apply {
                            put("name", srv?.name ?: "None")
                            put("url", srv?.baseUrl ?: "")
                            put("is_connected", conn.isConnected)
                            put("last_seen", conn.lastSeenIso.ifBlank { "never" })
                            put("stale", conn.isStale())
                            put("queue_total", _queueState.value.totalCount)
                        }
                    )
                    put("image_studio", buildImageObj())
                    put("video_studio", buildVideoObj())
                    put("gallery_count", media.size)
                    put("workflows_count", allWfs.size)
                    put("active_lm_model", _lmLinkStatus.value.activeModelId)
                }
                val summary = "FULL_APP (tab=${vis.activeTab}): Image ${img.params.modelName.ifBlank { "default" }} " +
                    "(moss ${if (img.params.moss) "on" else "off"}, seed ${img.params.seed}) · " +
                    "Server connected=${conn.isConnected} (stale=${conn.isStale()}) · Queue=${_queueState.value.totalCount}"
                obj to summary
            }
        }
    }

    /**
     * Bridges an LLM response directly into ComfyChair's Image or Video generation prompt.
     */
    fun applyChatTextToImagePrompt(rawResponse: String) {
        val cleaned = cleanPromptFromMarkdown(rawResponse)
        _imageState.update { state ->
            state.copy(params = state.params.copy(positivePrompt = cleaned))
        }
        _snackbarEvents.tryEmit("Applied LM Studio prompt to Image Studio")
    }

    fun applyAndQueueImageFromChat(rawResponse: String) {
        val cleaned = cleanPromptFromMarkdown(rawResponse)
        _imageState.update { state ->
            state.copy(params = state.params.copy(positivePrompt = cleaned))
        }
        if (activeServer.value != null) {
            queueImageGeneration()
            _snackbarEvents.tryEmit("Applied prompt & queued render on ${activeServer.value?.name}")
        } else {
            _snackbarEvents.tryEmit("Applied prompt to Image Studio (connect a ComfyUI server to queue)")
        }
    }

    fun applyChatTextToVideoPrompt(rawResponse: String) {
        val cleaned = cleanPromptFromMarkdown(rawResponse)
        _videoState.update { state ->
            state.copy(params = state.params.copy(positivePrompt = cleaned))
        }
        _snackbarEvents.tryEmit("Applied LM Studio prompt to Video Studio")
    }

    /**
     * Sends the current Image Studio prompt & Checkpoint Intelligence profile (including Moss-XL / Moss-DiT / Flux / SDXL)
     * directly into LocalMind Chat for architecture-tailored prompt enhancement.
     */
    fun sendImageStudioContextToChat() {
        val img = _imageState.value.params
        val profile = CheckpointIntelligenceEngine.analyzeCheckpoint(img.modelName)
        val promptRequest = buildString {
            appendLine("Enhance and optimize my ComfyUI Image Studio prompt for the active checkpoint architecture:")
            appendLine("- **Checkpoint**: `${profile.fileName}` (${profile.family.displayName} · ${profile.loaderKind.label})")
            appendLine("- **Architecture Guidance**: ${profile.summary} ${profile.recommendedPromptPrefix.takeIf { it.isNotBlank() }?.let { "(Recommended prefix: `$it`)" }.orEmpty()}")
            appendLine("- **Current Sampling**: ${img.width}×${img.height}, ${img.steps} steps, CFG ${img.cfg}, `${img.sampler}` / `${img.scheduler}`")
            appendLine("- **Current Positive Prompt**: ${img.positivePrompt.ifBlank { "(empty — create a showcase cinematic scene)" }}")
            if (img.negativePrompt.isNotBlank()) {
                appendLine("- **Current Negative Prompt**: ${img.negativePrompt}")
            }
            appendLine()
            append("Please provide an improved, production-ready positive prompt inside a ```text code block so I can apply it in 1 tap, plus brief tuning notes if needed.")
        }
        dispatchStudioRequestToChat(promptRequest, attachedFilePath = null)
    }

    /**
     * Sends the current Video Studio motion prompt & model configuration into LocalMind Chat
     * for temporal/camera choreography expansion.
     */
    fun sendVideoStudioContextToChat() {
        val vid = _videoState.value.params
        val profile = CheckpointIntelligenceEngine.analyzeCheckpoint(vid.modelName)
        val promptRequest = buildString {
            appendLine("Enhance and choreograph my ComfyUI Video Studio motion prompt:")
            appendLine("- **Video Model**: `${vid.modelName}` (${profile.family.displayName})")
            appendLine("- **Video Settings**: ${vid.width}×${vid.height}, ${vid.frameCount} frames @ ${vid.fps} FPS, ${vid.steps} steps, CFG ${vid.cfg}")
            appendLine("- **Current Motion Prompt**: ${vid.positivePrompt.ifBlank { "(empty — create a dynamic camera-tracked scene)" }}")
            appendLine()
            append("Please write a vivid subject + camera-motion + temporal lighting prompt inside a ```text code block so I can send it back to Video Studio in 1 tap.")
        }
        dispatchStudioRequestToChat(promptRequest, attachedFilePath = null)
    }

    /**
     * Sends a rendered Gallery item (and attaches its image for VLM analysis if available)
     * along with its full generation recipe into LocalMind Chat.
     */
    fun sendGalleryItemToChat(media: GalleryMediaEntity) {
        val profile = CheckpointIntelligenceEngine.analyzeCheckpoint(media.modelName)
        val fileExists = media.localFilePath.isNotBlank() && File(media.localFilePath).exists()
        val attachPath = if (fileExists && media.mediaType == "IMAGE") media.localFilePath else null
        val promptRequest = buildString {
            appendLine("Analyze this ComfyUI Gallery render and suggest prompt or sampling improvements:")
            appendLine("- **File**: `${media.fileName}` (${media.mediaType}, ${media.width}×${media.height})")
            appendLine("- **Checkpoint**: `${media.modelName.ifBlank { "Unknown" }}` (${profile.family.displayName})")
            appendLine("- **Recipe**: Seed `${media.seed}` · Steps `${media.steps}` · CFG `${media.cfg}` · Sampler `${media.sampler}/${media.scheduler}`")
            appendLine("- **Positive Prompt**: ${media.promptText.ifBlank { "(none)" }}")
            if (media.negativePrompt.isNotBlank()) {
                appendLine("- **Negative Prompt**: ${media.negativePrompt}")
            }
            appendLine()
            append("Critique the prompt structure and sampling balance for this checkpoint architecture, and provide an upgraded variation prompt inside a ```text code block.")
        }
        dispatchStudioRequestToChat(promptRequest, attachedFilePath = attachPath)
    }

    /**
     * Sends the active Node Graph from WorkflowEditorScreen into LocalMind Chat so the LLM
     * can inspect, explain, or debug the node pipeline.
     */
    fun sendActiveGraphToChatForAudit() {
        val graph = _graphEditorState.value
        val nodeSummary = graph.nodes.take(18).joinToString("\n") { node ->
            val widgets = node.widgetInputs.take(4).joinToString(", ") { "${it.name}=${it.value}" }
            val links = node.linkInputs.joinToString(", ") { "${it.name}<-#${it.sourceNodeId}" }
            "  - Node #${node.id} `${node.classType}` (${node.title}): widgets=[$widgets], links=[$links]"
        }
        val promptRequest = buildString {
            appendLine("Audit my active ComfyUI Node Graph workflow **\"${graph.workflowName}\"** (${graph.nodes.size} nodes, category: ${graph.category}):")
            appendLine(nodeSummary)
            appendLine()
            append("Check for any mismatched loaders, missing conditioning/VAE links, or suboptimal sampler settings, and recommend improvements.")
        }
        dispatchStudioRequestToChat(promptRequest, attachedFilePath = null)
    }

    private fun dispatchStudioRequestToChat(promptText: String, attachedFilePath: String?) {
        if (attachedFilePath != null) {
            _llmChatUiState.update { it.copy(attachedImageUri = attachedFilePath) }
        }
        val node = activeLmNode.value
        if (node != null && !_llmChatUiState.value.isStreaming) {
            sendChatMessage(promptText)
            _snackbarEvents.tryEmit("Sent Studio context to LocalMind AI Co-Pilot")
        } else {
            viewModelScope.launch {
                val sessionId = _activeChatSessionId.value ?: repository.ensureInitialChatSession().also {
                    _activeChatSessionId.value = it
                }
                repository.insertChatMessage(
                    LlmChatMessageEntity(
                        sessionId = sessionId,
                        role = "user",
                        content = promptText,
                        attachedImagePath = attachedFilePath,
                        modelId = _lmLinkStatus.value.activeModelId
                    )
                )
                _llmChatUiState.update { it.copy(attachedImageUri = null) }
                _snackbarEvents.tryEmit("Added Studio context to Chat (connect an LLM node to stream response)")
            }
        }
    }

    private fun cleanPromptFromMarkdown(text: String): String {
        var working = text
            .replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<tool_call>[\\s\\S]*?</tool_call>", RegexOption.IGNORE_CASE), "")
            .trim()
        val fenceRegex = Regex("```(?:[a-zA-Z0-9_-]+)?\\s*([\\s\\S]*?)```")
        val match = fenceRegex.find(working)
        if (match != null && match.groupValues[1].isNotBlank()) {
            return match.groupValues[1].trim().removeSurrounding("\"")
        }
        working = working
            .replace(Regex("^(?:\\*\\*|#+\\s*)?(?:Positive\\s+)?Prompt\\s*:\\s*\\*\\*\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:Positive\\s+)?Prompt\\s*:\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
        return working.removeSurrounding("\"")
    }

    private fun connectToServer(server: ServerProfileEntity, clientId: String) {
        val serverKey = "${server.id}|${server.baseUrl.trim()}|${server.authType}|${server.username}|${server.secret}|${server.trustSelfSigned}"
        val alreadyConnectedToSameServer = _connectionStatus.value.isConnected && lastConnectedServerKey == serverKey
        lastConnectedServerKey = serverKey
        activeWebSocket?.close(1000, "Switching server")
        heartbeatJob?.cancel()
        heartbeatJob = null
        _connectionStatus.update { it.copy(isConnecting = !alreadyConnectedToSameServer, errorMessage = null) }
        viewModelScope.launch {
            val res = repository.testAndSyncServer(server)
            res.onSuccess { (stats, caps) ->
                if (!_connectionStatus.value.isConnected) {
                    repository.invalidateSamplerCache()
                }
                val now = System.currentTimeMillis()
                _connectionStatus.value = ServerConnectionStatus(
                    isConnected = true,
                    isConnecting = false,
                    stats = stats,
                    capabilities = caps,
                    lastSeenEpochMs = now,
                    lastSeenIso = ServerConnectionStatus.formatIsoTimestamp(now),
                    lastHeartbeatFailed = false
                )
                refreshQueue()
                activeWebSocket = repository.openWebSocket(server, clientId) { event ->
                    handleWsEvent(server, event)
                }
                startConnectionHeartbeat(server)
            }.onFailure { err ->
                val prev = _connectionStatus.value
                if (prev.isConnected) {
                    repository.invalidateSamplerCache()
                }
                _connectionStatus.value = ServerConnectionStatus(
                    isConnected = false,
                    isConnecting = false,
                    errorMessage = err.message ?: "Unable to reach server",
                    lastSeenEpochMs = if (alreadyConnectedToSameServer) prev.lastSeenEpochMs else 0L,
                    lastSeenIso = if (alreadyConnectedToSameServer) prev.lastSeenIso else "",
                    lastHeartbeatFailed = true
                )
                startConnectionHeartbeat(server)
            }
        }
    }

    /**
     * CR v3 A-2: Periodic foreground heartbeat pinging `GET /system_stats` every 30s
     * (5s connect/read timeout) so stale/offline ComfyUI states are detected reliably.
     */
    private fun startConnectionHeartbeat(server: ServerProfileEntity) {
        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch {
            while (isActive) {
                delay(ServerConnectionStatus.HEARTBEAT_INTERVAL_MS)
                performSingleHeartbeatCheck(server)
            }
        }
    }

    suspend fun performSingleHeartbeatCheck(
        server: ServerProfileEntity,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val result = repository.pingComfyHeartbeat(server)
        return result.fold(
            onSuccess = { stats ->
                if (!_connectionStatus.value.isConnected) {
                    repository.invalidateSamplerCache()
                }
                _connectionStatus.update { current ->
                    current.copy(
                        isConnected = true,
                        isConnecting = false,
                        stats = stats,
                        errorMessage = null,
                        lastSeenEpochMs = nowMs,
                        lastSeenIso = ServerConnectionStatus.formatIsoTimestamp(nowMs),
                        lastHeartbeatFailed = false
                    )
                }
                true
            },
            onFailure = { err ->
                if (_connectionStatus.value.isConnected) {
                    repository.invalidateSamplerCache()
                }
                _connectionStatus.update { current ->
                    current.copy(
                        isConnected = false,
                        isConnecting = false,
                        errorMessage = err.message ?: "Heartbeat failed",
                        lastHeartbeatFailed = true
                    )
                }
                false
            }
        )
    }

    private fun handleWsEvent(server: ServerProfileEntity, event: ComfyWsEvent) {
        when (event) {
            is ComfyWsEvent.Status -> {
                refreshQueue()
            }
            is ComfyWsEvent.Executing -> {
                if (event.nodeId == null) {
                    _executionProgress.update {
                        it.copy(isRunning = false, statusMessage = "Completed", step = 0, maxSteps = 0)
                    }
                    fetchCompletedPrompt(server, event.promptId)
                } else {
                    _executionProgress.update {
                        it.copy(
                            isRunning = true,
                            promptId = event.promptId,
                            currentNodeId = event.nodeId,
                            currentNodeTitle = "Node #${event.nodeId}",
                            statusMessage = "Executing node #${event.nodeId}"
                        )
                    }
                }
            }
            is ComfyWsEvent.Progress -> {
                _executionProgress.update {
                    it.copy(
                        isRunning = true,
                        promptId = event.promptId,
                        step = event.value,
                        maxSteps = event.max,
                        statusMessage = "Sampling ${event.value} / ${event.max}"
                    )
                }
            }
            is ComfyWsEvent.Executed -> {
                if (preferences.value.cacheMediaOffline) {
                    viewModelScope.launch {
                        val meta = lastSubmittedMeta
                        event.outputs.forEach { outFile ->
                            repository.cacheOutputToGallery(
                                server = server,
                                file = outFile,
                                promptId = event.promptId,
                                promptText = meta?.second?.positivePrompt.orEmpty(),
                                negativePrompt = meta?.second?.negativePrompt.orEmpty(),
                                modelName = meta?.second?.modelName.orEmpty(),
                                width = meta?.second?.width ?: 1024,
                                height = meta?.second?.height ?: 1024,
                                seed = meta?.second?.seed ?: 0L,
                                steps = meta?.second?.steps ?: 20,
                                cfg = meta?.second?.cfg ?: 7f,
                                sampler = meta?.second?.sampler ?: "euler",
                                scheduler = meta?.second?.scheduler ?: "normal",
                                workflowJson = meta?.third.orEmpty()
                            )
                        }
                    }
                }
            }
            is ComfyWsEvent.PreviewFrame -> {
                _executionProgress.update { it.copy(previewBytes = event.bytes) }
            }
            is ComfyWsEvent.ExecutionError -> {
                _executionProgress.update {
                    it.copy(isRunning = false, statusMessage = "Error: ${event.message}")
                }
                _snackbarEvents.tryEmit("Execution error: ${event.message}")
            }
            is ComfyWsEvent.ConnectionState -> {
                if (_connectionStatus.value.isConnected != event.connected) {
                    repository.invalidateSamplerCache()
                }
                val now = System.currentTimeMillis()
                _connectionStatus.update { current ->
                    current.copy(
                        isConnected = event.connected,
                        errorMessage = event.error,
                        lastSeenEpochMs = if (event.connected) now else current.lastSeenEpochMs,
                        lastSeenIso = if (event.connected) ServerConnectionStatus.formatIsoTimestamp(now) else current.lastSeenIso,
                        lastHeartbeatFailed = !event.connected
                    )
                }
            }
        }
    }

    private fun fetchCompletedPrompt(server: ServerProfileEntity, promptId: String) {
        if (promptId.isBlank()) return
        viewModelScope.launch {
            if (preferences.value.cacheMediaOffline) {
                val files = repository.fetchHistoryOutputs(server, promptId).getOrNull().orEmpty()
                val meta = lastSubmittedMeta
                files.forEach { file ->
                    repository.cacheOutputToGallery(
                        server = server,
                        file = file,
                        promptId = promptId,
                        promptText = meta?.second?.positivePrompt.orEmpty(),
                        negativePrompt = meta?.second?.negativePrompt.orEmpty(),
                        modelName = meta?.second?.modelName.orEmpty(),
                        width = meta?.second?.width ?: 1024,
                        height = meta?.second?.height ?: 1024,
                        seed = meta?.second?.seed ?: 0L,
                        steps = meta?.second?.steps ?: 20,
                        cfg = meta?.second?.cfg ?: 7f,
                        sampler = meta?.second?.sampler ?: "euler",
                        scheduler = meta?.second?.scheduler ?: "normal",
                        workflowJson = meta?.third.orEmpty()
                    )
                }
                if (files.isNotEmpty()) {
                    _snackbarEvents.tryEmit("Saved ${files.size} render(s) to Gallery")
                }
            }
            refreshQueue()
        }
    }

    fun refreshConnection() {
        val server = activeServer.value ?: return
        viewModelScope.launch {
            val cid = repository.ensureClientId()
            connectToServer(server, cid)
        }
    }

    fun refreshQueue() {
        val server = activeServer.value ?: return
        viewModelScope.launch {
            repository.fetchQueue(server).onSuccess { _queueState.value = it }
        }
    }

    fun cancelQueueJob(promptId: String) {
        val server = activeServer.value ?: return
        viewModelScope.launch {
            repository.deleteQueueItems(server, listOf(promptId))
            refreshQueue()
        }
    }

    fun clearQueue() {
        val server = activeServer.value ?: return
        viewModelScope.launch {
            repository.clearQueue(server)
            refreshQueue()
            _snackbarEvents.tryEmit("Pending queue cleared")
        }
    }

    fun interruptCurrentJob() {
        val server = activeServer.value ?: return
        viewModelScope.launch {
            repository.interrupt(server)
            _executionProgress.update { it.copy(isRunning = false, statusMessage = "Interrupted") }
            refreshQueue()
        }
    }

    // Onboarding & Preferences
    fun completeOnboarding() {
        _optimisticOnboardingDone.value = true
        viewModelScope.launch { repository.setOnboardingCompleted(true) }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { repository.setThemePreference(theme) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColor(enabled) }
    }

    fun setCacheMediaOffline(enabled: Boolean) {
        viewModelScope.launch { repository.setCacheMediaOffline(enabled) }
    }

    // Server Management
    fun saveServer(
        server: ServerProfileEntity,
        makeActive: Boolean = true,
        pairLmStudioOnSameHost: Boolean = false
    ) {
        _optimisticOnboardingDone.value = true
        val normalizedUrl = runCatching { ComfyUiApiClient.normalizeBaseUrl(server.baseUrl) }
            .getOrDefault(server.baseUrl.trim())
        val optimisticProfile = server.copy(
            id = if (server.id == 0L) 1L else server.id,
            baseUrl = normalizedUrl,
            isActive = makeActive
        )
        _optimisticServers.value = listOf(optimisticProfile)

        viewModelScope.launch {
            val id = repository.saveServer(server.copy(baseUrl = normalizedUrl, isActive = makeActive))
            if (makeActive) repository.setActiveServer(id)

            if (pairLmStudioOnSameHost) {
                val host = ComfyUiApiClient.extractHost(normalizedUrl)
                if (host.isNotBlank() && lmNodes.value.none { LmStudioApiClient.extractHost(it.baseUrl) == host }) {
                    val pairedLm = LmLinkNodeEntity(
                        name = "${server.name} (LM Studio)",
                        baseUrl = "http://$host:1234",
                        isActive = lmNodes.value.isEmpty()
                    )
                    _optimisticLmNodes.value = listOf(pairedLm.copy(id = 1L))
                    repository.saveLmNode(pairedLm)
                }
            }

            repository.setOnboardingCompleted(true)
            _snackbarEvents.tryEmit(
                if (pairLmStudioOnSameHost) {
                    "Saved ComfyUI \"${server.name}\" & paired LM Studio (:1234)"
                } else {
                    "Saved server \"${server.name}\""
                }
            )
        }
    }

    fun quickInitializeDualServers(
        hostOrUrl: String,
        workstationName: String = "Local Workstation",
        initComfyUi: Boolean = true,
        initLmStudio: Boolean = true
    ) {
        val cleanHost = ComfyUiApiClient.extractHost(hostOrUrl).ifBlank { "10.0.2.2" }
        _optimisticOnboardingDone.value = true

        val comfyUrl = "http://$cleanHost:8188"
        val lmUrl = "http://$cleanHost:1234"

        if (initComfyUi) {
            val existingComfy = servers.value.firstOrNull {
                ComfyUiApiClient.extractHost(it.baseUrl) == cleanHost
            }
            val comfyProfile = (existingComfy ?: ServerProfileEntity(
                name = "$workstationName (ComfyUI)",
                baseUrl = comfyUrl,
                isActive = true
            )).copy(baseUrl = comfyUrl, isActive = true)
            _optimisticServers.value = listOf(comfyProfile.copy(id = if (comfyProfile.id == 0L) 1L else comfyProfile.id))
        }

        if (initLmStudio) {
            val existingLm = lmNodes.value.firstOrNull {
                LmStudioApiClient.extractHost(it.baseUrl) == cleanHost
            }
            val lmNode = (existingLm ?: LmLinkNodeEntity(
                name = "$workstationName (LM Studio)",
                baseUrl = lmUrl,
                isActive = true
            )).copy(baseUrl = lmUrl, isActive = true)
            _optimisticLmNodes.value = listOf(lmNode.copy(id = if (lmNode.id == 0L) 1L else lmNode.id))
        }

        viewModelScope.launch {
            if (initComfyUi) {
                val existingComfy = servers.value.firstOrNull {
                    ComfyUiApiClient.extractHost(it.baseUrl) == cleanHost
                }
                val id = repository.saveServer(
                    ServerProfileEntity(
                        id = existingComfy?.id ?: 0L,
                        name = existingComfy?.name ?: "$workstationName (ComfyUI)",
                        baseUrl = comfyUrl,
                        isActive = true
                    )
                )
                repository.setActiveServer(id)
            }
            if (initLmStudio) {
                val existingLm = lmNodes.value.firstOrNull {
                    LmStudioApiClient.extractHost(it.baseUrl) == cleanHost
                }
                val lmId = repository.saveLmNode(
                    LmLinkNodeEntity(
                        id = existingLm?.id ?: 0L,
                        name = existingLm?.name ?: "$workstationName (LM Studio)",
                        baseUrl = lmUrl,
                        isActive = true
                    )
                )
                repository.setActiveLmNode(lmId)
            }
            repository.setOnboardingCompleted(true)
            val summary = when {
                initComfyUi && initLmStudio -> "Initialized ComfyUI (:8188) & LM Studio (:1234) on $cleanHost"
                initComfyUi -> "Initialized ComfyUI ($comfyUrl)"
                else -> "Initialized LM Studio ($lmUrl)"
            }
            _snackbarEvents.tryEmit(summary)
        }
    }

    fun autoDetectAndConnectServers(
        extraHostHint: String = "",
        completeOnboardingIfFound: Boolean = false
    ) {
        if (_isAutoDetectingServers.value) return
        _isAutoDetectingServers.value = true
        viewModelScope.launch {
            try {
                val extraHosts = listOfNotNull(
                    extraHostHint.takeIf { it.isNotBlank() },
                    activeServer.value?.baseUrl,
                    activeLmNode.value?.baseUrl
                )
                val comfyProbe = repository.probeAndDetectComfyServer(extraHosts)
                var detectedComfyUrl: String? = null
                comfyProbe.onSuccess { (foundUrl, _) ->
                    detectedComfyUrl = foundUrl
                    val host = ComfyUiApiClient.extractHost(foundUrl)
                    val existing = servers.value.firstOrNull { it.baseUrl == foundUrl }
                    val profile = ServerProfileEntity(
                        id = existing?.id ?: 0L,
                        name = existing?.name ?: "Auto-Detected ComfyUI ($host)",
                        baseUrl = foundUrl,
                        isActive = true
                    )
                    _optimisticServers.value = listOf(profile.copy(id = if (profile.id == 0L) 1L else profile.id))
                    val id = repository.saveServer(profile)
                    repository.setActiveServer(id)
                }

                val lmExtraHosts = extraHosts + listOfNotNull(detectedComfyUrl)
                val lmProbe = repository.probeAndDetectLmNode(lmExtraHosts)
                var detectedLmUrl: String? = null
                lmProbe.onSuccess { (foundUrl, models, _) ->
                    detectedLmUrl = foundUrl
                    val host = LmStudioApiClient.extractHost(foundUrl)
                    val existing = lmNodes.value.firstOrNull { it.baseUrl == foundUrl }
                    val preferredModel = models.firstOrNull { it.state.equals("loaded", true) }?.id
                        ?: models.firstOrNull()?.id.orEmpty()
                    val node = LmLinkNodeEntity(
                        id = existing?.id ?: 0L,
                        name = existing?.name ?: "Auto-Detected LM Studio ($host)",
                        baseUrl = foundUrl,
                        preferredModelId = preferredModel,
                        isActive = true
                    )
                    _optimisticLmNodes.value = listOf(node.copy(id = if (node.id == 0L) 1L else node.id))
                    val id = repository.saveLmNode(node)
                    repository.setActiveLmNode(id)
                }

                if (detectedComfyUrl != null || detectedLmUrl != null) {
                    if (completeOnboardingIfFound) {
                        _optimisticOnboardingDone.value = true
                        repository.setOnboardingCompleted(true)
                    }
                    val parts = buildList {
                        detectedComfyUrl?.let { add("ComfyUI @ $it") }
                        detectedLmUrl?.let { add("LM Studio @ $it") }
                    }
                    _snackbarEvents.tryEmit("Connected: ${parts.joinToString(" • ")}")
                } else {
                    _snackbarEvents.tryEmit(
                        "No live server responded on 10.0.2.2 or 127.0.0.1 (:8188 / :1234). Tap a preset or enter your PC's LAN IP."
                    )
                }
            } finally {
                _isAutoDetectingServers.value = false
            }
        }
    }

    fun activateServer(serverId: Long) {
        viewModelScope.launch { repository.setActiveServer(serverId) }
    }

    fun deleteServer(serverId: Long) {
        _optimisticServers.update { list -> list.filterNot { it.id == serverId } }
        viewModelScope.launch { repository.deleteServer(serverId) }
    }

    suspend fun testServerDraft(server: ServerProfileEntity): Result<SystemStats> {
        return repository.testAndSyncServer(server).map { it.first }
    }

    suspend fun autoDetectComfyDraft(
        extraHostHint: String = "",
        trustSelfSigned: Boolean = false
    ): Result<Pair<String, SystemStats>> {
        val extraHosts = listOfNotNull(
            extraHostHint.takeIf { it.isNotBlank() },
            activeLmNode.value?.baseUrl,
            activeServer.value?.baseUrl
        )
        return repository.probeAndDetectComfyServer(extraHosts, trustSelfSigned)
    }

    // Image Tab Controls
    fun setImageMode(mode: ImageMode) {
        _imageState.update { it.copy(mode = mode) }
        val targetCategory = if (mode == ImageMode.INPAINT) "INPAINT" else "IMAGE"
        val matching = workflows.value.firstOrNull { it.category == targetCategory }
        if (matching != null && mode == ImageMode.INPAINT) {
            selectImageWorkflow(matching)
        }
    }

    fun selectImageWorkflow(preset: WorkflowPresetEntity) {
        val extracted = WorkflowGraphEngine.extractParams(preset.workflowJson)
        _imageState.update {
            it.copy(
                selectedWorkflowId = preset.id,
                params = extracted
            )
        }
    }

    fun updateImageParams(transform: (GenerationParams) -> GenerationParams) {
        _imageState.update { it.copy(params = transform(it.params)) }
    }

    fun toggleImageSeedLock() {
        _imageState.update { it.copy(lockSeed = !it.lockSeed) }
    }

    fun randomizeImageSeed() {
        _imageState.update {
            it.copy(params = it.params.copy(seed = Random.nextLong(1, 9_999_999_999L)))
        }
    }

    fun setImageSourceUri(uri: Uri?) {
        _imageState.update {
            it.copy(
                sourceImageUri = uri?.toString(),
                sourceServerFilename = null
            )
        }
    }

    fun setImageSourceServerFile(filename: String) {
        _imageState.update {
            it.copy(
                sourceServerFilename = filename,
                sourceImageUri = null
            )
        }
    }

    fun addImageLora(loraName: String) {
        _imageState.update { state ->
            if (state.loras.size >= 5) return@update state
            state.copy(
                loras = state.loras + LoraStackItem(
                    id = UUID.randomUUID().toString(),
                    loraName = loraName
                )
            )
        }
    }

    fun updateImageLora(id: String, transform: (LoraStackItem) -> LoraStackItem) {
        _imageState.update { state ->
            state.copy(loras = state.loras.map { if (it.id == id) transform(it) else it })
        }
    }

    fun removeImageLora(id: String) {
        _imageState.update { state ->
            state.copy(loras = state.loras.filterNot { it.id == id })
        }
    }

    fun savePaintedMask(pngBytes: ByteArray) {
        viewModelScope.launch {
            val path = repository.saveMaskBytesToCache(pngBytes)
            _imageState.update { it.copy(maskFilePath = path) }
            _snackbarEvents.tryEmit("Inpaint mask saved")
        }
    }

    fun queueImageGeneration() {
        val server = activeServer.value
        if (server == null) {
            _snackbarEvents.tryEmit("Add & connect a ComfyUI server in Settings first")
            return
        }
        val workflow = workflows.value.firstOrNull { it.id == _imageState.value.selectedWorkflowId }
            ?: workflows.value.firstOrNull()
        if (workflow == null) {
            _snackbarEvents.tryEmit("No workflow selected")
            return
        }
        viewModelScope.launch {
            submitImageGenerationJob()
        }
    }

    private suspend fun submitImageGenerationJob(): Result<Pair<String, String>> {
        val server = activeServer.value
            ?: return Result.failure(IllegalStateException("Add & connect a ComfyUI server in Settings first"))
        val state = _imageState.value
        val workflow = workflows.value.firstOrNull { it.id == state.selectedWorkflowId }
            ?: workflows.value.firstOrNull()
            ?: return Result.failure(IllegalStateException("No workflow selected"))

        val shouldRandomize = !state.lockSeed || state.params.seed < 0L
        val seedToUse = if (shouldRandomize) {
            Random.nextLong(1, 9_999_999_999L)
        } else {
            state.params.seed
        }
        val paramsToRun = state.params.copy(seed = seedToUse)
        if (state.params.seed >= 0L) {
            _imageState.update { it.copy(params = paramsToRun) }
        }

        var uploadedSource = state.sourceServerFilename
        if (state.mode != ImageMode.TXT2IMG && state.sourceImageUri != null) {
            val bytes = repository.readUriBytes(Uri.parse(state.sourceImageUri))
            if (bytes != null) {
                uploadedSource = repository.uploadImageBytes(
                    server,
                    bytes,
                    "comfychair_src_${System.currentTimeMillis()}.png"
                ).getOrNull()
            }
        } else if (!uploadedSource.isNullOrBlank()) {
            uploadedSource = repository.ensureInitImageInInput(server, uploadedSource)
        }

        var uploadedMask: String? = null
        if (state.mode == ImageMode.INPAINT && !state.maskFilePath.isNullOrBlank()) {
            val maskFile = File(state.maskFilePath)
            if (maskFile.exists()) {
                uploadedMask = repository.uploadImageBytes(
                    server,
                    maskFile.readBytes(),
                    "comfychair_mask_${System.currentTimeMillis()}.png"
                ).getOrNull()
            }
        }

        val caps = _connectionStatus.value.capabilities
        val (finalJson, resolution) = WorkflowGraphEngine.adaptWorkflowForCheckpoint(
            baseWorkflowJson = workflow.workflowJson,
            params = paramsToRun,
            loras = state.loras,
            capabilities = caps,
            uploadedSourceImageName = uploadedSource,
            uploadedMaskImageName = uploadedMask
        )
        if (resolution.warnings.isNotEmpty()) {
            _snackbarEvents.tryEmit(resolution.warnings.first())
        }
        val cid = repository.ensureClientId()
        lastSubmittedMeta = Triple("", paramsToRun, finalJson)

        val queueResult = repository.queuePrompt(server, cid, finalJson)
        queueResult
            .onSuccess { promptId ->
                _executionProgress.update {
                    it.copy(
                        isRunning = true,
                        promptId = promptId,
                        statusMessage = "Queued ${resolution.descriptor.family.badge} via ${resolution.unetLoaderNodeClass} (${promptId.take(8)})"
                    )
                }
                refreshQueue()
            }
            .onFailure { err ->
                _snackbarEvents.tryEmit("Queue failed: ${err.message}")
            }
        return queueResult.map { pid -> pid to finalJson }
    }

    // Video Tab Controls
    fun setVideoMode(mode: VideoMode) {
        _videoState.update { it.copy(mode = mode) }
    }

    fun selectVideoWorkflow(preset: WorkflowPresetEntity) {
        val extracted = WorkflowGraphEngine.extractParams(preset.workflowJson)
        _videoState.update {
            it.copy(selectedWorkflowId = preset.id, params = extracted)
        }
    }

    fun updateVideoParams(transform: (GenerationParams) -> GenerationParams) {
        _videoState.update { it.copy(params = transform(it.params)) }
    }

    fun toggleVideoSeedLock() {
        _videoState.update { it.copy(lockSeed = !it.lockSeed) }
    }

    fun setVideoKeyframeUri(uri: Uri?) {
        _videoState.update { it.copy(keyframeImageUri = uri?.toString(), keyframeServerFilename = null) }
    }

    fun addVideoLora(loraName: String) {
        _videoState.update { state ->
            if (state.loras.size >= 5) return@update state
            state.copy(
                loras = state.loras + LoraStackItem(
                    id = UUID.randomUUID().toString(),
                    loraName = loraName
                )
            )
        }
    }

    fun updateVideoLora(id: String, transform: (LoraStackItem) -> LoraStackItem) {
        _videoState.update { state ->
            state.copy(loras = state.loras.map { if (it.id == id) transform(it) else it })
        }
    }

    fun removeVideoLora(id: String) {
        _videoState.update { state ->
            state.copy(loras = state.loras.filterNot { it.id == id })
        }
    }

    fun queueVideoGeneration() {
        val server = activeServer.value
        if (server == null) {
            _snackbarEvents.tryEmit("Add & connect a ComfyUI server in Settings first")
            return
        }
        val state = _videoState.value
        val workflow = workflows.value.firstOrNull { it.id == state.selectedWorkflowId }
            ?: workflows.value.firstOrNull { it.category == "VIDEO" }
            ?: workflows.value.firstOrNull()
        if (workflow == null) {
            _snackbarEvents.tryEmit("No video workflow selected")
            return
        }

        viewModelScope.launch {
            val shouldRandomize = !state.lockSeed || state.params.seed < 0L
            val seedToUse = if (shouldRandomize) {
                Random.nextLong(1, 9_999_999_999L)
            } else {
                state.params.seed
            }
            val paramsToRun = state.params.copy(seed = seedToUse)
            if (state.params.seed >= 0L) {
                _videoState.update { it.copy(params = paramsToRun) }
            }

            var uploadedKeyframe = state.keyframeServerFilename
            if (state.mode != VideoMode.TXT2VID && state.keyframeImageUri != null) {
                val bytes = repository.readUriBytes(Uri.parse(state.keyframeImageUri))
                if (bytes != null) {
                    uploadedKeyframe = repository.uploadImageBytes(
                        server,
                        bytes,
                        "comfychair_keyframe_${System.currentTimeMillis()}.png"
                    ).getOrNull()
                }
            }

            val finalJson = WorkflowGraphEngine.applyParamsAndLoras(
                baseWorkflowJson = workflow.workflowJson,
                params = paramsToRun,
                loras = state.loras,
                uploadedSourceImageName = uploadedKeyframe
            )
            val cid = repository.ensureClientId()
            lastSubmittedMeta = Triple("", paramsToRun, finalJson)

            repository.queuePrompt(server, cid, finalJson)
                .onSuccess { promptId ->
                    _executionProgress.update {
                        it.copy(
                            isRunning = true,
                            promptId = promptId,
                            statusMessage = "Queued video job (${promptId.take(8)})"
                        )
                    }
                    refreshQueue()
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit("Video queue failed: ${err.message}")
                }
        }
    }

    // Node Graph & Workflow Editor
    fun openWorkflowInEditor(preset: WorkflowPresetEntity) {
        val parsed = WorkflowGraphEngine.parseGraph(preset.workflowJson)
        _graphEditorState.value = GraphEditorState(
            workflowId = preset.id,
            workflowName = preset.name,
            category = preset.category,
            notesMarkdown = preset.notesMarkdown,
            nodes = parsed,
            selectedNodeId = parsed.firstOrNull()?.id,
            isDirty = false
        )
    }

    fun selectGraphNode(nodeId: String?) {
        _graphEditorState.update { it.copy(selectedNodeId = nodeId) }
    }

    fun moveGraphNode(nodeId: String, dx: Float, dy: Float) {
        _graphEditorState.update { state ->
            state.copy(
                nodes = state.nodes.map {
                    if (it.id == nodeId) it.copy(x = (it.x + dx).coerceAtLeast(0f), y = (it.y + dy).coerceAtLeast(0f))
                    else it
                },
                isDirty = true
            )
        }
    }

    fun updateNodeWidget(nodeId: String, inputName: String, newValue: String) {
        _graphEditorState.update { state ->
            state.copy(
                nodes = state.nodes.map { node ->
                    if (node.id != nodeId) node
                    else node.copy(
                        widgetInputs = node.widgetInputs.map { w ->
                            if (w.name == inputName) w.copy(value = newValue) else w
                        }
                    )
                },
                isDirty = true
            )
        }
    }

    fun linkNodeSockets(targetNodeId: String, inputName: String, sourceNodeId: String, sourceSlot: Int) {
        _graphEditorState.update { state ->
            state.copy(
                nodes = state.nodes.map { node ->
                    if (node.id != targetNodeId) node
                    else {
                        val socketType = WorkflowGraphEngine.inferSocketType(inputName)
                        val updatedLinks = node.linkInputs.filterNot { it.name == inputName } +
                            com.example.domain.GraphLinkInput(inputName, sourceNodeId, sourceSlot, socketType)
                        node.copy(linkInputs = updatedLinks)
                    }
                },
                isDirty = true
            )
        }
    }

    fun disconnectNodeInput(targetNodeId: String, inputName: String) {
        _graphEditorState.update { state ->
            state.copy(
                nodes = state.nodes.map { node ->
                    if (node.id != targetNodeId) node
                    else node.copy(linkInputs = node.linkInputs.filterNot { it.name == inputName })
                },
                isDirty = true
            )
        }
    }

    fun addNodeFromCatalog(definition: com.example.data.remote.NodeDefinition) {
        _graphEditorState.update { state ->
            val nextId = ((state.nodes.mapNotNull { it.id.toIntOrNull() }.maxOrNull() ?: 20) + 1).toString()
            val widgets = definition.inputs
                .filter { it.type in listOf("INT", "FLOAT", "STRING", "BOOLEAN", "COMBO") }
                .map { spec ->
                    val kind = when (spec.type) {
                        "INT" -> com.example.domain.WidgetKind.INT
                        "FLOAT" -> com.example.domain.WidgetKind.FLOAT
                        "BOOLEAN" -> com.example.domain.WidgetKind.BOOLEAN
                        else -> com.example.domain.WidgetKind.TEXT
                    }
                    com.example.domain.GraphWidgetInput(
                        name = spec.name,
                        value = spec.defaultValue.ifBlank { spec.options.firstOrNull().orEmpty() },
                        valueKind = kind
                    )
                }
            val maxX = (state.nodes.maxOfOrNull { it.x } ?: 48f) + 60f
            val newNode = GraphNode(
                id = nextId,
                classType = definition.classType,
                title = definition.displayName,
                x = maxX,
                y = 120f,
                widgetInputs = widgets,
                linkInputs = emptyList(),
                outputs = WorkflowGraphEngine.inferOutputs(definition.classType)
            )
            state.copy(
                nodes = state.nodes + newNode,
                selectedNodeId = nextId,
                isDirty = true
            )
        }
    }

    fun deleteGraphNode(nodeId: String) {
        _graphEditorState.update { state ->
            state.copy(
                nodes = state.nodes
                    .filterNot { it.id == nodeId }
                    .map { node ->
                        node.copy(linkInputs = node.linkInputs.filterNot { it.sourceNodeId == nodeId })
                    },
                selectedNodeId = if (state.selectedNodeId == nodeId) null else state.selectedNodeId,
                isDirty = true
            )
        }
    }

    fun updateGraphNotes(markdown: String) {
        _graphEditorState.update { it.copy(notesMarkdown = markdown, isDirty = true) }
    }

    fun updateGraphWorkflowName(newName: String) {
        _graphEditorState.update { it.copy(workflowName = newName.ifBlank { "Untitled Workflow" }, isDirty = true) }
    }

    override fun onCleared() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        activeChatStreamJob?.cancel()
        activeWebSocket?.close(1000, "ViewModel cleared")
        activeWebSocket = null
        repository.shutdownChatterboxTts()
        super.onCleared()
    }

    fun saveGraphWorkflow() {
        val state = _graphEditorState.value
        val serialized = WorkflowGraphEngine.serializeGraph(state.nodes)
        viewModelScope.launch {
            val existing = state.workflowId?.let { id -> workflows.value.firstOrNull { it.id == id } }
            val preset = if (existing != null) {
                existing.copy(
                    name = state.workflowName,
                    notesMarkdown = state.notesMarkdown,
                    workflowJson = serialized
                )
            } else {
                WorkflowPresetEntity(
                    name = state.workflowName,
                    category = state.category,
                    description = "Custom edited workflow (${state.nodes.size} nodes)",
                    workflowJson = serialized,
                    notesMarkdown = state.notesMarkdown,
                    isBuiltIn = false
                )
            }
            val savedId = repository.saveWorkflow(preset)
            _graphEditorState.update { it.copy(workflowId = savedId, isDirty = false) }
            if (preset.category == "VIDEO") {
                selectVideoWorkflow(preset.copy(id = savedId))
            } else {
                selectImageWorkflow(preset.copy(id = savedId))
            }
            _snackbarEvents.tryEmit("Workflow saved & applied")
        }
    }

    fun importWorkflowJson(name: String, category: String, rawJson: String) {
        viewModelScope.launch {
            val nodes = WorkflowGraphEngine.parseGraph(rawJson)
            if (nodes.isEmpty()) {
                _snackbarEvents.tryEmit("Invalid ComfyUI API JSON workflow")
                return@launch
            }
            val id = repository.saveWorkflow(
                WorkflowPresetEntity(
                    name = name.ifBlank { "Imported Workflow" },
                    category = category,
                    description = "Imported (${nodes.size} nodes)",
                    workflowJson = rawJson,
                    isBuiltIn = false
                )
            )
            _snackbarEvents.tryEmit("Imported \"$name\" ($id)")
        }
    }

    fun createBlankWorkflow(name: String, category: String) {
        viewModelScope.launch {
            val template = if (category == "VIDEO") StarterWorkflows.wanTxt2VidJson else StarterWorkflows.sdxlTxt2ImgJson
            repository.saveWorkflow(
                WorkflowPresetEntity(
                    name = name.ifBlank { "Custom Workflow" },
                    category = category,
                    description = "Created from studio base",
                    workflowJson = template,
                    isBuiltIn = false
                )
            )
            _snackbarEvents.tryEmit("Created workflow \"$name\"")
        }
    }

    fun deleteWorkflow(id: Long) {
        viewModelScope.launch { repository.deleteWorkflow(id) }
    }

    // Gallery Operations
    fun softDeleteGalleryItem(id: Long) {
        viewModelScope.launch { repository.softDeleteMedia(id) }
    }

    fun restoreGalleryItem(id: Long) {
        viewModelScope.launch { repository.restoreMedia(id) }
    }

    fun reuseGalleryParams(media: GalleryMediaEntity) {
        _imageState.update { state ->
            state.copy(
                params = state.params.copy(
                    positivePrompt = media.promptText,
                    negativePrompt = media.negativePrompt,
                    modelName = media.modelName.ifBlank { state.params.modelName },
                    width = media.width,
                    height = media.height,
                    seed = media.seed,
                    steps = media.steps,
                    cfg = media.cfg,
                    sampler = media.sampler,
                    scheduler = media.scheduler
                ),
                lockSeed = true
            )
        }
        _snackbarEvents.tryEmit("Loaded prompt, seed & sampler into Image tab")
    }

    fun sendGalleryImageToInpaint(media: GalleryMediaEntity) {
        _imageState.update { state ->
            state.copy(
                mode = ImageMode.INPAINT,
                sourceImageUri = Uri.fromFile(File(media.localFilePath)).toString(),
                sourceServerFilename = null,
                maskFilePath = null
            )
        }
        _snackbarEvents.tryEmit("Sent image to Inpaint studio")
    }

    // Backup & Restore
    suspend fun exportBackupJson(): String = repository.exportFullBackupJson()

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            repository.importFullBackupJson(rawJson)
                .onSuccess { summary ->
                    _optimisticChatterboxConfig.value = null
                    _optimisticOnboardingDone.value = true
                    repository.setOnboardingCompleted(true)
                    val parts = buildList {
                        add("${summary.servers} server(s)")
                        add("${summary.workflows} workflow(s)")
                        if (summary.lmNodes > 0) add("${summary.lmNodes} LM node(s)")
                        if (summary.customTools > 0) add("${summary.customTools} tool(s)")
                        if (summary.hubPlugins > 0) add("${summary.hubPlugins} plugin(s)")
                        if (summary.chatterboxRestored) add("Chatterbox TTS")
                    }
                    _snackbarEvents.tryEmit("Restored ${parts.joinToString(", ")}")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit("Restore failed: ${err.message}")
                }
        }
    }
}
