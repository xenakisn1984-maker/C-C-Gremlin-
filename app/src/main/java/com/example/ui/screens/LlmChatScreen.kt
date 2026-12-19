package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.ChatterboxTtsConfigEntity
import com.example.data.local.LlmChatMessageEntity
import com.example.data.local.LlmChatSessionEntity
import com.example.data.local.LlmHubPluginEntity
import com.example.data.local.LlmToolEntity
import com.example.data.local.LmLinkNodeEntity
import com.example.data.remote.LmLinkStatus
import com.example.data.remote.LmStudioModelInfo
import com.example.domain.ChatterboxTtsEngine
import com.example.domain.LlmToolCall
import com.example.domain.LlmToolEngine
import com.example.ui.LlmChatUiState
import com.example.ui.components.AttachedDocumentPayload
import com.example.ui.components.ChatterboxTtsStudioSheet
import com.example.ui.components.CreateEditLlmToolDialog
import com.example.ui.components.CustomAiPersona
import com.example.ui.components.HubPluginConfigDialog
import com.example.ui.components.HuggingFaceGgufBrowserSection
import com.example.ui.components.LlmMarkdownContent
import com.example.ui.components.LlmToolStudioSheet
import com.example.ui.components.LmHubPluginSheet
import com.example.ui.components.LocalMindExtrasCatalog
import com.example.ui.components.SavedPromptTemplate
import com.example.ui.components.SavedPromptsPickerDialog
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioIconBadge
import com.example.ui.components.StudioSegmentedPillBar
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.components.horizontalFadingEdge
import com.example.ui.components.studioTextFieldColors
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmChatScreen(
    lmNodes: List<LmLinkNodeEntity>,
    activeLmNode: LmLinkNodeEntity?,
    lmLinkStatus: LmLinkStatus,
    llmTools: List<LlmToolEntity>,
    hubPlugins: List<LlmHubPluginEntity> = emptyList(),
    chatterboxConfig: ChatterboxTtsConfigEntity = ChatterboxTtsConfigEntity(),
    chatSessions: List<LlmChatSessionEntity>,
    activeSessionId: Long?,
    messages: List<LlmChatMessageEntity>,
    uiState: LlmChatUiState,
    onAddNodeClick: () -> Unit,
    onEditNodeClick: (LmLinkNodeEntity) -> Unit,
    onActivateNode: (Long) -> Unit,
    onDeleteNode: (Long) -> Unit,
    onRefreshLink: () -> Unit,
    onSelectModel: (String) -> Unit,
    onLoadRemoteModel: (String) -> Unit,
    onUnloadRemoteModel: (String) -> Unit,
    onUpdateTuning: (Float, Int, Float, String) -> Unit,
    savedSystemPrompts: List<CustomAiPersona> = emptyList(),
    onSaveCustomSystemPrompt: (CustomAiPersona) -> Unit = {},
    onDeleteCustomSystemPrompt: (String) -> Unit = {},
    onToggleToolUse: (Boolean) -> Unit,
    onToggleAutonomousMode: (Boolean) -> Unit,
    onChangeMaxAutonomousSteps: (Int) -> Unit,
    onToggleToolEnabled: (LlmToolEntity, Boolean) -> Unit,
    onSaveCustomTool: (LlmToolEntity) -> Unit,
    onDeleteCustomTool: (LlmToolEntity) -> Unit,
    onRunManualToolTest: (String, String) -> Unit,
    onCloneHubPlugin: (String) -> Unit = {},
    onToggleHubPluginEnabled: (LlmHubPluginEntity, Boolean) -> Unit = { _, _ -> },
    onUpdateHubPluginConfig: (LlmHubPluginEntity, String, String) -> Unit = { _, _, _ -> },
    onUninstallHubPlugin: (LlmHubPluginEntity) -> Unit = {},
    onSaveChatterboxConfig: (ChatterboxTtsConfigEntity) -> Unit = {},
    onSelectChatterboxVoice: (String) -> Unit = { voiceId ->
        onSaveChatterboxConfig(chatterboxConfig.copy(voiceId = voiceId))
    },
    onApplyChatterboxPreset: (String) -> Unit = {},
    onTestChatterboxConnection: (ChatterboxTtsConfigEntity) -> Unit = {},
    onPreviewChatterboxVoice: (ChatterboxTtsConfigEntity, String) -> Unit = { _, _ -> },
    onSpeakMessageWithChatterbox: (LlmChatMessageEntity) -> Unit = {},
    onStopChatterboxSpeech: () -> Unit = {},
    onClearChatterboxCache: () -> Unit = {},
    onApprovePendingTools: () -> Unit,
    onDismissPendingTools: () -> Unit,
    onCreateSession: (String) -> Unit,
    onSelectSession: (Long) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onClearSessionHistory: () -> Unit,
    onDeleteMessage: (LlmChatMessageEntity) -> Unit = {},
    onEditMessage: (LlmChatMessageEntity, String, Boolean) -> Unit = { _, _, _ -> },
    onRegenerateMessage: (LlmChatMessageEntity) -> Unit = {},
    onAttachImage: (Uri?) -> Unit,
    onSendMessage: (String) -> Unit,
    onStopStreaming: () -> Unit,
    onSendToImagePrompt: (String) -> Unit,
    onSendToVideoPrompt: (String) -> Unit,
    onApplyAndQueueImage: (String) -> Unit = {},
    peerComfyServerUrl: String? = null,
    isAutoDetectingServers: Boolean = false,
    onAutoDetectServers: () -> Unit = {},
    onQuickConnectPreset: (String, String, String) -> Unit = { _, _, _ -> },
    changeRequestsCount: Int = 0,
    onOpenChangeRequests: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var draftText by rememberSaveable { mutableStateOf("") }
    var showLmLinkHubSheet by remember { mutableStateOf(false) }
    var showSessionsSheet by remember { mutableStateOf(false) }
    var showTuningSheet by remember { mutableStateOf(false) }
    var showToolStudioSheet by remember { mutableStateOf(false) }
    var showHubPluginsSheet by remember { mutableStateOf(false) }
    var showChatterboxStudioSheet by remember { mutableStateOf(false) }
    var showCreateToolDialog by remember { mutableStateOf(false) }
    var editingCustomTool by remember { mutableStateOf<LlmToolEntity?>(null) }
    var configuringHubPlugin by remember { mutableStateOf<LlmHubPluginEntity?>(null) }
    var editingChatMessage by remember { mutableStateOf<LlmChatMessageEntity?>(null) }
    var showExpandedComposerDialog by remember { mutableStateOf(false) }
    var showSavedPromptsDialog by remember { mutableStateOf(false) }
    var customSavedPrompts by remember { mutableStateOf<List<SavedPromptTemplate>>(emptyList()) }
    var attachedDocument by remember { mutableStateOf<AttachedDocumentPayload?>(null) }
    var voiceToVoiceMode by rememberSaveable { mutableStateOf(false) }
    var showQuickVoiceBar by rememberSaveable { mutableStateOf(false) }
    var showChatSearch by rememberSaveable { mutableStateOf(false) }
    var chatSearchQuery by rememberSaveable { mutableStateOf("") }
    var markdownExportBanner by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val listState = rememberLazyListState()

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachImage(uri)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val loaded = LocalMindExtrasCatalog.readAttachedDocument(context, uri)
            if (loaded != null) {
                attachedDocument = loaded
            }
        }
    }

    val voiceDictationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                val combined = if (draftText.isBlank()) spoken else "${draftText.trimEnd()} $spoken"
                if (voiceToVoiceMode) {
                    draftText = ""
                    if (!chatterboxConfig.autoSpeakAssistant) {
                        onSaveChatterboxConfig(chatterboxConfig.copy(autoSpeakAssistant = true))
                    }
                    val finalPayload = attachedDocument?.let { doc ->
                        LocalMindExtrasCatalog.formatPromptWithDocument(combined, doc)
                    } ?: combined
                    attachedDocument = null
                    onSendMessage(finalPayload)
                } else {
                    draftText = combined
                }
            }
        }
    }

    val displayedMessages = remember(messages, chatSearchQuery) {
        val q = chatSearchQuery.trim()
        if (q.isEmpty()) {
            messages
        } else {
            messages.filter { msg ->
                msg.content.contains(q, ignoreCase = true) ||
                    msg.reasoningContent.contains(q, ignoreCase = true) ||
                    msg.toolName.contains(q, ignoreCase = true)
            }
        }
    }

    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focusManager = LocalFocusManager.current

    LaunchedEffect(messages.size, uiState.streamingContent.length, uiState.pendingApprovalCalls.size, isImeVisible) {
        if (messages.isNotEmpty() && chatSearchQuery.isBlank()) {
            listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter)
                .fillMaxSize()
        ) {
            // Top Header, LM Link Status & Streamlined Studio Menu Bar
            LmChatTopBar(
                activeNode = activeLmNode,
                status = lmLinkStatus,
                systemPrompt = uiState.systemPrompt,
                savedSystemPrompts = savedSystemPrompts,
                temperature = uiState.temperature,
                maxTokens = uiState.maxTokens,
                enabledToolCount = llmTools.count { it.isEnabled },
                enabledHubPluginCount = hubPlugins.count { it.isEnabled },
                totalHubPluginCount = hubPlugins.size,
                chatterboxConfig = chatterboxConfig,
                chatterboxServerOnline = uiState.chatterboxServerOnline,
                chatterboxAvailableVoices = uiState.chatterboxAvailableVoices,
                isChatterboxSpeakingOrSynthesizing = uiState.isSynthesizingTts || uiState.speakingMessageId != null,
                toolUseEnabled = uiState.toolUseEnabled,
                autonomousMode = uiState.autonomousMode,
                maxAutonomousSteps = uiState.maxAutonomousSteps,
                hasMessages = messages.isNotEmpty(),
                isImeVisible = isImeVisible,
                showChatSearch = showChatSearch,
                showQuickVoiceBar = showQuickVoiceBar,
                changeRequestsCount = changeRequestsCount,
                onOpenChangeRequests = onOpenChangeRequests,
                onToggleSearch = {
                    showChatSearch = !showChatSearch
                    if (!showChatSearch) chatSearchQuery = ""
                },
                onExportMarkdown = {
                    val activeTitle = chatSessions.firstOrNull { it.id == activeSessionId }?.title ?: "LM Chat Transcript"
                    val transcript = buildString {
                        append("# ").append(activeTitle).append("\n\n")
                        messages.forEach { m ->
                            val roleTitle = when (m.role) {
                                "user" -> "### User"
                                "tool" -> "### Tool (${m.toolName})"
                                else -> "### Assistant (${m.modelId.ifBlank { "LM Studio" }})"
                            }
                            append(roleTitle).append("\n")
                            if (m.reasoningContent.isNotBlank()) {
                                append("> *Thinking:* ").append(m.reasoningContent.replace("\n", "\n> ")).append("\n\n")
                            }
                            append(m.content).append("\n\n---\n\n")
                        }
                    }
                    clipboardManager.setText(AnnotatedString(transcript))
                    markdownExportBanner = "Exported ${messages.size} messages as Markdown to clipboard"
                    runCatching {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/markdown"
                            putExtra(Intent.EXTRA_SUBJECT, activeTitle)
                            putExtra(Intent.EXTRA_TEXT, transcript)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Export Chat Markdown"))
                    }
                },
                onToggleQuickVoiceBar = { showQuickVoiceBar = !showQuickVoiceBar },
                onSelectChatterboxVoiceQuick = { voiceId ->
                    onSelectChatterboxVoice(voiceId)
                },
                onAuditionChatterboxVoiceQuick = { voiceId ->
                    val updated = chatterboxConfig.copy(voiceId = voiceId)
                    val cleanName = ChatterboxTtsEngine.formatVoiceLabel(voiceId)
                    onPreviewChatterboxVoice(
                        updated,
                        "Hello! Testing Chatterbox speaker $cleanName on port 8810."
                    )
                },
                onApplyChatterboxPresetQuick = onApplyChatterboxPreset,
                onPingChatterboxQuick = { onTestChatterboxConnection(chatterboxConfig) },
                onNewChat = {
                    draftText = ""
                    onCreateSession("New LM Link Chat")
                },
                onClearChat = onClearSessionHistory,
                onOpenHub = { showLmLinkHubSheet = true },
                onOpenToolStudio = { showToolStudioSheet = true },
                onOpenHubPlugins = { showHubPluginsSheet = true },
                onOpenChatterboxTts = { showChatterboxStudioSheet = true },
                onQuickCreateTool = {
                    editingCustomTool = null
                    showCreateToolDialog = true
                },
                onToggleAutonomousMode = { onToggleAutonomousMode(!uiState.autonomousMode) },
                onOpenSessions = { showSessionsSheet = true },
                onOpenTuning = { showTuningSheet = true },
                onRefresh = onRefreshLink
            )

            // Expandable In-Chat Message Search Bar + Markdown Export Feedback
            AnimatedVisibility(visible = showChatSearch || markdownExportBanner != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (showChatSearch) {
                        OutlinedTextField(
                            value = chatSearchQuery,
                            onValueChange = { chatSearchQuery = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "Search messages, code blocks, reasoning, or tool outputs…",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (chatSearchQuery.isNotBlank()) {
                                        Text(
                                            text = "${displayedMessages.size}/${messages.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.padding(end = 4.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (chatSearchQuery.isNotEmpty()) {
                                                chatSearchQuery = ""
                                            } else {
                                                showChatSearch = false
                                            }
                                        },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("clear_chat_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Clear search",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_search_input")
                        )
                    }

                    markdownExportBanner?.let { note ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = note,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                TextButton(
                                    onClick = { markdownExportBanner = null },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Dismiss", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            // Active Autonomous Tool Execution Banner
            AnimatedVisibility(visible = uiState.activeToolExecutionName != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Autonomous Agent running `${uiState.activeToolExecutionName}` (Step ${uiState.currentAutonomousStep.coerceAtLeast(1)}/${uiState.maxAutonomousSteps})…",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // Active Chatterbox TTS Synthesis / Playback Banner
            AnimatedVisibility(visible = uiState.isSynthesizingTts || uiState.speakingMessageId != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.isSynthesizingTts) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(15.dp),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            val voiceLabel = ChatterboxTtsEngine.formatVoiceLabel(uiState.speakingVoiceId)
                            val chunkSuffix = if (uiState.speakingChunkTotal > 1) {
                                " · Chunk ${uiState.speakingChunkIndex.coerceAtLeast(1)}/${uiState.speakingChunkTotal}"
                            } else ""
                            Text(
                                text = if (uiState.isSynthesizingTts) {
                                    "Chatterbox (:8810) synthesizing `$voiceLabel`$chunkSuffix…"
                                } else {
                                    "Chatterbox (:8810) speaking `$voiceLabel` (${chatterboxConfig.speed}x)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        TextButton(
                            onClick = onStopChatterboxSpeech,
                            modifier = Modifier.testTag("stop_chatterbox_banner_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = "Stop Chatterbox speech",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Main Conversation Viewport (Weight 1f so bottom composer never overlaps)
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("llm_chat_message_list")
            ) {
                if (activeLmNode == null) {
                    item(key = "no_node_banner") {
                        LmLinkOnboardingBanner(
                            peerComfyServerUrl = peerComfyServerUrl,
                            isAutoDetecting = isAutoDetectingServers,
                            onAutoDetectClick = onAutoDetectServers,
                            onQuickConnectPreset = onQuickConnectPreset,
                            onConnectClick = onAddNodeClick
                        )
                    }
                } else if (!lmLinkStatus.isConnected && !lmLinkStatus.isConnecting && lmLinkStatus.errorMessage != null) {
                    item(key = "connection_warning") {
                        LmLinkErrorBanner(
                            node = activeLmNode,
                            errorMessage = lmLinkStatus.errorMessage,
                            isAutoDetecting = isAutoDetectingServers,
                            onRetry = onRefreshLink,
                            onEditNode = { onEditNodeClick(activeLmNode) },
                            onAutoDetect = onAutoDetectServers,
                            onConfigure = { showLmLinkHubSheet = true }
                        )
                    }
                }

                item(key = "system_prompt_overview_card") {
                    SystemPromptOverviewCard(
                        systemPrompt = uiState.systemPrompt,
                        savedSystemPrompts = savedSystemPrompts,
                        temperature = uiState.temperature,
                        maxTokens = uiState.maxTokens,
                        topP = uiState.topP,
                        onSelectSavedPrompt = { saved ->
                            onUpdateTuning(
                                saved.temperature,
                                uiState.maxTokens,
                                uiState.topP,
                                saved.systemPrompt
                            )
                        },
                        onEditSystemPrompt = { showTuningSheet = true }
                    )
                }

                if (messages.isEmpty()) {
                    item(key = "starter_prompts") {
                        LmStudioStarterHero(
                            activeNode = activeLmNode,
                            activeModelId = lmLinkStatus.activeModelId.ifBlank {
                                activeLmNode?.preferredModelId.orEmpty()
                            },
                            enabledToolCount = llmTools.count { it.isEnabled },
                            onOpenToolStudio = { showToolStudioSheet = true },
                            onSuggestionClick = { suggestion ->
                                draftText = suggestion
                            }
                        )
                    }
                }

                items(
                    items = displayedMessages,
                    key = { it.id }
                ) { msg ->
                    if (msg.role == "tool") {
                        LlmToolExecutionResultCard(
                            message = msg,
                            onCopy = { text -> clipboardManager.setText(AnnotatedString(text)) },
                            onDelete = { onDeleteMessage(msg) },
                            onSendToImage = onSendToImagePrompt,
                            onSendToVideo = onSendToVideoPrompt
                        )
                    } else {
                        val isCurrentlyStreaming = uiState.isStreaming && uiState.streamingMessageId == msg.id
                        val displayContent = if (isCurrentlyStreaming) {
                            uiState.streamingContent
                        } else {
                            msg.content
                        }
                        val displayReasoning = if (isCurrentlyStreaming) {
                            uiState.streamingReasoning
                        } else {
                            msg.reasoningContent
                        }
                        val displayTokPerSec = if (isCurrentlyStreaming) {
                            uiState.liveTokensPerSec
                        } else {
                            msg.tokensPerSec
                        }
                        val displayTotalTokens = if (isCurrentlyStreaming) {
                            uiState.liveTotalTokens
                        } else {
                            msg.totalTokens
                        }

                        LlmMessageBubble(
                            message = msg,
                            content = displayContent,
                            reasoning = displayReasoning,
                            isStreaming = isCurrentlyStreaming,
                            isChatterboxSynthesizing = uiState.isSynthesizingTts && uiState.synthesizingTtsMessageId == msg.id,
                            isChatterboxSpeaking = uiState.speakingMessageId == msg.id,
                            activeChatterboxVoice = ChatterboxTtsEngine.activeVoiceId(chatterboxConfig),
                            tokensPerSec = displayTokPerSec,
                            totalTokens = displayTotalTokens,
                            onSpeakChatterbox = { onSpeakMessageWithChatterbox(msg) },
                            onEdit = { editingChatMessage = msg },
                            onDelete = { onDeleteMessage(msg) },
                            onRegenerate = { onRegenerateMessage(msg) },
                            onCopy = { text ->
                                clipboardManager.setText(AnnotatedString(text))
                            },
                            onSendToImage = { text ->
                                onSendToImagePrompt(text)
                            },
                            onSendToVideo = { text ->
                                onSendToVideoPrompt(text)
                            },
                            onApplyAndQueueImage = { text ->
                                onApplyAndQueueImage(text)
                            }
                        )
                    }
                }

                if (uiState.pendingApprovalCalls.isNotEmpty()) {
                    item(key = "pending_tool_approval") {
                        PendingToolApprovalCard(
                            pendingCalls = uiState.pendingApprovalCalls,
                            onApprove = onApprovePendingTools,
                            onSkip = onDismissPendingTools
                        )
                    }
                }
            }

            // Docked Bottom Composer Bar
            LlmComposerDock(
                draftText = draftText,
                onDraftChange = { draftText = it },
                attachedImageUri = uiState.attachedImageUri,
                attachedDocument = attachedDocument,
                isStreaming = uiState.isStreaming,
                isImeVisible = isImeVisible,
                voiceToVoiceMode = voiceToVoiceMode,
                activeVoiceLabel = ChatterboxTtsEngine.formatVoiceLabel(chatterboxConfig.voiceId),
                onHideKeyboard = { focusManager.clearFocus() },
                onNewChat = {
                    draftText = ""
                    attachedDocument = null
                    onCreateSession("New LM Link Chat")
                },
                onToggleVoiceBar = { showQuickVoiceBar = !showQuickVoiceBar },
                onToggleVoiceToVoice = {
                    voiceToVoiceMode = !voiceToVoiceMode
                    if (voiceToVoiceMode && !chatterboxConfig.autoSpeakAssistant) {
                        onSaveChatterboxConfig(chatterboxConfig.copy(autoSpeakAssistant = true))
                    }
                },
                onOpenSavedPrompts = { showSavedPromptsDialog = true },
                onExpandComposer = { showExpandedComposerDialog = true },
                onStartVoiceDictation = {
                    runCatching {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                            )
                            putExtra(
                                RecognizerIntent.EXTRA_PROMPT,
                                if (voiceToVoiceMode) "Voice-to-Voice Mode: Speak to auto-send & hear Chatterbox reply…"
                                else "Dictate prompt for LM Chat Studio…"
                            )
                        }
                        voiceDictationLauncher.launch(intent)
                    }
                },
                onPickImage = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onClearImage = { onAttachImage(null) },
                onPickDocument = {
                    runCatching {
                        documentPickerLauncher.launch(
                            arrayOf("text/*", "application/json", "*/*")
                        )
                    }
                },
                onClearDocument = { attachedDocument = null },
                onSend = {
                    val toSend = draftText
                    if (toSend.isNotBlank() || uiState.attachedImageUri != null || attachedDocument != null) {
                        val finalPayload = attachedDocument?.let { doc ->
                            LocalMindExtrasCatalog.formatPromptWithDocument(toSend, doc)
                        } ?: toSend
                        draftText = ""
                        attachedDocument = null
                        onSendMessage(finalPayload)
                    }
                },
                onStop = onStopStreaming
            )
        }
    }

    // LocalMind Saved Prompts & Templates Library Dialog
    if (showSavedPromptsDialog) {
        SavedPromptsPickerDialog(
            currentDraft = draftText,
            customPrompts = customSavedPrompts,
            onSelectPrompt = { chosenPrompt ->
                draftText = if (draftText.isBlank()) chosenPrompt else "${draftText.trimEnd()}\n\n$chosenPrompt"
            },
            onSaveCustomPrompt = { newTemplate ->
                customSavedPrompts = listOf(newTemplate) + customSavedPrompts
            },
            onDeleteCustomPrompt = { idToDelete ->
                customSavedPrompts = customSavedPrompts.filterNot { it.id == idToDelete }
            },
            onDismiss = { showSavedPromptsDialog = false }
        )
    }

    // Edit Chat Message Dialog (User or Assistant)
    editingChatMessage?.let { msgToEdit ->
        EditChatMessageDialog(
            message = msgToEdit,
            onSaveOnly = { updatedContent ->
                onEditMessage(msgToEdit, updatedContent, false)
                editingChatMessage = null
            },
            onSaveAndResend = { updatedContent ->
                onEditMessage(msgToEdit, updatedContent, true)
                editingChatMessage = null
            },
            onDeleteMessage = {
                onDeleteMessage(msgToEdit)
                editingChatMessage = null
            },
            onDismiss = { editingChatMessage = null }
        )
    }

    // Full-Screen / Expanded Chat Composer Dialog
    if (showExpandedComposerDialog) {
        FullScreenChatComposerDialog(
            draftText = draftText,
            onDraftChange = { draftText = it },
            onSend = {
                val toSend = draftText
                showExpandedComposerDialog = false
                if (toSend.isNotBlank() || uiState.attachedImageUri != null) {
                    draftText = ""
                    onSendMessage(toSend)
                }
            },
            onDismiss = { showExpandedComposerDialog = false }
        )
    }

    // Tool Studio & Autonomous Agent Sheet
    if (showToolStudioSheet) {
        LlmToolStudioSheet(
            tools = llmTools,
            toolUseEnabled = uiState.toolUseEnabled,
            autonomousMode = uiState.autonomousMode,
            maxAutonomousSteps = uiState.maxAutonomousSteps,
            onToggleToolUse = onToggleToolUse,
            onToggleAutonomousMode = onToggleAutonomousMode,
            onChangeMaxSteps = onChangeMaxAutonomousSteps,
            onToggleToolEnabled = onToggleToolEnabled,
            onCreateOrEditTool = { toolToEdit ->
                editingCustomTool = toolToEdit
                showCreateToolDialog = true
            },
            onOpenHubPlugins = {
                showToolStudioSheet = false
                showHubPluginsSheet = true
            },
            onDeleteCustomTool = onDeleteCustomTool,
            onRunToolManualTest = onRunManualToolTest,
            onDismiss = { showToolStudioSheet = false }
        )
    }

    // LM Studio Hub Plugin Cloner & Manager Sheet
    if (showHubPluginsSheet) {
        LmHubPluginSheet(
            installedPlugins = hubPlugins,
            isCloning = uiState.isCloningHubPlugin,
            onClonePlugin = onCloneHubPlugin,
            onTogglePluginEnabled = onToggleHubPluginEnabled,
            onConfigurePlugin = { plugin ->
                configuringHubPlugin = plugin
            },
            onUninstallPlugin = onUninstallHubPlugin,
            onDismiss = { showHubPluginsSheet = false }
        )
    }

    // Dedicated Chatterbox TTS Studio Sheet (:8810)
    if (showChatterboxStudioSheet) {
        ChatterboxTtsStudioSheet(
            config = chatterboxConfig,
            activeLmNode = activeLmNode,
            isTestingServer = uiState.isTestingChatterboxServer,
            serverOnline = uiState.chatterboxServerOnline,
            latencyMs = uiState.chatterboxLatencyMs,
            modelInfoSummary = uiState.chatterboxModelInfo,
            statusNote = uiState.chatterboxStatusNote,
            availableVoices = uiState.chatterboxAvailableVoices,
            isSynthesizing = uiState.isSynthesizingTts,
            isSpeaking = uiState.speakingMessageId != null,
            cacheBytes = uiState.chatterboxCacheBytes,
            onSaveConfig = onSaveChatterboxConfig,
            onTestConnection = onTestChatterboxConnection,
            onPreviewVoice = onPreviewChatterboxVoice,
            onStopSpeech = onStopChatterboxSpeech,
            onClearCache = onClearChatterboxCache,
            onDismiss = { showChatterboxStudioSheet = false }
        )
    }

    // Hub Plugin Config & Prompt Preprocessor Editor Dialog
    configuringHubPlugin?.let { plugin ->
        HubPluginConfigDialog(
            plugin = plugin,
            onSave = { newConfigJson, newHook ->
                onUpdateHubPluginConfig(plugin, newConfigJson, newHook)
                configuringHubPlugin = null
            },
            onDismiss = { configuringHubPlugin = null }
        )
    }

    // Create / Edit Custom Tool Dialog
    if (showCreateToolDialog) {
        CreateEditLlmToolDialog(
            initial = editingCustomTool,
            onSave = { savedTool ->
                onSaveCustomTool(savedTool)
                showCreateToolDialog = false
                editingCustomTool = null
            },
            onDismiss = {
                showCreateToolDialog = false
                editingCustomTool = null
            }
        )
    }

    // LM Link Node & Model Switcher Sheet
    if (showLmLinkHubSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLmLinkHubSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            LmLinkHubSheetContent(
                nodes = lmNodes,
                activeNode = activeLmNode,
                status = lmLinkStatus,
                isLoadingModelAction = uiState.isLoadingModelAction,
                onAddNode = {
                    showLmLinkHubSheet = false
                    onAddNodeClick()
                },
                onEditNode = { node ->
                    showLmLinkHubSheet = false
                    onEditNodeClick(node)
                },
                onActivateNode = onActivateNode,
                onDeleteNode = onDeleteNode,
                onRefreshLink = onRefreshLink,
                onSelectModel = onSelectModel,
                onLoadModel = onLoadRemoteModel,
                onUnloadModel = onUnloadRemoteModel,
                onCopyCommand = { cmd ->
                    clipboardManager.setText(AnnotatedString(cmd))
                }
            )
        }
    }

    // Chat Sessions Sheet
    if (showSessionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSessionsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            ChatSessionsSheetContent(
                sessions = chatSessions,
                activeSessionId = activeSessionId,
                onCreateNew = {
                    onCreateSession("New LM Link Chat")
                    showSessionsSheet = false
                },
                onSelect = { id ->
                    onSelectSession(id)
                    showSessionsSheet = false
                },
                onDelete = onDeleteSession,
                onClearActiveHistory = {
                    onClearSessionHistory()
                    showSessionsSheet = false
                }
            )
        }
    }

    // Sampling & System Prompt Tuning Sheet
    if (showTuningSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTuningSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            LlmTuningSheetContent(
                activeNode = activeLmNode,
                initialSystemPrompt = uiState.systemPrompt,
                initialTemperature = uiState.temperature,
                initialMaxTokens = uiState.maxTokens,
                initialTopP = uiState.topP,
                customPersonas = savedSystemPrompts,
                onSaveCustomPersona = onSaveCustomSystemPrompt,
                onDeleteCustomPersona = onDeleteCustomSystemPrompt,
                onApply = { temp, maxTok, topP, sysPrompt ->
                    onUpdateTuning(temp, maxTok, topP, sysPrompt)
                    showTuningSheet = false
                },
                onDismiss = { showTuningSheet = false }
            )
        }
    }
}

@Composable
private fun LmChatTopBar(
    activeNode: LmLinkNodeEntity?,
    status: LmLinkStatus,
    systemPrompt: String,
    savedSystemPrompts: List<CustomAiPersona> = emptyList(),
    temperature: Float,
    maxTokens: Int,
    enabledToolCount: Int,
    enabledHubPluginCount: Int,
    totalHubPluginCount: Int,
    chatterboxConfig: ChatterboxTtsConfigEntity,
    chatterboxServerOnline: Boolean = false,
    chatterboxAvailableVoices: List<String> = listOf("default"),
    isChatterboxSpeakingOrSynthesizing: Boolean = false,
    toolUseEnabled: Boolean,
    autonomousMode: Boolean,
    maxAutonomousSteps: Int,
    hasMessages: Boolean,
    isImeVisible: Boolean = false,
    showChatSearch: Boolean = false,
    showQuickVoiceBar: Boolean,
    onToggleSearch: () -> Unit = {},
    onExportMarkdown: () -> Unit = {},
    onToggleQuickVoiceBar: () -> Unit,
    onSelectChatterboxVoiceQuick: (String) -> Unit = {},
    onAuditionChatterboxVoiceQuick: (String) -> Unit = {},
    onApplyChatterboxPresetQuick: (String) -> Unit = {},
    onPingChatterboxQuick: () -> Unit = {},
    onNewChat: () -> Unit,
    onClearChat: () -> Unit,
    onOpenHub: () -> Unit,
    onOpenToolStudio: () -> Unit,
    onOpenHubPlugins: () -> Unit,
    onOpenChatterboxTts: () -> Unit,
    onQuickCreateTool: () -> Unit,
    onToggleAutonomousMode: () -> Unit,
    onOpenSessions: () -> Unit,
    onOpenTuning: () -> Unit,
    onRefresh: () -> Unit,
    changeRequestsCount: Int = 0,
    onOpenChangeRequests: () -> Unit = {}
) {
    val activeSavedPromptLabel = remember(systemPrompt, savedSystemPrompts) {
        val trimmed = systemPrompt.trim()
        savedSystemPrompts.firstOrNull { it.systemPrompt.trim() == trimmed }?.title
            ?: when {
                trimmed.isEmpty() -> "Empty"
                trimmed == LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT.trim() -> "Default"
                else -> "Custom"
            }
    }
    val chatterboxVoiceId = remember(chatterboxConfig.voiceId) {
        chatterboxConfig.voiceId.trim().ifBlank { "default" }
    }
    val chatterboxFriendlyLabel = remember(chatterboxVoiceId) {
        ChatterboxTtsEngine.formatVoiceLabel(chatterboxVoiceId)
    }
    val chatterboxVoiceChips = remember(chatterboxAvailableVoices, chatterboxVoiceId) {
        (listOf("default") + chatterboxAvailableVoices + listOf(chatterboxVoiceId))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }
    val prosodyPresets = remember { ChatterboxTtsEngine.prosodyPresets() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Row 1: Single-line Studio Brand Header + Model/Server Pill + "+ New Chat" Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                StudioIconBadge(
                    icon = Icons.Filled.Hub,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LM Chat Studio",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val providerBadge = remember(activeNode?.baseUrl) {
                        activeNode?.let { com.example.data.remote.LmStudioApiClient.detectProviderBadge(it.baseUrl) } ?: "LM Studio"
                    }
                    Text(
                        text = when {
                            activeNode == null -> "Offline · LM Studio / Ollama / OpenRouter Ready"
                            status.isConnected -> "${activeNode.name} · $providerBadge · ${status.latencyMs}ms"
                            status.isConnecting -> "Handshaking with ${activeNode.name} ($providerBadge)…"
                            else -> "${activeNode.name} ($providerBadge) · Offline"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (status.isConnected) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Active LM Link Node & Model Pill
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        1.dp,
                        if (status.isConnected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenHub)
                        .testTag("open_lm_link_hub_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        status.isConnected -> Color(0xFF00E5B0)
                                        status.isConnecting -> MaterialTheme.colorScheme.tertiary
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                )
                        )
                        val modelLabel = when {
                            status.activeModelId.isNotBlank() -> status.activeModelId.substringAfterLast("/")
                            activeNode != null && activeNode.preferredModelId.isNotBlank() -> activeNode.preferredModelId.substringAfterLast("/")
                            activeNode != null -> activeNode.name
                            else -> "Link Server"
                        }
                        Text(
                            text = modelLabel,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 105.dp)
                        )
                    }
                }

                // First-Class "+ New Chat" Button right in the top bar
                FilledTonalButton(
                    onClick = onNewChat,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("top_new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Start new chat",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "New",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // Row 2: Streamlined Horizontally Scrollable Chat Studio Menu Bar (Auto-collapses when keyboard is open)
        AnimatedVisibility(visible = !isImeVisible) {
            val chatMenuScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalFadingEdge(
                        scrollState = chatMenuScroll,
                        edgeColor = MaterialTheme.colorScheme.background
                    )
                    .horizontalScroll(chatMenuScroll),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenSessions,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("open_chat_sessions_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = "Chat sessions",
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onOpenTuning,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("open_llm_tuning_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = "System prompt and model sampling",
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (hasMessages) {
                    IconButton(
                        onClick = onToggleSearch,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("toggle_chat_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search chat messages",
                            tint = if (showChatSearch) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onExportMarkdown,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("export_chat_markdown_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.IosShare,
                            contentDescription = "Export conversation as Markdown",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("top_clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Clear current chat messages",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                FilterChip(
                    selected = true,
                    onClick = onOpenTuning,
                    label = {
                        Text(
                            text = "System Prompt: $activeSavedPromptLabel · ${String.format(Locale.US, "%.1f", temperature)}t",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Psychology,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    modifier = Modifier.testTag("open_system_prompt_chip")
                )

                // Dedicated Chatterbox (:8810) Studio Chip
                FilterChip(
                    selected = chatterboxConfig.autoSpeakAssistant || isChatterboxSpeakingOrSynthesizing,
                    onClick = onOpenChatterboxTts,
                    label = {
                        Text(
                            text = if (chatterboxConfig.autoSpeakAssistant) {
                                "Chatterbox: $chatterboxFriendlyLabel (Auto)"
                            } else {
                                "Chatterbox: $chatterboxFriendlyLabel"
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isChatterboxSpeakingOrSynthesizing -> MaterialTheme.colorScheme.tertiary
                                        chatterboxServerOnline -> Color(0xFF00E5B0)
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                )
                        )
                    },
                    modifier = Modifier.testTag("open_chatterbox_tts_button")
                )

                FilterChip(
                    selected = showQuickVoiceBar,
                    onClick = onToggleQuickVoiceBar,
                    label = {
                        Text(
                            text = "Voices & Mood (${chatterboxVoiceChips.size})",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    modifier = Modifier.testTag("toggle_quick_chatterbox_voices_chip")
                )

                FilterChip(
                    selected = toolUseEnabled,
                    onClick = onOpenToolStudio,
                    label = {
                        Text(
                            text = if (toolUseEnabled) "Tools ($enabledToolCount)" else "Tools Off",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Build,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    modifier = Modifier.testTag("open_tool_studio_button")
                )

                FilterChip(
                    selected = toolUseEnabled && autonomousMode,
                    onClick = onToggleAutonomousMode,
                    label = {
                        Text(
                            text = if (toolUseEnabled && autonomousMode) {
                                "Autonomous (${maxAutonomousSteps}x)"
                            } else {
                                "Manual Tools"
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.AutoMode,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    modifier = Modifier.testTag("chat_autonomous_mode_chip")
                )

                AssistChip(
                    onClick = onQuickCreateTool,
                    label = {
                        Text(
                            text = "+ Create Tool",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    modifier = Modifier.testTag("quick_create_tool_button")
                )

                FilterChip(
                    selected = enabledHubPluginCount > 0,
                    onClick = onOpenHubPlugins,
                    label = {
                        Text(
                            text = if (totalHubPluginCount > 0) {
                                "Plugins ($enabledHubPluginCount/$totalHubPluginCount)"
                            } else {
                                "Hub Plugins"
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Hub,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    modifier = Modifier.testTag("open_hub_plugins_button")
                )

                FilterChip(
                    selected = changeRequestsCount > 0,
                    onClick = onOpenChangeRequests,
                    label = {
                        Text(
                            text = if (changeRequestsCount > 0) "Patches ($changeRequestsCount)" else "Patches",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    modifier = Modifier.testTag("chat_open_change_requests_button")
                )
            }
        }

        // Row 3: Expandable Chatterbox Quick Voice & Expressive Mood Switcher Strip
        AnimatedVisibility(visible = showQuickVoiceBar && !isImeVisible) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chatterbox (:8810) · $chatterboxFriendlyLabel",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(
                                onClick = onPingChatterboxQuick,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("quick_ping_chatterbox_button")
                            ) {
                                Text("Sync Voices", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(
                                onClick = onOpenChatterboxTts,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("Studio", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        chatterboxVoiceChips.forEach { voice ->
                            val isSelected = chatterboxVoiceId.equals(voice, ignoreCase = true)
                            val label = ChatterboxTtsEngine.formatVoiceLabel(voice)
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectChatterboxVoiceQuick(voice) },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Audition Chatterbox voice $label",
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clickable { onAuditionChatterboxVoiceQuick(voice) }
                                    )
                                },
                                modifier = Modifier.testTag("quick_chatterbox_voice_$voice")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        prosodyPresets.forEach { preset ->
                            val isActivePreset = kotlin.math.abs(chatterboxConfig.exaggeration - preset.exaggeration) < 0.03f &&
                                kotlin.math.abs(chatterboxConfig.cfgWeight - preset.cfgWeight) < 0.03f
                            FilterChip(
                                selected = isActivePreset,
                                onClick = { onApplyChatterboxPresetQuick(preset.id) },
                                label = {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("quick_chatterbox_preset_${preset.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemPromptOverviewCard(
    systemPrompt: String,
    savedSystemPrompts: List<CustomAiPersona> = emptyList(),
    temperature: Float,
    maxTokens: Int,
    topP: Float,
    onSelectSavedPrompt: (CustomAiPersona) -> Unit = {},
    onEditSystemPrompt: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val matchedSavedPrompt = remember(systemPrompt, savedSystemPrompts) {
        val trimmed = systemPrompt.trim()
        savedSystemPrompts.firstOrNull { it.systemPrompt.trim() == trimmed }
    }
    val statusBadge = remember(systemPrompt, matchedSavedPrompt) {
        val trimmed = systemPrompt.trim()
        when {
            matchedSavedPrompt != null -> matchedSavedPrompt.title
            trimmed.isEmpty() -> "Empty"
            trimmed == LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT.trim() -> "Default"
            else -> "Custom"
        }
    }

    StudioCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "System Prompt",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = statusBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = systemPrompt.ifBlank { "No system prompt configured (tap Edit to add instructions)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (expanded) 6 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilledTonalButton(
                        onClick = onEditSystemPrompt,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("edit_system_prompt_card_button")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit", style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(
                        onClick = { expanded = !expanded }
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (expanded) "Collapse system prompt" else "Expand system prompt",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Text(
                        text = "Sampling · Temp ${String.format(Locale.US, "%.2f", temperature)} · Max $maxTokens tok · Top-P ${String.format(Locale.US, "%.2f", topP)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (savedSystemPrompts.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            savedSystemPrompts.forEach { saved ->
                                FilterChip(
                                    selected = matchedSavedPrompt?.id == saved.id,
                                    onClick = { onSelectSavedPrompt(saved) },
                                    label = {
                                        Text(
                                            text = saved.title,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LmLinkOnboardingBanner(
    peerComfyServerUrl: String? = null,
    isAutoDetecting: Boolean = false,
    onAutoDetectClick: () -> Unit = {},
    onQuickConnectPreset: (String, String, String) -> Unit = { _, _, _ -> },
    onConnectClick: () -> Unit
) {
    val peerHost = remember(peerComfyServerUrl) {
        peerComfyServerUrl?.let { com.example.data.remote.LmStudioApiClient.extractHost(it) }?.takeIf { it.isNotBlank() }
    }
    StudioCard(accentBorder = true) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioIconBadge(
                    icon = Icons.Filled.Hub,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Connect LM Studio via LM Link or LAN",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Encrypted Mesh (`lms link enable`) or Local Server (`:1234`)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Text(
                text = "Tap a preset below to initialize your LM Studio server in one tap, or scan for active local/emulator servers automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                if (!peerHost.isNullOrBlank()) {
                    AssistChip(
                        onClick = {
                            onQuickConnectPreset(
                                "ComfyUI Host ($peerHost)",
                                "http://$peerHost:1234",
                                if (peerHost.startsWith("100.")) "LM_LINK" else "LAN"
                            )
                        },
                        shape = RoundedCornerShape(50),
                        leadingIcon = {
                            Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Same Host ($peerHost:1234)") },
                        modifier = Modifier.testTag("lm_quick_same_host_chip")
                    )
                }
                AssistChip(
                    onClick = {
                        onQuickConnectPreset("Emulator Host LM Studio", "http://10.0.2.2:1234", "LAN")
                    },
                    shape = RoundedCornerShape(50),
                    label = { Text("Emulator (10.0.2.2:1234)") },
                    modifier = Modifier.testTag("lm_quick_emulator_chip")
                )
                AssistChip(
                    onClick = {
                        onQuickConnectPreset("Localhost LM Studio", "http://127.0.0.1:1234", "LAN")
                    },
                    shape = RoundedCornerShape(50),
                    label = { Text("Localhost (127.0.0.1:1234)") }
                )
                AssistChip(
                    onClick = {
                        onQuickConnectPreset("LAN Workstation", "http://192.168.1.100:1234", "LAN")
                    },
                    shape = RoundedCornerShape(50),
                    label = { Text("LAN (192.168.1.100:1234)") }
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "$ lms server start --port 1234 --cors   # or: lms link enable",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onConnectClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("connect_lm_link_cta_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add LM Link / LM Studio Node")
                }

                FilledTonalButton(
                    onClick = onAutoDetectClick,
                    enabled = !isAutoDetecting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("lm_onboarding_autodetect_button")
                ) {
                    if (isAutoDetecting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Auto-Scan")
                }
            }
        }
    }
}

@Composable
private fun LmLinkErrorBanner(
    node: LmLinkNodeEntity,
    errorMessage: String,
    isAutoDetecting: Boolean = false,
    onRetry: () -> Unit,
    onEditNode: () -> Unit = {},
    onAutoDetect: () -> Unit = {},
    onConfigure: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "LM Studio unreachable (${node.baseUrl})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                FilledTonalButton(
                    onClick = onRetry,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Retry Ping")
                }
                OutlinedButton(
                    onClick = onEditNode,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit URL")
                }
                OutlinedButton(
                    onClick = onAutoDetect,
                    enabled = !isAutoDetecting,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isAutoDetecting) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Auto-Scan")
                }
                TextButton(onClick = onConfigure) {
                    Text("Nodes (${node.name})")
                }
            }
        }
    }
}

@Composable
private fun LmStudioStarterHero(
    activeNode: LmLinkNodeEntity?,
    activeModelId: String,
    enabledToolCount: Int,
    onOpenToolStudio: () -> Unit,
    onSuggestionClick: (String) -> Unit
) {
    val suggestions = remember {
        listOf(
            "Autonomously calculate optimal 16:9 latent dimensions for 1.0 MP and configure the Image Studio with a solarpunk greenhouse prompt",
            "Check my ComfyUI server status and available models, then recommend the best sampler and CFG settings",
            "Configure the Video Studio for a 65-frame Wan 2.1 FPV drone shot through a rainy neon Tokyo alley at 16 fps",
            "List my saved ComfyUI workflows and recent Gallery renders"
        )
    }

    StudioCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Autonomous LM Studio Workspace",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (activeNode != null) {
                                "Ready on ${activeNode.name} · $enabledToolCount active tools" +
                                    if (activeModelId.isNotBlank()) " · $activeModelId" else ""
                            } else {
                                "$enabledToolCount Studio tools ready · Prompt Co-Pilot & Autonomous Agent"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onOpenToolStudio) {
                    Text("Manage Tools")
                }
            }

            Text(
                text = "Tap an autonomous agent task below or create your own custom tools in Tool Studio:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            suggestions.forEachIndexed { idx, prompt ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSuggestionClick(prompt) }
                        .testTag("llm_starter_chip_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LlmToolExecutionResultCard(
    message: LlmChatMessageEntity,
    onCopy: (String) -> Unit,
    onDelete: () -> Unit = {},
    onSendToImage: (String) -> Unit,
    onSendToVideo: (String) -> Unit
) {
    val isLargeOrImagePayload = remember(message.content) {
        message.content.length > 600 || message.content.contains("\"image_base64\"")
    }
    var expanded by rememberSaveable(message.id) { mutableStateOf(!isLargeOrImagePayload) }

    val (headerSummary, displayContent) = remember(message.content) {
        val parsed = runCatching { org.json.JSONObject(message.content) }.getOrNull()
        if (parsed != null && parsed.has("image_base64")) {
            val summary = parsed.optString("panel_summary", "")
            val w = parsed.optInt("width", 0)
            val h = parsed.optInt("height", 0)
            val pngBytes = parsed.optInt("png_bytes", 0)
            val redacted = org.json.JSONObject(parsed.toString()).apply {
                put("image_base64", "[PNG screenshot captured · ${w}x${h} · ${pngBytes / 1024} KB]")
            }.toString(2)
            summary to redacted
        } else {
            val summary = parsed?.optString("panel_summary", "").orEmpty()
            summary to message.content
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tool_result_card_${message.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(
                            text = "Tool Output · ${message.toolName.ifBlank { "tool_execution" }}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        if (headerSummary.isNotBlank()) {
                            Text(
                                text = headerSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onCopy(displayContent) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = "Copy tool output",
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("delete_message_button_${message.id}")
                    ) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Delete tool output",
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = "Toggle tool output",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = displayContent.take(8000),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(
                            onClick = { onSendToImage(displayContent) },
                            label = { Text("To Image", style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        )
                        AssistChip(
                            onClick = { onSendToVideo(message.content) },
                            label = { Text("To Video", style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingToolApprovalCard(
    pendingCalls: List<LlmToolCall>,
    onApprove: () -> Unit,
    onSkip: () -> Unit
) {
    StudioCard(accentBorder = true) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Build,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Tool Execution Requested (${pendingCalls.size})",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Autonomous mode is paused — review arguments and approve to run:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            pendingCalls.forEach { call ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "${call.name}()",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = call.argumentsJson,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSkip,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Skip")
                }
                Button(
                    onClick = onApprove,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("approve_pending_tools_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Approve & Run Tools")
                }
            }
        }
    }
}

@Composable
private fun LlmMessageBubble(
    message: LlmChatMessageEntity,
    content: String,
    reasoning: String,
    isStreaming: Boolean,
    tokensPerSec: Float,
    totalTokens: Int,
    isChatterboxSynthesizing: Boolean = false,
    isChatterboxSpeaking: Boolean = false,
    activeChatterboxVoice: String = "default",
    onSpeakChatterbox: () -> Unit = {},
    onEdit: () -> Unit = {},
    onDelete: () -> Unit = {},
    onRegenerate: () -> Unit = {},
    onCopy: (String) -> Unit,
    onSendToImage: (String) -> Unit,
    onSendToVideo: (String) -> Unit,
    onApplyAndQueueImage: (String) -> Unit = {}
) {
    val isUser = message.role == "user"
    var reasoningExpanded by rememberSaveable(message.id) { mutableStateOf(false) }
    val toolCalls = remember(message.toolCallsJson) {
        LlmToolEngine.deserializeToolCalls(message.toolCallsJson)
    }
    val friendlyVoiceLabel = remember(activeChatterboxVoice) {
        ChatterboxTtsEngine.formatVoiceLabel(activeChatterboxVoice)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 18.dp
            ),
            color = when {
                isUser -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f)
                message.isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
            },
            border = BorderStroke(
                1.dp,
                when {
                    isChatterboxSpeaking || isChatterboxSynthesizing -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
                    isUser -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    message.isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                }
            ),
            modifier = Modifier.widthIn(max = 600.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header Row with Role + Quick Edit / Delete / Copy Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isUser) Icons.Filled.Forum else Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isUser) "You" else message.modelId.ifBlank { "LM Studio Assistant" },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.secondary
                        )
                        if (isStreaming) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }

                    if (!isStreaming) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            IconButton(
                                onClick = onEdit,
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("edit_message_button_${message.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Edit message",
                                    tint = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = onRegenerate,
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("regenerate_message_button_${message.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = if (isUser) "Resend prompt" else "Regenerate response",
                                    tint = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = { onCopy(content) },
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("copy_message_button_${message.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copy message",
                                    tint = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("delete_message_button_${message.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete message",
                                    tint = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                // Attached Image Preview (Multimodal VLM)
                if (!message.attachedImagePath.isNullOrBlank()) {
                    AsyncImage(
                        model = message.attachedImagePath,
                        contentDescription = "Attached vision image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }

                // Collapsible Reasoning / <think> Block
                if (!isUser && reasoning.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { reasoningExpanded = !reasoningExpanded }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Psychology,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isStreaming && content.isBlank()) "Thinking via LM Link…"
                                        else "Reasoning Process (${reasoning.length} chars)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                                Icon(
                                    imageVector = if (reasoningExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = "Toggle reasoning",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            AnimatedVisibility(visible = reasoningExpanded || (isStreaming && content.isBlank())) {
                                Text(
                                    text = reasoning,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Assistant Tool Call Trace Chips
                if (!isUser && toolCalls.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        toolCalls.forEach { tc ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Build,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Tool Call: ${tc.name}()",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    if (tc.argumentsJson.isNotBlank() && tc.argumentsJson != "{}") {
                                        Text(
                                            text = tc.argumentsJson,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Main Message Body (Structured Markdown, Syntax-Highlighted Code, Tables & LaTeX Math)
                val bodyToDisplay = when {
                    content.isNotBlank() -> if (isStreaming) "$content ▍" else content
                    isStreaming -> "Generating response…"
                    else -> ""
                }
                if (bodyToDisplay.isNotEmpty()) {
                    LlmMarkdownContent(
                        markdown = bodyToDisplay,
                        textColor = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                        isUserBubble = isUser,
                        onCopyCode = onCopy,
                        onSendCodeToPrompt = onSendToImage
                    )
                }

                // Footer Action Bar for Both User & Assistant Messages
                if (!isStreaming && content.isNotBlank()) {
                    HorizontalDivider(
                        color = if (isUser) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (!isUser && (tokensPerSec > 0f || totalTokens > 0)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.1f tok/s · %d tok",
                                        tokensPerSec,
                                        totalTokens
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(
                                onClick = onSpeakChatterbox,
                                label = {
                                    Text(
                                        text = when {
                                            isChatterboxSynthesizing -> "Synth ($friendlyVoiceLabel)…"
                                            isChatterboxSpeaking -> "Stop ($friendlyVoiceLabel)"
                                            else -> "Chatterbox ($friendlyVoiceLabel)"
                                        },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                leadingIcon = {
                                    if (isChatterboxSynthesizing) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (isChatterboxSpeaking) Icons.Filled.Stop
                                            else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Speak with Chatterbox TTS",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("chatterbox_speak_message_button_${message.id}")
                            )

                            AssistChip(
                                onClick = onEdit,
                                label = { Text("Edit", style = MaterialTheme.typography.labelSmall) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            )

                            AssistChip(
                                onClick = onRegenerate,
                                label = {
                                    Text(
                                        text = if (isUser) "Resend" else "Retry",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            )

                            AssistChip(
                                onClick = onDelete,
                                label = { Text("Delete", style = MaterialTheme.typography.labelSmall) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            )

                            if (!isUser) {
                                AssistChip(
                                    onClick = { onSendToImage(content) },
                                    label = { Text("To Image", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.Image,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("send_to_image_prompt_button_${message.id}")
                                )
                                AssistChip(
                                    onClick = { onApplyAndQueueImage(content) },
                                    label = { Text("Render Now", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.Bolt,
                                            contentDescription = "Apply prompt and queue ComfyUI render",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("apply_and_queue_image_button_${message.id}")
                                )
                                AssistChip(
                                    onClick = { onSendToVideo(content) },
                                    label = { Text("To Video", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.Movie,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("send_to_video_prompt_button_${message.id}")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LlmComposerDock(
    draftText: String,
    onDraftChange: (String) -> Unit,
    attachedImageUri: String?,
    attachedDocument: AttachedDocumentPayload? = null,
    isStreaming: Boolean,
    isImeVisible: Boolean = false,
    voiceToVoiceMode: Boolean = false,
    activeVoiceLabel: String = "Heart",
    onHideKeyboard: () -> Unit = {},
    onNewChat: () -> Unit = {},
    onToggleVoiceBar: () -> Unit = {},
    onToggleVoiceToVoice: () -> Unit = {},
    onOpenSavedPrompts: () -> Unit = {},
    onExpandComposer: () -> Unit = {},
    onStartVoiceDictation: () -> Unit = {},
    onPickImage: () -> Unit,
    onClearImage: () -> Unit,
    onPickDocument: () -> Unit = {},
    onClearDocument: () -> Unit = {},
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.98f),
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Top Utility & Attachment Row inside Composer Dock:
            // Attachment & Voice Dictation buttons + Quick Pills so the text field below spans the FULL screen width!
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    IconButton(
                        onClick = onPickImage,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("llm_attach_image_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddPhotoAlternate,
                            contentDescription = "Attach vision image",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onPickDocument,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("llm_attach_document_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Description,
                            contentDescription = "Attach document, code, or ComfyUI workflow JSON",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onStartVoiceDictation,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("voice_dictation_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Dictate prompt by voice",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onNewChat)
                            .testTag("composer_new_chat_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "New Chat",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "New Chat",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenSavedPrompts)
                            .testTag("composer_saved_prompts_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bookmarks,
                                contentDescription = "Saved Prompts Library",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Saved Prompts",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onToggleVoiceBar)
                            .testTag("composer_voice_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Switch Chatterbox Voice",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Voice: $activeVoiceLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (voiceToVoiceMode) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onToggleVoiceToVoice)
                            .testTag("composer_voice_to_voice_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RecordVoiceOver,
                                contentDescription = "Hands-free Voice-to-Voice Conversation Mode",
                                tint = if (voiceToVoiceMode) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (voiceToVoiceMode) "Voice-to-Voice: ON" else "Voice-to-Voice",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (voiceToVoiceMode) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (voiceToVoiceMode) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onStartVoiceDictation)
                            .testTag("composer_dictate_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = "Voice dictation speech-to-text",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Dictate",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }

                    if (draftText.isNotEmpty()) {
                        Text(
                            text = "${draftText.length} chars",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (draftText.isNotEmpty()) {
                        TextButton(
                            onClick = { onDraftChange("") },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("clear_chat_input_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear text",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Clear", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (isImeVisible) {
                        IconButton(
                            onClick = onHideKeyboard,
                            modifier = Modifier
                                .size(30.dp)
                                .testTag("hide_chat_keyboard_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardHide,
                                contentDescription = "Hide keyboard",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onExpandComposer,
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("expand_chat_input_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OpenInFull,
                            contentDescription = "Expand prompt editor",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (!attachedImageUri.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AsyncImage(
                            model = attachedImageUri,
                            contentDescription = "Attached vision input",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Vision Image Attached", style = MaterialTheme.typography.labelMedium)
                            Text(
                                "Will be sent as Base64 to LM Studio VLM",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onClearImage) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove image")
                        }
                    }
                }
            }

            if (attachedDocument != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Document Context: ${attachedDocument.fileName}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "${attachedDocument.lineCount} lines · ${attachedDocument.charCount} chars · Will be embedded as fenced context",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        IconButton(
                            onClick = onClearDocument,
                            modifier = Modifier.testTag("clear_attached_document_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove attached document")
                        }
                    }
                }
            }

            // Full-width, high-contrast prompt input row paired only with Send / Stop
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 22.sp
                    ),
                    placeholder = {
                        Text(
                            text = "Type a message or ask LM Studio to run Studio tools…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    minLines = 2,
                    maxLines = 6,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .bringIntoViewOnFocus()
                        .testTag("llm_chat_input")
                )

                if (isStreaming) {
                    FilledIconButton(
                        onClick = onStop,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("llm_chat_stop_button")
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "Stop generating")
                    }
                } else {
                    FilledIconButton(
                        onClick = onSend,
                        enabled = draftText.isNotBlank() || !attachedImageUri.isNullOrBlank() || attachedDocument != null,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("llm_chat_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send to LM Studio")
                    }
                }
            }
        }
    }
}

@Composable
private fun EditChatMessageDialog(
    message: LlmChatMessageEntity,
    onSaveOnly: (String) -> Unit,
    onSaveAndResend: (String) -> Unit,
    onDeleteMessage: () -> Unit,
    onDismiss: () -> Unit
) {
    var editedText by remember(message.id, message.content) { mutableStateOf(message.content) }
    val isUser = message.role == "user"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isUser) "Edit Your Prompt" else "Edit Assistant Response",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDeleteMessage,
                    modifier = Modifier.testTag("dialog_delete_message_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete message",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isUser) {
                        "Edit your message below. Tap \"Save & Resend\" to regenerate the assistant response from this point."
                    } else {
                        "Modify the assistant message in your conversation history."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 22.sp
                    ),
                    minLines = 5,
                    maxLines = 12,
                    shape = RoundedCornerShape(14.dp),
                    colors = studioTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("edit_message_input")
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onSaveOnly(editedText) },
                    enabled = editedText.isNotBlank(),
                    modifier = Modifier.testTag("confirm_edit_message_button")
                ) {
                    Text("Save Only")
                }
                if (isUser) {
                    Button(
                        onClick = { onSaveAndResend(editedText) },
                        enabled = editedText.isNotBlank(),
                        modifier = Modifier.testTag("confirm_edit_and_resend_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save & Resend")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun FullScreenChatComposerDialog(
    draftText: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Expanded Prompt Composer",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (draftText.isNotEmpty()) {
                    TextButton(onClick = { onDraftChange("") }) {
                        Text("Clear All")
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${draftText.length} characters · Multi-line studio prompt workspace",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.secondary
                )
                OutlinedTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 23.sp
                    ),
                    placeholder = {
                        Text("Compose a detailed prompt or multi-step autonomous agent instruction…")
                    },
                    minLines = 7,
                    maxLines = 15,
                    shape = RoundedCornerShape(16.dp),
                    colors = studioTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("expanded_chat_composer_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onSend,
                enabled = draftText.isNotBlank(),
                modifier = Modifier.testTag("expanded_composer_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Send Prompt")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun LmLinkHubSheetContent(
    nodes: List<LmLinkNodeEntity>,
    activeNode: LmLinkNodeEntity?,
    status: LmLinkStatus,
    isLoadingModelAction: Boolean,
    onAddNode: () -> Unit,
    onEditNode: (LmLinkNodeEntity) -> Unit,
    onActivateNode: (Long) -> Unit,
    onDeleteNode: (Long) -> Unit,
    onRefreshLink: () -> Unit,
    onSelectModel: (String) -> Unit,
    onLoadModel: (String) -> Unit,
    onUnloadModel: (String) -> Unit,
    onCopyCommand: (String) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("LM Link & LM Studio Hub", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Manage encrypted mesh endpoints & remote GGUF/MLX models",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onAddNode,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("hub_add_lm_node_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Node")
            }
        }

        // Saved LM Link Nodes
        Text("LM Link / LAN Endpoints", style = MaterialTheme.typography.titleSmall)
        if (nodes.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No LM Link nodes added yet. Tap \"Add Node\" to connect your LM Studio instance over Tailscale/LM Link mesh or LAN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            nodes.forEach { node ->
                val isSelected = node.id == activeNode?.id
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onActivateNode(node.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (node.connectionMode == "LM_LINK") Icons.Filled.Hub else Icons.Filled.Lan,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(node.name, style = MaterialTheme.typography.titleSmall)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = if (node.connectionMode == "LM_LINK") "LM LINK" else "LAN",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = node.baseUrl + if (node.lastLatencyMs > 0) " · ${node.lastLatencyMs}ms" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onEditNode(node) }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit LM Link node")
                        }
                        IconButton(onClick = { onDeleteNode(node.id) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete LM Link node")
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        // Remote Models on Active Node
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "LM Studio Models (${status.models.size})",
                    style = MaterialTheme.typography.titleSmall
                )
                if (isLoadingModelAction || status.isConnecting) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                }
            }
            TextButton(onClick = onRefreshLink) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Refresh")
            }
        }

        if (status.models.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (activeNode == null) {
                        "Connect an LM Link node above to discover and load models remotely."
                    } else {
                        "No models reported yet from ${activeNode.baseUrl}. Ensure a model is downloaded in LM Studio and the local server / LM Link is enabled."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            status.models.forEach { model ->
                val isLoaded = model.state.equals("loaded", ignoreCase = true)
                val isCurrent = model.id == status.activeModelId
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (isCurrent) BorderStroke(1.dp, MaterialTheme.colorScheme.secondary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectModel(model.id) }
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = if (isCurrent) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = model.id,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isLoaded) Color(0xFF00E5B0).copy(alpha = 0.2f)
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Text(
                                    text = if (isLoaded) "LOADED" else "ON DISK",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isLoaded) Color(0xFF00E5B0)
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val metaBadges = buildList {
                                if (model.type.isNotBlank()) add(model.type.uppercase())
                                if (model.arch.isNotBlank()) add(model.arch)
                                if (model.quantization.isNotBlank()) add(model.quantization)
                                if (model.maxContextLength > 0) add("${model.maxContextLength / 1024}K ctx")
                            }.joinToString(" · ")

                            Text(
                                text = metaBadges.ifBlank { "OpenAI-compatible LLM" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!isLoaded) {
                                    FilledTonalButton(
                                        onClick = { onLoadModel(model.id) },
                                        enabled = !isLoadingModelAction,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Load in VRAM", style = MaterialTheme.typography.labelSmall)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { onUnloadModel(model.id) },
                                        enabled = !isLoadingModelAction,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Unload", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // LocalMind Hugging Face GGUF Model Hub Browser
        HuggingFaceGgufBrowserSection(
            onCopyCommand = onCopyCommand,
            onSelectModelId = onSelectModel
        )

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun ChatSessionsSheetContent(
    sessions: List<LlmChatSessionEntity>,
    activeSessionId: Long?,
    onCreateNew: () -> Unit,
    onSelect: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onClearActiveHistory: () -> Unit
) {
    var sessionSearchQuery by rememberSaveable { mutableStateOf("") }
    val filteredSessions = remember(sessions, sessionSearchQuery) {
        val q = sessionSearchQuery.trim()
        if (q.isEmpty()) {
            sessions
        } else {
            sessions.filter { s ->
                s.title.contains(q, ignoreCase = true) ||
                    s.lastMessagePreview.contains(q, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Conversation Threads", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onClearActiveHistory,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Clear Chat")
                }
                Button(
                    onClick = onCreateNew,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("new_chat_session_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Thread")
                }
            }
        }

        OutlinedTextField(
            value = sessionSearchQuery,
            onValueChange = { sessionSearchQuery = it },
            singleLine = true,
            placeholder = { Text("Filter conversation threads…") },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            trailingIcon = {
                if (sessionSearchQuery.isNotEmpty()) {
                    IconButton(onClick = { sessionSearchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("session_search_input")
        )

        filteredSessions.forEach { session ->
            val selected = session.id == activeSessionId
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(session.id) }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Forum,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(session.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = session.lastMessagePreview.ifBlank { "No messages yet" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onDelete(session.id) }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete conversation")
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
fun LlmTuningSheetContent(
    activeNode: LmLinkNodeEntity?,
    initialSystemPrompt: String = activeNode?.systemPrompt ?: LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT,
    initialTemperature: Float = activeNode?.temperature ?: 0.7f,
    initialMaxTokens: Int = activeNode?.maxTokens ?: 2048,
    initialTopP: Float = activeNode?.topP ?: 0.95f,
    customPersonas: List<CustomAiPersona> = emptyList(),
    onSaveCustomPersona: (CustomAiPersona) -> Unit = {},
    onDeleteCustomPersona: (String) -> Unit = {},
    onApply: (Float, Int, Float, String) -> Unit,
    onDismiss: () -> Unit
) {
    // Remember only for the lifetime of this sheet instance so background node syncs cannot wipe edits
    var temperature by remember { mutableFloatStateOf(initialTemperature) }
    var maxTokens by remember { mutableIntStateOf(initialMaxTokens) }
    var topP by remember { mutableFloatStateOf(initialTopP) }
    var systemPrompt by remember { mutableStateOf(initialSystemPrompt) }
    var customPersonaName by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("System Prompt & Sampling Studio", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (activeNode != null) {
                        "Active profile: ${activeNode.name} (${activeNode.baseUrl})"
                    } else {
                        "Configures your chat system prompt & LM Studio sampling parameters"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Saved System Prompts", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { systemPrompt = "" },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("clear_system_prompt_button")
                ) {
                    Text("Clear", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(
                    onClick = {
                        systemPrompt = LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT
                        temperature = 0.7f
                        maxTokens = 2048
                        topP = 0.95f
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("reset_system_prompt_button")
                ) {
                    Text("Reset Default", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        if (customPersonas.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                customPersonas.forEach { persona ->
                    FilterChip(
                        selected = systemPrompt.trim() == persona.systemPrompt.trim(),
                        onClick = {
                            systemPrompt = persona.systemPrompt
                            temperature = persona.temperature
                        },
                        label = { Text(persona.title) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Delete saved prompt ${persona.title}",
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(16.dp)
                                    .clickable { onDeleteCustomPersona(persona.id) }
                                    .testTag("delete_saved_prompt_${persona.id}")
                            )
                        },
                        modifier = Modifier.testTag("saved_prompt_chip_${persona.id}")
                    )
                }
            }
        } else {
            Text(
                text = "No saved prompts yet. Name and save your prompt below to reuse it across chats.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = customPersonaName,
                onValueChange = { customPersonaName = it },
                singleLine = true,
                placeholder = { Text("Saved prompt name (e.g. Studio Assistant)…") },
                colors = studioTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .bringIntoViewOnFocus()
                    .testTag("custom_persona_name_input")
            )
            FilledTonalButton(
                onClick = {
                    if (systemPrompt.isNotBlank()) {
                        val saved = CustomAiPersona(
                            id = "sysprompt_${System.currentTimeMillis()}",
                            title = customPersonaName.trim().ifBlank { "Saved Prompt ${customPersonas.size + 1}" },
                            badge = "Saved",
                            systemPrompt = systemPrompt.trim(),
                            temperature = temperature
                        )
                        onSaveCustomPersona(saved)
                        customPersonaName = ""
                    }
                },
                enabled = systemPrompt.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_custom_persona_button")
            ) {
                Text("+ Save Prompt")
            }
        }

        OutlinedTextField(
            value = systemPrompt,
            onValueChange = { systemPrompt = it },
            label = { Text("System Prompt Instructions") },
            placeholder = {
                Text("Enter custom instructions, formatting constraints, or ComfyUI prompt style rules…")
            },
            supportingText = {
                Text(
                    text = "${systemPrompt.length} chars · ~${(systemPrompt.length / 4).coerceAtLeast(1)} tokens · Sent as system role on every turn",
                    style = MaterialTheme.typography.labelSmall
                )
            },
            minLines = 4,
            maxLines = 9,
            colors = studioTextFieldColors(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewOnFocus()
                .testTag("system_prompt_input")
        )

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Temperature (Creativity vs. Precision)", style = MaterialTheme.typography.labelLarge)
                Text(
                    String.format(Locale.US, "%.2f", temperature),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = temperature,
                onValueChange = { temperature = it },
                valueRange = 0f..1.6f
            )
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Max Completion Tokens", style = MaterialTheme.typography.labelLarge)
                Text(
                    "$maxTokens tok",
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = maxTokens.toFloat(),
                onValueChange = { maxTokens = (it / 128).toInt().coerceAtLeast(1) * 128 },
                valueRange = 256f..8192f
            )
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Top-P Nucleus Sampling", style = MaterialTheme.typography.labelLarge)
                Text(
                    String.format(Locale.US, "%.2f", topP),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = topP,
                onValueChange = { topP = it },
                valueRange = 0.1f..1.0f
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = { onApply(temperature, maxTokens, topP, systemPrompt) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_llm_tuning_button")
            ) {
                Text("Save System Prompt & Tuning")
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
    }
}

@Composable
fun AddEditLmLinkNodeDialog(
    initial: LmLinkNodeEntity?,
    peerComfyServerUrl: String? = null,
    onAutoDetect: (suspend (String, String) -> Result<Triple<String, List<LmStudioModelInfo>, Long>>)? = null,
    onTestNode: suspend (LmLinkNodeEntity) -> Result<Pair<List<LmStudioModelInfo>, Long>>,
    onSave: (LmLinkNodeEntity) -> Unit,
    onSaveWithComfyPairing: ((LmLinkNodeEntity, Boolean) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val peerHost = remember(peerComfyServerUrl) {
        peerComfyServerUrl?.let { com.example.data.remote.LmStudioApiClient.extractHost(it) }?.takeIf { it.isNotBlank() }
    }
    var name by remember(initial) { mutableStateOf(initial?.name ?: "Workstation LM Studio") }
    var connectionMode by remember(initial) {
        mutableStateOf(
            initial?.connectionMode ?: if (peerHost?.startsWith("100.") == true) "LM_LINK" else "LAN"
        )
    }
    var baseUrl by remember(initial) {
        mutableStateOf(
            initial?.baseUrl ?: peerHost?.let { "http://$it:1234" } ?: "http://10.0.2.2:1234"
        )
    }
    var meshHostLabel by remember(initial) { mutableStateOf(initial?.meshHostLabel ?: "studio-rig.ts.net") }
    var apiKey by remember(initial) { mutableStateOf(initial?.apiKey ?: "") }
    var preferredModelId by remember(initial) { mutableStateOf(initial?.preferredModelId ?: "") }
    var pairComfyUiOnSameHost by remember(initial) { mutableStateOf(false) }

    var isTesting by remember { mutableStateOf(false) }
    var isAutoDetecting by remember { mutableStateOf(false) }
    var testSummary by remember { mutableStateOf<String?>(null) }
    var testIsSuccess by remember { mutableStateOf(false) }
    var discoveredModels by remember { mutableStateOf<List<LmStudioModelInfo>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    StudioIconBadge(
                        icon = Icons.Filled.Hub,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                    Text(if (initial == null) "Connect LM Studio / LM Link" else "Edit LM Link Node")
                }
                if (onAutoDetect != null) {
                    AssistChip(
                        onClick = {
                            scope.launch {
                                isAutoDetecting = true
                                testSummary = null
                                onAutoDetect(baseUrl, apiKey)
                                    .onSuccess { (foundUrl, models, latency) ->
                                        baseUrl = foundUrl
                                        testIsSuccess = true
                                        discoveredModels = models
                                        if (preferredModelId.isBlank() && models.isNotEmpty()) {
                                            preferredModelId = models.first().id
                                        }
                                        testSummary = "Auto-detected at $foundUrl (${latency}ms · ${models.size} model(s))"
                                    }
                                    .onFailure { err ->
                                        testIsSuccess = false
                                        testSummary = err.message ?: "No server found on standard ports"
                                    }
                                isAutoDetecting = false
                            }
                        },
                        enabled = !isAutoDetecting && !isTesting,
                        shape = RoundedCornerShape(50),
                        leadingIcon = {
                            if (isAutoDetecting) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(15.dp))
                            }
                        },
                        label = { Text("Auto-Scan") },
                        modifier = Modifier.testTag("lm_dialog_autodetect_chip")
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioSegmentedPillBar(
                    options = listOf("LM_LINK", "LAN"),
                    selectedOption = connectionMode,
                    labelFor = { if (it == "LM_LINK") "LM Link Mesh" else "Local LAN / Emulator" },
                    tagFor = { "lm_mode_${it.lowercase()}" },
                    onSelect = { mode ->
                        connectionMode = mode
                        if (initial == null) {
                            if (mode == "LM_LINK" && (baseUrl.startsWith("http://192.168.") || baseUrl.startsWith("http://10.0.2.2"))) {
                                baseUrl = "http://100.64.0.10:1234"
                            } else if (mode == "LAN" && baseUrl.startsWith("http://100.")) {
                                baseUrl = peerHost?.let { "http://$it:1234" } ?: "http://10.0.2.2:1234"
                            }
                        }
                    }
                )

                Text(
                    text = if (connectionMode == "LM_LINK") {
                        "LM Link connects to remote LM Studio instances via encrypted mesh IPs (100.x.y.z:1234) or MagicDNS hostnames (<machine>.ts.net:1234)."
                    } else {
                        "Local LAN connects directly to LM Studio's Developer Server (default :1234) or Ollama (:11434). Use 10.0.2.2:1234 inside the Android Emulator."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Node Label") },
                    trailingIcon = {
                        if (name.isNotEmpty()) {
                            IconButton(onClick = { name = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear label")
                            }
                        }
                    },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("lm_link_name_input")
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = {
                        Text(
                            if (connectionMode == "LM_LINK") "LM Link Host / Tailscale IP (defaults to :1234)"
                            else "LM Studio URL or IP (defaults to :1234)"
                        )
                    },
                    placeholder = { Text("http://10.0.2.2:1234 or 192.168.1.100") },
                    trailingIcon = {
                        if (baseUrl.isNotEmpty()) {
                            IconButton(onClick = { baseUrl = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear URL")
                            }
                        }
                    },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("lm_link_url_input")
                )

                Text(
                    text = "Quick Endpoint Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    if (!peerHost.isNullOrBlank()) {
                        AssistChip(
                            onClick = {
                                baseUrl = "http://$peerHost:1234"
                                connectionMode = if (peerHost.startsWith("100.")) "LM_LINK" else "LAN"
                                if (initial == null) name = "ComfyUI Host ($peerHost)"
                            },
                            shape = RoundedCornerShape(50),
                            leadingIcon = {
                                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("Same Host ($peerHost:1234)") }
                        )
                    }
                    listOf(
                        Triple("LM Studio (:1234)", "http://10.0.2.2:1234", "LAN"),
                        Triple("Localhost / ADB", "http://127.0.0.1:1234", "LAN"),
                        Triple("LAN (192.168.1.x)", "http://192.168.1.100:1234", "LAN"),
                        Triple("LM Link (100.x)", "http://100.64.0.10:1234", "LM_LINK"),
                        Triple("Ollama (:11434)", "http://10.0.2.2:11434", "LAN"),
                        Triple("llama.cpp (:8080)", "http://10.0.2.2:8080", "LAN"),
                        Triple("OpenRouter Cloud", "https://openrouter.ai/api/v1", "LAN")
                    ).forEach { (chipLabel, presetUrl, presetMode) ->
                        AssistChip(
                            onClick = {
                                baseUrl = presetUrl
                                connectionMode = presetMode
                                if (initial == null && chipLabel == "OpenRouter Cloud") {
                                    name = "OpenRouter Cloud"
                                } else if (initial == null && chipLabel.startsWith("Ollama")) {
                                    name = "Ollama Local Server"
                                }
                            },
                            shape = RoundedCornerShape(50),
                            label = { Text(chipLabel) }
                        )
                    }
                }

                if (onSaveWithComfyPairing != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Also Initialize ComfyUI (:8188)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Pairs ComfyUI Image/Video Studio to the same host IP",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = pairComfyUiOnSameHost,
                            onCheckedChange = { pairComfyUiOnSameHost = it }
                        )
                    }
                }

                if (connectionMode == "LM_LINK") {
                    OutlinedTextField(
                        value = meshHostLabel,
                        onValueChange = { meshHostLabel = it },
                        label = { Text("LM Link Peer / MagicDNS Name (Optional)") },
                        placeholder = { Text("rtx4090-workstation.ts.net") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Token / Bearer Key (Optional)") },
                    placeholder = { Text("lm-studio") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = preferredModelId,
                    onValueChange = { preferredModelId = it },
                    label = { Text("Default Model ID (Optional — auto-detected on ping)") },
                    placeholder = { Text("qwen2.5-7b-instruct") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (discoveredModels.isNotEmpty()) {
                    Text(
                        text = "Discovered Models (Tap to set default):",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        discoveredModels.forEach { m ->
                            FilterChip(
                                selected = preferredModelId == m.id,
                                onClick = { preferredModelId = m.id },
                                label = { Text(m.id, maxLines = 1) }
                            )
                        }
                    }
                }

                FilledTonalButton(
                    onClick = {
                        isTesting = true
                        testSummary = null
                        val normalizedUrl = com.example.data.remote.LmStudioApiClient.normalizeBaseUrl(baseUrl)
                        baseUrl = normalizedUrl
                        val draft = (initial ?: LmLinkNodeEntity(
                            name = name.ifBlank { "LM Link Node" },
                            baseUrl = normalizedUrl
                        )).copy(
                            id = initial?.id ?: 0L,
                            name = name.ifBlank { "LM Link Node" },
                            baseUrl = normalizedUrl,
                            connectionMode = connectionMode,
                            meshHostLabel = meshHostLabel,
                            apiKey = apiKey,
                            preferredModelId = preferredModelId
                        )
                        scope.launch {
                            val res = onTestNode(draft)
                            isTesting = false
                            res.onSuccess { (models, latency) ->
                                testIsSuccess = true
                                discoveredModels = models
                                if (preferredModelId.isBlank() && models.isNotEmpty()) {
                                    preferredModelId = models.first().id
                                }
                                testSummary = "Connected in ${latency}ms · Found ${models.size} model(s)"
                            }.onFailure { err ->
                                testIsSuccess = false
                                testSummary = err.message ?: "Connection failed"
                            }
                        }
                    },
                    enabled = baseUrl.isNotBlank() && !isTesting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_lm_link_node_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pinging LM Studio…")
                    } else {
                        Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ping & Discover Models")
                    }
                }

                if (testSummary != null) {
                    Text(
                        text = testSummary.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (testIsSuccess) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalizedUrl = com.example.data.remote.LmStudioApiClient.normalizeBaseUrl(baseUrl)
                    val saved = (initial ?: LmLinkNodeEntity(name = name, baseUrl = normalizedUrl)).copy(
                        name = name.ifBlank { "LM Link Node" },
                        baseUrl = normalizedUrl,
                        connectionMode = connectionMode,
                        meshHostLabel = meshHostLabel.trim(),
                        apiKey = apiKey.trim(),
                        preferredModelId = preferredModelId.trim(),
                        isActive = true
                    )
                    if (onSaveWithComfyPairing != null) {
                        onSaveWithComfyPairing(saved, pairComfyUiOnSameHost)
                    } else {
                        onSave(saved)
                    }
                },
                enabled = baseUrl.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_lm_link_node_button")
            ) {
                Text("Save Node")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
