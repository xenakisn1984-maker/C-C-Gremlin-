package com.example.domain

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * CR v3 Section C-1 (`project_file`):
 * Strictly read-only inspection of debug-bundled project sources inside APK `assets/devsource/`.
 * No device filesystem access, no SAF permissions, no write APIs anywhere.
 */
object ProjectFileToolEngine {

    const val DEVSOURCE_ROOT = "devsource"
    const val BUILD_INFO_FILE = "build-info.json"
    const val MAX_READ_BYTES = 64 * 1024 // 64KB
    const val MAX_LIST_ENTRIES = 200

    private val BINARY_EXTENSIONS = setOf(
        ".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".ico",
        ".ttf", ".otf", ".woff", ".woff2",
        ".safetensors", ".ckpt", ".bin", ".pt", ".pth", ".onnx", ".gguf",
        ".so", ".jar", ".dex", ".apk", ".aab", ".zip", ".gz", ".tar",
        ".mp3", ".wav", ".ogg", ".opus", ".mp4", ".webm", ".pdf"
    )

    private val EXACT_ALLOWED_ROOT_FILES = setOf(
        "build-info.json",
        "build.gradle.kts",
        "settings.gradle.kts",
        "app/build.gradle.kts",
        "gradle/libs.versions.toml",
        "package.json",
        "tauri.conf.json"
    )

    private val ALLOWED_TRAVERSAL_DIRS = setOf(
        "app",
        "app/src",
        "app/src/main",
        "gradle"
    )

    /**
     * Validates a relative asset path under `devsource/`.
     * Enforces single canonical repo-root-relative paths (e.g. `app/src/main/...`, `app/build.gradle.kts`,
     * `gradle/libs.versions.toml`) matching desktop `git apply` expectations.
     * Rejects path traversal (`..`), leading `/`, backslashes `\`, NUL bytes, and legacy duplicated `src/main/...` paths.
     */
    fun isPathAllowed(rawPath: String, allowEmptyForList: Boolean = false): Boolean {
        if (rawPath.contains('\u0000') || rawPath.contains('\\') || rawPath.contains("..")) {
            return false
        }
        val trimmed = rawPath.trim()
        if (trimmed.startsWith("/")) return false
        val normalized = trimmed.trimEnd('/')
        if (normalized.isEmpty() || normalized == ".") {
            return allowEmptyForList
        }
        if (normalized in EXACT_ALLOWED_ROOT_FILES) return true
        if (allowEmptyForList && normalized in ALLOWED_TRAVERSAL_DIRS) return true
        if (normalized == "app/src/main" || normalized.startsWith("app/src/main/")) return true
        val lower = normalized.lowercase(Locale.US)
        if (!lower.contains('/')) {
            if (lower.startsWith("readme")) return true
            if (lower.startsWith("vite.config.")) return true
            if (lower.startsWith("electron")) return true
        }
        return false
    }

    fun isBinaryPath(path: String): Boolean {
        val lower = path.trim().lowercase(Locale.US)
        return BINARY_EXTENSIONS.any { ext -> lower.endsWith(ext) }
    }

    /**
     * Executes `project_file(action="read"|"list", path="...")` exclusively against [assetManager].
     */
    fun execute(
        assetManager: AssetManager,
        action: String,
        rawPath: String = "",
        devSourceRoot: String = DEVSOURCE_ROOT
    ): String {
        val buildInfoText = readAssetUtf8OrNull(assetManager, "$devSourceRoot/$BUILD_INFO_FILE")
            ?: return JSONObject().apply {
                put("error", "devsource_not_bundled")
                put("hint", "install an internal/debug build")
            }.toString(2)

        val buildInfoObj = runCatching { JSONObject(buildInfoText) }.getOrNull()

        return when (action.trim().lowercase(Locale.US)) {
            "list" -> executeList(assetManager, rawPath, buildInfoObj, devSourceRoot)
            "read" -> executeRead(assetManager, rawPath, buildInfoObj, devSourceRoot)
            else -> JSONObject().apply {
                put("error", "invalid_action")
                put("supported_actions", JSONArray().put("read").put("list"))
            }.toString(2)
        }
    }

