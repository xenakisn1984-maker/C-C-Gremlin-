package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.ServerProfileEntity
import com.example.data.local.WorkflowPresetEntity
import com.example.data.remote.ExecutionProgress
import com.example.data.remote.LoraStackItem
import com.example.data.remote.QueueState
import com.example.domain.CheckpointIntelligenceEngine
import com.example.domain.GenerationParams
import com.example.ui.ImageMode
import com.example.ui.ImageTabState
import com.example.ui.ServerConnectionStatus
import com.example.ui.components.FullScreenPromptDialog
import com.example.ui.components.LiveExecutionBanner
import com.example.ui.components.LoraStackCard
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioIconBadge
import com.example.ui.components.StudioPickerSheet
import com.example.ui.components.StudioPrimaryGenerateBar
import com.example.ui.components.StudioSegmentedPillBar
import com.example.ui.components.StudioSelectorRow
import com.example.ui.components.StudioTopBar
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.components.horizontalFadingEdge
import com.example.ui.components.rememberCaptureAwareScrollState
import com.example.ui.components.studioTextFieldColors
import java.io.File
import kotlin.math.roundToInt

private enum class ImagePickerTarget {
    WORKFLOW, MODEL, UNET, CLIP, CLIP_TYPE, VAE, SAMPLER, SCHEDULER, SERVER_IMAGE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageScreen(
    state: ImageTabState,
    workflows: List<WorkflowPresetEntity>,
    activeServer: ServerProfileEntity?,
    connectionStatus: ServerConnectionStatus,
    queueState: QueueState,
    executionProgress: ExecutionProgress,
    onModeChange: (ImageMode) -> Unit,
    onSelectWorkflow: (WorkflowPresetEntity) -> Unit,
    onUpdateParams: ((GenerationParams) -> GenerationParams) -> Unit,
    onToggleSeedLock: () -> Unit,
    onRandomizeSeed: () -> Unit,
    onPickSourceImage: (Uri?) -> Unit,
    onSelectServerSourceFile: (String) -> Unit,
    onAddLora: (String) -> Unit,
    onUpdateLora: (String, (LoraStackItem) -> LoraStackItem) -> Unit,
    onRemoveLora: (String) -> Unit,
    onOpenMaskEditor: () -> Unit,
    onOpenGraphEditor: (WorkflowPresetEntity) -> Unit,
    onOpenQueueSheet: () -> Unit,
    onInterrupt: () -> Unit,
    onGenerate: () -> Unit,
    onSendToAiCoPilot: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showFullPrompt by remember { mutableStateOf(false) }
    var activePicker by remember { mutableStateOf<ImagePickerTarget?>(null) }
    var selectedCheckpointCategory by remember { mutableStateOf("All") }
    var customRegisteredModels by remember { mutableStateOf<List<String>>(emptyList()) }
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focusManager = LocalFocusManager.current

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickSourceImage(uri)
    }

    val imageWorkflows = remember(workflows) {
        workflows.filter { it.category != "VIDEO" }.ifEmpty { workflows }
    }
    val selectedWorkflow = imageWorkflows.firstOrNull { it.id == state.selectedWorkflowId }
        ?: imageWorkflows.firstOrNull()

    val isConnectedToServer = connectionStatus.isConnected
    val liveServerCheckpoints = remember(connectionStatus.capabilities.checkpoints) {
        connectionStatus.capabilities.checkpoints
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }
    val liveServerUnets = remember(connectionStatus.capabilities.unets, connectionStatus.capabilities.ggufUnets) {
        (connectionStatus.capabilities.unets + connectionStatus.capabilities.ggufUnets)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }

    val checkpointCatalog = remember(
        isConnectedToServer,
        liveServerCheckpoints,
        customRegisteredModels,
        state.params.modelName
    ) {
        if (isConnectedToServer) {
            // CR v4-R E-3d: When connected, match live /models/checkpoints strictly (no UNET or offline catalog inflation).
            CheckpointIntelligenceEngine.mergeCatalogWithServerModels(
                serverCheckpoints = liveServerCheckpoints,
                serverUnets = emptyList(),
                customCheckpoints = emptyList(),
                activeModelName = "",
                includeCuratedFallback = false
            )
        } else {
            CheckpointIntelligenceEngine.mergeCatalogWithServerModels(
                serverCheckpoints = emptyList(),
                serverUnets = emptyList(),
                customCheckpoints = customRegisteredModels,
                activeModelName = state.params.modelName,
                includeCuratedFallback = true
            )
        }
    }

