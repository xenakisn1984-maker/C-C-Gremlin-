package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.ServerProfileEntity
import com.example.data.remote.ExecutionProgress
import com.example.data.remote.LoraStackItem
import com.example.data.remote.QueueState
import com.example.data.remote.SystemStats
import com.example.ui.ServerConnectionStatus
import com.example.ui.theme.StatusConnectedGreen
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusOfflineAmber
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun studioTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
)

/**
 * CR v4 E-3b: Soft edge-fade gradient overlay for horizontally scrollable rows so chips and cards
 * never clip harshly at the trailing/leading edges when content overflows.
 */
fun Modifier.horizontalFadingEdge(
    scrollState: ScrollState,
    edgeColor: Color,
    fadeWidth: Dp = 28.dp
): Modifier = this.drawWithContent {
    drawContent()
    val fadePx = fadeWidth.toPx().coerceAtMost(size.width / 3f)
    if (fadePx <= 0f) return@drawWithContent
    if (scrollState.canScrollForward) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, edgeColor),
                startX = size.width - fadePx,
                endX = size.width
            ),
            topLeft = Offset(size.width - fadePx, 0f),
            size = Size(fadePx, size.height)
        )
    }
    if (scrollState.canScrollBackward) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(edgeColor, Color.Transparent),
                startX = 0f,
                endX = fadePx
            ),
            topLeft = Offset.Zero,
            size = Size(fadePx, size.height)
        )
    }
}

/**
 * CR v4 E-3c: Formats raw ComfyUI GPU device strings like
 * `"cuda:0 NVIDIA GeForce RTX 5090 : cudaMallocAsync"` into compact, readable model labels
 * like `"RTX 5090"` so the GPU model number is never truncated in the status chip.
 */
