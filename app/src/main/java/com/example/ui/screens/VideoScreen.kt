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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.ServerProfileEntity
import com.example.data.local.WorkflowPresetEntity
import com.example.data.remote.ExecutionProgress
import com.example.data.remote.LoraStackItem
import com.example.data.remote.QueueState
import com.example.domain.GenerationParams
import com.example.ui.ServerConnectionStatus
import com.example.ui.VideoMode
import com.example.ui.VideoTabState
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
import com.example.ui.components.rememberCaptureAwareScrollState
import com.example.ui.components.studioTextFieldColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoScreen(
    state: VideoTabState,
    workflows: List<WorkflowPresetEntity>,
    activeServer: ServerProfileEntity?,
    connectionStatus: ServerConnectionStatus,
    queueState: QueueState,
    executionProgress: ExecutionProgress,
    onModeChange: (VideoMode) -> Unit,
    onSelectWorkflow: (WorkflowPresetEntity) -> Unit,
    onUpdateParams: ((GenerationParams) -> GenerationParams) -> Unit,
    onToggleSeedLock: () -> Unit,
    onPickKeyframeImage: (Uri?) -> Unit,
    onAddLora: (String) -> Unit,
    onUpdateLora: (String, (LoraStackItem) -> LoraStackItem) -> Unit,
    onRemoveLora: (String) -> Unit,
    onOpenGraphEditor: (WorkflowPresetEntity) -> Unit,
    onOpenQueueSheet: () -> Unit,
    onInterrupt: () -> Unit,
    onGenerateVideo: () -> Unit,
    onSendToAiCoPilot: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showFullPrompt by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focusManager = LocalFocusManager.current

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickKeyframeImage(uri)
    }

    val videoWorkflows = remember(workflows) {
        workflows.filter { it.category == "VIDEO" || it.category == "CUSTOM" }.ifEmpty { workflows }
    }
    val selectedWorkflow = videoWorkflows.firstOrNull { it.id == state.selectedWorkflowId }
        ?: videoWorkflows.firstOrNull()

    val isConnectedToServer = connectionStatus.isConnected
    val availableModels = remember(isConnectedToServer, connectionStatus.capabilities, state.params.modelName) {
        if (isConnectedToServer) {
            (connectionStatus.capabilities.unets + connectionStatus.capabilities.checkpoints)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
        } else {
            val defaultVideoModels = listOf(
                "wan2.1_t2v_1.3B_bf16.safetensors",
                "wan2.1_i2v_480p_14B_fp8.safetensors",
                "ltx-video-2b-v0.9.5.safetensors",
                "moss-video-motion-v1.safetensors"
            )
            (listOf(state.params.modelName).filter { it.isNotBlank() } + defaultVideoModels).distinct()
        }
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
                title = "Video Studio",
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
                StudioSegmentedPillBar(
                    options = VideoMode.entries,
                    selectedOption = state.mode,
                    labelFor = { it.label },
                    tagFor = { "video_mode_${it.name.lowercase()}" },
                    onSelect = onModeChange
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberCaptureAwareScrollState(isHorizontal = true)),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    videoWorkflows.forEach { wf ->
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

                if (state.mode != VideoMode.TXT2VID) {
                    StudioCard {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.size(82.dp)
                            ) {
                                if (state.keyframeImageUri != null) {
                                    AsyncImage(
                                        model = Uri.parse(state.keyframeImageUri),
                                        contentDescription = "Video keyframe",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(16.dp))
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.Image, contentDescription = "No keyframe selected")
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Start Keyframe Image", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Animate a photo with Wan, LTX-2, or restyle pipelines.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                FilledTonalButton(
                                    shape = RoundedCornerShape(14.dp),
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                ) {
                                    Text("Select Keyframe")
                                }
                            }
                        }
                    }
                }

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
                                    icon = Icons.Filled.EditNote,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Motion Prompt", style = MaterialTheme.typography.titleMedium)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberCaptureAwareScrollState(isHorizontal = true))
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSendToAiCoPilot() }
                                        .testTag("ai_copilot_enhance_video_prompt_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = "Enhance motion prompt with LocalMind AI Co-Pilot",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "AI Co-Pilot",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                if (isImeVisible) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { focusManager.clearFocus() }
                                            .testTag("video_hide_keyboard_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showFullPrompt = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.Fullscreen, contentDescription = "Full-screen prompt editor", modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Expand", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = state.params.positivePrompt,
                            onValueChange = { txt -> onUpdateParams { it.copy(positivePrompt = txt) } },
                            label = { Text("Describe scene & camera motion") },
                            trailingIcon = {
                                if (state.params.positivePrompt.isNotEmpty()) {
                                    IconButton(onClick = { onUpdateParams { it.copy(positivePrompt = "") } }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear motion prompt")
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
                        )
                        OutlinedTextField(
                            value = state.params.negativePrompt,
                            onValueChange = { txt -> onUpdateParams { it.copy(negativePrompt = txt) } },
                            label = { Text("Negative Motion Prompt") },
                            trailingIcon = {
                                if (state.params.negativePrompt.isNotEmpty()) {
                                    IconButton(onClick = { onUpdateParams { it.copy(negativePrompt = "") } }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear negative motion prompt")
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

                StudioCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StudioIconBadge(
                                icon = Icons.Filled.Movie,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Timeline & Format", style = MaterialTheme.typography.titleMedium)
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple(832, 480, "16:9 W"),
                                Triple(480, 832, "9:16"),
                                Triple(768, 512, "3:2"),
                                Triple(1280, 720, "HD")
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
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Duration & Frames", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "${state.params.frameCount}f · ${"%.1f".format(state.params.frameCount.toFloat() / state.params.fps.coerceAtLeast(1))}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Slider(
                            value = state.params.frameCount.toFloat(),
                            onValueChange = { f -> onUpdateParams { it.copy(frameCount = f.roundToInt()) } },
                            valueRange = 17f..129f
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("FPS", style = MaterialTheme.typography.labelLarge)
                                    Text("${state.params.fps}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = state.params.fps.toFloat(),
                                    onValueChange = { fps -> onUpdateParams { it.copy(fps = fps.roundToInt()) } },
                                    valueRange = 8f..30f
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Steps", style = MaterialTheme.typography.labelLarge)
                                    Text("${state.params.steps}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = state.params.steps.toFloat(),
                                    onValueChange = { s -> onUpdateParams { it.copy(steps = s.roundToInt()) } },
                                    valueRange = 8f..50f
                                )
                            }
                        }

                        val videoModelLabel = if (isConnectedToServer) {
                            "Video Model / UNET (${availableModels.size} on server)"
                        } else {
                            "Video Model / UNET (${availableModels.size} offline catalog)"
                        }
                        StudioSelectorRow(
                            label = videoModelLabel,
                            value = state.params.modelName,
                            icon = Icons.Filled.Memory,
                            onClick = { showModelPicker = true },
                            modifier = Modifier.fillMaxWidth()
                        )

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
                                label = { Text("Video Seed (-1 = random)") },
                                singleLine = true,
                                colors = studioTextFieldColors(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewOnFocus()
                                    .testTag("video_seed_input")
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (state.lockSeed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                IconButton(onClick = onToggleSeedLock) {
                                    Icon(
                                        imageVector = if (state.lockSeed) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                        contentDescription = "Toggle video seed lock",
                                        tint = if (state.lockSeed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                LoraStackCard(
                    loras = state.loras,
                    availableLoras = connectionStatus.capabilities.loras,
                    onAddLora = onAddLora,
                    onUpdateLora = onUpdateLora,
                    onRemoveLora = onRemoveLora
                )
            }
        }

        if (!isImeVisible) {
            StudioPrimaryGenerateBar(
                title = selectedWorkflow?.name ?: "Video Workflow",
                subtitle = "${state.params.width}×${state.params.height} · ${state.params.frameCount}f @ ${state.params.fps}fps",
                buttonLabel = "Render",
                buttonIcon = Icons.Filled.PlayArrow,
                buttonTag = "generate_video_button",
                onClick = onGenerateVideo,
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

    if (showModelPicker) {
        StudioPickerSheet(
            title = "Select Video Model",
            subtitle = "Wan 2.1, LTX-2, or custom diffusion checkpoints",
            items = availableModels,
            selectedItem = state.params.modelName,
            allowCustomEntry = true,
            customPlaceholder = "e.g. wan2.1_t2v_1.3B_bf16.safetensors",
            onSelect = { model -> onUpdateParams { it.copy(modelName = model) } },
            onDismiss = { showModelPicker = false }
        )
    }
}
