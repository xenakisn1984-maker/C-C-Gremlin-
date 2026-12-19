package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

private data class MaskStroke(
    val points: List<Offset>,
    val brushSizePx: Float,
    val isEraser: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaskEditorScreen(
    sourceImageUri: String?,
    onPickSourceImage: (Uri?) -> Unit = {},
    onSaveMaskBytes: (ByteArray) -> Unit,
    onBack: () -> Unit
) {
    val strokes = remember { mutableStateListOf<MaskStroke>() }
    var currentPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var brushRadius by remember { mutableFloatStateOf(42f) }
    var featherSoftness by remember { mutableFloatStateOf(0.3f) }
    var eraserMode by remember { mutableStateOf(false) }
    var invertMask by remember { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize(512, 512)) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickSourceImage(uri)
    }

    fun exportMaskPng(): ByteArray {
        val outW = 1024
        val outH = 1024
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        canvas.drawColor(if (invertMask) android.graphics.Color.WHITE else android.graphics.Color.BLACK)

        val scaleX = outW.toFloat() / canvasSize.width.coerceAtLeast(1)
        val scaleY = outH.toFloat() / canvasSize.height.coerceAtLeast(1)

        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val paint = Paint().apply {
                isAntiAlias = true
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = stroke.brushSizePx * ((scaleX + scaleY) / 2f)
                val paintWhite = if (invertMask) stroke.isEraser else !stroke.isEraser
                color = if (paintWhite) android.graphics.Color.WHITE else android.graphics.Color.BLACK
                if (featherSoftness > 0.05f) {
                    runCatching {
                        maskFilter = android.graphics.BlurMaskFilter(
                            (stroke.brushSizePx * featherSoftness * 0.5f).coerceAtLeast(1f),
                            android.graphics.BlurMaskFilter.Blur.NORMAL
                        )
                    }
                }
            }
            val p = AndroidPath()
            p.moveTo(stroke.points.first().x * scaleX, stroke.points.first().y * scaleY)
            if (stroke.points.size == 1) {
                p.lineTo(stroke.points.first().x * scaleX + 0.5f, stroke.points.first().y * scaleY + 0.5f)
            } else {
                stroke.points.drop(1).forEach { pt ->
                    p.lineTo(pt.x * scaleX, pt.y * scaleY)
                }
            }
            canvas.drawPath(p, paint)
        }

        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("mask_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        text = "Inpaint Mask",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                },
                actions = {
                    IconButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = "Pick source image")
                    }
                    FilledTonalButton(
                        onClick = {
                            onSaveMaskBytes(exportMaskPng())
                            onBack()
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("save_mask_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Apply")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .onSizeChanged { canvasSize = it }
                ) {
                    if (sourceImageUri != null) {
                        AsyncImage(
                            model = Uri.parse(sourceImageUri),
                            contentDescription = "Source image for masking",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Paint mask strokes below or choose a photo",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Choose Source Image")
                                }
                            }
                        }
                    }

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("mask_drawing_canvas")
                            .pointerInput(brushRadius, eraserMode) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        currentPoints = listOf(start)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        currentPoints = currentPoints + change.position
                                    },
                                    onDragEnd = {
                                        if (currentPoints.isNotEmpty()) {
                                            strokes.add(
                                                MaskStroke(
                                                    points = currentPoints,
                                                    brushSizePx = brushRadius,
                                                    isEraser = eraserMode
                                                )
                                            )
                                            currentPoints = emptyList()
                                        }
                                    }
                                )
                            }
                    ) {
                        if (invertMask) {
                            drawRect(color = Color(0x55FF8266))
                        }
                        val all = strokes + if (currentPoints.isNotEmpty()) {
                            listOf(MaskStroke(currentPoints, brushRadius, eraserMode))
                        } else emptyList()

                        all.forEach { stroke ->
                            if (stroke.points.isEmpty()) return@forEach
                            val path = Path().apply {
                                moveTo(stroke.points.first().x, stroke.points.first().y)
                                if (stroke.points.size == 1) {
                                    lineTo(stroke.points.first().x + 0.5f, stroke.points.first().y + 0.5f)
                                } else {
                                    stroke.points.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                            }
                            val strokeColor = if (stroke.isEraser) {
                                Color(0x88131925)
                            } else {
                                Color(0xAAFF8266)
                            }
                            drawPath(
                                path = path,
                                color = strokeColor,
                                style = Stroke(
                                    width = stroke.brushSizePx,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !eraserMode,
                                onClick = { eraserMode = false },
                                leadingIcon = { Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Paint") }
                            )
                            FilterChip(
                                selected = eraserMode,
                                onClick = { eraserMode = true },
                                leadingIcon = { Icon(Icons.Filled.AutoFixNormal, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Erase") }
                            )
                            FilterChip(
                                selected = invertMask,
                                onClick = { invertMask = !invertMask },
                                leadingIcon = { Icon(Icons.Filled.InvertColors, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Invert") }
                            )
                        }
                        Row {
                            IconButton(
                                onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
                                enabled = strokes.isNotEmpty()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo stroke")
                            }
                            IconButton(
                                onClick = { strokes.clear() },
                                enabled = strokes.isNotEmpty()
                            ) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear mask")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Brush Size", style = MaterialTheme.typography.labelLarge)
                        Text("${brushRadius.roundToInt()} px", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = brushRadius,
                        onValueChange = { brushRadius = it },
                        valueRange = 12f..120f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Feather Softness", style = MaterialTheme.typography.labelLarge)
                        Text("${(featherSoftness * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    Slider(
                        value = featherSoftness,
                        onValueChange = { featherSoftness = it },
                        valueRange = 0f..1f
                    )
                }
            }
        }
    }
}
