package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.LlmToolEntity
import com.example.domain.LlmToolEngine
import com.example.domain.LlmToolForgeEngine
import com.example.domain.LlmToolParameterSpec
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmToolStudioSheet(
    tools: List<LlmToolEntity>,
    toolUseEnabled: Boolean,
    autonomousMode: Boolean,
    maxAutonomousSteps: Int,
    onToggleToolUse: (Boolean) -> Unit,
    onToggleAutonomousMode: (Boolean) -> Unit,
    onChangeMaxSteps: (Int) -> Unit,
    onToggleToolEnabled: (LlmToolEntity, Boolean) -> Unit,
    onCreateOrEditTool: (LlmToolEntity?) -> Unit,
    onOpenHubPlugins: () -> Unit = {},
    onDeleteCustomTool: (LlmToolEntity) -> Unit,
    onRunToolManualTest: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var expandedTestToolName by remember { mutableStateOf<String?>(null) }
    var testArgsInput by remember { mutableStateOf("{}") }
    var selectedFilter by remember { mutableStateOf("ALL") }
    val forgeToolEntity = remember(tools) {
        tools.firstOrNull { it.name.equals(LlmToolForgeEngine.FORGE_TOOL_NAME, ignoreCase = true) }
    }
    val aiForgedCount = remember(tools) { tools.count { LlmToolForgeEngine.isAiForgedTool(it) } }
    val hubCount = remember(tools) {
        tools.count { it.pluginSlug.isNotBlank() && !LlmToolForgeEngine.isAiForgedTool(it) }
    }
    val customCount = remember(tools) {
        tools.count { !it.isBuiltIn && it.pluginSlug.isBlank() }
    }
    val filteredTools = remember(tools, selectedFilter) {
        when (selectedFilter) {
            "AI_FORGED" -> tools.filter { LlmToolForgeEngine.isAiForgedTool(it) }
            "CUSTOM" -> tools.filter { !it.isBuiltIn && it.pluginSlug.isBlank() }
            "HUB" -> tools.filter { it.pluginSlug.isNotBlank() && !LlmToolForgeEngine.isAiForgedTool(it) }
            "BUILTIN" -> tools.filter { it.isBuiltIn }
            else -> tools
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudioIconBadge(
                        icon = Icons.Filled.Build,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                    Column {
                        Text("Tool Studio & Autonomous Agent", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Built-in ComfyChair actions, custom tools & multi-step ReAct loops",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Autonomous Agent & Tool Calling Control Card
            StudioCard(accentBorder = true) {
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
                                text = "Enable Tool Use in Chat",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Exposes enabled tools via OpenAI `tools` schema and `<tool_call>` fallback",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = toolUseEnabled,
                            onCheckedChange = onToggleToolUse,
                            modifier = Modifier.testTag("toggle_tool_use_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoMode,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Autonomous Multi-Step Tool Loop",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (autonomousMode) {
                                        "Automatically executes tool calls and feeds outputs back to LM Studio"
                                    } else {
                                        "Pauses before running tools so you can review & approve each call"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = autonomousMode,
                            onCheckedChange = onToggleAutonomousMode,
                            enabled = toolUseEnabled,
                            modifier = Modifier.testTag("toggle_autonomous_mode_switch")
                        )
                    }

                    if (toolUseEnabled && autonomousMode) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Max Autonomous Tool Steps",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "$maxAutonomousSteps steps",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Slider(
                                value = maxAutonomousSteps.toFloat().coerceIn(1f, 12f),
                                onValueChange = { onChangeMaxSteps(it.toInt()) },
                                valueRange = 1f..12f,
                                steps = 10
                            )
                        }
                    }

                    if (forgeToolEntity != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "Autonomous Tool Forging (AI Self-Extending)",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = if (forgeToolEntity.isEnabled) {
                                            "LLM can forge & run HTTP, Pipeline, Math & Prompt tools on demand ($aiForgedCount forged)"
                                        } else {
                                            "Paused — LLM can only call existing tools"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = forgeToolEntity.isEnabled,
                                onCheckedChange = { enabled -> onToggleToolEnabled(forgeToolEntity, enabled) },
                                enabled = toolUseEnabled,
                                modifier = Modifier.testTag("toggle_autonomous_tool_forge_switch")
                            )
                        }
                    }
                }
            }

            // Registry Section Header + Clone Hub Plugin & Create Custom Tool CTAs
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Registered Tools (${tools.count { it.isEnabled }}/${tools.size} active)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "${tools.count { it.isBuiltIn }} Studio · $aiForgedCount AI forged · $hubCount Hub · $customCount custom",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = onOpenHubPlugins,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("tool_studio_open_hub_plugins_button")
                    ) {
                        Text("Hub Plugins", style = MaterialTheme.typography.labelSmall)
                    }
                    Button(
                        onClick = { onCreateOrEditTool(null) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("open_create_tool_dialog_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Create Tool")
                    }
                }
            }

            // Category Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tool_studio_filter_row")
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "ALL" to "All (${tools.size})",
                    "AI_FORGED" to "AI Forged ($aiForgedCount)",
                    "BUILTIN" to "Studio (${tools.count { it.isBuiltIn }})",
                    "CUSTOM" to "Custom ($customCount)",
                    "HUB" to "Hub ($hubCount)"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = selectedFilter == key,
                        onClick = { selectedFilter = key },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = if (key == "AI_FORGED") {
                            { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        modifier = Modifier.testTag("tool_filter_${key.lowercase()}")
                    )
                }
            }

            if (filteredTools.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (selectedFilter == "AI_FORGED") {
                            "No AI-forged tools yet. Ask the LLM to solve a task requiring a new API, math formula, or multi-step workflow and it will forge one automatically."
                        } else {
                            "No tools match this filter."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Tool Cards
            filteredTools.forEach { tool ->
                val params = remember(tool.parametersSchemaJson) {
                    LlmToolEngine.parseParametersSchemaJson(tool.parametersSchemaJson)
                }
                val isTestExpanded = expandedTestToolName == tool.name
                val isAiForged = LlmToolForgeEngine.isAiForgedTool(tool)

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (tool.isEnabled) MaterialTheme.colorScheme.surfaceContainerHigh
                    else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
                    border = BorderStroke(
                        1.dp,
                        when {
                            !tool.isEnabled -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                            isAiForged -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
                            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tool_card_${tool.name}")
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
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = tool.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = when {
                                            tool.isBuiltIn -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                            isAiForged -> MaterialTheme.colorScheme.tertiaryContainer
                                            tool.pluginSlug.isNotBlank() -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                                            else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                        }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            if (isAiForged) {
                                                Icon(
                                                    imageVector = Icons.Filled.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                            Text(
                                                text = when {
                                                    tool.isBuiltIn -> "STUDIO"
                                                    isAiForged -> "AI FORGED · ${tool.executionType.substringBefore('_')}"
                                                    tool.pluginSlug.isNotBlank() -> "HUB: ${tool.pluginSlug}"
                                                    else -> tool.executionType.substringBefore('_')
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when {
                                                    tool.isBuiltIn -> MaterialTheme.colorScheme.onPrimaryContainer
                                                    isAiForged -> MaterialTheme.colorScheme.onTertiaryContainer
                                                    tool.pluginSlug.isNotBlank() -> MaterialTheme.colorScheme.onTertiaryContainer
                                                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                                                }
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${tool.name}()",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            Switch(
                                checked = tool.isEnabled,
                                onCheckedChange = { enabled -> onToggleToolEnabled(tool, enabled) },
                                modifier = Modifier.testTag("tool_enable_switch_${tool.name}")
                            )
                        }

                        Text(
                            text = tool.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (params.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                params.forEach { p ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                                    ) {
                                        Text(
                                            text = "${p.name}: ${p.type}${if (p.required) "*" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (isTestExpanded) {
                                        expandedTestToolName = null
                                    } else {
                                        expandedTestToolName = tool.name
                                        testArgsInput = buildSampleArgumentsJson(params)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("run_tool_test_button_${tool.name}")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isTestExpanded) "Hide Test" else "Test Tool", style = MaterialTheme.typography.labelSmall)
                            }

                            if (!tool.isBuiltIn) {
                                Row {
                                    IconButton(onClick = { onCreateOrEditTool(tool) }) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit custom tool", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onDeleteCustomTool(tool) }) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete custom tool", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = isTestExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = testArgsInput,
                                    onValueChange = { testArgsInput = it },
                                    label = { Text("Test Arguments (JSON)") },
                                    minLines = 2,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        onRunToolManualTest(tool.name, testArgsInput)
                                        onDismiss()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("execute_manual_tool_button_${tool.name}")
                                ) {
                                    Icon(Icons.Filled.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Execute ${tool.name} into Chat")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
        }
    }
}

private fun buildSampleArgumentsJson(params: List<LlmToolParameterSpec>): String {
    val obj = JSONObject()
    params.forEach { p ->
        when (p.type.lowercase()) {
            "integer" -> obj.put(p.name, if (p.name.contains("width") || p.name.contains("height")) 1024 else 24)
            "number" -> obj.put(p.name, 7.0)
            "boolean" -> obj.put(p.name, false)
            else -> {
                val sample = when {
                    p.name.contains("prompt") -> "A cinematic cyberpunk workshop lit by neon holograms, 35mm lens"
                    p.name.contains("expression") -> "1024 * 1024 / 64"
                    p.name.contains("aspect") -> "16:9"
                    else -> "sample_value"
                }
                obj.put(p.name, sample)
            }
        }
    }
    return obj.toString(2)
}

@Composable
fun CreateEditLlmToolDialog(
    initial: LlmToolEntity?,
    onSave: (LlmToolEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name ?: "expand_cinematic_prompt") }
    var displayName by remember(initial) { mutableStateOf(initial?.displayName ?: "Expand Cinematic Prompt") }
    var description by remember(initial) {
        mutableStateOf(
            initial?.description
                ?: "Expands a subject and mood into a structured ComfyUI positive prompt with lighting and lens tags."
        )
    }
    var executionType by remember(initial) {
        mutableStateOf(initial?.executionType ?: "TEMPLATE_TRANSFORM")
    }
    var httpMethod by remember(initial) { mutableStateOf(initial?.httpMethod ?: "GET") }
    var endpointOrTemplate by remember(initial) {
        mutableStateOf(
            initial?.endpointOrTemplate
                ?: "image: {{subject}}, {{lighting}} lighting, shot on 35mm anamorphic lens, ultra-detailed, 8k"
        )
    }

    val initialParams = remember(initial) {
        val parsed = initial?.parametersSchemaJson?.let { LlmToolEngine.parseParametersSchemaJson(it) }.orEmpty()
        parsed.ifEmpty {
            listOf(
                LlmToolParameterSpec(name = "subject", type = "string", description = "Main subject or scene", required = true),
                LlmToolParameterSpec(name = "lighting", type = "string", description = "Lighting style or time of day", required = false)
            )
        }
    }
    val params = remember(initial) { mutableStateListOf(*initialParams.toTypedArray()) }

    var newParamName by remember { mutableStateOf("") }
    var newParamType by remember { mutableStateOf("string") }
    var newParamDesc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioIconBadge(
                    icon = Icons.Filled.Build,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
                Text(if (initial == null) "Create Custom LLM Tool" else "Edit Custom Tool")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 450.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = {
                        displayName = it
                        if (initial == null) {
                            name = LlmToolEngine.sanitizeToolName(it)
                        }
                    },
                    label = { Text("Tool Display Title") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_tool_title_input")
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Function Identifier (snake_case)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_tool_name_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Instructs LLM when to call)") },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_tool_desc_input")
                )

                Text("Execution Engine", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        LlmToolForgeEngine.EXEC_TEMPLATE_TRANSFORM to "Template",
                        LlmToolForgeEngine.EXEC_STUDIO_ACTION to "Studio Prompt",
                        LlmToolForgeEngine.EXEC_HTTP_REQUEST to "HTTP REST",
                        LlmToolForgeEngine.EXEC_EXPR_CALCULATOR to "Math Formula",
                        LlmToolForgeEngine.EXEC_TOOL_PIPELINE to "Tool Pipeline"
                    ).forEach { (typeKey, label) ->
                        FilterChip(
                            selected = executionType == typeKey,
                            onClick = {
                                executionType = typeKey
                                if (initial == null) {
                                    endpointOrTemplate = when (typeKey) {
                                        LlmToolForgeEngine.EXEC_HTTP_REQUEST -> "https://httpbin.org/get?query={{subject}}"
                                        LlmToolForgeEngine.EXEC_STUDIO_ACTION -> "image: {{subject}}, {{lighting}} atmosphere, cinematic 8k"
                                        LlmToolForgeEngine.EXEC_EXPR_CALCULATOR -> "result = ({{a}} + {{b}}) * 2"
                                        LlmToolForgeEngine.EXEC_TOOL_PIPELINE -> """{"steps":[{"id":"s1","tool":"calculate_studio_math","arguments":{"aspect_ratio":"16:9"}}]}"""
                                        else -> "Expanded studio spec for '{{subject}}' ({{lighting}}) · Seed {{random_seed}}"
                                    }
                                }
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("tool_exec_type_${typeKey.lowercase()}")
                        )
                    }
                }

                if (executionType == LlmToolForgeEngine.EXEC_HTTP_REQUEST) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("GET", "POST", "PUT", "DELETE").forEach { method ->
                            FilterChip(
                                selected = httpMethod == method,
                                onClick = { httpMethod = method },
                                label = { Text(method) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = endpointOrTemplate,
                    onValueChange = { endpointOrTemplate = it },
                    label = {
                        Text(
                            when (executionType) {
                                LlmToolForgeEngine.EXEC_HTTP_REQUEST -> "Endpoint URL or JSON Spec ({url, body_template, response_json_path})"
                                LlmToolForgeEngine.EXEC_STUDIO_ACTION -> "Prompt Template (prefix 'image:' or 'video:')"
                                LlmToolForgeEngine.EXEC_EXPR_CALCULATOR -> "Formulas (one 'var = expr' per line; supports sqrt, round, min, max)"
                                LlmToolForgeEngine.EXEC_TOOL_PIPELINE -> "Pipeline JSON ({\"steps\":[{\"id\":\"s1\",\"tool\":\"...\",\"arguments\":{}}]})"
                                else -> "Output Template (supports {{param}}, {{random_seed}}, {{active_model}})"
                            }
                        )
                    },
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_tool_template_input")
                )

                HorizontalDivider()

                Text(
                    text = "Function Parameters (${params.size})",
                    style = MaterialTheme.typography.labelLarge
                )

                params.forEachIndexed { idx, p ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${p.name} (${p.type})${if (p.required) " *" else ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (p.description.isNotBlank()) {
                                    Text(
                                        text = p.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { params.removeAt(idx) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove parameter", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Add Parameter Inline Row
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Add Parameter", style = MaterialTheme.typography.labelMedium)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newParamName,
                                onValueChange = { newParamName = it },
                                label = { Text("Name") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = newParamDesc,
                                onValueChange = { newParamDesc = it },
                                label = { Text("Description") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.3f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("string", "integer", "number", "boolean").forEach { t ->
                                    FilterChip(
                                        selected = newParamType == t,
                                        onClick = { newParamType = t },
                                        label = { Text(t, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                val clean = LlmToolEngine.sanitizeToolName(newParamName)
                                if (clean.isNotBlank()) {
                                    params.add(
                                        LlmToolParameterSpec(
                                            name = clean,
                                            type = newParamType,
                                            description = newParamDesc.ifBlank { "Parameter $clean" },
                                            required = true
                                        )
                                    )
                                    newParamName = ""
                                    newParamDesc = ""
                                }
                            },
                            enabled = newParamName.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_tool_add_param_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Parameter to Schema")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safeName = LlmToolEngine.sanitizeToolName(name)
                    val schemaJson = LlmToolEngine.buildParametersSchemaJson(params.toList())
                    val entity = (initial ?: LlmToolEntity(
                        name = safeName,
                        displayName = displayName.ifBlank { safeName },
                        description = description,
                        parametersSchemaJson = schemaJson
                    )).copy(
                        name = safeName,
                        displayName = displayName.ifBlank { safeName },
                        description = description.ifBlank { "Custom Studio tool $safeName" },
                        parametersSchemaJson = schemaJson,
                        executionType = executionType,
                        httpMethod = httpMethod,
                        endpointOrTemplate = endpointOrTemplate,
                        isEnabled = true,
                        isBuiltIn = false
                    )
                    onSave(entity)
                },
                enabled = name.isNotBlank() && description.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_custom_tool_button")
            ) {
                Text("Save Tool")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
