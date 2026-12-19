package com.example.ui.components

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SavedPromptTemplate(
    val id: String,
    val title: String,
    val category: String,
    val promptText: String,
    val isBuiltIn: Boolean = false
)

data class CustomAiPersona(
    val id: String,
    val title: String,
    val badge: String,
    val systemPrompt: String,
    val temperature: Float = 0.7f
)

data class HuggingFaceGgufModel(
    val repoId: String,
    val downloads: Int,
    val likes: Int,
    val architectureBadge: String,
    val recommendedQuant: String,
    val description: String
)

data class AttachedDocumentPayload(
    val fileName: String,
    val mimeType: String,
    val content: String,
    val charCount: Int,
    val lineCount: Int
)

object LocalMindExtrasCatalog {

    private val hfHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    fun builtInSavedPrompts(): List<SavedPromptTemplate> = listOf(
        SavedPromptTemplate(
            id = "moss_cinematic",
            title = "Moss-DiT Cinematic Scene Architect",
            category = "Moss / Image",
            promptText = "Craft a natural-language Moss-DiT / Flux.1 positive prompt for the following concept. Include camera focal length, lighting direction, atmospheric depth, surface textures, and color palette:\n\nConcept: ",
            isBuiltIn = true
        ),
        SavedPromptTemplate(
            id = "wan21_motion",
            title = "Wan 2.1 Temporal Motion Director",
            category = "Video Studio",
            promptText = "Write a Wan 2.1 / LTX-Video 16fps temporal motion prompt. Specify camera trajectory (tracking, dolly, pan), subject physics, secondary environmental motion, and lighting transitions:\n\nScene: ",
            isBuiltIn = true
        ),
        SavedPromptTemplate(
            id = "comfy_workflow_audit",
            title = "Audit Active ComfyUI Node Graph & Checkpoint",
            category = "Autonomous Agent",
            promptText = "Inspect my active ComfyUI workflow graph and checkpoint profile using your Studio tools, then recommend optimal KSampler steps, CFG, scheduler, and resolution.",
            isBuiltIn = true
        ),
        SavedPromptTemplate(
            id = "deepseek_reasoning",
            title = "Step-by-Step Technical & Math Breakdown",
            category = "Code & Math",
            promptText = "Analyze the following problem step by step. Use a Markdown comparison table for key trade-offs, fenced code blocks for implementation, and LaTeX $$...$$ blocks for any formulas:\n\nProblem: ",
            isBuiltIn = true
        ),
        SavedPromptTemplate(
            id = "pony_illustrious_tags",
            title = "Illustrious / Pony XL Danbooru Tag Composer",
            category = "Anime / SDXL",
            promptText = "Convert this character and scene description into an optimized Illustrious-XL / Pony v6 prompt starting with quality tags (`score_9, score_8_up, masterpiece, best quality`) followed by structured subject, outfit, framing, and lighting tags:\n\nDescription: ",
            isBuiltIn = true
        )
    )

    fun curatedGgufModels(): List<HuggingFaceGgufModel> = listOf(
        HuggingFaceGgufModel(
            repoId = "bartowski/Qwen2.5-14B-Instruct-GGUF",
            downloads = 148200,
            likes = 640,
            architectureBadge = "Qwen 2.5 · 14B",
            recommendedQuant = "Q4_K_M (8.9 GB)",
            description = "Top all-around instruction, tool-calling & coding GGUF for LM Studio and Ollama."
        ),
        HuggingFaceGgufModel(
            repoId = "unsloth/DeepSeek-R1-Distill-Qwen-14B-GGUF",
            downloads = 215400,
            likes = 920,
            architectureBadge = "DeepSeek-R1 · Reasoning",
            recommendedQuant = "Q4_K_M (9.0 GB)",
            description = "Chain-of-thought `<think>` reasoning distillation ideal for complex workflow debugging and math."
        ),
        HuggingFaceGgufModel(
            repoId = "bartowski/gemma-2-9b-it-GGUF",
            downloads = 96300,
            likes = 410,
            architectureBadge = "Gemma 2 · 9B",
            recommendedQuant = "Q5_K_M (6.6 GB)",
            description = "Fast, creative writer and diffusion prompt architect that runs smoothly on 8GB–12GB VRAM."
        ),
        HuggingFaceGgufModel(
            repoId = "lmstudio-community/Meta-Llama-3.1-8B-Instruct-GGUF",
            downloads = 312000,
            likes = 850,
            architectureBadge = "Llama 3.1 · 8B",
            recommendedQuant = "Q4_K_M (4.9 GB)",
            description = "Official LM Studio community GGUF with native OpenAI tool-use support and low latency."
        ),
        HuggingFaceGgufModel(
            repoId = "bartowski/Qwen2.5-Coder-7B-Instruct-GGUF",
            downloads = 119000,
            likes = 510,
            architectureBadge = "Qwen 2.5 Coder · 7B",
            recommendedQuant = "Q6_K (5.9 GB)",
            description = "Specialized for Python custom ComfyUI nodes, JSON workflow scripting, and MCP tools."
        )
    )

