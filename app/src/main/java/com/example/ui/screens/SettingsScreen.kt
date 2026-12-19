package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppPreferences
import com.example.data.local.LmLinkNodeEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.local.WorkflowPresetEntity
import com.example.data.remote.QueueState
import com.example.ui.ServerConnectionStatus
import com.example.ui.components.CustomAiPersona
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioIconBadge
import com.example.ui.components.StudioSegmentedPillBar
import com.example.ui.components.StudioTopBar
import com.example.ui.components.rememberCaptureAwareScrollState
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.components.studioTextFieldColors
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    servers: List<ServerProfileEntity>,
    lmNodes: List<LmLinkNodeEntity>,
    workflows: List<WorkflowPresetEntity>,
    preferences: AppPreferences,
    activeServer: ServerProfileEntity?,
    connectionStatus: ServerConnectionStatus,
    queueState: QueueState,
    onOpenQueueSheet: () -> Unit,
    onAddServerClick: () -> Unit,
    onEditServerClick: (ServerProfileEntity) -> Unit,
    onActivateServer: (Long) -> Unit,
    onDeleteServer: (Long) -> Unit,
    onAddLmNodeClick: () -> Unit,
    onEditLmNodeClick: (LmLinkNodeEntity) -> Unit,
    onActivateLmNode: (Long) -> Unit,
    onDeleteLmNode: (Long) -> Unit,
    onOpenWorkflowEditor: (WorkflowPresetEntity) -> Unit,
    onCreateBlankWorkflow: (String, String) -> Unit,
    onImportWorkflowJson: (String, String, String) -> Unit,
    onDeleteWorkflow: (Long) -> Unit,
    onExportBackupJson: suspend () -> String,
    onImportBackupJson: (String) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onCacheOfflineChange: (Boolean) -> Unit,
    onShowWelcomeGuide: () -> Unit,
    onQuickInitializeBoth: (String) -> Unit = {},
    onAutoDetectServers: (String) -> Unit = {},
    isAutoDetectingServers: Boolean = false,
    chatSystemPrompt: String = LmLinkNodeEntity.DEFAULT_SYSTEM_PROMPT,
    chatTemperature: Float = 0.7f,
    chatMaxTokens: Int = 2048,
    chatTopP: Float = 0.95f,
    savedSystemPrompts: List<CustomAiPersona> = emptyList(),
    onSaveCustomSystemPrompt: (CustomAiPersona) -> Unit = {},
    onDeleteCustomSystemPrompt: (String) -> Unit = {},
    onUpdateChatTuning: (Float, Int, Float, String) -> Unit = { _, _, _, _ -> },
    onOpenChatStudio: () -> Unit = {},
    changeRequestsCount: Int = 0,
    onOpenChangeRequests: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showCreateWorkflowDialog by remember { mutableStateOf(false) }
    var showChatTuningSheet by remember { mutableStateOf(false) }
    var quickHostInput by remember(activeServer, lmNodes) {
        val currentHost = activeServer?.baseUrl?.let { com.example.data.remote.ComfyUiApiClient.extractHost(it) }
            ?: lmNodes.firstOrNull()?.baseUrl?.let { com.example.data.remote.LmStudioApiClient.extractHost(it) }
            ?: "10.0.2.2"
        mutableStateOf(currentHost)
    }

    val importWorkflowLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                val fileName = uri.lastPathSegment?.substringAfterLast("/")?.removeSuffix(".json") ?: "Imported"
                onImportWorkflowJson(fileName, "CUSTOM", raw)
            }
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = onExportBackupJson()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                }
            }
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                onImportBackupJson(raw)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .fillMaxSize()
                .verticalScroll(rememberCaptureAwareScrollState(isHorizontal = false))
                .padding(bottom = 28.dp)
        ) {
            StudioTopBar(
                title = "Settings",
                activeServer = activeServer,
                connectionStatus = connectionStatus,
                queueCount = queueState.totalCount,
                onOpenQueueSheet = onOpenQueueSheet
            )

            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Studio Brand Header Card
                StudioCard(accentBorder = true) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_comfychair_fg_1796308426388),
                            contentDescription = "ComfyChair emblem",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ComfyChair Studio", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "FOSS ComfyUI + LM Studio Client · GPL-3.0",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }

                // Servers Management
                StudioCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StudioIconBadge(
                                    icon = Icons.Filled.Dns,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("ComfyUI Servers", style = MaterialTheme.typography.titleMedium)
                            }
                            FilledTonalButton(
                                onClick = onAddServerClick,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_add_server_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add")
                            }
                        }

                        if (servers.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No ComfyUI servers configured yet. Add a local LAN or remote HTTPS endpoint.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else {
                            servers.forEach { server ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (server.isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = if (server.isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onActivateServer(server.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = if (server.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(server.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = "${server.baseUrl} · ${server.authType}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { onEditServerClick(server) }) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit server")
                                        }
                                        IconButton(onClick = { onDeleteServer(server.id) }) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete server")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Unified One-Tap Dual Server Initializer (ComfyUI :8188 + LM Studio :1234)
                StudioCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Quick Initialize Both Servers",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Pairs ComfyUI (:8188) & LM Studio (:1234) to the same host IP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AssistChip(
                                onClick = { onAutoDetectServers(quickHostInput) },
                                enabled = !isAutoDetectingServers,
                                shape = RoundedCornerShape(50),
                                leadingIcon = {
                                    if (isAutoDetectingServers) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(15.dp))
                                    }
                                },
                                label = { Text("Auto-Scan") },
                                modifier = Modifier.testTag("settings_autodetect_servers_button")
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = quickHostInput,
                                onValueChange = { quickHostInput = it },
                                label = { Text("Host IP / Domain") },
                                placeholder = { Text("10.0.2.2 or 192.168.1.100") },
                                trailingIcon = {
                                    if (quickHostInput.isNotEmpty()) {
                                        IconButton(onClick = { quickHostInput = "" }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Clear host IP")
                                        }
                                    }
                                },
                                singleLine = true,
                                colors = studioTextFieldColors(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewOnFocus()
                                    .testTag("settings_quick_host_input")
                            )
                            Button(
                                onClick = { onQuickInitializeBoth(quickHostInput) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("settings_quick_init_both_button")
                            ) {
                                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pair Both")
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf(
                                "Emulator (10.0.2.2)" to "10.0.2.2",
                                "Localhost (127.0.0.1)" to "127.0.0.1",
                                "LAN (192.168.1.100)" to "192.168.1.100",
                                "Tailscale (100.64.0.10)" to "100.64.0.10"
                            ).forEach { (label, hostVal) ->
                                AssistChip(
                                    onClick = {
                                        quickHostInput = hostVal
                                        onQuickInitializeBoth(hostVal)
                                    },
                                    shape = RoundedCornerShape(50),
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }

                // LM Link & LM Studio Nodes Management
                StudioCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StudioIconBadge(
                                    icon = Icons.Filled.Hub,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("LM Link & LM Studio", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Encrypted Mesh & Local LLM Endpoints",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = onAddLmNodeClick,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_add_lm_link_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add")
                            }
                        }

                        if (lmNodes.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No LM Link or LM Studio endpoints configured yet. Add a Tailscale/LM Link mesh address (`100.x.y.z:1234`) or LAN server (`:1234`) for the standalone LM Chat tab.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else {
                            lmNodes.forEach { node ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (node.isActive) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = if (node.isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onActivateLmNode(node.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = if (node.isActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(node.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = "${node.baseUrl} · ${if (node.connectionMode == "LM_LINK") "LM Link Mesh" else "Local LAN"}" +
                                                    if (node.preferredModelId.isNotBlank()) " · ${node.preferredModelId}" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { onEditLmNodeClick(node) }) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit LM Link node")
                                        }
                                        IconButton(onClick = { onDeleteLmNode(node.id) }) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete LM Link node")
                                        }
                                    }
                                }
                            }
                        }

                        // System Prompt & Chat Configuration Bar inside Settings
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                            imageVector = Icons.Filled.Psychology,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Chat System Prompt & Sampling",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    }
                                    Text(
                                        text = "Temp $chatTemperature · $chatMaxTokens tok",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Text(
                                    text = chatSystemPrompt.ifBlank { "No system prompt configured" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = { showChatTuningSheet = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_open_chat_tuning_button")
                                    ) {
                                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Edit System Prompt")
                                    }
                                    OutlinedButton(
                                        onClick = onOpenChatStudio,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_open_chat_studio_button")
                                    ) {
                                        Icon(Icons.Filled.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open LM Chat")
                                    }
                                }
                            }
                        }
                    }
                }

                // Workflows Library
                StudioCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StudioIconBadge(
                                    icon = Icons.Filled.AccountTree,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Workflows (${workflows.size})", style = MaterialTheme.typography.titleMedium)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { importWorkflowLauncher.launch(arrayOf("application/json", "*/*")) },
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Import")
                                }
                                FilledTonalButton(
                                    onClick = { showCreateWorkflowDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New")
                                }
                            }
                        }

                        workflows.forEach { wf ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenWorkflowEditor(wf) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(wf.name, style = MaterialTheme.typography.titleSmall)
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                            ) {
                                                Text(
                                                    text = wf.category,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = wf.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!wf.isBuiltIn) {
                                        IconButton(onClick = { onDeleteWorkflow(wf.id) }) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete workflow")
                                        }
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = "Open workflow graph",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Appearance & Storage
                StudioCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StudioIconBadge(
                                icon = Icons.Filled.Palette,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Appearance & Storage", style = MaterialTheme.typography.titleMedium)
                        }

                        StudioSegmentedPillBar(
                            options = ThemePreference.entries,
                            selectedOption = preferences.themePreference,
                            labelFor = { it.name.lowercase().replaceFirstChar { ch -> ch.uppercase() } },
                            tagFor = { "theme_${it.name.lowercase()}" },
                            onSelect = onThemeChange
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Material You Dynamic Color", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Use wallpaper palette on Android 12+",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = preferences.dynamicColor, onCheckedChange = onDynamicColorChange)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Offline Media Cache", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Store generated renders locally for offline viewing",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = preferences.cacheMediaOffline, onCheckedChange = onCacheOfflineChange)
                        }
                    }
                }

                // Backups & About
                StudioCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Backups & About", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Export or restore ComfyUI servers, workflows, LM Link nodes, custom tools, cloned Hub plugins, and Chatterbox TTS settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = onOpenChangeRequests,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_change_requests_button")
                        ) {
                            Text(
                                text = if (changeRequestsCount > 0) {
                                    "Change Requests ($changeRequestsCount pending)"
                                } else {
                                    "Change Requests (Patch Queue)"
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { exportBackupLauncher.launch("comfychair_backup.json") },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export")
                            }
                            OutlinedButton(
                                onClick = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Restore")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(onClick = onShowWelcomeGuide, modifier = Modifier.weight(1f)) {
                                Text("Welcome Guide")
                            }
                            TextButton(
                                onClick = { showLicensesDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_licenses_button")
                            ) {
                                Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Licenses")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChatTuningSheet) {
        val activeLmNode = lmNodes.firstOrNull { it.isActive } ?: lmNodes.firstOrNull()
        ModalBottomSheet(
            onDismissRequest = { showChatTuningSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            LlmTuningSheetContent(
                activeNode = activeLmNode,
                initialSystemPrompt = chatSystemPrompt,
                initialTemperature = chatTemperature,
                initialMaxTokens = chatMaxTokens,
                initialTopP = chatTopP,
                customPersonas = savedSystemPrompts,
                onSaveCustomPersona = onSaveCustomSystemPrompt,
                onDeleteCustomPersona = onDeleteCustomSystemPrompt,
                onApply = { temp, maxTok, topP, sysPrompt ->
                    onUpdateChatTuning(temp, maxTok, topP, sysPrompt)
                    showChatTuningSheet = false
                },
                onDismiss = { showChatTuningSheet = false }
            )
        }
    }

    if (showCreateWorkflowDialog) {
        var wfName by remember { mutableStateOf("My Studio Workflow") }
        var wfCat by remember { mutableStateOf("IMAGE") }
        AlertDialog(
            onDismissRequest = { showCreateWorkflowDialog = false },
            title = { Text("Create Workflow") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = wfName,
                        onValueChange = { wfName = it },
                        label = { Text("Workflow Name") },
                        singleLine = true,
                        colors = studioTextFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewOnFocus()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("IMAGE", "VIDEO", "INPAINT").forEach { cat ->
                            FilterChip(
                                selected = wfCat == cat,
                                onClick = { wfCat = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateBlankWorkflow(wfName, wfCat)
                    showCreateWorkflowDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateWorkflowDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text("Open-Source Licenses") },
            text = {
                Column(
                    modifier = Modifier
                        .height(300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "ComfyChair — Native Android UI for ComfyUI\nLicensed under GNU GPL-3.0 (inspired by legal-hkr/comfychair).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    listOf(
                        "Jetpack Compose & Material 3" to "Apache License 2.0 — Google AndroidX",
                        "AndroidX Room & Navigation" to "Apache License 2.0 — Google AndroidX",
                        "OkHttp & Moshi" to "Apache License 2.0 — Square, Inc.",
                        "Coil Compose" to "Apache License 2.0 — Coil Contributors",
                        "Space Grotesk / Plus Jakarta Sans / JetBrains Mono" to "SIL Open Font License 1.1"
                    ).forEach { (lib, lic) ->
                        Column {
                            Text(lib, style = MaterialTheme.typography.titleSmall)
                            Text(lic, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text("Close") }
            }
        )
    }
}
