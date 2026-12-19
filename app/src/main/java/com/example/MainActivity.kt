package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.data.local.LmLinkNodeEntity
import com.example.data.local.ServerProfileEntity
import com.example.ui.ComfyChairViewModel
import com.example.ui.components.AddEditServerDialog
import com.example.ui.components.ChangeRequestsSheet
import com.example.ui.components.QueueWorkloadSheet
import com.example.ui.components.UiComponentCaptureManager
import com.example.ui.screens.AddEditLmLinkNodeDialog
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.ImageScreen
import com.example.ui.screens.LlmChatScreen
import com.example.ui.screens.MaskEditorScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.screens.WorkflowEditorScreen
import com.example.ui.theme.ComfyChairTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ROUTE_MAIN = "main"
private const val ROUTE_GRAPH_EDITOR = "workflow_editor"
private const val ROUTE_MASK_EDITOR = "mask_editor"

enum class StudioTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    IMAGE("tab_image", R.string.nav_image, Icons.Filled.Image, Icons.Outlined.Image),
    VIDEO("tab_video", R.string.nav_video, Icons.Filled.Movie, Icons.Outlined.Movie),
    CHAT("tab_chat", R.string.nav_chat, Icons.Filled.Forum, Icons.Outlined.Forum),
    GALLERY("tab_gallery", R.string.nav_gallery, Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    SETTINGS("tab_settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UiComponentCaptureManager.registerHostActivity(this)
        enableEdgeToEdge()
        setContent {
            val viewModel: ComfyChairViewModel = viewModel()
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()

            ComfyChairTheme(
                themePreference = prefs.themePreference,
                dynamicColor = prefs.dynamicColor
            ) {
                ComfyChairAppRoot(viewModel = viewModel)
            }
        }
    }

    override fun onDestroy() {
        UiComponentCaptureManager.unregisterHostActivity(this)
        super.onDestroy()
    }
}