fun formatShortGpuName(rawDeviceName: String?): String {
    val raw = rawDeviceName?.trim().orEmpty()
    if (raw.isBlank()) return "Online"
    // Strip trailing allocator metadata (" : cudaMallocAsync") and leading device prefix ("cuda:0 ")
    val withoutAllocator = raw.substringBefore(" : ").trim()
    val withoutDevicePrefix = withoutAllocator
        .replace(Regex("^(?:cuda|rocm|mps|directml|xpu|cpu)(?::\\d+)?\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^\\d+\\s+"), "")
        .trim()
    val shortened = withoutDevicePrefix
        .replace(Regex("^NVIDIA\\s+GeForce\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^NVIDIA\\s+Tesla\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^NVIDIA\\s+Quadro\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^NVIDIA\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^AMD\\s+Radeon\\s+Pro\\s+", RegexOption.IGNORE_CASE), "Radeon Pro ")
        .replace(Regex("^AMD\\s+Radeon\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^AMD\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^Intel\\(R\\)\\s+Arc\\(TM\\)\\s+", RegexOption.IGNORE_CASE), "Arc ")
        .replace(Regex("\\s+Laptop\\s+GPU$", RegexOption.IGNORE_CASE), "M")
        .replace(Regex("\\s+"), " ")
        .trim()
    return shortened.ifBlank { withoutDevicePrefix.ifBlank { "Online" } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.bringIntoViewOnFocus(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    return this
        .bringIntoViewRequester(requester)
        .onFocusEvent { state ->
            if (state.isFocused) {
                scope.launch {
                    delay(180)
                    runCatching { requester.bringIntoView() }
                }
            }
        }
}

@Composable
fun StudioIconBadge(
    icon: ImageVector,
    tint: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        modifier = modifier.size(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    accentBorder: Boolean = false,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (accentBorder) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        content()
    }
}

@Composable
fun <T> StudioSegmentedPillBar(
    options: List<T>,
    selectedOption: T,
    labelFor: (T) -> String,
    tagFor: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { option ->
                val selected = option == selectedOption
                val bgColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = spring(),
                    label = "segment_bg"
                )
                val txtColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = spring(),
                    label = "segment_txt"
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = bgColor,
                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) else null,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(option) }
                        .testTag(tagFor(option))
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = labelFor(option),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = txtColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudioSelectorRow(
    label: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .let { if (tag != null) it.testTag(tag) else it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value.ifBlank { "Default" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = "Choose $label",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioPickerSheet(
    title: String,
    subtitle: String? = null,
    items: List<String>,
    selectedItem: String?,
    allowCustomEntry: Boolean = false,
    customPlaceholder: String = "Enter filename…",
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var customValue by remember { mutableStateOf("") }
    val filtered = remember(items, query) {
        if (query.isBlank()) items
        else items.filter { it.contains(query, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(text = title, style = MaterialTheme.typography.titleLarge)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (items.size > 6) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    placeholder = { Text("Filter options…") },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (allowCustomEntry) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customValue,
                        onValueChange = { customValue = it },
                        placeholder = { Text(customPlaceholder) },
                        trailingIcon = {
                            if (customValue.isNotEmpty()) {
                                IconButton(onClick = { customValue = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear custom entry")
                                }
                            }
                        },
                        singleLine = true,
                        colors = studioTextFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (customValue.isNotBlank()) {
                                onSelect(customValue.trim())
                                onDismiss()
                            }
                        },
                        enabled = customValue.isNotBlank(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Use")
                    }
                }
            }

            if (filtered.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (items.isEmpty()) {
                            "No server options cached yet. Connect to ComfyUI or enter a custom name above."
                        } else {
                            "No matches for \"$query\""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered) { option ->
                        val isSelected = option == selectedItem
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelect(option)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = option,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioTopBar(
    title: String,
    activeServer: ServerProfileEntity?,
    connectionStatus: ServerConnectionStatus,
    queueCount: Int,
    onOpenQueueSheet: () -> Unit,
    onOpenGraphEditor: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val pulseAlpha = if (connectionStatus.isConnecting) {
        val pulseTransition = rememberInfiniteTransition(label = "status_pulse")
        val alpha by pulseTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_alpha"
        )
        alpha
    } else {
        1f
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenQueueSheet)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    val dotColor = when {
                        connectionStatus.isConnected -> StatusConnectedGreen
                        connectionStatus.isConnecting -> StatusOfflineAmber
                        activeServer == null -> MaterialTheme.colorScheme.outline
                        else -> StatusErrorRed
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .alpha(if (connectionStatus.isConnecting && !connectionStatus.isConnected) pulseAlpha else 1f)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val subtitle = when {
                        connectionStatus.isConnecting -> "Connecting…"
                        connectionStatus.isConnected -> {
                            val gpu = formatShortGpuName(connectionStatus.stats?.devices?.firstOrNull()?.name)
                            "${activeServer?.name ?: "Server"} · $gpu"
                        }
                        activeServer != null -> "${activeServer.name} · Offline"
                        else -> "Offline Studio"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("studio_server_status_text")
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onOpenGraphEditor != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenGraphEditor)
                        .testTag("open_graph_editor_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountTree,
                            contentDescription = "Open Node Graph Editor",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Graph",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenQueueSheet)
                    .testTag("queue_status_button")
            ) {
                Box(
                    modifier = Modifier.padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BadgedBox(
                        badge = {
                            if (queueCount > 0) {
                                Badge { Text(queueCount.toString()) }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Queue,
                            contentDescription = "Queue and Server Workload",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudioPrimaryGenerateBar(
    title: String,
    subtitle: String,
    buttonLabel: String,
    buttonIcon: ImageVector,
    buttonTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary
                            )
                        )
                    )
                    .clickable(onClick = onClick)
                    .testTag(buttonTag)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = buttonIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = buttonLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
fun LiveExecutionBanner(
    progress: ExecutionProgress,
    onInterrupt: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = progress.isRunning, modifier = modifier) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val previewBitmap = remember(progress.previewBytes) {
                    progress.previewBytes?.let { bytes ->
                        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
                    }
                }
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap,
                        contentDescription = "Live diffusion preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = progress.statusMessage,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (progress.maxSteps > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "${((progress.step.toFloat() / progress.maxSteps) * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (progress.maxSteps > 0) {
                        LinearProgressIndicator(
                            progress = { (progress.step.toFloat() / progress.maxSteps).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.testTag("interrupt_generation_button")
                ) {
                    IconButton(onClick = onInterrupt) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = "Interrupt generation",
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueWorkloadSheet(
    activeServer: ServerProfileEntity?,
    connectionStatus: ServerConnectionStatus,
    queueState: QueueState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onCancelJob: (String) -> Unit,
    onClearQueue: () -> Unit,
    onInterrupt: () -> Unit,
    onConfigureServer: (() -> Unit)? = null,
    onAutoDetectServers: (() -> Unit)? = null,
    isAutoDetecting: Boolean = false
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Server Queue & Workload",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = activeServer?.let { "${it.name} · ${it.baseUrl}" } ?: "No active ComfyUI server",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_queue_button")) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh server status")
                }
            }

            if (connectionStatus.stats != null) {
                val stats = connectionStatus.stats
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StudioIconBadge(
                                    icon = Icons.Filled.Memory,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "ComfyUI ${stats.comfyuiVersion} · PyTorch ${stats.pytorchVersion}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            if (onConfigureServer != null) {
                                TextButton(onClick = onConfigureServer) {
                                    Text("Edit Server")
                                }
                            }
                        }
                        stats.devices.forEach { gpu ->
                            val used = (gpu.vramTotalMb - gpu.vramFreeMb).coerceAtLeast(0)
                            val ratio = if (gpu.vramTotalMb > 0) used.toFloat() / gpu.vramTotalMb else 0f
                            Text(
                                text = "${gpu.name} (${used}MB / ${gpu.vramTotalMb}MB VRAM)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LinearProgressIndicator(
                                progress = { ratio.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (connectionStatus.errorMessage != null)
                            MaterialTheme.colorScheme.errorContainer
                        else
                            MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = connectionStatus.errorMessage?.let { "Connection error: $it" }
                                ?: "No ComfyUI server is currently connected. Configure your workstation IP or use 10.0.2.2:8188 from the Android Emulator.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (connectionStatus.errorMessage != null)
                                MaterialTheme.colorScheme.onErrorContainer
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (onConfigureServer != null) {
                                Button(
                                    onClick = onConfigureServer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("queue_sheet_configure_server_button")
                                ) {
                                    Icon(Icons.Filled.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (activeServer == null) "Add ComfyUI Server" else "Edit Server URL")
                                }
                            }
                            if (onAutoDetectServers != null) {
                                FilledTonalButton(
                                    onClick = onAutoDetectServers,
                                    enabled = !isAutoDetecting,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("queue_sheet_autodetect_button")
                                ) {
                                    if (isAutoDetecting) {
                                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Auto-Scan")
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onInterrupt,
                    enabled = connectionStatus.isConnected,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Interrupt")
                }
                OutlinedButton(
                    onClick = onClearQueue,
                    enabled = connectionStatus.isConnected && queueState.pending.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear Pending")
                }
            }

            HorizontalDivider()

            Text(
                text = "Active & Pending Jobs (${queueState.totalCount})",
                style = MaterialTheme.typography.titleSmall
            )

            if (queueState.running.isEmpty() && queueState.pending.isEmpty()) {
                Text(
                    text = "Queue is clear. Submit a prompt from the Image or Video studio.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                (queueState.running + queueState.pending).forEach { job ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (job.isRunning) StatusConnectedGreen else StatusOfflineAmber)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (job.isRunning) "Running · #${job.number}" else "Pending · #${job.number}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "${job.promptId.take(12)} · ${job.summary}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!job.isRunning) {
                                IconButton(onClick = { onCancelJob(job.promptId) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Cancel queued job")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullScreenPromptDialog(
    positivePrompt: String,
    negativePrompt: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var pos by remember { mutableStateOf(positivePrompt) }
    var neg by remember { mutableStateOf(negativePrompt) }
    var editingNegative by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    val quickChips = listOf(
        "photorealistic", "cinematic lighting", "volumetric rays",
        "8k uhd", "35mm film grain", "depth of field",
        "minimalist architectural", "sharp focus", "soft studio rim light"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close prompt editor")
                    }
                    Text("Prompt Studio", style = MaterialTheme.typography.titleLarge)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { focusManager.clearFocus() }
                        ) {
                            Icon(Icons.Filled.KeyboardHide, contentDescription = "Hide keyboard")
                        }
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                onSave(pos, neg)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("apply_fullscreen_prompt_button")
                        ) {
                            Text("Apply")
                        }
                    }
                }

                StudioSegmentedPillBar(
                    options = listOf(false, true),
                    selectedOption = editingNegative,
                    labelFor = { isNeg -> if (isNeg) "Negative (${neg.length})" else "Positive (${pos.length})" },
                    tagFor = { isNeg -> if (isNeg) "tab_neg_prompt" else "tab_pos_prompt" },
                    onSelect = { editingNegative = it }
                )

                val currentText = if (editingNegative) neg else pos
                OutlinedTextField(
                    value = currentText,
                    onValueChange = { if (editingNegative) neg = it else pos = it },
                    label = { Text(if (editingNegative) "Negative Prompt" else "Positive Prompt") },
                    trailingIcon = {
                        if (currentText.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    if (editingNegative) neg = "" else pos = ""
                                }
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear prompt")
                            }
                        }
                    },
                    colors = studioTextFieldColors(),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    textStyle = MaterialTheme.typography.bodyLarge
                )

                Text(
                    text = "One-Tap Modifiers",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickChips.forEach { tag ->
                        AssistChip(
                            shape = RoundedCornerShape(50),
                            onClick = {
                                if (editingNegative) {
                                    neg = if (neg.isBlank()) tag else "${neg.trimEnd(',', ' ')}, $tag"
                                } else {
                                    pos = if (pos.isBlank()) tag else "${pos.trimEnd(',', ' ')}, $tag"
                                }
                            },
                            label = { Text("+ $tag") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LoraStackCard(
    loras: List<LoraStackItem>,
    availableLoras: List<String>,
    onAddLora: (String) -> Unit,
    onUpdateLora: (String, (LoraStackItem) -> LoraStackItem) -> Unit,
    onRemoveLora: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPickerSheet by remember { mutableStateOf(false) }

    StudioCard(modifier = modifier) {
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
                        icon = Icons.Filled.Layers,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "LoRA Stack",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${loras.size} of 5 slots active",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                FilledTonalButton(
                    onClick = { showPickerSheet = true },
                    enabled = loras.size < 5,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("add_lora_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add LoRA")
                }
            }

            if (loras.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Stack up to 5 style or character LoRAs with individual model & CLIP strengths.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                loras.forEach { lora ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            1.dp,
                            if (lora.enabled) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Switch(
                                    checked = lora.enabled,
                                    onCheckedChange = { checked ->
                                        onUpdateLora(lora.id) { it.copy(enabled = checked) }
                                    }
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = lora.loraName,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { onRemoveLora(lora.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove LoRA")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Weight",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Model ${"%.2f".format(lora.modelStrength)} · CLIP ${"%.2f".format(lora.clipStrength)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            Slider(
                                value = lora.modelStrength,
                                onValueChange = { v -> onUpdateLora(lora.id) { it.copy(modelStrength = v, clipStrength = v) } },
                                valueRange = -1.5f..2.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.tertiary,
                                    activeTrackColor = MaterialTheme.colorScheme.tertiary
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPickerSheet) {
        StudioPickerSheet(
            title = "Add LoRA Adapter",
            subtitle = "Select from your ComfyUI server or type a .safetensors filename",
            items = availableLoras,
            selectedItem = null,
            allowCustomEntry = true,
            customPlaceholder = "e.g. detail_tweaker_xl.safetensors",
            onSelect = onAddLora,
            onDismiss = { showPickerSheet = false }
        )
    }
}

@Composable
fun AddEditServerDialog(
    initial: ServerProfileEntity? = null,
    peerLmStudioUrl: String? = null,
    onAutoDetect: (suspend (String, Boolean) -> Result<Pair<String, SystemStats>>)? = null,
    onTestConnection: suspend (ServerProfileEntity) -> Result<SystemStats>,
    onSave: (ServerProfileEntity) -> Unit,
    onSaveWithLmPairing: ((ServerProfileEntity, Boolean) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val peerHost = remember(peerLmStudioUrl) {
        peerLmStudioUrl?.let { com.example.data.remote.ComfyUiApiClient.extractHost(it) }?.takeIf { it.isNotBlank() }
    }
    var name by remember { mutableStateOf(initial?.name ?: "Home GPU Rig") }
    var url by remember {
        mutableStateOf(
            initial?.baseUrl ?: peerHost?.let { "http://$it:8188" } ?: "http://10.0.2.2:8188"
        )
    }
    var authType by remember { mutableStateOf(initial?.authType ?: "NONE") }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var secret by remember { mutableStateOf(initial?.secret ?: "") }
    var trustSelfSigned by remember { mutableStateOf(initial?.trustSelfSigned ?: false) }
    var pairLmStudioOnSameHost by remember { mutableStateOf(initial == null) }

    var testing by remember { mutableStateOf(false) }
    var autoDetecting by remember { mutableStateOf(false) }
    var testResultMsg by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun buildDraft(): ServerProfileEntity {
        val normalizedUrl = runCatching {
            com.example.data.remote.ComfyUiApiClient.normalizeBaseUrl(url)
        }.getOrDefault(url.trim())
        return (initial ?: ServerProfileEntity(name = "", baseUrl = "")).copy(
            name = name.trim().ifBlank { "ComfyUI Server" },
            baseUrl = normalizedUrl,
            authType = authType,
            username = username.trim(),
            secret = secret.trim(),
            trustSelfSigned = trustSelfSigned
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        StudioIconBadge(
                            icon = Icons.Filled.Dns,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (initial == null) "Add Server" else "Edit Server",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (onAutoDetect != null) {
                        AssistChip(
                            onClick = {
                                scope.launch {
                                    autoDetecting = true
                                    testResultMsg = null
                                    onAutoDetect(url, trustSelfSigned)
                                        .onSuccess { (foundUrl, stats) ->
                                            url = foundUrl
                                            testSuccess = true
                                            val gpu = stats.devices.firstOrNull()?.name ?: "Ready"
                                            testResultMsg = "Auto-detected ComfyUI ${stats.comfyuiVersion} at $foundUrl ($gpu)"
                                        }
                                        .onFailure { err ->
                                            testSuccess = false
                                            testResultMsg = err.message ?: "No server found on standard local ports"
                                        }
                                    autoDetecting = false
                                }
                            },
                            enabled = !autoDetecting && !testing,
                            shape = RoundedCornerShape(50),
                            leadingIcon = {
                                if (autoDetecting) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            },
                            label = { Text("Auto-Scan") },
                            modifier = Modifier.testTag("comfy_autodetect_chip")
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Label") },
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
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Server URL or IP (defaults to :8188)") },
                    placeholder = { Text("http://10.0.2.2:8188 or 192.168.1.100") },
                    trailingIcon = {
                        if (url.isNotEmpty()) {
                            IconButton(onClick = { url = "" }) {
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
                        .testTag("server_url_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    if (!peerHost.isNullOrBlank()) {
                        AssistChip(
                            onClick = {
                                url = "http://$peerHost:8188"
                                if (name == "Home GPU Rig") name = "LM Studio Host ($peerHost)"
                            },
                            shape = RoundedCornerShape(50),
                            leadingIcon = {
                                Icon(Icons.Filled.Hub, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("Same Host ($peerHost:8188)") }
                        )
                    }
                    listOf(
                        Triple("Emulator (10.0.2.2)", "http://10.0.2.2:8188", "Emulator Host Rig"),
                        Triple("Localhost", "http://127.0.0.1:8188", "Localhost ComfyUI"),
                        Triple("LAN (192.168.1.x)", "http://192.168.1.100:8188", "Home GPU Rig"),
                        Triple("Tailscale (100.x)", "http://100.64.0.10:8188", "Tailscale GPU Rig")
                    ).forEach { (chipLabel, presetUrl, presetName) ->
                        AssistChip(
                            onClick = {
                                url = presetUrl
                                if (initial == null) name = presetName
                            },
                            shape = RoundedCornerShape(50),
                            label = { Text(chipLabel) }
                        )
                    }
                }

                if (onSaveWithLmPairing != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Also Initialize LM Studio (:1234)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Pairs LM Chat to the same host IP",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = pairLmStudioOnSameHost,
                            onCheckedChange = { pairLmStudioOnSameHost = it }
                        )
                    }
                }

                Text("Authentication", style = MaterialTheme.typography.labelLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf("NONE" to "None", "BASIC" to "HTTP Basic", "BEARER" to "API Key / Bearer").forEach { (key, label) ->
                        FilterChip(
                            selected = authType == key,
                            onClick = { authType = key },
                            shape = RoundedCornerShape(50),
                            label = { Text(label) }
                        )
                    }
                }

                if (authType == "BASIC") {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (authType != "NONE") {
                    OutlinedTextField(
                        value = secret,
                        onValueChange = { secret = it },
                        label = { Text(if (authType == "BASIC") "Password" else "API Key / Bearer Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Trust Self-Signed TLS", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "For local HTTPS reverse proxies",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = trustSelfSigned, onCheckedChange = { trustSelfSigned = it })
                }

                if (testResultMsg != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (testSuccess) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (testSuccess) Icons.Filled.CheckCircle else Icons.Filled.Close,
                                contentDescription = null,
                                tint = if (testSuccess) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = testResultMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        shape = RoundedCornerShape(14.dp),
                        onClick = {
                            scope.launch {
                                testing = true
                                testResultMsg = null
                                val draft = buildDraft()
                                url = draft.baseUrl
                                onTestConnection(draft)
                                    .onSuccess { stats ->
                                        testSuccess = true
                                        val gpu = stats.devices.firstOrNull()?.name ?: "Ready"
                                        testResultMsg = "Connected! ComfyUI ${stats.comfyuiVersion} · $gpu"
                                    }
                                    .onFailure { err ->
                                        testSuccess = false
                                        testResultMsg = err.message ?: "Connection failed"
                                    }
                                testing = false
                            }
                        },
                        enabled = !testing && url.isNotBlank()
                    ) {
                        if (testing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Test")
                        }
                    }

                    Row {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            shape = RoundedCornerShape(14.dp),
                            onClick = {
                                val draft = buildDraft()
                                if (onSaveWithLmPairing != null) {
                                    onSaveWithLmPairing(draft, pairLmStudioOnSameHost)
                                } else {
                                    onSave(draft)
                                }
                            },
                            enabled = url.isNotBlank(),
                            modifier = Modifier.testTag("save_server_button")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }
}
