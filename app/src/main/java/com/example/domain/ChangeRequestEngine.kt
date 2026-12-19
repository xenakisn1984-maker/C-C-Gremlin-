package com.example.domain

import android.content.Context
import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ChangeRequestFileSummary(
    val path: String,
    val action: String
)

data class ChangeRequestArtifact(
    val id: String,
    val title: String,
    val rationale: String,
    val acceptanceTests: List<String>,
    val gitSha: String?,
    val createdAt: String,
    val files: List<ChangeRequestFileSummary>,
    val patchContent: String,
    val patchFileName: String,
    val metaFileName: String,
    val baselineKind: String = "workspace_state",
    val gitAvailable: Boolean = false,
    val baselineBuiltAt: String = "",
    val baselineNote: String = ""
)

/**
 * CR v4 Tier 2 (D-4): App-internal patch artifact pipeline.
 * Locked decision L1: writes ONLY under `filesDir/change_requests/queue/`
 * as `{timestamp}_{slug}.patch` + `{timestamp}_{slug}.meta.json`.
 * Never mutates source files, bundled assets, or other tool state stores.
 */
object ChangeRequestEngine {

    const val QUEUE_RELATIVE_PATH = "change_requests/queue"
    const val DEFAULT_DEVSOURCE_ROOT = "devsource"
    private const val CONTEXT_LINES = 3

