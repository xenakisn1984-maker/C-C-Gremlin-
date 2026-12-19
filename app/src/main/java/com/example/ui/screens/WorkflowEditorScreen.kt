package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.remote.NodeDefinition
import com.example.domain.GraphNode
import com.example.domain.SocketType
import com.example.domain.WidgetKind
import com.example.domain.WorkflowGraphEngine
import com.example.ui.GraphEditorState
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.components.studioTextFieldColors
import com.example.ui.theme.CoralPrimaryDark
import com.example.ui.theme.SocketClipColor
import com.example.ui.theme.SocketConditioningColor
import com.example.ui.theme.SocketImageColor
import com.example.ui.theme.SocketLatentColor
import com.example.ui.theme.SocketMaskColor
import com.example.ui.theme.SocketModelColor
import com.example.ui.theme.SocketPrimitiveColor
import com.example.ui.theme.SocketVaeColor
import kotlin.math.roundToInt

private fun socketColor(type: SocketType): Color = when (type) {
    SocketType.MODEL -> SocketModelColor
    SocketType.CLIP -> SocketClipColor
    SocketType.VAE -> SocketVaeColor
    SocketType.CONDITIONING -> SocketConditioningColor
    SocketType.LATENT -> SocketLatentColor
    SocketType.IMAGE -> SocketImageColor
    SocketType.MASK -> SocketMaskColor
    SocketType.ANY -> SocketPrimitiveColor
}