    // Separate carousel catalog that also exposes server-installed UNETs (Anima, MOSS-Image, Flux, GGUF)
    // without inflating checkpointCatalog / image_model_selector count (CR v4-R E-3d).
    val carouselModelCatalog = remember(isConnectedToServer, checkpointCatalog, liveServerUnets) {
        if (isConnectedToServer && liveServerUnets.isNotEmpty()) {
            val seen = checkpointCatalog.map { it.fileName.lowercase() }.toHashSet()
            val extraUnets = liveServerUnets
                .filter { it.lowercase() !in seen }
                .map { CheckpointIntelligenceEngine.analyzeCheckpoint(it, isServerInstalled = true) }
            checkpointCatalog + extraUnets
        } else {
            checkpointCatalog
        }
    }

    val filteredCheckpoints = remember(carouselModelCatalog, selectedCheckpointCategory) {
        when (selectedCheckpointCategory) {
            "All" -> carouselModelCatalog
            "Server" -> carouselModelCatalog.filter { it.isServerInstalled }.ifEmpty { carouselModelCatalog }
            else -> carouselModelCatalog.filter {
                it.family.categoryChip.equals(selectedCheckpointCategory, ignoreCase = true)
            }
        }
    }

    val availableModels = remember(checkpointCatalog) {
        checkpointCatalog.map { it.fileName }
    }

    val activeCheckpoint = remember(state.params.modelName, carouselModelCatalog) {
        carouselModelCatalog.firstOrNull {
            it.fileName.equals(state.params.modelName, ignoreCase = true)
        } ?: CheckpointIntelligenceEngine.analyzeCheckpoint(state.params.modelName)
    }

