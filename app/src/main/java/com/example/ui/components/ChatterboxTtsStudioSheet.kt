package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatterboxTtsConfigEntity
import com.example.data.local.LmLinkNodeEntity
import com.example.data.remote.ChatterboxTtsClient
import com.example.domain.ChatterboxTtsEngine
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatterboxTtsStudioSheet(
    config: ChatterboxTtsConfigEntity,
    activeLmNode: LmLinkNodeEntity?,
    isTestingServer: Boolean,
    serverOnline: Boolean,
    latencyMs: Long,
    modelInfoSummary: String,
    statusNote: String?,
    availableVoices: List<String>,
    isSynthesizing: Boolean,
    isSpeaking: Boolean,
    cacheBytes: Long,
    onSaveConfig: (ChatterboxTtsConfigEntity) -> Unit,
    onTestConnection: (ChatterboxTtsConfigEntity) -> Unit,
    onPreviewVoice: (ChatterboxTtsConfigEntity, String) -> Unit,
    onStopSpeech: () -> Unit,
    onClearCache: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var baseUrl by remember(config.baseUrl) { mutableStateOf(config.baseUrl) }
    var dialect by remember(config.dialect) { mutableStateOf(ChatterboxTtsClient.normalizeDialect(config.dialect)) }
    var apiKey by remember(config.apiKey) { mutableStateOf(config.apiKey) }
    var modelId by remember(config.modelId) { mutableStateOf(config.modelId.ifBlank { "chatterbox" }) }
    var voiceId by remember(config.voiceId) { mutableStateOf(config.voiceId.ifBlank { "default" }) }
    var exaggeration by remember(config.exaggeration) { mutableFloatStateOf(config.exaggeration.coerceIn(0.0f, 2.0f)) }
    var cfgWeight by remember(config.cfgWeight) { mutableFloatStateOf(config.cfgWeight.coerceIn(0.0f, 1.0f)) }
    var temperature by remember(config.temperature) { mutableFloatStateOf(config.temperature.coerceIn(0.1f, 1.5f)) }
    var speed by remember(config.speed) { mutableFloatStateOf(config.speed.coerceIn(0.5f, 2.0f)) }
    var seedText by remember(config.seed) { mutableStateOf(if (config.seed >= 0) config.seed.toString() else "") }
    var responseFormat by remember(config.responseFormat) { mutableStateOf(config.responseFormat.ifBlank { "wav" }) }
    var autoSpeak by remember(config.autoSpeakAssistant) { mutableStateOf(config.autoSpeakAssistant) }
    var stripMarkdown by remember(config.stripCodeAndMarkdown) { mutableStateOf(config.stripCodeAndMarkdown) }
    var chunkLongResponses by remember(config.chunkLongResponses) { mutableStateOf(config.chunkLongResponses) }
    var maxChunkChars by remember(config.maxChunkChars) { mutableIntStateOf(config.maxChunkChars.coerceIn(160, 600)) }
    var previewPhrase by remember {
        mutableStateOf("Hello! Chatterbox neural speech is ready in ComfyChair with full expressive prosody.")
    }

    val presets = remember { ChatterboxTtsEngine.prosodyPresets() }

    fun buildDraftConfig(): ChatterboxTtsConfigEntity = config.copy(
        id = 1L,
        baseUrl = ChatterboxTtsClient.normalizeBaseUrl(baseUrl),
        dialect = ChatterboxTtsClient.normalizeDialect(dialect),
        apiKey = apiKey.trim(),
        modelId = modelId.trim().ifBlank { "chatterbox" },
        voiceId = voiceId.trim().ifBlank { "default" },
        exaggeration = exaggeration.coerceIn(0.0f, 2.0f),
        cfgWeight = cfgWeight.coerceIn(0.0f, 1.0f),
        temperature = temperature.coerceIn(0.1f, 1.5f),
        speed = speed.coerceIn(0.5f, 2.0f),
        seed = seedText.trim().toIntOrNull()?.coerceAtLeast(0) ?: -1,
        responseFormat = responseFormat,
        autoSpeakAssistant = autoSpeak,
        stripCodeAndMarkdown = stripMarkdown,
        chunkLongResponses = chunkLongResponses,
        maxChunkChars = maxChunkChars.coerceIn(160, 600)
    )

    val hostDerivedUrl = remember(activeLmNode?.baseUrl) {
        val raw = activeLmNode?.baseUrl?.trim().orEmpty()
        val host = runCatching { android.net.Uri.parse(raw).host }.getOrNull()
        if (!host.isNullOrBlank()) "http://$host:8810" else null
    }

    val allDiscovered = remember(availableVoices, voiceId) {
        (listOf("default") + availableVoices + listOf(voiceId.ifBlank { "default" }))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }
    val predefinedVoices = remember(allDiscovered) {
        allDiscovered.filterNot { ChatterboxTtsEngine.isCloneVoice(it) }
    }
    val clonedVoices = remember(allDiscovered) {
        allDiscovered.filter { ChatterboxTtsEngine.isCloneVoice(it) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    StudioIconBadge(
                        icon = Icons.Filled.RecordVoiceOver,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Column {
                        Text(
                            text = "Chatterbox TTS Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = buildString {
                                append("Port 8810 · ")
                                append(ChatterboxTtsClient.dialectDisplayName(dialect))
                                if (modelInfoSummary.isNotBlank()) {
                                    append(" · ")
                                    append(modelInfoSummary)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (serverOnline) {
                        Color(0xFF00E5B0).copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(8.dp),
                            shape = CircleShape,
                            color = if (serverOnline) Color(0xFF00E5B0) else MaterialTheme.colorScheme.outline
                        ) {}
                        Text(
                            text = if (serverOnline && latencyMs > 0L) "Online ${latencyMs}ms"
                            else if (serverOnline) "Online" else "Not Pinged",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Auto-Speak + Active Speaker Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-Speak Assistant Replies",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Voice: ${ChatterboxTtsEngine.formatVoiceLabel(voiceId)} · " +
                                    "Exag ${String.format(Locale.US, "%.2f", exaggeration)} · " +
                                    "CFG ${String.format(Locale.US, "%.2f", cfgWeight)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoSpeak,
                            onCheckedChange = { autoSpeak = it },
                            modifier = Modifier.testTag("chatterbox_auto_speak_switch")
                        )
                    }

                    OutlinedTextField(
                        value = previewPhrase,
                        onValueChange = { previewPhrase = it },
                        label = { Text("Preview Sample Phrase") },
                        singleLine = false,
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chatterbox_preview_phrase_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onPreviewVoice(buildDraftConfig(), previewPhrase) },
                            enabled = !isSynthesizing,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chatterbox_preview_voice_button")
                        ) {
                            if (isSynthesizing) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Synthesizing…")
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.VolumeUp,
                                    contentDescription = "Preview Chatterbox voice",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Preview Voice")
                            }
                        }

                        if (isSpeaking || isSynthesizing) {
                            OutlinedButton(
                                onClick = onStopSpeech,
                                modifier = Modifier.testTag("chatterbox_stop_preview_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = "Stop playback",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Stop")
                            }
                        }
                    }
                }
            }

            // Server Endpoint & Auto-Detect Dialect Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Chatterbox Server (:8810)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Server URL") },
                        placeholder = { Text("http://100.72.60.80:8810") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chatterbox_base_url_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = { baseUrl = ChatterboxTtsClient.DEFAULT_BASE_URL },
                            label = { Text("Tailscale :8810") }
                        )
                        hostDerivedUrl?.let { derived ->
                            AssistChip(
                                onClick = { baseUrl = derived },
                                label = { Text("LM Host :8810") }
                            )
                        }
                        AssistChip(
                            onClick = { baseUrl = "http://127.0.0.1:8810" },
                            label = { Text("Localhost :8810") }
                        )
                    }

                    Text(
                        text = "API Dialect (Ping auto-detects if route mismatches)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            ChatterboxTtsClient.DIALECT_CHATTERBOX_NATIVE to "Native (/tts)",
                            ChatterboxTtsClient.DIALECT_OPENAI_COMPATIBLE to "OpenAI (/v1)",
                            ChatterboxTtsClient.DIALECT_FLAT_CHATTERBOX to "Flat (/speak)"
                        ).forEach { (id, label) ->
                            FilterChip(
                                selected = dialect == id,
                                onClick = { dialect = id },
                                label = { Text(label) },
                                leadingIcon = if (dialect == id) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                modifier = Modifier.testTag("chatterbox_dialect_$id")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("Bearer Key (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onTestConnection(buildDraftConfig()) },
                            enabled = !isTestingServer,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.testTag("test_chatterbox_server_button")
                        ) {
                            if (isTestingServer) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Ping Chatterbox server",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Ping & Sync")
                        }
                    }

                    statusNote?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = if (serverOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // One-Tap Expressive Prosody Presets
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Expressive Prosody Presets",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chatterbox_presets_row")
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { preset ->
                        val isMatch = kotlin.math.abs(exaggeration - preset.exaggeration) < 0.03f &&
                            kotlin.math.abs(cfgWeight - preset.cfgWeight) < 0.03f &&
                            kotlin.math.abs(temperature - preset.temperature) < 0.03f
                        FilterChip(
                            selected = isMatch,
                            onClick = {
                                exaggeration = preset.exaggeration
                                cfgWeight = preset.cfgWeight
                                temperature = preset.temperature
                                speed = preset.speed
                            },
                            label = { Text(preset.label) },
                            modifier = Modifier.testTag("chatterbox_preset_${preset.id}")
                        )
                    }
                }
            }

            // Predefined & Zero-Shot Cloned Voices
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Voices (${predefinedVoices.size})" +
                                if (clonedVoices.isNotEmpty()) " & Clones (${clonedVoices.size})" else "",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(
                        onClick = { onTestConnection(buildDraftConfig()) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Refresh Voices", style = MaterialTheme.typography.labelSmall)
                    }
                }

                OutlinedTextField(
                    value = voiceId,
                    onValueChange = { voiceId = it },
                    label = { Text("Active Voice ID or clone:<reference.wav>") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chatterbox_voice_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    predefinedVoices.forEach { v ->
                        val selected = voiceId.equals(v, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { voiceId = v },
                            label = { Text(ChatterboxTtsEngine.formatVoiceLabel(v)) },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        voiceId = v
                                        onPreviewVoice(buildDraftConfig().copy(voiceId = v), previewPhrase)
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Audition ${ChatterboxTtsEngine.formatVoiceLabel(v)}",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            modifier = Modifier.testTag("chatterbox_voice_chip_$v")
                        )
                    }
                }

                if (clonedVoices.isNotEmpty()) {
                    Text(
                        text = "Zero-Shot Reference Clones (/get_reference_files)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        clonedVoices.forEach { clone ->
                            val selected = voiceId.equals(clone, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { voiceId = clone },
                                label = { Text(ChatterboxTtsEngine.formatVoiceLabel(clone)) },
                                trailingIcon = {
                                    IconButton(
                                        onClick = {
                                            voiceId = clone
                                            onPreviewVoice(buildDraftConfig().copy(voiceId = clone), previewPhrase)
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = "Audition clone ${ChatterboxTtsEngine.formatVoiceLabel(clone)}",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("chatterbox_voice_chip_$clone")
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            // Fine-Grained Prosody & Reliability Sliders
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Voice Prosody & Synthesis Controls",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                ChatterboxSliderRow(
                    label = "Emotion Exaggeration",
                    valueText = String.format(Locale.US, "%.2f", exaggeration),
                    value = exaggeration,
                    range = 0.0f..2.0f,
                    testTag = "chatterbox_exaggeration_slider",
                    onValueChange = { exaggeration = it }
                )

                ChatterboxSliderRow(
                    label = "CFG / Pacing Weight",
                    valueText = String.format(Locale.US, "%.2f", cfgWeight),
                    value = cfgWeight,
                    range = 0.0f..1.0f,
                    testTag = "chatterbox_cfg_weight_slider",
                    onValueChange = { cfgWeight = it }
                )

                ChatterboxSliderRow(
                    label = "Sampling Temperature",
                    valueText = String.format(Locale.US, "%.2f", temperature),
                    value = temperature,
                    range = 0.1f..1.5f,
                    testTag = "chatterbox_temperature_slider",
                    onValueChange = { temperature = it }
                )

                ChatterboxSliderRow(
                    label = "Speech Speed",
                    valueText = String.format(Locale.US, "%.2fx", speed),
                    value = speed,
                    range = 0.5f..2.0f,
                    testTag = "chatterbox_speed_slider",
                    onValueChange = { speed = it }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = seedText,
                        onValueChange = { input -> seedText = input.filter { it.isDigit() }.take(9) },
                        label = { Text("Seed (blank = random)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chatterbox_seed_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("wav", "opus", "mp3").forEach { fmt ->
                            FilterChip(
                                selected = responseFormat.equals(fmt, ignoreCase = true),
                                onClick = { responseFormat = fmt },
                                label = { Text(fmt.uppercase(Locale.US)) }
                            )
                        }
                    }
                }
            }

            // Long-Response Chunking & Speech Cleanup Switches
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Smart Long-Reply Chunking",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Splits long replies on sentences (~$maxChunkChars chars) & stitches gapless WAV",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = chunkLongResponses,
                            onCheckedChange = { chunkLongResponses = it },
                            modifier = Modifier.testTag("chatterbox_chunk_long_responses_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Strip Code Blocks & Markdown",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Skips <think> tags, fenced code, URLs, and raw markdown punctuation",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = stripMarkdown,
                            onCheckedChange = { stripMarkdown = it },
                            modifier = Modifier.testTag("chatterbox_strip_markdown_switch")
                        )
                    }
                }
            }

            // Audio Cache Footer + Save Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onClearCache,
                    modifier = Modifier.testTag("chatterbox_clear_cache_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Clear Chatterbox audio cache",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Cache (${ChatterboxTtsEngine.formatCacheSize(cacheBytes)})")
                }

                Button(
                    onClick = {
                        onSaveConfig(buildDraftConfig())
                        onDismiss()
                    },
                    modifier = Modifier.testTag("save_chatterbox_tts_config_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Save Settings")
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ChatterboxSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag)
        )
    }
}
