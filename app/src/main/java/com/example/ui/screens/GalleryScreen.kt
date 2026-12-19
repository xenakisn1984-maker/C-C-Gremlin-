package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.GalleryMediaEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.remote.QueueState
import com.example.ui.ServerConnectionStatus
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioSegmentedPillBar
import com.example.ui.components.StudioTopBar
import java.io.File

@Composable
fun GalleryScreen(
    mediaItems: List<GalleryMediaEntity>,
    activeServer: ServerProfileEntity?,
    connectionStatus: ServerConnectionStatus,
    queueState: QueueState,
    onOpenQueueSheet: () -> Unit,
    onDeleteMedia: (GalleryMediaEntity) -> Unit,
    onReuseParams: (GalleryMediaEntity) -> Unit,
    onSendToInpaint: (GalleryMediaEntity) -> Unit,
    onSendToChatCritique: (GalleryMediaEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var filterType by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var viewingIndex by remember { mutableIntStateOf(-1) }

    val filtered = remember(mediaItems, filterType, searchQuery) {
        mediaItems.filter { item ->
            val matchesType = when (filterType) {
                "IMAGE" -> item.mediaType == "IMAGE"
                "VIDEO" -> item.mediaType == "VIDEO"
                else -> true
            }
            val matchesSearch = searchQuery.isBlank() ||
                item.promptText.contains(searchQuery, true) ||
                item.modelName.contains(searchQuery, true) ||
                item.fileName.contains(searchQuery, true)
            matchesType && matchesSearch
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .fillMaxSize()
        ) {
            StudioTopBar(
                title = "Gallery",
                activeServer = activeServer,
                connectionStatus = connectionStatus,
                queueCount = queueState.totalCount,
                onOpenQueueSheet = onOpenQueueSheet
            )

            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Search prompts, models, filenames…") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                StudioSegmentedPillBar(
                    options = listOf("ALL", "IMAGE", "VIDEO"),
                    selectedOption = filterType,
                    labelFor = { key ->
                        when (key) {
                            "ALL" -> "All (${mediaItems.size})"
                            "IMAGE" -> "Images"
                            else -> "Videos"
                        }
                    },
                    tagFor = { "gallery_filter_${it.lowercase()}" },
                    onSelect = { filterType = it }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    StudioCard(modifier = Modifier.widthIn(max = 420.dp)) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                modifier = Modifier.size(68.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.PhotoLibrary,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.empty_gallery_title),
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.empty_gallery_tip),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(filtered, key = { _, item -> item.id }) { idx, item ->
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.84f)
                                .clickable { viewingIndex = idx }
                                .testTag("gallery_card_${item.id}")
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                AsyncImage(
                                    model = File(item.localFilePath),
                                    contentDescription = item.promptText.ifBlank { item.fileName },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (item.mediaType == "VIDEO") {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Movie,
                                            contentDescription = "Video output",
                                            tint = Color.White,
                                            modifier = Modifier
                                                .padding(6.dp)
                                                .size(16.dp)
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, Color(0xE60B0F17))
                                            )
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Column {
                                        Text(
                                            text = item.promptText.ifBlank { item.fileName },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.width}×${item.height} · ${item.steps}st",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.7f)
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

    if (viewingIndex in filtered.indices) {
        MediaDetailViewerDialog(
            media = filtered[viewingIndex],
            hasPrev = viewingIndex > 0,
            hasNext = viewingIndex < filtered.lastIndex,
            onPrev = { if (viewingIndex > 0) viewingIndex-- },
            onNext = { if (viewingIndex < filtered.lastIndex) viewingIndex++ },
            onDelete = {
                val target = filtered[viewingIndex]
                viewingIndex = -1
                onDeleteMedia(target)
            },
            onReuseParams = {
                onReuseParams(filtered[viewingIndex])
                viewingIndex = -1
            },
            onSendToInpaint = {
                onSendToInpaint(filtered[viewingIndex])
                viewingIndex = -1
            },
            onSendToChatCritique = {
                onSendToChatCritique(filtered[viewingIndex])
                viewingIndex = -1
            },
            onDismiss = { viewingIndex = -1 }
        )
    }
}

@Composable
private fun MediaDetailViewerDialog(
    media: GalleryMediaEntity,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onDelete: () -> Unit,
    onReuseParams: () -> Unit,
    onSendToInpaint: () -> Unit,
    onSendToChatCritique: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var zoom by remember(media.id) { mutableFloatStateOf(1f) }
    var pan by remember(media.id) { mutableStateOf(Offset.Zero) }
    var showMetadata by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF0A0D13),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close viewer", tint = Color.White)
                    }
                    Row {
                        IconButton(onClick = { showMetadata = !showMetadata }) {
                            Icon(Icons.Filled.Info, contentDescription = "Toggle metadata", tint = Color.White)
                        }
                        IconButton(
                            onClick = {
                                val file = File(media.localFilePath)
                                if (file.exists()) {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = if (media.mediaType == "VIDEO") "video/*" else "image/*"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share Render"))
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Share media", tint = Color.White)
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete render", tint = Color(0xFFFF8266))
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(media.id) {
                            detectTransformGestures { _, offset, zoomChange, _ ->
                                zoom = (zoom * zoomChange).coerceIn(1f, 5f)
                                if (zoom > 1f) {
                                    pan += offset
                                } else {
                                    pan = Offset.Zero
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = File(media.localFilePath),
                        contentDescription = media.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = zoom,
                                scaleY = zoom,
                                translationX = pan.x,
                                translationY = pan.y
                            )
                    )

                    if (hasPrev) {
                        IconButton(
                            onClick = onPrev,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous", tint = Color.White)
                        }
                    }
                    if (hasNext) {
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next", tint = Color.White)
                        }
                    }
                }

                if (showMetadata) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(16.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Generation Metadata", style = MaterialTheme.typography.titleSmall)
                            Text("Model: ${media.modelName.ifBlank { "Unknown" }}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "Seed: ${media.seed} · Steps: ${media.steps} · CFG: ${media.cfg} · ${media.sampler}/${media.scheduler}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                "Prompt: ${media.promptText}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onReuseParams,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reuse Params")
                    }
                    if (media.mediaType == "IMAGE") {
                        FilledTonalButton(
                            onClick = onSendToInpaint,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Inpaint")
                        }
                    }
                    FilledTonalButton(
                        onClick = onSendToChatCritique,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gallery_send_to_chat_critique_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("AI Critique")
                    }
                }
            }
        }
    }
}