    val resolvedCompatibility = remember(state.params, connectionStatus.capabilities) {
        CheckpointIntelligenceEngine.resolveModelCompatibility(
            modelName = state.params.modelName,
            capabilities = connectionStatus.capabilities,
            params = state.params
        )
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberCaptureAwareScrollState(isHorizontal = false))
                .padding(bottom = 16.dp)
        ) {
            StudioTopBar(
                title = "Image Studio",
                activeServer = activeServer,
                connectionStatus = connectionStatus,
                queueCount = queueState.totalCount,
                onOpenQueueSheet = onOpenQueueSheet,
                onOpenGraphEditor = selectedWorkflow?.let { wf -> { onOpenGraphEditor(wf) } }
            )

            LiveExecutionBanner(
                progress = executionProgress,
                onInterrupt = onInterrupt
            )

            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Mode Switcher Pill Bar
                StudioSegmentedPillBar(
                    options = ImageMode.entries,
                    selectedOption = state.mode,
                    labelFor = { it.label },
                    tagFor = { "image_mode_${it.name.lowercase()}" },
                    onSelect = onModeChange
                )

                // Workflow Preset Carousel + Selector Sheet Trigger (E-3b: soft trailing fade when overflowing)
                val workflowScrollState = rememberCaptureAwareScrollState(isHorizontal = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalFadingEdge(
                            scrollState = workflowScrollState,
                            edgeColor = MaterialTheme.colorScheme.background
                        )
                        .horizontalScroll(workflowScrollState),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    imageWorkflows.forEach { wf ->
                        val selected = wf.id == selectedWorkflow?.id
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectWorkflow(wf) }
                                .testTag("workflow_chip_${wf.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountTree,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = wf.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Img2Img / Inpaint Source & Mask Card
                if (state.mode != ImageMode.TXT2IMG) {
                    val maskReady = state.maskFilePath != null && File(state.maskFilePath).exists()
                    StudioCard(accentBorder = maskReady) {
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
                                        icon = Icons.Filled.Brush,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (state.mode == ImageMode.INPAINT) "Source & Inpaint Mask" else "Reference Image",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                if (state.mode == ImageMode.INPAINT && maskReady) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = "Mask Ready",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.size(92.dp)
                                ) {
                                    when {
                                        state.sourceImageUri != null -> {
                                            AsyncImage(
                                                model = Uri.parse(state.sourceImageUri),
                                                contentDescription = "Selected source image",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(16.dp))
                                            )
                                        }
                                        state.sourceServerFilename != null -> {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
                                                Text(
                                                    text = state.sourceServerFilename,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        else -> {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Filled.Image,
                                                    contentDescription = "No source image",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(
                                            onClick = {
                                                photoPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Device", maxLines = 1)
                                        }

                                        OutlinedButton(
                                            onClick = { activePicker = ImagePickerTarget.SERVER_IMAGE },
                                            enabled = connectionStatus.capabilities.cachedInputImages.isNotEmpty(),
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.CloudQueue, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Server", maxLines = 1)
                                        }
                                    }

                                    if (state.mode == ImageMode.INPAINT) {
                                        Button(
                                            onClick = onOpenMaskEditor,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("open_mask_editor_button")
                                        ) {
                                            Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (maskReady) "Edit Painted Mask" else "Paint Inpaint Mask")
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Denoise Strength", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "${"%.2f".format(state.params.denoise)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = state.params.denoise,
                                onValueChange = { d -> onUpdateParams { it.copy(denoise = d) } },
                                valueRange = 0.05f..1.0f
                            )
                        }
                    }
                }

                // Prompt Card
                StudioCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // CR v4 E-3a: Clean header + single-line action chips so "Done" never wraps
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StudioIconBadge(
                                        icon = Icons.Filled.EditNote,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Prompt Studio",
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                if (isImeVisible) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { focusManager.clearFocus() }
                                            .testTag("image_hide_keyboard_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.KeyboardHide,
                                                contentDescription = "Hide keyboard",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Done",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                            val promptActionScroll = rememberCaptureAwareScrollState(isHorizontal = true)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalFadingEdge(
                                        scrollState = promptActionScroll,
                                        edgeColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                    .horizontalScroll(promptActionScroll)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSendToAiCoPilot() }
                                        .testTag("ai_copilot_enhance_image_prompt_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = "Enhance prompt with LocalMind AI Co-Pilot",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "AI Co-Pilot (${activeCheckpoint.family.badge})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showFullPrompt = true }
                                        .testTag("fullscreen_prompt_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Fullscreen,
                                            contentDescription = "Open full-screen prompt editor",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Expand",
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = state.params.positivePrompt,
                            onValueChange = { txt -> onUpdateParams { it.copy(positivePrompt = txt) } },
                            label = { Text("Positive Prompt") },
                            trailingIcon = {
                                if (state.params.positivePrompt.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onUpdateParams { it.copy(positivePrompt = "") } }
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear positive prompt")
                                    }
                                }
                            },
                            minLines = 3,
                            maxLines = 6,
                            colors = studioTextFieldColors(),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus()
                                .testTag("image_positive_prompt_input")
                        )

                        val promptTagsScroll = rememberCaptureAwareScrollState(isHorizontal = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalFadingEdge(
                                    scrollState = promptTagsScroll,
                                    edgeColor = MaterialTheme.colorScheme.surfaceContainerLow
                                )
                                .horizontalScroll(promptTagsScroll),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val dynamicTags = remember(activeCheckpoint.isMossFamily, activeCheckpoint.isAnimaFamily) {
                                when {
                                    activeCheckpoint.isAnimaFamily -> listOf(
                                        "masterpiece",
                                        "best quality",
                                        "anime illustration",
                                        "crisp linework",
                                        "volumetric lighting"
                                    )
                                    activeCheckpoint.isMossFamily -> listOf(
                                        "moss high-coherence render",
                                        "natural volumetric lighting",
                                        "cinematic lighting",
                                        "8k uhd",
                                        "35mm film"
                                    )
                                    else -> listOf("cinematic lighting", "8k uhd", "35mm film", "studio softbox")
                                }
                            }
                            dynamicTags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            val cur = state.params.positivePrompt
                                            onUpdateParams {
                                                it.copy(
                                                    positivePrompt = if (cur.isBlank()) tag else "${cur.trimEnd(',', ' ')}, $tag"
                                                )
                                            }
                                        }
                                ) {
                                    Text(
                                        text = "+ $tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = state.params.negativePrompt,
                            onValueChange = { txt -> onUpdateParams { it.copy(negativePrompt = txt) } },
                            label = { Text("Negative Prompt") },
                            trailingIcon = {
                                if (state.params.negativePrompt.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onUpdateParams { it.copy(negativePrompt = "") } }
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear negative prompt")
                                    }
                                }
                            },
                            minLines = 2,
                            maxLines = 4,
                            colors = studioTextFieldColors(),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus()
                        )
                    }
                }

                // Checkpoint Intelligence, Moss Architecture & Sampling Card
                val isMossEnabled = state.params.moss || activeCheckpoint.isMossFamily
                StudioCard(accentBorder = isMossEnabled) {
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
                                    icon = Icons.Filled.Tune,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Checkpoint & Sampling", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${activeCheckpoint.family.displayName} · ${resolvedCompatibility.unetLoaderNodeClass}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (state.params.moss) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        1.dp,
                                        if (state.params.moss) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onUpdateParams { it.copy(moss = !it.moss) } }
                                        .testTag("image_moss_mode_toggle")
                                ) {
                                    Text(
                                        text = if (state.params.moss) "MOSS: ON" else "MOSS: OFF",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (state.params.moss) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (activeCheckpoint.isMossFamily) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = activeCheckpoint.family.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (activeCheckpoint.isMossFamily) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                                ) {
                                    Text(
                                        text = activeCheckpoint.precision.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Checkpoint Architecture Filter Chips (E-3b: soft trailing fade when overflowing)
                        val filterChipsScroll = rememberCaptureAwareScrollState(isHorizontal = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalFadingEdge(
                                    scrollState = filterChipsScroll,
                                    edgeColor = MaterialTheme.colorScheme.surfaceContainerLow
                                )
                                .horizontalScroll(filterChipsScroll),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CheckpointIntelligenceEngine.filterCategories.forEach { cat ->
                                val selected = selectedCheckpointCategory == cat
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { selectedCheckpointCategory = cat }
                                        .testTag("checkpoint_category_${cat.lowercase().replace('/', '_').replace(' ', '_')}")
                                ) {
                                    Text(
                                        text = cat,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        // Quick Checkpoint Carousel for the active category (E-3b: soft trailing fade)
                        val checkpointCarouselScroll = rememberCaptureAwareScrollState(isHorizontal = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalFadingEdge(
                                    scrollState = checkpointCarouselScroll,
                                    edgeColor = MaterialTheme.colorScheme.surfaceContainerLow
                                )
                                .horizontalScroll(checkpointCarouselScroll),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            filteredCheckpoints.forEach { descriptor ->
                                val isCurrent = descriptor.fileName.equals(state.params.modelName, ignoreCase = true) ||
                                    descriptor.fileName.substringBeforeLast('.').equals(
                                        state.params.modelName.substringBeforeLast('.'),
                                        ignoreCase = true
                                    )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isCurrent) MaterialTheme.colorScheme.secondary
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            onUpdateParams { current ->
                                                CheckpointIntelligenceEngine.applyRecommendedSettingsToParams(
                                                    current = current,
                                                    descriptor = descriptor,
                                                    capabilities = connectionStatus.capabilities
                                                )
                                            }
                                        }
                                        .testTag("quick_checkpoint_${descriptor.fileName}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (descriptor.isMossFamily) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceContainerHighest
                                        ) {
                                            Text(
                                                text = descriptor.family.badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (descriptor.isMossFamily) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = descriptor.displayTitle,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        val checkpointCountLabel = if (isConnectedToServer) {
                            "Checkpoint (${liveServerCheckpoints.size} on server)"
                        } else {
                            "Checkpoint (${checkpointCatalog.size} offline catalog)"
                        }
                        StudioSelectorRow(
                            label = checkpointCountLabel,
                            value = state.params.modelName,
                            icon = Icons.Filled.Memory,
                            onClick = { activePicker = ImagePickerTarget.MODEL },
                            tag = "image_model_selector"
                        )

                        if (isConnectedToServer && liveServerUnets.isNotEmpty()) {
                            val activeIsServerUnet = liveServerUnets.any {
                                it.equals(state.params.modelName, ignoreCase = true)
                            }
                            StudioSelectorRow(
                                label = "Diffusion Model / UNET (${liveServerUnets.size} on server)",
                                value = if (activeIsServerUnet) {
                                    state.params.modelName
                                } else {
                                    "Tap to pick Anima, MOSS-Image, Flux or GGUF"
                                },
                                icon = Icons.Filled.AutoAwesome,
                                onClick = { activePicker = ImagePickerTarget.UNET },
                                tag = "image_unet_selector"
                            )
                        }

                        // Recognized Checkpoint Intelligence Summary & One-Tap Optimal Tuning Bar
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                1.dp,
                                if (activeCheckpoint.isMossFamily || activeCheckpoint.isAnimaFamily) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = activeCheckpoint.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Optimal: CFG ${activeCheckpoint.family.defaultCfg} · ${activeCheckpoint.family.defaultSteps} steps · ${resolvedCompatibility.resolvedSampler}/${resolvedCompatibility.resolvedScheduler}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FilledTonalButton(
                                        onClick = {
                                            onUpdateParams { current ->
                                                CheckpointIntelligenceEngine.applyRecommendedSettingsToParams(
                                                    current = current,
                                                    descriptor = activeCheckpoint,
                                                    capabilities = connectionStatus.capabilities
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("apply_checkpoint_recommended_button")
                                    ) {
                                        Text(
                                            text = "Tune for ${activeCheckpoint.family.badge}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }

                                if (resolvedCompatibility.usesSplitComponents) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Split Pipeline: ${resolvedCompatibility.unetLoaderNodeClass} + ${resolvedCompatibility.clipLoaderNodeClass} + VAELoader",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { activePicker = ImagePickerTarget.CLIP_TYPE }
                                                .testTag("image_clip_type_selector")
                                        ) {
                                            Text(
                                                text = "type: ${resolvedCompatibility.clipType}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    StudioSelectorRow(
                                        label = "Text Encoder (CLIP)",
                                        value = resolvedCompatibility.clipName.ifBlank { "Auto-select CLIP" },
                                        icon = Icons.Filled.EditNote,
                                        onClick = { activePicker = ImagePickerTarget.CLIP },
                                        tag = "image_clip_selector"
                                    )
                                    StudioSelectorRow(
                                        label = "Companion VAE",
                                        value = resolvedCompatibility.vaeName.ifBlank { "Auto-select VAE" },
                                        icon = Icons.Filled.Image,
                                        onClick = { activePicker = ImagePickerTarget.VAE },
                                        tag = "image_vae_selector"
                                    )
                                }

                                if (resolvedCompatibility.warnings.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("image_model_compatibility_warning")
                                    ) {
                                        Text(
                                            text = resolvedCompatibility.warnings.joinToString("\n"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Text("Aspect Ratio & Size", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple(1024, 1024, "1:1"),
                                Triple(896, 1152, "3:4"),
                                Triple(1152, 896, "4:3"),
                                Triple(1280, 720, "16:9"),
                                Triple(768, 1024, "3:4 S")
                            ).forEach { (w, h, ratioLabel) ->
                                val selected = state.params.width == w && state.params.height == h
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onUpdateParams { it.copy(width = w, height = h) } }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val boxW = if (w >= h) 14.dp else (14f * w / h).dp
                                        val boxH = if (h >= w) 14.dp else (14f * h / w).dp
                                        Box(
                                            modifier = Modifier
                                                .size(width = boxW, height = boxH)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(
                                                    if (selected) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                                )
                                        )
                                        Text(
                                            text = "$ratioLabel · ${w}×${h}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Steps", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = "${state.params.steps}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = state.params.steps.toFloat(),
                                    onValueChange = { s -> onUpdateParams { it.copy(steps = s.roundToInt()) } },
                                    valueRange = 1f..60f
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("CFG Scale", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = "${"%.1f".format(state.params.cfg)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Slider(
                                    value = state.params.cfg,
                                    onValueChange = { c -> onUpdateParams { it.copy(cfg = (c * 2f).roundToInt() / 2f) } },
                                    valueRange = 1f..15f
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StudioSelectorRow(
                                label = "Sampler",
                                value = state.params.sampler,
                                icon = Icons.Filled.GraphicEq,
                                onClick = { activePicker = ImagePickerTarget.SAMPLER },
                                modifier = Modifier.weight(1f),
                                tag = "image_sampler_selector"
                            )
                            StudioSelectorRow(
                                label = "Scheduler",
                                value = state.params.scheduler,
                                icon = Icons.Filled.Schedule,
                                onClick = { activePicker = ImagePickerTarget.SCHEDULER },
                                modifier = Modifier.weight(1f),
                                tag = "image_scheduler_selector"
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = state.params.seed.toString(),
                                onValueChange = { s ->
                                    val trimmed = s.trim()
                                    val parsed = when {
                                        trimmed == "-" || trimmed == "-1" -> -1L
                                        else -> trimmed.filter { it.isDigit() || it == '-' }.toLongOrNull() ?: 0L
                                    }
                                    onUpdateParams { it.copy(seed = if (parsed < 0L) -1L else parsed) }
                                },
                                label = { Text("Seed (-1 = random)") },
                                singleLine = true,
                                colors = studioTextFieldColors(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewOnFocus()
                                    .testTag("image_seed_input")
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                IconButton(onClick = onRandomizeSeed) {
                                    Icon(Icons.Filled.Casino, contentDescription = "Randomize seed")
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (state.lockSeed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                IconButton(onClick = onToggleSeedLock) {
                                    Icon(
                                        imageVector = if (state.lockSeed) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                        contentDescription = if (state.lockSeed) "Seed locked" else "Seed unlocked",
                                        tint = if (state.lockSeed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // LoRA Stack Card (up to 5 LoRAs)
                LoraStackCard(
                    loras = state.loras,
                    availableLoras = connectionStatus.capabilities.loras,
                    onAddLora = onAddLora,
                    onUpdateLora = onUpdateLora,
                    onRemoveLora = onRemoveLora
                )
            }
        }

        // Docked Studio Generate Pill Bar (auto-hidden when virtual keyboard is open so it never covers prompt fields)
        if (!isImeVisible) {
            StudioPrimaryGenerateBar(
                title = "${selectedWorkflow?.name ?: "Image Workflow"} · ${activeCheckpoint.family.badge}",
                subtitle = "${state.params.width}×${state.params.height} · ${state.params.steps} steps · CFG ${state.params.cfg}",
                buttonLabel = "Generate",
                buttonIcon = Icons.Filled.AutoAwesome,
                buttonTag = "generate_image_button",
                onClick = onGenerate,
                modifier = Modifier.widthIn(max = 680.dp)
            )
        }
    }

    if (showFullPrompt) {
        FullScreenPromptDialog(
            positivePrompt = state.params.positivePrompt,
            negativePrompt = state.params.negativePrompt,
            onSave = { p, n -> onUpdateParams { it.copy(positivePrompt = p, negativePrompt = n) } },
            onDismiss = { showFullPrompt = false }
        )
    }

    when (activePicker) {
        ImagePickerTarget.MODEL -> {
            StudioPickerSheet(
                title = "Select Checkpoint",
                subtitle = "All-in-one checkpoints (SDXL, Pony, SD 3.5, SD 1.5, AIO Moss/Anima)",
                items = availableModels,
                selectedItem = state.params.modelName,
                allowCustomEntry = true,
                customPlaceholder = "e.g. sd_xl_base_1.0.safetensors",
                onSelect = { model ->
                    val cleaned = model.trim()
                    if (cleaned.isNotBlank() && customRegisteredModels.none { it.equals(cleaned, ignoreCase = true) }) {
                        customRegisteredModels = customRegisteredModels + cleaned
                    }
                    val descriptor = CheckpointIntelligenceEngine.analyzeCheckpoint(cleaned)
                    onUpdateParams { current ->
                        CheckpointIntelligenceEngine.applyRecommendedSettingsToParams(
                            current = current.copy(modelName = cleaned),
                            descriptor = descriptor,
                            capabilities = connectionStatus.capabilities
                        )
                    }
                },
                onDismiss = { activePicker = null }
            )
        }
        ImagePickerTarget.UNET -> {
            StudioPickerSheet(
                title = "Select Diffusion Model / UNET",
                subtitle = "models/diffusion_models/ (Anima 2B, MOSS-Image DiT, Flux.1, GGUF)",
                items = liveServerUnets,
                selectedItem = state.params.modelName,
                allowCustomEntry = true,
                customPlaceholder = "e.g. anima-base-v1.0.safetensors",
                onSelect = { model ->
                    val cleaned = model.trim()
                    val descriptor = CheckpointIntelligenceEngine.analyzeCheckpoint(cleaned, isServerInstalled = true)
                    onUpdateParams { current ->
                        CheckpointIntelligenceEngine.applyRecommendedSettingsToParams(
                            current = current.copy(modelName = cleaned),
                            descriptor = descriptor,
                            capabilities = connectionStatus.capabilities
                        )
                    }
                },
                onDismiss = { activePicker = null }
            )
        }
        ImagePickerTarget.CLIP -> {
            val clipChoices = connectionStatus.capabilities.clips.ifEmpty {
                listOf(
                    "qwen_3_06b_base.safetensors",
                    "qwen_3_5_9b_fp8.safetensors",
                    "t5xxl_fp8_e4m3fn.safetensors",
                    "clip_l.safetensors"
                )
            }
            StudioPickerSheet(
                title = "Select Text Encoder (CLIP)",
                subtitle = "models/text_encoders/ or models/clip/ for split UNET models",
                items = clipChoices,
                selectedItem = resolvedCompatibility.clipName,
                allowCustomEntry = true,
                customPlaceholder = "e.g. qwen_3_06b_base.safetensors",
                onSelect = { clip -> onUpdateParams { it.copy(clipName = clip.trim()) } },
                onDismiss = { activePicker = null }
            )
        }
        ImagePickerTarget.CLIP_TYPE -> {
            val typeChoices = connectionStatus.capabilities.clipTypes.ifEmpty {
                listOf("stable_diffusion", "moss_image", "qwen_image", "flux", "sd3", "cosmos", "wan")
            }
            StudioPickerSheet(
                title = "Select CLIPLoader Type",
                subtitle = "Anima uses 'stable_diffusion'; MOSS-Image uses 'moss_image'",
                items = typeChoices,
                selectedItem = resolvedCompatibility.clipType,
                allowCustomEntry = true,
                customPlaceholder = "e.g. stable_diffusion or moss_image",
                onSelect = { clipType -> onUpdateParams { it.copy(clipType = clipType.trim()) } },
                onDismiss = { activePicker = null }
            )
        }
        ImagePickerTarget.VAE -> {
            val vaeChoices = connectionStatus.capabilities.vaes.ifEmpty {
                listOf("qwen_image_vae.safetensors", "ae.safetensors")
            }
            StudioPickerSheet(
                title = "Select Companion VAE",
                subtitle = "models/vae/ (qwen_image_vae for Anima/MOSS, ae for Flux)",
                items = vaeChoices,
                selectedItem = resolvedCompatibility.vaeName,
                allowCustomEntry = true,
                customPlaceholder = "e.g. qwen_image_vae.safetensors",
                onSelect = { vae -> onUpdateParams { it.copy(vaeName = vae.trim()) } },
                onDismiss = { activePicker = null }
            )
        }
        ImagePickerTarget.SAMPLER -> {
            StudioPickerSheet(
                title = "Select Sampler",
                items = connectionStatus.capabilities.samplers,
                selectedItem = state.params.sampler,
                onSelect = { sampler -> onUpdateParams { it.copy(sampler = sampler) } },
                onDismiss = { activePicker = null }
            )
        }
        ImagePickerTarget.SCHEDULER -> {
            StudioPickerSheet(
                title = "Select Scheduler",
                items = connectionStatus.capabilities.schedulers,
                selectedItem = state.params.scheduler,
                onSelect = { sched -> onUpdateParams { it.copy(scheduler = sched) } },
                onDismiss = { activePicker = null }
            )
        }
        ImagePickerTarget.SERVER_IMAGE -> {
            StudioPickerSheet(
                title = "Cached Server Input Images",
                subtitle = "Reuse uploaded images without re-uploading",
                items = connectionStatus.capabilities.cachedInputImages,
                selectedItem = state.sourceServerFilename,
                onSelect = onSelectServerSourceFile,
                onDismiss = { activePicker = null }
            )
        }
        else -> Unit
    }
}