    fun queueDirectory(context: Context): File {
        val dir = File(context.filesDir, QUEUE_RELATIVE_PATH)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Handles `submit_change({title, rationale, files:[{path, action, content}], acceptance_tests:[string]})`.
     */
    fun submitChange(
        context: Context,
        assetManager: AssetManager,
        args: JSONObject,
        devSourceRoot: String = DEFAULT_DEVSOURCE_ROOT,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        // 1. Check devsource bundle availability
        val buildInfoRaw = readAssetTextOrNull(assetManager, "$devSourceRoot/build-info.json")
            ?: return JSONObject()
                .put("error", "devsource_not_bundled")
                .put("hint", "install an internal/debug build")
                .toString()

        val buildInfoObj = runCatching { JSONObject(buildInfoRaw) }.getOrNull()
        val gitAvailable = buildInfoObj?.optBoolean("git_available", false) == true
        val rawGitSha = if (buildInfoObj == null || buildInfoObj.isNull("git_sha")) {
            null
        } else {
            buildInfoObj.optString("git_sha", "").trim().takeIf { it.isNotBlank() && it != "workspace-head" }
        }
        val baselineKind = buildInfoObj?.optString("baseline_kind", "")?.takeIf { it.isNotBlank() }
            ?: if (gitAvailable && rawGitSha != null) "git_commit" else "workspace_state"
        val baselineBuiltAt = buildInfoObj?.optString("built_at", "") ?: ""
        val baselineAppVersion = buildInfoObj?.optString("app_version", "") ?: ""
        val baselineGitDirty: Boolean? = if (buildInfoObj == null || buildInfoObj.isNull("git_dirty")) {
            null
        } else {
            buildInfoObj.optBoolean("git_dirty")
        }
        val baselineNote = buildInfoObj?.optString("baseline_note", "")?.takeIf { it.isNotBlank() }
            ?: if (baselineKind == "git_commit") {
                "Verified git commit from git rev-parse HEAD."
            } else {
                "Workspace-state baseline (no .git repository in build environment; not a git commit SHA)."
            }

        val title = args.optString("title", "").trim()
        val rationale = args.optString("rationale", "").trim()
        val filesArr = args.optJSONArray("files")
        val acceptanceArr = args.optJSONArray("acceptance_tests")

        if (title.isBlank()) {
            return JSONObject().put("error", "invalid_arguments").put("message", "title is required").toString()
        }
        if (rationale.isBlank()) {
            return JSONObject().put("error", "invalid_arguments").put("message", "rationale is required").toString()
        }
        if (filesArr == null || filesArr.length() == 0) {
            return JSONObject().put("error", "invalid_arguments").put("message", "files array must be non-empty").toString()
        }

        val acceptanceTests = buildList {
            if (acceptanceArr != null) {
                for (i in 0 until acceptanceArr.length()) {
                    val item = acceptanceArr.optString(i, "").trim()
                    if (item.isNotBlank()) add(item)
                }
            }
        }

        val patchBuilder = StringBuilder()
        patchBuilder.append(
            buildPatchHeader(
                title = title,
                baselineKind = baselineKind,
                gitSha = rawGitSha,
                gitDirty = baselineGitDirty,
                builtAt = baselineBuiltAt,
                appVersion = baselineAppVersion,
                baselineNote = baselineNote
            )
        )
        val fileSummaries = mutableListOf<ChangeRequestFileSummary>()

        for (i in 0 until filesArr.length()) {
            val fileObj = filesArr.optJSONObject(i)
                ?: return JSONObject()
                    .put("error", "invalid_arguments")
                    .put("message", "files[$i] must be an object")
                    .toString()

            val rawPath = fileObj.optString("path", "").trim()
            val normalizedPath = sanitizeRepoRelativePath(rawPath)
                ?: return JSONObject()
                    .put("error", "invalid_path")
                    .put("path", rawPath)
                    .put("message", "File path must be a clean repo-relative path without traversal")
                    .toString()

            val action = fileObj.optString("action", "").trim().lowercase(Locale.US)
            if (action != "create" && action != "modify") {
                return JSONObject()
                    .put("error", "invalid_action")
                    .put("path", normalizedPath)
                    .put("action", action)
                    .put("message", "action must be 'create' or 'modify'")
                    .toString()
            }

            if (!fileObj.has("content")) {
                return JSONObject()
                    .put("error", "invalid_arguments")
                    .put("path", normalizedPath)
                    .put("message", "content is required for each file entry")
                    .toString()
            }
            val newContent = fileObj.optString("content", "")

            val filePatch = if (action == "create") {
                generateCreateFileUnifiedDiff(normalizedPath, newContent)
            } else {
                val baselineContent = findBundledBaseline(assetManager, devSourceRoot, normalizedPath)
                    ?: return JSONObject()
                        .put("error", "no_baseline")
                        .put("path", normalizedPath)
                        .put(
                            "hint",
                            if (normalizedPath.startsWith("src/")) {
                                "Use canonical repo-root-relative path 'app/$normalizedPath', or use action=create"
                            } else {
                                "Use canonical repo-root-relative paths matching devsource/ (e.g. app/src/main/...), or use action=create"
                            }
                        )
                        .toString()
                generateUnifiedDiff(normalizedPath, baselineContent, newContent)
            }

            if (patchBuilder.isNotEmpty() && !patchBuilder.endsWith("\n")) {
                patchBuilder.append('\n')
            }
            patchBuilder.append(filePatch)
            fileSummaries.add(ChangeRequestFileSummary(path = normalizedPath, action = action))
        }

        val patchContent = patchBuilder.toString()
        val queueDir = queueDirectory(context)
        val slug = slugify(title)
        val timestampPrefix = formatFileTimestamp(nowMs)
        var artifactId = "${timestampPrefix}_${slug}"
        var suffix = 2
        while (File(queueDir, "$artifactId.patch").exists() || File(queueDir, "$artifactId.meta.json").exists()) {
            artifactId = "${timestampPrefix}_${slug}_$suffix"
            suffix++
        }

        val patchFile = safeChildFile(queueDir, "$artifactId.patch")
            ?: return JSONObject().put("error", "storage_path_invalid").toString()
        val metaFile = safeChildFile(queueDir, "$artifactId.meta.json")
            ?: return JSONObject().put("error", "storage_path_invalid").toString()

        val createdAtIso = formatIsoTimestamp(nowMs)
        val metaJson = JSONObject().apply {
            put("id", artifactId)
            put("title", title)
            put("rationale", rationale)
            put("acceptance_tests", JSONArray(acceptanceTests))
            put("baseline_kind", baselineKind)
            put("git_available", gitAvailable)
            put("git_sha", rawGitSha ?: JSONObject.NULL)
            put("baseline_built_at", baselineBuiltAt)
            put("baseline_note", baselineNote)
            put("path_layout", "repo_root_relative")
            put("created_at", createdAtIso)
            put(
                "files",
                JSONArray().apply {
                    fileSummaries.forEach { summary ->
                        put(
                            JSONObject().apply {
                                put("path", summary.path)
                                put("action", summary.action)
                            }
                        )
                    }
                }
            )
        }

        patchFile.writeText(patchContent, Charsets.UTF_8)
        metaFile.writeText(metaJson.toString(2), Charsets.UTF_8)

        return JSONObject().apply {
            put("ok", true)
            put("id", artifactId)
            put("title", title)
            put("baseline_kind", baselineKind)
            put("git_available", gitAvailable)
            put("git_sha", rawGitSha ?: JSONObject.NULL)
            put("baseline_note", baselineNote)
            put("path_layout", "repo_root_relative")
            put("created_at", createdAtIso)
            put("queue_dir", QUEUE_RELATIVE_PATH)
            put("patch_file", patchFile.name)
            put("meta_file", metaFile.name)
            put("files_count", fileSummaries.size)
            put("diff_bytes", patchContent.toByteArray(Charsets.UTF_8).size)
        }.toString()
    }

    /**
     * Lists all pending Change Request proposals in `filesDir/change_requests/queue/` newest-first.
     */
    fun listChangeRequests(context: Context): List<ChangeRequestArtifact> {
        val queueDir = queueDirectory(context)
        val metaFiles = queueDir.listFiles { f -> f.isFile && f.name.endsWith(".meta.json") }
            ?.sortedByDescending { it.name }
            .orEmpty()

        return metaFiles.mapNotNull { metaFile ->
            runCatching {
                val id = metaFile.name.removeSuffix(".meta.json")
                val metaObj = JSONObject(metaFile.readText(Charsets.UTF_8))
                val patchFile = safeChildFile(queueDir, "$id.patch")
                val patchContent = if (patchFile != null && patchFile.exists()) {
                    patchFile.readText(Charsets.UTF_8)
                } else {
                    ""
                }
                val acceptanceTests = buildList {
                    val arr = metaObj.optJSONArray("acceptance_tests")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optString(i, "")
                            if (item.isNotBlank()) add(item)
                        }
                    }
                }
                val files = buildList {
                    val arr = metaObj.optJSONArray("files")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            add(
                                ChangeRequestFileSummary(
                                    path = obj.optString("path", ""),
                                    action = obj.optString("action", "modify")
                                )
                            )
                        }
                    }
                }
                val parsedGitSha = if (metaObj.isNull("git_sha")) {
                    null
                } else {
                    metaObj.optString("git_sha", "").trim().takeIf { it.isNotBlank() && it != "workspace-head" }
                }
                val parsedGitAvailable = metaObj.optBoolean("git_available", parsedGitSha != null)
                val parsedBaselineKind = metaObj.optString("baseline_kind", "")
                    .ifBlank { if (parsedGitAvailable && parsedGitSha != null) "git_commit" else "workspace_state" }
                ChangeRequestArtifact(
                    id = metaObj.optString("id", id).ifBlank { id },
                    title = metaObj.optString("title", id),
                    rationale = metaObj.optString("rationale", ""),
                    acceptanceTests = acceptanceTests,
                    gitSha = parsedGitSha,
                    createdAt = metaObj.optString("created_at", ""),
                    files = files,
                    patchContent = patchContent,
                    patchFileName = "$id.patch",
                    metaFileName = metaFile.name,
                    baselineKind = parsedBaselineKind,
                    gitAvailable = parsedGitAvailable,
                    baselineBuiltAt = metaObj.optString("baseline_built_at", ""),
                    baselineNote = metaObj.optString("baseline_note", "")
                )
            }.getOrNull()
        }
    }

    /**
     * Formats the patch as a single fenced `diff` block preceded by title and explicit baseline provenance
     * (verified git commit SHA or workspace-state notice), with repo-root-relative `a/` and `b/` paths
     * compatible with `git apply`.
     */
    fun formatClipboardPayload(artifact: ChangeRequestArtifact): String {
        val trimmedPatch = artifact.patchContent.trimEnd('\n')
        val baselineLabel = if (artifact.gitAvailable && !artifact.gitSha.isNullOrBlank()) {
            "Baseline git_sha: ${artifact.gitSha}"
        } else {
            val builtSuffix = artifact.baselineBuiltAt.takeIf { it.isNotBlank() }?.let { " @ $it" }.orEmpty()
            "Baseline: workspace_state (not a git commit$builtSuffix)"
        }
        return buildString {
            append("# Title: ")
            append(artifact.title)
            append(" | ")
            append(baselineLabel)
            append('\n')
            append("```diff\n")
            append(trimmedPatch)
            append("\n```")
        }
    }

    private fun buildPatchHeader(
        title: String,
        baselineKind: String,
        gitSha: String?,
        gitDirty: Boolean?,
        builtAt: String,
        appVersion: String,
        baselineNote: String
    ): String {
        return buildString {
            append("# ComfyChair Change Request Patch\n")
            append("# Title: ").append(title).append('\n')
            append("# Baseline-Kind: ").append(baselineKind).append('\n')
            if (baselineKind == "git_commit" && !gitSha.isNullOrBlank()) {
                append("# Baseline-Git-SHA: ").append(gitSha).append('\n')
                if (gitDirty != null) {
                    append("# Baseline-Git-Dirty: ").append(gitDirty).append('\n')
                }
            } else {
                append("# Baseline-Status: workspace_state (NOT a git commit SHA; built without .git repo access)\n")
            }
            if (builtAt.isNotBlank()) {
                append("# Baseline-Built-At: ").append(builtAt).append('\n')
            }
            if (appVersion.isNotBlank()) {
                append("# Baseline-App-Version: ").append(appVersion).append('\n')
            }
            append("# Baseline-Note: ").append(baselineNote).append('\n')
            append("# Path-Layout: repo-root-relative (apply from repository root with `git apply`)\n")
            append('\n')
        }
    }

    /**
     * Deletes both `.patch` and `.meta.json` for a Change Request proposal from app-internal queue.
     */
    fun deleteChangeRequest(context: Context, id: String): Boolean {
        val cleanId = id.trim()
        if (cleanId.isBlank() || cleanId.contains('/') || cleanId.contains('\\') || cleanId.contains("..")) {
            return false
        }
        val queueDir = queueDirectory(context)
        val patchFile = safeChildFile(queueDir, "$cleanId.patch")
        val metaFile = safeChildFile(queueDir, "$cleanId.meta.json")
        var deletedAny = false
        if (patchFile != null && patchFile.exists()) {
            deletedAny = patchFile.delete() || deletedAny
        }
        if (metaFile != null && metaFile.exists()) {
            deletedAny = metaFile.delete() || deletedAny
        }
        return deletedAny
    }

    /**
     * Generates a `git apply`-compatible unified diff for creating a new file.
     */
    fun generateCreateFileUnifiedDiff(path: String, newContent: String): String {
        val newLines = splitLinesPreservingStructure(newContent)
        return buildString {
            append("diff --git a/").append(path).append(" b/").append(path).append('\n')
            append("new file mode 100644\n")
            append("--- /dev/null\n")
            append("+++ b/").append(path).append('\n')
            if (newLines.isEmpty()) {
                append("@@ -0,0 +0,0 @@\n")
            } else {
                append("@@ -0,0 +1,").append(newLines.size).append(" @@\n")
                newLines.forEach { line ->
                    append('+').append(line).append('\n')
                }
            }
        }
    }

    private enum class EditOp { EQUAL, DELETE, INSERT }
    private data class DiffLine(val op: EditOp, val text: String, val oldLineNum: Int, val newLineNum: Int)

    /**
     * Computes a genuine `git apply`-compatible unified diff (`--- a/{path}`, `+++ b/{path}`, `@@ ... @@`)
     * with standard 3-line context hunks.
     */
    fun generateUnifiedDiff(path: String, oldContent: String, newContent: String): String {
        val oldLines = splitLinesPreservingStructure(oldContent)
        val newLines = splitLinesPreservingStructure(newContent)

        val edits = computeLineEdits(oldLines, newLines)
        val hasChanges = edits.any { it.op != EditOp.EQUAL }

        val sb = StringBuilder()
        sb.append("diff --git a/").append(path).append(" b/").append(path).append('\n')
        sb.append("--- a/").append(path).append('\n')
        sb.append("+++ b/").append(path).append('\n')

        if (!hasChanges) {
            return sb.toString()
        }

        // Identify changed edit indices and group into hunks separated by > 2 * CONTEXT_LINES
        val changedIndices = edits.indices.filter { edits[it].op != EditOp.EQUAL }
        val hunkRanges = mutableListOf<IntRange>()
        var currentStart = (changedIndices.first() - CONTEXT_LINES).coerceAtLeast(0)
        var currentEnd = (changedIndices.first() + CONTEXT_LINES).coerceAtMost(edits.lastIndex)

        for (idx in changedIndices.drop(1)) {
            val nextStart = (idx - CONTEXT_LINES).coerceAtLeast(0)
            val nextEnd = (idx + CONTEXT_LINES).coerceAtMost(edits.lastIndex)
            if (nextStart <= currentEnd + 1) {
                currentEnd = maxOf(currentEnd, nextEnd)
            } else {
                hunkRanges.add(currentStart..currentEnd)
                currentStart = nextStart
                currentEnd = nextEnd
            }
        }
        hunkRanges.add(currentStart..currentEnd)

        for (range in hunkRanges) {
            val slice = edits.subList(range.first, range.last + 1)
            val oldCount = slice.count { it.op == EditOp.EQUAL || it.op == EditOp.DELETE }
            val newCount = slice.count { it.op == EditOp.EQUAL || it.op == EditOp.INSERT }

            val firstOld = slice.firstOrNull { it.op == EditOp.EQUAL || it.op == EditOp.DELETE }?.oldLineNum
                ?: (slice.first().oldLineNum - 1).coerceAtLeast(0)
            val firstNew = slice.firstOrNull { it.op == EditOp.EQUAL || it.op == EditOp.INSERT }?.newLineNum
                ?: (slice.first().newLineNum - 1).coerceAtLeast(0)

            val oldStartHeader = if (oldCount == 0) firstOld else firstOld
            val newStartHeader = if (newCount == 0) firstNew else firstNew

            sb.append("@@ -").append(oldStartHeader).append(',').append(oldCount)
                .append(" +").append(newStartHeader).append(',').append(newCount)
                .append(" @@\n")

            for (item in slice) {
                val prefix = when (item.op) {
                    EditOp.EQUAL -> ' '
                    EditOp.DELETE -> '-'
                    EditOp.INSERT -> '+'
                }
                sb.append(prefix).append(item.text).append('\n')
            }
        }

        return sb.toString()
    }

    /**
     * Trims common prefix/suffix first to keep LCS O(changed_old * changed_new) fast even on large files.
     */
    private fun computeLineEdits(oldLines: List<String>, newLines: List<String>): List<DiffLine> {
        val m = oldLines.size
        val n = newLines.size
        var prefix = 0
        while (prefix < m && prefix < n && oldLines[prefix] == newLines[prefix]) {
            prefix++
        }
        var suffix = 0
        while (suffix < (m - prefix) && suffix < (n - prefix) &&
            oldLines[m - 1 - suffix] == newLines[n - 1 - suffix]
        ) {
            suffix++
        }

        val result = ArrayList<DiffLine>(m + n)
        for (i in 0 until prefix) {
            result.add(DiffLine(EditOp.EQUAL, oldLines[i], i + 1, i + 1))
        }

        val midOld = oldLines.subList(prefix, m - suffix)
        val midNew = newLines.subList(prefix, n - suffix)
        val aLen = midOld.size
        val bLen = midNew.size

        if (aLen.toLong() * bLen.toLong() <= 4_000_000L) {
            val lcs = Array(aLen + 1) { IntArray(bLen + 1) }
            for (i in aLen - 1 downTo 0) {
                for (j in bLen - 1 downTo 0) {
                    lcs[i][j] = if (midOld[i] == midNew[j]) {
                        lcs[i + 1][j + 1] + 1
                    } else {
                        maxOf(lcs[i + 1][j], lcs[i][j + 1])
                    }
                }
            }
            var i = 0
            var j = 0
            while (i < aLen && j < bLen) {
                when {
                    midOld[i] == midNew[j] -> {
                        result.add(DiffLine(EditOp.EQUAL, midOld[i], prefix + i + 1, prefix + j + 1))
                        i++
                        j++
                    }
                    lcs[i + 1][j] >= lcs[i][j + 1] -> {
                        result.add(DiffLine(EditOp.DELETE, midOld[i], prefix + i + 1, prefix + j + 1))
                        i++
                    }
                    else -> {
                        result.add(DiffLine(EditOp.INSERT, midNew[j], prefix + i + 1, prefix + j + 1))
                        j++
                    }
                }
            }
            while (i < aLen) {
                result.add(DiffLine(EditOp.DELETE, midOld[i], prefix + i + 1, prefix + j + 1))
                i++
            }
            while (j < bLen) {
                result.add(DiffLine(EditOp.INSERT, midNew[j], prefix + i + 1, prefix + j + 1))
                j++
            }
        } else {
            // Fallback for massive changed sections
            for (i in 0 until aLen) {
                result.add(DiffLine(EditOp.DELETE, midOld[i], prefix + i + 1, prefix + 1))
            }
            for (j in 0 until bLen) {
                result.add(DiffLine(EditOp.INSERT, midNew[j], prefix + aLen + 1, prefix + j + 1))
            }
        }

        for (k in 0 until suffix) {
            val oldIdx = m - suffix + k
            val newIdx = n - suffix + k
            result.add(DiffLine(EditOp.EQUAL, oldLines[oldIdx], oldIdx + 1, newIdx + 1))
        }

        return result
    }

    private fun splitLinesPreservingStructure(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        val trimmedTrailing = if (normalized.endsWith("\n")) normalized.dropLast(1) else normalized
        return if (trimmedTrailing.isEmpty() && normalized == "\n") listOf("") else trimmedTrailing.split('\n')
    }

    /**
     * Resolves baselines strictly by canonical repo-root-relative path (`$devSourceRoot/$normalizedPath`)
     * so generated diff paths (`a/<path>`, `b/<path>`) match desktop `git apply` unambiguously.
     */
    private fun findBundledBaseline(
        assetManager: AssetManager,
        devSourceRoot: String,
        normalizedPath: String
    ): String? {
        return readAssetTextOrNull(assetManager, "$devSourceRoot/$normalizedPath")
    }

    private fun readAssetTextOrNull(assetManager: AssetManager, assetPath: String): String? {
        return try {
            assetManager.open(assetPath).use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun sanitizeRepoRelativePath(rawPath: String): String? {
        val cleaned = rawPath.trim().replace('\\', '/')
        if (cleaned.isBlank() || cleaned.startsWith("/") || cleaned.contains('\u0000')) {
            return null
        }
        val segments = cleaned.split('/')
        if (segments.any { it.isBlank() || it == "." || it == ".." }) {
            return null
        }
        return segments.joinToString("/")
    }

    private fun safeChildFile(parentDir: File, fileName: String): File? {
        val candidate = File(parentDir, fileName)
        val parentCanonical = runCatching { parentDir.canonicalPath }.getOrNull() ?: return null
        val childCanonical = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        return if (childCanonical.startsWith(parentCanonical + File.separator)) candidate else null
    }

    private fun slugify(title: String): String {
        val raw = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
            .trim('_')
        return raw.ifBlank { "change_request" }
    }

    private fun formatFileTimestamp(nowMs: Long): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(nowMs))
    }

    private fun formatIsoTimestamp(nowMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(nowMs))
    }
}