private fun nodeHeaderColor(classType: String): Color = when {
    classType.contains("KSampler", true) -> CoralPrimaryDark
    classType.contains("Loader", true) -> SocketModelColor
    classType.contains("CLIP", true) -> SocketConditioningColor
    classType.contains("Latent", true) -> SocketLatentColor
    classType.contains("VAE", true) -> SocketVaeColor
    classType.contains("Image", true) || classType.contains("Save", true) -> SocketImageColor
    else -> SocketPrimitiveColor
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkflowEditorScreen(
    state: GraphEditorState,
    serverNodeCatalog: List<NodeDefinition>,
    onBack: () -> Unit,
    onSelectNode: (String?) -> Unit,
    onMoveNode: (String, Float, Float) -> Unit,
    onUpdateWidget: (String, String, String) -> Unit,
    onLinkSockets: (String, String, String, Int) -> Unit,
    onDisconnectInput: (String, String) -> Unit,
    onAddNode: (NodeDefinition) -> Unit,
    onDeleteNode: (String) -> Unit,
    onUpdateNotes: (String) -> Unit,
    onSaveWorkflow: () -> Unit,
    onAuditInChat: () -> Unit = {}
) {
    var listMode by remember { mutableStateOf(false) }
    var showNodeBrowser by remember { mutableStateOf(false) }
    var showNotesDialog by remember { mutableStateOf(false) }
    var inspectorNodeId by remember { mutableStateOf<String?>(null) }

    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var zoomScale by remember { mutableFloatStateOf(0.85f) }

    val catalog = serverNodeCatalog.ifEmpty { WorkflowGraphEngine.offlineNodeCatalog }
    val selectedNode = state.nodes.firstOrNull { it.id == inspectorNodeId }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("graph_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.workflowName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${state.nodes.size} nodes · ${if (state.isDirty) "Unsaved edits" else "Synced"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onAuditInChat,
                        modifier = Modifier.testTag("audit_graph_in_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Audit workflow graph in LocalMind Chat",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                    IconButton(onClick = { showNotesDialog = true }) {
                        Icon(Icons.Filled.Description, contentDescription = "Workflow markdown notes")
                    }
                    IconButton(onClick = { listMode = !listMode }) {
                        Icon(
                            imageVector = if (listMode) Icons.Filled.Tune else Icons.Filled.ViewList,
                            contentDescription = "Toggle graph/list view"
                        )
                    }
                    FilledTonalButton(
                        onClick = onSaveWorkflow,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("save_workflow_graph_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNodeBrowser = true },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("add_node_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add node to workflow")
            }
        }
    ) { innerPadding ->
        if (listMode) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                items(state.nodes, key = { it.id }) { node ->
                    NodeListCard(
                        node = node,
                        onClick = {
                            onSelectNode(node.id)
                            inspectorNodeId = node.id
                        }
                    )
                }
            }
        } else {
            val density = LocalDensity.current
            val nodeCardWidthPx = with(density) { 216.dp.toPx() }
            val headerHeightPx = with(density) { 42.dp.toPx() }
            val slotStepPx = with(density) { 22.dp.toPx() }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            zoomScale = (zoomScale * zoom).coerceIn(0.45f, 1.8f)
                            panOffset += pan
                        }
                    }
            ) {
                // Grid + Bezier Link Layer
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val gridStep = 48f * zoomScale
                    val startX = panOffset.x % gridStep
                    val startY = panOffset.y % gridStep
                    var gx = startX
                    while (gx < size.width) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.045f),
                            start = Offset(gx, 0f),
                            end = Offset(gx, size.height),
                            strokeWidth = 1f
                        )
                        gx += gridStep
                    }
                    var gy = startY
                    while (gy < size.height) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.045f),
                            start = Offset(0f, gy),
                            end = Offset(size.width, gy),
                            strokeWidth = 1f
                        )
                        gy += gridStep
                    }

                    val nodeMap = state.nodes.associateBy { it.id }
                    state.nodes.forEach { targetNode ->
                        targetNode.linkInputs.forEachIndexed { inIdx, link ->
                            val srcNode = nodeMap[link.sourceNodeId] ?: return@forEachIndexed
                            val startXPos = (srcNode.x * zoomScale) + panOffset.x + (nodeCardWidthPx * zoomScale)
                            val startYPos = (srcNode.y * zoomScale) + panOffset.y +
                                (headerHeightPx + (link.sourceOutputIndex * slotStepPx) + 12f) * zoomScale
                            val endXPos = (targetNode.x * zoomScale) + panOffset.x
                            val endYPos = (targetNode.y * zoomScale) + panOffset.y +
                                (headerHeightPx + (inIdx * slotStepPx) + 12f) * zoomScale

                            val ctrlOffset = ((endXPos - startXPos).coerceAtLeast(80f)) * 0.5f
                            val bezier = Path().apply {
                                moveTo(startXPos, startYPos)
                                cubicTo(
                                    startXPos + ctrlOffset, startYPos,
                                    endXPos - ctrlOffset, endYPos,
                                    endXPos, endYPos
                                )
                            }
                            val wireColor = socketColor(link.socketType)
                            drawPath(
                                path = bezier,
                                color = wireColor.copy(alpha = 0.28f),
                                style = Stroke(width = 8f * zoomScale, cap = StrokeCap.Round)
                            )
                            drawPath(
                                path = bezier,
                                color = wireColor,
                                style = Stroke(width = 3.2f * zoomScale, cap = StrokeCap.Round)
                            )
                        }
                    }
                }

                // Interactive Draggable Nodes with Category Header Stripes
                state.nodes.forEach { node ->
                    val isSelected = node.id == state.selectedNodeId
                    val accent = nodeHeaderColor(node.classType)
                    val screenX = (node.x * zoomScale + panOffset.x).roundToInt()
                    val screenY = (node.y * zoomScale + panOffset.y).roundToInt()

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = if (isSelected) 12.dp else 4.dp,
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .offset { IntOffset(screenX, screenY) }
                            .width((216 * zoomScale).dp)
                            .pointerInput(node.id, zoomScale) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    onMoveNode(node.id, dragAmount.x / zoomScale, dragAmount.y / zoomScale)
                                }
                            }
                            .clickable {
                                onSelectNode(node.id)
                                inspectorNodeId = node.id
                            }
                    ) {
                        Column {
                            // Colored Node Category Header
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(accent.copy(alpha = 0.22f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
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
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(accent)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = node.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "#${node.id}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                node.linkInputs.forEach { link ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(vertical = 1.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(socketColor(link.socketType))
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = link.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                node.widgetInputs.take(3).forEach { w ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "${w.name}: ${w.value.take(22)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating Zoom & Reset Viewport Pill Toolbar
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        IconButton(
                            onClick = { zoomScale = (zoomScale - 0.15f).coerceAtLeast(0.45f) }
                        ) {
                            Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = "${(zoomScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall
                        )
                        IconButton(
                            onClick = { zoomScale = (zoomScale + 0.15f).coerceAtMost(1.8f) }
                        ) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                zoomScale = 0.85f
                                panOffset = Offset.Zero
                            }
                        ) {
                            Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Reset view", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (selectedNode != null) {
        NodeInspectorSheet(
            node = selectedNode,
            allNodes = state.nodes,
            onDismiss = { inspectorNodeId = null },
            onUpdateWidget = { key, value -> onUpdateWidget(selectedNode.id, key, value) },
            onLinkSocket = { inputName, srcNodeId, srcSlot ->
                onLinkSockets(selectedNode.id, inputName, srcNodeId, srcSlot)
            },
            onDisconnect = { inputName -> onDisconnectInput(selectedNode.id, inputName) },
            onDeleteNode = {
                onDeleteNode(selectedNode.id)
                inspectorNodeId = null
            }
        )
    }

    if (showNodeBrowser) {
        NodeBrowserDialog(
            catalog = catalog,
            onSelectDefinition = { def ->
                onAddNode(def)
                showNodeBrowser = false
            },
            onDismiss = { showNodeBrowser = false }
        )
    }

    if (showNotesDialog) {
        var notes by remember(state.notesMarkdown) { mutableStateOf(state.notesMarkdown) }
        AlertDialog(
            onDismissRequest = { showNotesDialog = false },
            title = { Text("Workflow Markdown Notes") },
            text = {
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Markdown Notes") },
                    minLines = 5,
                    maxLines = 10,
                    colors = studioTextFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateNotes(notes)
                    showNotesDialog = false
                }) { Text("Save Notes") }
            },
            dismissButton = {
                TextButton(onClick = { showNotesDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun NodeListCard(node: GraphNode, onClick: () -> Unit) {
    val accent = nodeHeaderColor(node.classType)
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(node.title, style = MaterialTheme.typography.titleSmall)
                }
                Text("#${node.id} · ${node.classType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
            if (node.linkInputs.isNotEmpty()) {
                Text(
                    text = "Links: " + node.linkInputs.joinToString { "${it.name} <- #${it.sourceNodeId}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            node.widgetInputs.take(4).forEach { w ->
                Text(
                    text = "${w.name}: ${w.value}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NodeInspectorSheet(
    node: GraphNode,
    allNodes: List<GraphNode>,
    onDismiss: () -> Unit,
    onUpdateWidget: (String, String) -> Unit,
    onLinkSocket: (String, String, Int) -> Unit,
    onDisconnect: (String) -> Unit,
    onDeleteNode: () -> Unit
) {
    var linkInputTarget by remember { mutableStateOf<String?>(null) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(node.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${node.classType} · Node #${node.id}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                IconButton(onClick = onDeleteNode) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete node", tint = MaterialTheme.colorScheme.error)
                }
            }

            if (node.linkInputs.isNotEmpty()) {
                Text("Connected Input Sockets", style = MaterialTheme.typography.titleSmall)
                node.linkInputs.forEach { link ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(socketColor(link.socketType))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(link.name, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "From #${link.sourceNodeId} (slot ${link.sourceOutputIndex})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { linkInputTarget = link.name }) {
                                Icon(Icons.Filled.Link, contentDescription = "Relink socket")
                            }
                            IconButton(onClick = { onDisconnect(link.name) }) {
                                Icon(Icons.Filled.LinkOff, contentDescription = "Disconnect socket")
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { linkInputTarget = "model" },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Connect New Input Link")
            }

            if (node.widgetInputs.isNotEmpty()) {
                HorizontalDivider()
                Text("Parameters", style = MaterialTheme.typography.titleSmall)
                node.widgetInputs.forEach { w ->
                    if (w.valueKind == WidgetKind.BOOLEAN) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(w.name, style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = w.value.toBooleanStrictOrNull() ?: false,
                                onCheckedChange = { onUpdateWidget(w.name, it.toString()) }
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = w.value,
                            onValueChange = { onUpdateWidget(w.name, it) },
                            label = { Text(w.name) },
                            colors = studioTextFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus(),
                            maxLines = 4
                        )
                    }
                }
            }
        }
    }

    if (linkInputTarget != null) {
        var customInputName by remember(linkInputTarget) { mutableStateOf(linkInputTarget.orEmpty()) }
        AlertDialog(
            onDismissRequest = { linkInputTarget = null },
            title = { Text("Link Input Socket") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customInputName,
                        onValueChange = { customInputName = it },
                        label = { Text("Target Input Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Pick Source Node:", style = MaterialTheme.typography.labelLarge)
                    Column(
                        modifier = Modifier
                            .height(220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        allNodes.filter { it.id != node.id }.forEach { candidate ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onLinkSocket(customInputName.ifBlank { "input" }, candidate.id, 0)
                                        linkInputTarget = null
                                    }
                            ) {
                                Text(
                                    text = "#${candidate.id} · ${candidate.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { linkInputTarget = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun NodeBrowserDialog(
    catalog: List<NodeDefinition>,
    onSelectDefinition: (NodeDefinition) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(catalog, query) {
        if (query.isBlank()) catalog.take(40)
        else catalog.filter {
            it.displayName.contains(query, true) ||
                it.classType.contains(query, true) ||
                it.category.contains(query, true)
        }.take(40)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(520.dp)
                .imePadding()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Node Browser", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Search KSampler, LoRA, Upscale…") },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.classType }) { def ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectDefinition(def) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(def.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${def.category} · ${def.classType}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Close") }
            }
        }
    }
}