    private fun executeList(
        assetManager: AssetManager,
        rawPath: String,
        buildInfoObj: JSONObject?,
        devSourceRoot: String
    ): String {
        if (!isPathAllowed(rawPath, allowEmptyForList = true)) {
            return JSONObject().apply {
                put("error", "path_not_allowed")
                put("path", rawPath)
                if (rawPath.trim().startsWith("src/")) {
                    put("hint", "Use canonical repo-root-relative path 'app/${rawPath.trim()}'")
                }
            }.toString(2)
        }

        val normalized = rawPath.trim().trimEnd('/').let { if (it == ".") "" else it }
        val collected = mutableListOf<String>()
        var truncated = false
        var totalDiscovered = 0

        fun walk(relDir: String) {
            val assetDir = if (relDir.isEmpty()) devSourceRoot else "$devSourceRoot/$relDir"
            val children = runCatching { assetManager.list(assetDir)?.toList().orEmpty() }
                .getOrDefault(emptyList())
                .sorted()
            for (child in children) {
                val childRel = if (relDir.isEmpty()) child else "$relDir/$child"
                if (!isPathAllowed(childRel, allowEmptyForList = true)) continue
                if (childRel == BUILD_INFO_FILE) continue // Always surfaced first below

                val childAssetPath = "$devSourceRoot/$childRel"
                val subChildren = runCatching { assetManager.list(childAssetPath) }.getOrNull()
                val isDirectory = subChildren != null && subChildren.isNotEmpty()
                if (isDirectory) {
                    totalDiscovered++
                    if (collected.size < MAX_LIST_ENTRIES - 1) {
                        collected.add("$childRel/")
                    } else {
                        truncated = true
                    }
                    walk(childRel)
                } else {
                    totalDiscovered++
                    if (collected.size < MAX_LIST_ENTRIES - 1) {
                        collected.add(childRel)
                    } else {
                        truncated = true
                    }
                }
            }
        }

        if (normalized.isEmpty()) {
            walk("")
        } else {
            val targetAsset = "$devSourceRoot/$normalized"
            val children = runCatching { assetManager.list(targetAsset) }.getOrNull()
            if (children == null || children.isEmpty()) {
                val existsAsFile = runCatching {
                    assetManager.open(targetAsset).use { true }
                }.getOrDefault(false)
                if (!existsAsFile) {
                    return JSONObject().apply {
                        put("error", "path_not_found")
                        put("path", normalized)
                    }.toString(2)
                }
                collected.add(normalized)
                totalDiscovered = 1
            } else {
                walk(normalized)
            }
        }

        // Surface build-info.json FIRST so the LLM can verify baseline kind & commit/workspace state
        val finalEntries = buildList {
            add(BUILD_INFO_FILE)
            addAll(collected.filterNot { it == BUILD_INFO_FILE }.take(MAX_LIST_ENTRIES - 1))
        }

        return JSONObject().apply {
            put("action", "list")
            put("path", normalized.ifEmpty { "." })
            put("path_layout", "repo_root_relative")
            if (buildInfoObj != null) {
                put("build_info", buildInfoObj)
            }
            put("entries", JSONArray(finalEntries))
            put("count", finalEntries.size)
            if (truncated) {
                put("truncated", true)
                put("total_entries", totalDiscovered + 1)
                put("cap", MAX_LIST_ENTRIES)
            }
        }.toString(2)
    }

    private fun executeRead(
        assetManager: AssetManager,
        rawPath: String,
        buildInfoObj: JSONObject?,
        devSourceRoot: String
    ): String {
        if (!isPathAllowed(rawPath, allowEmptyForList = false)) {
            return JSONObject().apply {
                put("error", "path_not_allowed")
                put("path", rawPath)
                if (rawPath.trim().startsWith("src/")) {
                    put("hint", "Use canonical repo-root-relative path 'app/${rawPath.trim()}'")
                }
            }.toString(2)
        }

        val normalized = rawPath.trim().trimEnd('/')
        if (isBinaryPath(normalized)) {
            return JSONObject().apply {
                put("error", "binary_file_not_supported")
                put("path", normalized)
            }.toString(2)
        }

        val assetPath = "$devSourceRoot/$normalized"
        val stream = runCatching { assetManager.open(assetPath) }.getOrNull()
            ?: return JSONObject().apply {
                put("error", "file_not_found")
                put("path", normalized)
            }.toString(2)

        val (headBytes, totalSize) = stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                val remainingCap = MAX_READ_BYTES - out.size()
                if (remainingCap > 0) {
                    out.write(buf, 0, minOf(read, remainingCap))
                }
                total += read
            }
            out.toByteArray() to total
        }

        // Defense-in-depth binary check via NUL byte detection in initial bytes
        val sampleLen = minOf(headBytes.size, 1024)
        for (i in 0 until sampleLen) {
            if (headBytes[i] == 0.toByte()) {
                return JSONObject().apply {
                    put("error", "binary_file_not_supported")
                    put("path", normalized)
                }.toString(2)
            }
        }

        val text = String(headBytes, Charsets.UTF_8)
        val wasTruncated = totalSize > MAX_READ_BYTES
        return JSONObject().apply {
            put("action", "read")
            put("path", normalized)
            put("path_layout", "repo_root_relative")
            if (buildInfoObj != null) {
                put("baseline_kind", buildInfoObj.optString("baseline_kind", "workspace_state"))
                put("git_available", buildInfoObj.optBoolean("git_available", false))
                if (buildInfoObj.isNull("git_sha")) {
                    put("git_sha", JSONObject.NULL)
                } else {
                    put("git_sha", buildInfoObj.optString("git_sha"))
                }
                if (buildInfoObj.isNull("git_dirty")) {
                    put("git_dirty", JSONObject.NULL)
                } else {
                    put("git_dirty", buildInfoObj.optBoolean("git_dirty", false))
                }
                put("baseline_note", buildInfoObj.optString("baseline_note", ""))
            }
            put("content", text)
            put("bytes_returned", headBytes.size)
            put("total_size", totalSize)
            if (wasTruncated) {
                put("truncated", true)
                put("hint", "list the directory and target a smaller module")
            }
        }.toString(2)
    }

    private fun readAssetUtf8OrNull(assetManager: AssetManager, assetPath: String): String? {
        return runCatching {
            assetManager.open(assetPath).use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
    }
}