    /**
     * Searches live GGUF repositories on Hugging Face REST API (`https://huggingface.co/api/models`),
     * falling back gracefully to curated GGUF models when offline.
     */
    suspend fun searchHuggingFaceGguf(query: String): List<HuggingFaceGgufModel> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        val curated = curatedGgufModels()
        if (cleanQuery.isEmpty()) return@withContext curated

        val remoteResults = runCatching {
            val encoded = URLEncoder.encode("$cleanQuery gguf", "UTF-8")
            val url = "https://huggingface.co/api/models?search=$encoded&filter=gguf&sort=downloads&direction=-1&limit=8"
            val req = Request.Builder().url(url).get().build()
            hfHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                val arr = JSONArray(body)
                val list = mutableListOf<HuggingFaceGgufModel>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", obj.optString("modelId", "")).trim()
                    if (id.isEmpty()) continue
                    val downloads = obj.optInt("downloads", 0)
                    val likes = obj.optInt("likes", 0)
                    val pipeline = obj.optString("pipeline_tag", "text-generation")
                    list.add(
                        HuggingFaceGgufModel(
                            repoId = id,
                            downloads = downloads,
                            likes = likes,
                            architectureBadge = "HF GGUF · $pipeline",
                            recommendedQuant = "Q4_K_M / Q8_0",
                            description = "Live Hugging Face GGUF repository ($id). Ready for `lms get` or `ollama run`."
                        )
                    )
                }
                list
            }
        }.getOrDefault(emptyList())

        if (remoteResults.isNotEmpty()) {
            remoteResults
        } else {
            curated.filter {
                it.repoId.contains(cleanQuery, ignoreCase = true) ||
                    it.description.contains(cleanQuery, ignoreCase = true) ||
                    it.architectureBadge.contains(cleanQuery, ignoreCase = true)
            }.ifEmpty { curated }
        }
    }

    /**
     * Reads a user-selected document URI (.txt, .md, .json, .py, .kt, .csv) via Android ContentResolver
     * for LocalMind-style document context attachment.
     */
    fun readAttachedDocument(context: Context, uri: Uri, maxChars: Int = 18000): AttachedDocumentPayload? {
        return runCatching {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "text/plain"
            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "document.txt"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        val queried = cursor.getString(nameIdx)
                        if (!queried.isNullOrBlank()) displayName = queried
                    }
                }
            }
            val rawText = resolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            }.orEmpty()
            if (rawText.isBlank()) return null
            val clipped = if (rawText.length > maxChars) {
                rawText.take(maxChars) + "\n... [Truncated at $maxChars chars]"
            } else {
                rawText
            }
            AttachedDocumentPayload(
                fileName = displayName,
                mimeType = mimeType,
                content = clipped,
                charCount = clipped.length,
                lineCount = clipped.lines().size
            )
        }.getOrNull()
    }

    /**
     * Formats an attached document + user prompt into a structured Markdown message with fenced code context.
     */
    fun formatPromptWithDocument(userPrompt: String, doc: AttachedDocumentPayload): String {
        val ext = doc.fileName.substringAfterLast('.', "txt").lowercase()
        val fenceLang = when (ext) {
            "json" -> "json"
            "py" -> "python"
            "kt", "kts" -> "kotlin"
            "js", "ts" -> "javascript"
            "md" -> "markdown"
            "csv" -> "csv"
            "xml" -> "xml"
            else -> "text"
        }
        return buildString {
            append("📎 **Attached Document:** `${doc.fileName}` (${doc.lineCount} lines, ${doc.charCount} chars)\n\n")
            append("```").append(fenceLang).append("\n")
            append(doc.content.trim()).append("\n")
            append("```\n\n")
            if (userPrompt.isNotBlank()) {
                append(userPrompt.trim())
            } else {
                append("Please analyze the attached file `${doc.fileName}` and summarize its structure or recommendations.")
            }
        }
    }
}