@Composable
fun ComfyChairAppRoot(viewModel: ComfyChairViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val workflows by viewModel.workflows.collectAsStateWithLifecycle()
    val galleryMedia by viewModel.galleryMedia.collectAsStateWithLifecycle()
    val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()
    val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
    val queueState by viewModel.queueState.collectAsStateWithLifecycle()
    val executionProgress by viewModel.executionProgress.collectAsStateWithLifecycle()
    val imageState by viewModel.imageState.collectAsStateWithLifecycle()
    val videoState by viewModel.videoState.collectAsStateWithLifecycle()
    val graphEditorState by viewModel.graphEditorState.collectAsStateWithLifecycle()

    // LM Link, Hub Plugins, Chatterbox TTS & Standalone LLM Chat State
    val lmNodes by viewModel.lmNodes.collectAsStateWithLifecycle()
    val activeLmNode by viewModel.activeLmNode.collectAsStateWithLifecycle()
    val lmLinkStatus by viewModel.lmLinkStatus.collectAsStateWithLifecycle()
    val llmTools by viewModel.llmTools.collectAsStateWithLifecycle()
    val hubPlugins by viewModel.hubPlugins.collectAsStateWithLifecycle()
    val chatterboxConfig by viewModel.chatterboxConfig.collectAsStateWithLifecycle()
    val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
    val activeChatSessionId by viewModel.activeChatSessionId.collectAsStateWithLifecycle()
    val activeChatMessages by viewModel.activeChatMessages.collectAsStateWithLifecycle()
    val llmChatUiState by viewModel.llmChatUiState.collectAsStateWithLifecycle()
    val savedSystemPrompts by viewModel.savedSystemPrompts.collectAsStateWithLifecycle()
    val isAutoDetectingServers by viewModel.isAutoDetectingServers.collectAsStateWithLifecycle()
    val changeRequests by viewModel.changeRequests.collectAsStateWithLifecycle()
    val toastQueueState by viewModel.toastQueueState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(StudioTab.IMAGE) }
    var showWelcomeOverride by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<ServerProfileEntity?>(null) }
    var showLmNodeDialog by remember { mutableStateOf(false) }
    var editingLmNode by remember { mutableStateOf<LmLinkNodeEntity?>(null) }
    var showChangeRequestsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(
        currentTab,
        showQueueSheet,
        showServerDialog,
        showLmNodeDialog,
        showWelcomeOverride,
        showChangeRequestsSheet
    ) {
        val openDialogs = buildList {
            if (showQueueSheet) add("QueueWorkloadSheet")
            if (showServerDialog) add("AddEditServerDialog")
            if (showLmNodeDialog) add("AddEditLmLinkNodeDialog")
            if (showWelcomeOverride) add("WelcomeScreen")
            if (showChangeRequestsSheet) add("ChangeRequestsSheet")
        }
        viewModel.updateUiVisibilitySnapshot(
            activeTab = currentTab.name,
            openDialogs = openDialogs
        )
    }

    // CR v4-R E-1b: Auto-dismiss deduplicated toast stack 4.5s after last occurrence; repeats reset timer in place
    val latestToastUpdatedAt = toastQueueState.banners.maxOfOrNull { it.updatedAt } ?: 0L
    LaunchedEffect(toastQueueState.banners.size, latestToastUpdatedAt) {
        if (toastQueueState.banners.isNotEmpty()) {
            delay(4500L)
            viewModel.dismissToastBanner()
        }
    }

    val shouldShowWelcome = !prefs.hasCompletedOnboarding || showWelcomeOverride
    val primaryGlow = MaterialTheme.colorScheme.primary
    val secondaryGlow = MaterialTheme.colorScheme.secondary
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlow.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.08f),
                        radius = size.width * 0.85f
                    ),
                    center = Offset(size.width * 0.15f, size.height * 0.08f),
                    radius = size.width * 0.85f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryGlow.copy(alpha = 0.11f), Color.Transparent),
                        center = Offset(size.width * 0.9f, size.height * 0.18f),
                        radius = size.width * 0.75f
                    ),
                    center = Offset(size.width * 0.9f, size.height * 0.18f),
                    radius = size.width * 0.75f
                )
            }
    ) {
        if (shouldShowWelcome) {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing.union(WindowInsets.ime)
            ) { innerPadding ->
                WelcomeScreen(
                    onAddServerClick = {
                        editingServer = null
                        showServerDialog = true
                    },
                    onExploreOfflineClick = {
                        currentTab = StudioTab.IMAGE
                        viewModel.completeOnboarding()
                        showWelcomeOverride = false
                    },
                    onRestoreBackupJson = { json ->
                        viewModel.importBackupJson(json)
                        showWelcomeOverride = false
                    },
                    onEnterChatStudioClick = {
                        currentTab = StudioTab.CHAT
                        viewModel.completeOnboarding()
                        showWelcomeOverride = false
                    },
                    onAddLmStudioClick = {
                        editingLmNode = null
                        showLmNodeDialog = true
                    },
                    onQuickInitializeBoth = { host ->
                        viewModel.quickInitializeDualServers(host)
                        showWelcomeOverride = false
                    },
                    onAutoDetectServers = { hostHint ->
                        viewModel.autoDetectAndConnectServers(
                            extraHostHint = hostHint,
                            completeOnboardingIfFound = true
                        )
                    },
                    isAutoDetecting = isAutoDetectingServers,
                    modifier = Modifier
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                )
            }
        } else {
            NavHost(
                navController = navController,
                startDestination = ROUTE_MAIN,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(ROUTE_MAIN) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 600.dp

                        Scaffold(
                            containerColor = Color.Transparent,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            contentWindowInsets = WindowInsets.safeDrawing.union(WindowInsets.ime),
                            bottomBar = {
                                if (!useRail && !isImeVisible) {
                                    Surface(
                                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                                        tonalElevation = 6.dp,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                        )
                                    ) {
                                        NavigationBar(
                                            containerColor = Color.Transparent,
                                            tonalElevation = 0.dp
                                        ) {
                                            StudioTab.entries.forEach { tab ->
                                                val selected = currentTab == tab
                                                NavigationBarItem(
                                                    selected = selected,
                                                    onClick = { currentTab = tab },
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                    ),
                                                    icon = {
                                                        Icon(
                                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                            contentDescription = stringResource(tab.labelRes)
                                                        )
                                                    },
                                                    label = { Text(stringResource(tab.labelRes)) },
                                                    modifier = Modifier.testTag("bottom_nav_${tab.name.lowercase()}")
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .consumeWindowInsets(innerPadding)
                            ) {
                                if (useRail) {
                                    NavigationRail(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
                                        modifier = Modifier.fillMaxHeight()
                                    ) {
                                        StudioTab.entries.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { currentTab = tab },
                                                colors = NavigationRailItemDefaults.colors(
                                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                                ),
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = stringResource(tab.labelRes)
                                                    )
                                                },
                                                label = { Text(stringResource(tab.labelRes)) },
                                                modifier = Modifier.testTag("rail_nav_${tab.name.lowercase()}")
                                            )
                                        }
                                    }
                                }

                                when (currentTab) {
                                    StudioTab.IMAGE -> {
                                        ImageScreen(
                                            state = imageState,
                                            workflows = workflows,
                                            activeServer = activeServer,
                                            connectionStatus = connectionStatus,
                                            queueState = queueState,
                                            executionProgress = executionProgress,
                                            onModeChange = viewModel::setImageMode,
                                            onSelectWorkflow = viewModel::selectImageWorkflow,
                                            onUpdateParams = viewModel::updateImageParams,
                                            onToggleSeedLock = viewModel::toggleImageSeedLock,
                                            onRandomizeSeed = viewModel::randomizeImageSeed,
                                            onPickSourceImage = viewModel::setImageSourceUri,
                                            onSelectServerSourceFile = viewModel::setImageSourceServerFile,
                                            onAddLora = viewModel::addImageLora,
                                            onUpdateLora = viewModel::updateImageLora,
                                            onRemoveLora = viewModel::removeImageLora,
                                            onOpenMaskEditor = { navController.navigate(ROUTE_MASK_EDITOR) },
                                            onOpenGraphEditor = { preset ->
                                                viewModel.openWorkflowInEditor(preset)
                                                navController.navigate(ROUTE_GRAPH_EDITOR)
                                            },
                                            onOpenQueueSheet = {
                                                viewModel.refreshQueue()
                                                showQueueSheet = true
                                            },
                                            onInterrupt = viewModel::interruptCurrentJob,
                                            onGenerate = viewModel::queueImageGeneration,
                                            onSendToAiCoPilot = {
                                                viewModel.sendImageStudioContextToChat()
                                                currentTab = StudioTab.CHAT
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    StudioTab.VIDEO -> {
                                        VideoScreen(
                                            state = videoState,
                                            workflows = workflows,
                                            activeServer = activeServer,
                                            connectionStatus = connectionStatus,
                                            queueState = queueState,
                                            executionProgress = executionProgress,
                                            onModeChange = viewModel::setVideoMode,
                                            onSelectWorkflow = viewModel::selectVideoWorkflow,
                                            onUpdateParams = viewModel::updateVideoParams,
                                            onToggleSeedLock = viewModel::toggleVideoSeedLock,
                                            onPickKeyframeImage = viewModel::setVideoKeyframeUri,
                                            onAddLora = viewModel::addVideoLora,
                                            onUpdateLora = viewModel::updateVideoLora,
                                            onRemoveLora = viewModel::removeVideoLora,
                                            onOpenGraphEditor = { preset ->
                                                viewModel.openWorkflowInEditor(preset)
                                                navController.navigate(ROUTE_GRAPH_EDITOR)
                                            },
                                            onOpenQueueSheet = {
                                                viewModel.refreshQueue()
                                                showQueueSheet = true
                                            },
                                            onInterrupt = viewModel::interruptCurrentJob,
                                            onGenerateVideo = viewModel::queueVideoGeneration,
                                            onSendToAiCoPilot = {
                                                viewModel.sendVideoStudioContextToChat()
                                                currentTab = StudioTab.CHAT
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    StudioTab.CHAT -> {
                                        LlmChatScreen(
                                            lmNodes = lmNodes,
                                            activeLmNode = activeLmNode,
                                            lmLinkStatus = lmLinkStatus,
                                            llmTools = llmTools,
                                            hubPlugins = hubPlugins,
                                            chatterboxConfig = chatterboxConfig,
                                            chatSessions = chatSessions,
                                            activeSessionId = activeChatSessionId,
                                            messages = activeChatMessages,
                                            uiState = llmChatUiState,
                                            onAddNodeClick = {
                                                editingLmNode = null
                                                showLmNodeDialog = true
                                            },
                                            onEditNodeClick = { node ->
                                                editingLmNode = node
                                                showLmNodeDialog = true
                                            },
                                            onActivateNode = viewModel::activateLmNode,
                                            onDeleteNode = viewModel::deleteLmNode,
                                            onRefreshLink = viewModel::refreshLmLink,
                                            onSelectModel = viewModel::selectActiveLmModel,
                                            onLoadRemoteModel = viewModel::loadRemoteLmModel,
                                            onUnloadRemoteModel = viewModel::unloadRemoteLmModel,
                                            onUpdateTuning = viewModel::updateLmNodeTuning,
                                            savedSystemPrompts = savedSystemPrompts,
                                            onSaveCustomSystemPrompt = { persona ->
                                                viewModel.saveCustomSystemPrompt(persona, applyImmediately = true)
                                            },
                                            onDeleteCustomSystemPrompt = viewModel::deleteCustomSystemPrompt,
                                            onToggleToolUse = viewModel::setToolUseEnabled,
                                            onToggleAutonomousMode = viewModel::setAutonomousMode,
                                            onChangeMaxAutonomousSteps = viewModel::setMaxAutonomousSteps,
                                            onToggleToolEnabled = viewModel::toggleLlmToolEnabled,
                                            onSaveCustomTool = viewModel::saveLlmTool,
                                            onDeleteCustomTool = viewModel::deleteCustomLlmTool,
                                            onRunManualToolTest = viewModel::runManualToolInvocation,
                                            onCloneHubPlugin = viewModel::cloneHubPlugin,
                                            onToggleHubPluginEnabled = viewModel::toggleHubPluginEnabled,
                                            onUpdateHubPluginConfig = viewModel::updateHubPluginConfig,
                                            onUninstallHubPlugin = viewModel::uninstallHubPlugin,
                                            onSaveChatterboxConfig = viewModel::saveChatterboxConfig,
                                            onSelectChatterboxVoice = viewModel::selectChatterboxVoice,
                                            onApplyChatterboxPreset = viewModel::applyChatterboxProsodyPreset,
                                            onTestChatterboxConnection = viewModel::testChatterboxServerConnection,
                                            onPreviewChatterboxVoice = viewModel::previewChatterboxVoice,
                                            onSpeakMessageWithChatterbox = viewModel::speakChatMessageWithChatterbox,
                                            onStopChatterboxSpeech = viewModel::stopChatterboxSpeech,
                                            onClearChatterboxCache = viewModel::clearChatterboxAudioCache,
                                            onApprovePendingTools = viewModel::approvePendingToolCalls,
                                            onDismissPendingTools = viewModel::dismissPendingToolCalls,
                                            onCreateSession = viewModel::createNewChatSession,
                                            onSelectSession = viewModel::selectChatSession,
                                            onDeleteSession = viewModel::deleteChatSession,
                                            onClearSessionHistory = viewModel::clearActiveChatHistory,
                                            onDeleteMessage = viewModel::deleteChatMessage,
                                            onEditMessage = viewModel::editChatMessage,
                                            onRegenerateMessage = viewModel::regenerateChatMessage,
                                            onAttachImage = viewModel::setChatAttachedImageUri,
                                            onSendMessage = viewModel::sendChatMessage,
                                            onStopStreaming = viewModel::stopChatStreaming,
                                            onSendToImagePrompt = { text ->
                                                viewModel.applyChatTextToImagePrompt(text)
                                                currentTab = StudioTab.IMAGE
                                            },
                                            onSendToVideoPrompt = { text ->
                                                viewModel.applyChatTextToVideoPrompt(text)
                                                currentTab = StudioTab.VIDEO
                                            },
                                            onApplyAndQueueImage = { text ->
                                                viewModel.applyAndQueueImageFromChat(text)
                                                currentTab = StudioTab.IMAGE
                                            },
                                            peerComfyServerUrl = activeServer?.baseUrl,
                                            isAutoDetectingServers = isAutoDetectingServers,
                                            onAutoDetectServers = { viewModel.autoDetectAndConnectServers() },
                                            onQuickConnectPreset = { presetName, presetUrl, presetMode ->
                                                viewModel.saveLmNode(
                                                    LmLinkNodeEntity(
                                                        name = presetName,
                                                        baseUrl = presetUrl,
                                                        connectionMode = presetMode,
                                                        isActive = true
                                                    ),
                                                    makeActive = true
                                                )
                                            },
                                            changeRequestsCount = changeRequests.size,
                                            onOpenChangeRequests = {
                                                viewModel.refreshChangeRequests()
                                                showChangeRequestsSheet = true
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    StudioTab.GALLERY -> {
                                        GalleryScreen(
                                            mediaItems = galleryMedia,
                                            activeServer = activeServer,
                                            connectionStatus = connectionStatus,
                                            queueState = queueState,
                                            onOpenQueueSheet = {
                                                viewModel.refreshQueue()
                                                showQueueSheet = true
                                            },
                                            onDeleteMedia = { item ->
                                                viewModel.softDeleteGalleryItem(item.id)
                                                scope.launch {
                                                    val result = snackbarHostState.showSnackbar(
                                                        message = "Deleted ${item.fileName}",
                                                        actionLabel = "Undo",
                                                        duration = SnackbarDuration.Long
                                                    )
                                                    if (result == SnackbarResult.ActionPerformed) {
                                                        viewModel.restoreGalleryItem(item.id)
                                                    }
                                                }
                                            },
                                            onReuseParams = { item ->
                                                viewModel.reuseGalleryParams(item)
                                                currentTab = StudioTab.IMAGE
                                            },
                                            onSendToInpaint = { item ->
                                                viewModel.sendGalleryImageToInpaint(item)
                                                currentTab = StudioTab.IMAGE
                                            },
                                            onSendToChatCritique = { item ->
                                                viewModel.sendGalleryItemToChat(item)
                                                currentTab = StudioTab.CHAT
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    StudioTab.SETTINGS -> {
                                        SettingsScreen(
                                            servers = servers,
                                            lmNodes = lmNodes,
                                            workflows = workflows,
                                            preferences = prefs,
                                            activeServer = activeServer,
                                            connectionStatus = connectionStatus,
                                            queueState = queueState,
                                            onOpenQueueSheet = {
                                                viewModel.refreshQueue()
                                                showQueueSheet = true
                                            },
                                            onAddServerClick = {
                                                editingServer = null
                                                showServerDialog = true
                                            },
                                            onEditServerClick = { srv ->
                                                editingServer = srv
                                                showServerDialog = true
                                            },
                                            onActivateServer = viewModel::activateServer,
                                            onDeleteServer = viewModel::deleteServer,
                                            onAddLmNodeClick = {
                                                editingLmNode = null
                                                showLmNodeDialog = true
                                            },
                                            onEditLmNodeClick = { node ->
                                                editingLmNode = node
                                                showLmNodeDialog = true
                                            },
                                            onActivateLmNode = viewModel::activateLmNode,
                                            onDeleteLmNode = viewModel::deleteLmNode,
                                            onOpenWorkflowEditor = { preset ->
                                                viewModel.openWorkflowInEditor(preset)
                                                navController.navigate(ROUTE_GRAPH_EDITOR)
                                            },
                                            onCreateBlankWorkflow = viewModel::createBlankWorkflow,
                                            onImportWorkflowJson = viewModel::importWorkflowJson,
                                            onDeleteWorkflow = viewModel::deleteWorkflow,
                                            onExportBackupJson = viewModel::exportBackupJson,
                                            onImportBackupJson = viewModel::importBackupJson,
                                            onThemeChange = viewModel::setThemePreference,
                                            onDynamicColorChange = viewModel::setDynamicColor,
                                            onCacheOfflineChange = viewModel::setCacheMediaOffline,
                                            onShowWelcomeGuide = { showWelcomeOverride = true },
                                            onQuickInitializeBoth = { host ->
                                                viewModel.quickInitializeDualServers(host)
                                            },
                                            onAutoDetectServers = { hostHint ->
                                                viewModel.autoDetectAndConnectServers(extraHostHint = hostHint)
                                            },
                                            isAutoDetectingServers = isAutoDetectingServers,
                                            chatSystemPrompt = llmChatUiState.systemPrompt,
                                            chatTemperature = llmChatUiState.temperature,
                                            chatMaxTokens = llmChatUiState.maxTokens,
                                            chatTopP = llmChatUiState.topP,
                                            savedSystemPrompts = savedSystemPrompts,
                                            onSaveCustomSystemPrompt = { persona ->
                                                viewModel.saveCustomSystemPrompt(persona, applyImmediately = true)
                                            },
                                            onDeleteCustomSystemPrompt = viewModel::deleteCustomSystemPrompt,
                                            onUpdateChatTuning = viewModel::updateLmNodeTuning,
                                            onOpenChatStudio = { currentTab = StudioTab.CHAT },
                                            changeRequestsCount = changeRequests.size,
                                            onOpenChangeRequests = {
                                                viewModel.refreshChangeRequests()
                                                showChangeRequestsSheet = true
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                composable(ROUTE_GRAPH_EDITOR) {
                    WorkflowEditorScreen(
                        state = graphEditorState,
                        serverNodeCatalog = connectionStatus.capabilities.nodeCatalog,
                        onBack = { navController.popBackStack() },
                        onSelectNode = viewModel::selectGraphNode,
                        onMoveNode = viewModel::moveGraphNode,
                        onUpdateWidget = viewModel::updateNodeWidget,
                        onLinkSockets = viewModel::linkNodeSockets,
                        onDisconnectInput = viewModel::disconnectNodeInput,
                        onAddNode = viewModel::addNodeFromCatalog,
                        onDeleteNode = viewModel::deleteGraphNode,
                        onUpdateNotes = viewModel::updateGraphNotes,
                        onSaveWorkflow = viewModel::saveGraphWorkflow,
                        onAuditInChat = {
                            viewModel.sendActiveGraphToChatForAudit()
                            currentTab = StudioTab.CHAT
                            navController.popBackStack()
                        }
                    )
                }

                composable(ROUTE_MASK_EDITOR) {
                    MaskEditorScreen(
                        sourceImageUri = imageState.sourceImageUri,
                        onPickSourceImage = viewModel::setImageSourceUri,
                        onSaveMaskBytes = viewModel::savePaintedMask,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }

        // CR v4-R E-1b: Deduplicated toast banner stack (max 3 distinct banners + overflow count)
        AnimatedVisibility(
            visible = toastQueueState.banners.isNotEmpty(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = if (isImeVisible) 8.dp else 68.dp
                )
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .testTag("dedup_toast_stack"),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                toastQueueState.banners.forEachIndexed { index, toast ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.dismissToastBanner(toast.message) }
                            .testTag(if (index == toastQueueState.banners.lastIndex) "dedup_toast_banner" else "dedup_toast_banner_$index")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = toast.message,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (index == 0 && toastQueueState.overflowCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { viewModel.dismissToastBanner() }
                                        .testTag("dedup_toast_overflow_badge")
                                ) {
                                    Text(
                                        text = "+${toastQueueState.overflowCount} more",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            if (toast.count > 1) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("dedup_toast_count_badge")
                                ) {
                                    Text(
                                        text = "×${toast.count}",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss notification",
                                tint = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
                                modifier = Modifier
                                    .size(14.dp)
                                    .testTag("dedup_toast_dismiss_button_$index")
                            )
                        }
                    }
                }
            }
        }
    }

    if (showChangeRequestsSheet) {
        ChangeRequestsSheet(
            requests = changeRequests,
            onRefresh = viewModel::refreshChangeRequests,
            onDelete = viewModel::deleteChangeRequest,
            onCopiedNotice = viewModel::notifyToast,
            onDismiss = { showChangeRequestsSheet = false }
        )
    }

    if (showQueueSheet) {
        QueueWorkloadSheet(
            activeServer = activeServer,
            connectionStatus = connectionStatus,
            queueState = queueState,
            onDismiss = { showQueueSheet = false },
            onRefresh = {
                viewModel.refreshConnection()
                viewModel.refreshQueue()
            },
            onCancelJob = viewModel::cancelQueueJob,
            onClearQueue = viewModel::clearQueue,
            onInterrupt = viewModel::interruptCurrentJob,
            onConfigureServer = {
                showQueueSheet = false
                editingServer = activeServer
                showServerDialog = true
            },
            onAutoDetectServers = {
                viewModel.autoDetectAndConnectServers()
            },
            isAutoDetecting = isAutoDetectingServers
        )
    }

    if (showServerDialog) {
        AddEditServerDialog(
            initial = editingServer,
            peerLmStudioUrl = activeLmNode?.baseUrl,
            onAutoDetect = viewModel::autoDetectComfyDraft,
            onTestConnection = viewModel::testServerDraft,
            onSave = { srv ->
                viewModel.saveServer(srv, makeActive = true)
                showServerDialog = false
                showWelcomeOverride = false
            },
            onSaveWithLmPairing = { srv, pairLm ->
                viewModel.saveServer(srv, makeActive = true, pairLmStudioOnSameHost = pairLm)
                showServerDialog = false
                showWelcomeOverride = false
            },
            onDismiss = { showServerDialog = false }
        )
    }

    if (showLmNodeDialog) {
        AddEditLmLinkNodeDialog(
            initial = editingLmNode,
            peerComfyServerUrl = activeServer?.baseUrl,
            onAutoDetect = viewModel::autoDetectLmNodeDraft,
            onTestNode = viewModel::testLmNodeDraft,
            onSave = { node ->
                viewModel.saveLmNode(node, makeActive = true)
                viewModel.completeOnboarding()
                showLmNodeDialog = false
                showWelcomeOverride = false
            },
            onSaveWithComfyPairing = { node, pairComfy ->
                viewModel.saveLmNode(node, makeActive = true, pairComfyUiOnSameHost = pairComfy)
                viewModel.completeOnboarding()
                showLmNodeDialog = false
                showWelcomeOverride = false
            },
            onDismiss = { showLmNodeDialog = false }
        )
    }
}