@Composable
fun SavedPromptsPickerDialog(
    currentDraft: String,
    customPrompts: List<SavedPromptTemplate>,
    onSelectPrompt: (String) -> Unit,
    onSaveCustomPrompt: (SavedPromptTemplate) -> Unit,
    onDeleteCustomPrompt: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newTitle by rememberSaveable { mutableStateOf("") }
    var newPromptBody by rememberSaveable(currentDraft) { mutableStateOf(currentDraft) }
    var selectedCategory by rememberSaveable { mutableStateOf("All") }

    val allPrompts = remember(customPrompts) {
        customPrompts + LocalMindExtrasCatalog.builtInSavedPrompts()
    }
    val categories = remember(allPrompts) {
        listOf("All") + allPrompts.map { it.category }.distinct()
    }
    val filtered = remember(allPrompts, selectedCategory) {
        if (selectedCategory == "All") allPrompts
        else allPrompts.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Bookmarks,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Saved Prompts & Templates",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "LocalMind reusable prompt library · Tap any template to insert",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Save New Prompt Card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Save Reusable Prompt Shortcut",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            label = { Text("Template Title") },
                            placeholder = { Text("e.g., Cinematic Anamorphic Lighting") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("saved_prompt_title_input")
                        )
                        OutlinedTextField(
                            value = newPromptBody,
                            onValueChange = { newPromptBody = it },
                            label = { Text("Prompt Template Text") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("saved_prompt_body_input")
                        )
                        FilledTonalButton(
                            onClick = {
                                if (newPromptBody.isNotBlank()) {
                                    val saved = SavedPromptTemplate(
                                        id = "custom_${System.currentTimeMillis()}",
                                        title = newTitle.ifBlank {
                                            newPromptBody.take(32).trim() + "…"
                                        },
                                        category = "My Saved",
                                        promptText = newPromptBody.trim(),
                                        isBuiltIn = false
                                    )
                                    onSaveCustomPrompt(saved)
                                    newTitle = ""
                                }
                            },
                            enabled = newPromptBody.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_new_prompt_template_button")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save to Prompt Library")
                        }
                    }
                }

                // Category filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                // Prompt Template Cards
                filtered.forEach { tpl ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectPrompt(tpl.promptText)
                                onDismiss()
                            }
                            .testTag("saved_prompt_item_${tpl.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = tpl.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = tpl.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (!tpl.isBuiltIn) {
                                    IconButton(
                                        onClick = { onDeleteCustomPrompt(tpl.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete template",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = tpl.promptText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun HuggingFaceGgufBrowserSection(
    onCopyCommand: (String) -> Unit,
    onSelectModelId: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf(LocalMindExtrasCatalog.curatedGgufModels()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Hugging Face GGUF Model Hub",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Browse live GGUF models for LM Studio (`lms get`) & Ollama (`ollama run`)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text("Search Hugging Face GGUF (e.g. qwen2.5, deepseek-r1, gemma)…") },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hf_gguf_search_input")
                )
                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            isSearching = true
                            models = LocalMindExtrasCatalog.searchHuggingFaceGguf(searchQuery)
                            isSearching = false
                        }
                    },
                    enabled = !isSearching,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("hf_gguf_search_button")
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    } else {
                        Text("Search HF")
                    }
                }
            }

            statusMessage?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            models.forEach { m ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = m.repoId,
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = m.architectureBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = "${m.description} · Recommended: ${m.recommendedQuant} · ↓ ${m.downloads} downloads",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(
                                onClick = {
                                    val cmd = "lms get ${m.repoId}"
                                    onCopyCommand(cmd)
                                    statusMessage = "Copied `$cmd` to clipboard"
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                label = {
                                    Text("Copy `lms get`", style = MaterialTheme.typography.labelSmall)
                                }
                            )
                            AssistChip(
                                onClick = {
                                    val cmd = "ollama run hf.co/${m.repoId}"
                                    onCopyCommand(cmd)
                                    statusMessage = "Copied `$cmd` to clipboard"
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                label = {
                                    Text("Copy `ollama run`", style = MaterialTheme.typography.labelSmall)
                                }
                            )
                            AssistChip(
                                onClick = {
                                    onSelectModelId(m.repoId)
                                    statusMessage = "Requested model `${m.repoId}` on active server"
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                label = {
                                    Text("Use Model ID", style = MaterialTheme.typography.labelSmall)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
