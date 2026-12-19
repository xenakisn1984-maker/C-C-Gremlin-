package com.example.domain

import com.example.data.local.LlmToolEntity
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Sandboxed, strictly declarative engine enabling the LLM to autonomously create, update,
 * inspect, test, and run reusable custom tools without any dynamic code loading (zero DCL).
 *
 * Supported execution engines:
 * - HTTP_REQUEST: REST GET/POST/PUT/DELETE with {{param}} interpolation, optional body_template, and response_json_path extraction.
 * - TOOL_PIPELINE: Composes up to 8 sequential ComfyChair tool calls with {{steps.<id>.<path>}} data passing.
 * - EXPR_CALCULATOR: Pure-Kotlin multi-formula mathematical & unit-conversion evaluator.
 * - STUDIO_ACTION: Formats and applies prompts directly to Image Studio or Video Studio.
 * - TEMPLATE_TRANSFORM: Structured text/JSON/regex transform templates.
 */
object LlmToolForgeEngine {

    const val FORGE_TOOL_NAME = "forge_tool"
    const val AI_FORGED_PLUGIN_SLUG = "ai/forged"

    const val EXEC_HTTP_REQUEST = "HTTP_REQUEST"
    const val EXEC_TOOL_PIPELINE = "TOOL_PIPELINE"
    const val EXEC_EXPR_CALCULATOR = "EXPR_CALCULATOR"
    const val EXEC_STUDIO_ACTION = "STUDIO_ACTION"
    const val EXEC_TEMPLATE_TRANSFORM = "TEMPLATE_TRANSFORM"

    const val MAX_PIPELINE_STEPS = 8
    const val MAX_PIPELINE_DEPTH = 3

    val ALLOWED_EXECUTION_TYPES = setOf(
        EXEC_HTTP_REQUEST,
        EXEC_TOOL_PIPELINE,
        EXEC_EXPR_CALCULATOR,
        EXEC_STUDIO_ACTION,
        EXEC_TEMPLATE_TRANSFORM
    )

    val ALLOWED_HTTP_METHODS = setOf("GET", "POST", "PUT", "DELETE")

    private val BLOCKED_METADATA_HOSTS = setOf(
        "169.254.169.254",
        "metadata.google.internal",
        "metadata.goog",
        "100.100.100.200"
    )

    const val RESPONSE_MODE_TEXT = "text"
    const val RESPONSE_MODE_BASE64 = "base64"
    val ALLOWED_RESPONSE_MODES = setOf(RESPONSE_MODE_TEXT, RESPONSE_MODE_BASE64)

    data class HttpToolSpec(
        val urlTemplate: String,
        val bodyTemplate: String?,
        val responseJsonPath: String?,
        val responseMode: String = RESPONSE_MODE_TEXT
    )

    fun isAiForgedTool(tool: LlmToolEntity): Boolean =
        !tool.isBuiltIn && tool.pluginSlug.equals(AI_FORGED_PLUGIN_SLUG, ignoreCase = true)

    /**
     * Validates an autonomous `forge_tool` create/update payload and builds a safe [LlmToolEntity].
     * Protects all built-in ComfyChair tools and `forge_tool` itself from being overwritten.
     */
    fun validateAndBuildTool(
        argsObj: JSONObject,
        existingTools: List<LlmToolEntity>,
        isUpdate: Boolean
    ): Result<LlmToolEntity> = runCatching {
        val rawName = argsObj.optString("name", "").trim()
        require(rawName.isNotBlank()) { "Parameter 'name' is required (snake_case identifier)." }
        val safeName = LlmToolEngine.sanitizeToolName(rawName)
        require(safeName.length in 2..64) { "Tool name must be 2-64 characters after sanitization." }
        require(!safeName.equals(FORGE_TOOL_NAME, ignoreCase = true)) {
            "Cannot overwrite reserved meta-tool '$FORGE_TOOL_NAME'."
        }

        val existingMatch = existingTools.firstOrNull { it.name.equals(safeName, ignoreCase = true) }
        if (existingMatch != null && existingMatch.isBuiltIn) {
            throw IllegalArgumentException(
                "Cannot overwrite built-in ComfyChair tool '$safeName'. Choose a distinct custom name."
            )
        }
        if (isUpdate && existingMatch == null) {
            throw IllegalArgumentException(
                "Tool '$safeName' does not exist yet. Use action='create' to forge a new tool."
            )
        }

        val rawExecType = argsObj.optString(
            "execution_type",
            existingMatch?.executionType ?: EXEC_TEMPLATE_TRANSFORM
        ).trim().uppercase(Locale.US)
        require(rawExecType in ALLOWED_EXECUTION_TYPES) {
            "Unsupported execution_type '$rawExecType'. Allowed: ${ALLOWED_EXECUTION_TYPES.joinToString()}."
        }

        val displayName = argsObj.optString("display_name", "")
            .trim()
            .ifBlank { existingMatch?.displayName ?: humanizeToolName(safeName) }
            .take(80)

        val description = argsObj.optString("description", "")
            .trim()
            .ifBlank { existingMatch?.description ?: "" }
            .take(500)
        require(description.isNotBlank()) {
            "Parameter 'description' is required so the model knows when and how to invoke the tool."
        }

        val schemaJson = resolveParametersSchema(argsObj, existingMatch)
        val httpMethod = argsObj.optString("http_method", existingMatch?.httpMethod ?: "GET")
            .trim()
            .uppercase(Locale.US)
            .takeIf { it in ALLOWED_HTTP_METHODS }
            ?: "GET"

        val headersJson = resolveHeadersJson(argsObj, existingMatch)
        val endpointOrTemplate = resolveAndValidateImplementation(
            argsObj = argsObj,
            executionType = rawExecType,
            safeToolName = safeName,
            existingMatch = existingMatch
        )

        val requiresConfirmation = if (argsObj.has("requires_confirmation")) {
            argsObj.optBoolean("requires_confirmation", false)
        } else {
            existingMatch?.requiresConfirmation ?: false
        }

        LlmToolEntity(
            id = existingMatch?.id ?: 0L,
            name = safeName,
            displayName = displayName,
            description = description,
            parametersSchemaJson = schemaJson,
            executionType = rawExecType,
            httpMethod = httpMethod,
            endpointOrTemplate = endpointOrTemplate,
            headersJson = headersJson,
            pluginSlug = AI_FORGED_PLUGIN_SLUG,
            isEnabled = true,
            isBuiltIn = false,
            requiresConfirmation = requiresConfirmation,
            createdAt = existingMatch?.createdAt ?: System.currentTimeMillis()
        )
    }

    private fun resolveParametersSchema(
        argsObj: JSONObject,
        existingMatch: LlmToolEntity?
    ): String {
        val rawSchemaStr = argsObj.optString("parameters_schema_json", "").trim()
        if (rawSchemaStr.isNotEmpty()) {
            val parsed = JSONObject(rawSchemaStr)
            require(parsed.optString("type", "object") == "object") {
                "parameters_schema_json must be a JSON Schema object with type='object'."
            }
            if (!parsed.has("properties")) {
                parsed.put("properties", JSONObject())
            }
            if (!parsed.has("required")) {
                parsed.put("required", JSONArray())
            }
            return parsed.toString(2)
        }

        val paramsArr = argsObj.optJSONArray("parameters")
        if (paramsArr != null) {
            val specs = mutableListOf<LlmToolParameterSpec>()
            for (i in 0 until paramsArr.length()) {
                val pObj = paramsArr.optJSONObject(i) ?: continue
                val pName = pObj.optString("name", "").trim()
                if (pName.isBlank()) continue
                val rawType = pObj.optString("type", "string").trim().lowercase(Locale.US)
                val safeType = if (rawType in setOf("string", "integer", "number", "boolean", "array", "object")) {
                    rawType
                } else {
                    "string"
                }
                specs.add(
                    LlmToolParameterSpec(
                        name = pName,
                        type = safeType,
                        description = pObj.optString("description", "").trim(),
                        required = pObj.optBoolean("required", true)
                    )
                )
            }
            return LlmToolEngine.buildParametersSchemaJson(specs)
        }

        if (existingMatch != null) {
            return existingMatch.parametersSchemaJson
        }

        return LlmToolEngine.buildParametersSchemaJson(emptyList())
    }

    private fun resolveHeadersJson(
        argsObj: JSONObject,
        existingMatch: LlmToolEntity?
    ): String {
        val headersObj = argsObj.optJSONObject("headers")
        if (headersObj != null) return headersObj.toString()
        val headersStr = argsObj.optString("headers_json", "").trim()
        if (headersStr.isNotEmpty()) {
            return JSONObject(headersStr).toString()
        }
        return existingMatch?.headersJson ?: "{}"
    }

    private fun resolveAndValidateImplementation(
        argsObj: JSONObject,
        executionType: String,
        safeToolName: String,
        existingMatch: LlmToolEntity?
    ): String {
        val rawEndpoint = when (val raw = argsObj.opt("endpoint_or_template")) {
            is JSONObject -> raw.toString()
            is JSONArray -> JSONObject().put("steps", raw).toString()
            is String -> raw.trim()
            else -> ""
        }.ifBlank {
            argsObj.optJSONArray("pipeline_steps")?.let { JSONObject().put("steps", it).toString() }
                ?: argsObj.optString("url", "").trim()
                .ifBlank { existingMatch?.endpointOrTemplate ?: "" }
        }

        require(rawEndpoint.isNotBlank()) {
            "Parameter 'endpoint_or_template' is required for $executionType."
        }

        return when (executionType) {
            EXEC_HTTP_REQUEST -> {
                val bodyTemplate = when (val b = argsObj.opt("body_template")) {
                    is JSONObject -> b.toString()
                    is JSONArray -> b.toString()
                    is String -> b.trim().takeIf { it.isNotEmpty() }
                    else -> null
                }
                val responseJsonPath = argsObj.optString("response_json_path", "").trim().takeIf { it.isNotEmpty() }
                val explicitResponseMode = argsObj.optString("response_mode", "").trim().lowercase(Locale.US)
                    .takeIf { it.isNotEmpty() }
                if (explicitResponseMode != null) {
                    require(explicitResponseMode in ALLOWED_RESPONSE_MODES) {
                        "Unsupported response_mode '$explicitResponseMode'. Allowed: ${ALLOWED_RESPONSE_MODES.joinToString()}."
                    }
                }
                val spec = if (rawEndpoint.startsWith("{")) {
                    parseHttpToolSpec(rawEndpoint).let { existing ->
                        val resolvedMode = explicitResponseMode ?: existing.responseMode
                        require(resolvedMode in ALLOWED_RESPONSE_MODES) {
                            "Unsupported response_mode '$resolvedMode'. Allowed: ${ALLOWED_RESPONSE_MODES.joinToString()}."
                        }
                        HttpToolSpec(
                            urlTemplate = existing.urlTemplate,
                            bodyTemplate = bodyTemplate ?: existing.bodyTemplate,
                            responseJsonPath = responseJsonPath ?: existing.responseJsonPath,
                            responseMode = resolvedMode
                        )
                    }
                } else {
                    HttpToolSpec(
                        urlTemplate = rawEndpoint,
                        bodyTemplate = bodyTemplate,
                        responseJsonPath = responseJsonPath,
                        responseMode = explicitResponseMode ?: RESPONSE_MODE_TEXT
                    )
                }
                validateHttpUrlTemplate(spec.urlTemplate)
                if (spec.bodyTemplate == null && spec.responseJsonPath == null && spec.responseMode == RESPONSE_MODE_TEXT) {
                    spec.urlTemplate
                } else {
                    JSONObject().apply {
                        put("url", spec.urlTemplate)
                        spec.bodyTemplate?.let { put("body_template", it) }
                        spec.responseJsonPath?.let { put("response_json_path", it) }
                        if (spec.responseMode != RESPONSE_MODE_TEXT) {
                            put("response_mode", spec.responseMode)
                        }
                    }.toString()
                }
            }

            EXEC_TOOL_PIPELINE -> {
                val root = if (rawEndpoint.trim().startsWith("[")) {
                    JSONObject().put("steps", JSONArray(rawEndpoint))
                } else {
                    JSONObject(rawEndpoint)
                }
                val steps = root.optJSONArray("steps")
                    ?: throw IllegalArgumentException("TOOL_PIPELINE requires a JSON object with a non-empty 'steps' array.")
                require(steps.length() in 1..MAX_PIPELINE_STEPS) {
                    "TOOL_PIPELINE must contain between 1 and $MAX_PIPELINE_STEPS steps (got ${steps.length()})."
                }
                for (i in 0 until steps.length()) {
                    val stepObj = steps.optJSONObject(i)
                        ?: throw IllegalArgumentException("Pipeline step #$i must be a JSON object.")
                    val targetTool = stepObj.optString("tool", "").trim()
                    require(targetTool.isNotBlank()) { "Pipeline step #$i is missing 'tool' name." }
                    require(!targetTool.equals(safeToolName, ignoreCase = true)) {
                        "Recursive pipeline step calling '$safeToolName' is not allowed."
                    }
                    require(!targetTool.equals(FORGE_TOOL_NAME, ignoreCase = true)) {
                        "Pipeline steps cannot invoke '$FORGE_TOOL_NAME'."
                    }
                }
                root.toString()
            }

            EXEC_EXPR_CALCULATOR -> {
                val normalizedScript = normalizeCalculatorNewlines(rawEndpoint)
                val formulas = parseCalculatorFormulas(normalizedScript)
                require(formulas.isNotEmpty()) {
                    "EXPR_CALCULATOR requires at least one formula (e.g. 'result = ({{a}} + {{b}}) * 2' or JSON {\"result\":\"...\"})."
                }
                normalizedScript
            }

            EXEC_STUDIO_ACTION, EXEC_TEMPLATE_TRANSFORM -> rawEndpoint

            else -> rawEndpoint
        }
    }

    fun parseHttpToolSpec(endpointOrTemplate: String): HttpToolSpec {
        val trimmed = endpointOrTemplate.trim()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null && obj.has("url")) {
                val body = when (val b = obj.opt("body_template")) {
                    is JSONObject -> b.toString()
                    is JSONArray -> b.toString()
                    is String -> b.trim().takeIf { it.isNotEmpty() }
                    else -> null
                }
                val jsonPath = obj.optString("response_json_path", "").trim().takeIf { it.isNotEmpty() }
                val mode = obj.optString("response_mode", RESPONSE_MODE_TEXT)
                    .trim()
                    .lowercase(Locale.US)
                    .takeIf { it in ALLOWED_RESPONSE_MODES }
                    ?: RESPONSE_MODE_TEXT
                return HttpToolSpec(
                    urlTemplate = obj.optString("url", "").trim(),
                    bodyTemplate = body,
                    responseJsonPath = jsonPath,
                    responseMode = mode
                )
            }
        }
        return HttpToolSpec(
            urlTemplate = trimmed,
            bodyTemplate = null,
            responseJsonPath = null,
            responseMode = RESPONSE_MODE_TEXT
        )
    }

    fun validateHttpUrlTemplate(urlTemplate: String) {
        val trimmed = urlTemplate.trim()
        require(
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
        ) {
            "HTTP_REQUEST URL must start with http:// or https:// (got: $trimmed)"
        }
        val probeUrl = trimmed.replace(Regex("\\{\\{[^}]+}}"), "placeholder")
        val uri = runCatching { URI(probeUrl) }.getOrNull()
            ?: throw IllegalArgumentException("Malformed HTTP URL template: $trimmed")
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        require(host.isNotBlank()) { "HTTP_REQUEST URL must include a valid host." }
        require(host !in BLOCKED_METADATA_HOSTS) {
            "Blocked cloud metadata host '$host' is not permitted in HTTP_REQUEST tools."
        }
    }

    // -------------------------------------------------------------------------
    // JSON Path Extractor (e.g. "data.items[0].title", "bitcoin.usd")
    // -------------------------------------------------------------------------

    fun extractJsonPath(rawJson: String, path: String): Any? {
        val trimmed = rawJson.trim()
        val cleanPath = path.trim().removePrefix("$").removePrefix(".")
        if (cleanPath.isBlank()) {
            return when {
                trimmed.startsWith("{") -> runCatching { JSONObject(trimmed) }.getOrNull() ?: trimmed
                trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: trimmed
                else -> trimmed
            }
        }
        var current: Any? = when {
            trimmed.startsWith("{") -> runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: return null
            else -> return null
        }

        val tokenRegex = Regex("""([^.\[\]]+)|\[(\d+)]""")
        val matches = tokenRegex.findAll(cleanPath).toList()
        for (match in matches) {
            val prop = match.groupValues[1]
            val idxStr = match.groupValues[2]
            current = when {
                prop.isNotEmpty() && current is JSONObject -> current.opt(prop)
                idxStr.isNotEmpty() && current is JSONArray -> {
                    val idx = idxStr.toIntOrNull() ?: return null
                    if (idx in 0 until current.length()) current.opt(idx) else null
                }
                else -> return null
            }
            if (current == null || current == JSONObject.NULL) return null
        }
        return current
    }

    // -------------------------------------------------------------------------
    // Sandboxed Declarative Tool Pipeline Executor
    // -------------------------------------------------------------------------

    suspend fun executeToolPipeline(
        toolName: String,
        pipelineSpecJson: String,
        argsJson: String,
        extraContext: Map<String, String>,
        currentDepth: Int,
        invokeChildTool: suspend (childCall: LlmToolCall, nextDepth: Int) -> String
    ): String {
        if (currentDepth >= MAX_PIPELINE_DEPTH) {
            return JSONObject().apply {
                put("status", "error")
                put("error", "Tool pipeline recursion depth limit ($MAX_PIPELINE_DEPTH) exceeded in '$toolName'.")
            }.toString(2)
        }

        val root = runCatching {
            val trimmed = pipelineSpecJson.trim()
            if (trimmed.startsWith("[")) JSONObject().put("steps", JSONArray(trimmed))
            else JSONObject(trimmed)
        }.getOrElse { err ->
            return JSONObject().apply {
                put("status", "error")
                put("error", "Invalid TOOL_PIPELINE JSON in '$toolName': ${err.message}")
            }.toString(2)
        }

        val steps = root.optJSONArray("steps")
        if (steps == null || steps.length() == 0) {
            return JSONObject().apply {
                put("status", "error")
                put("error", "TOOL_PIPELINE '$toolName' has no steps to execute.")
            }.toString(2)
        }

        val stepOutputsRaw = linkedMapOf<String, String>()
        val stepOutputsJson = JSONObject()
        val dynamicContext = extraContext.toMutableMap()
        var lastRawOutput = ""

        val count = minOf(steps.length(), MAX_PIPELINE_STEPS)
        for (i in 0 until count) {
            val stepObj = steps.optJSONObject(i) ?: continue
            val stepId = stepObj.optString("id", "step_${i + 1}").trim().ifBlank { "step_${i + 1}" }
            val targetTool = stepObj.optString("tool", "").trim()
            if (targetTool.isBlank() ||
                targetTool.equals(toolName, ignoreCase = true) ||
                targetTool.equals(FORGE_TOOL_NAME, ignoreCase = true)
            ) {
                return JSONObject().apply {
                    put("status", "error")
                    put("failed_step", stepId)
                    put("error", "Disallowed child tool '$targetTool' in pipeline '$toolName'.")
                }.toString(2)
            }

            val rawArgsNode = stepObj.opt("arguments") ?: JSONObject()
            val resolvedArgsJson = resolvePipelineArguments(
                rawArgsNode = rawArgsNode,
                argsJson = argsJson,
                extraContext = dynamicContext,
                stepOutputsRaw = stepOutputsRaw,
                lastRawOutput = lastRawOutput
            )

            val childCall = LlmToolCall(
                id = "${toolName}_${stepId}",
                name = targetTool,
                argumentsJson = resolvedArgsJson
            )
            val output = invokeChildTool(childCall, currentDepth + 1)
            stepOutputsRaw[stepId] = output
            lastRawOutput = output
            dynamicContext["steps.$stepId"] = output
            dynamicContext["prev"] = output

            val parsedOut = runCatching {
                val t = output.trim()
                when {
                    t.startsWith("{") -> JSONObject(t)
                    t.startsWith("[") -> JSONArray(t)
                    else -> output
                }
            }.getOrDefault(output)
            stepOutputsJson.put(stepId, parsedOut)

            val isStepError = parsedOut is JSONObject &&
                (parsedOut.has("error") || parsedOut.optString("status").equals("error", ignoreCase = true))
            val continueOnError = stepObj.optBoolean("continue_on_error", false)
            if (isStepError && !continueOnError) {
                return JSONObject().apply {
                    put("status", "error")
                    put("tool", toolName)
                    put("failed_step", stepId)
                    put("steps_executed", i + 1)
                    put("step_results", stepOutputsJson)
                    put("error", (parsedOut as JSONObject).optString("error", "Pipeline step '$stepId' failed"))
                }.toString(2)
            }
        }

        val finalTemplate = root.optString("output_template", "").trim()
        val finalOutput: Any = if (finalTemplate.isNotEmpty()) {
            substitutePipelinePlaceholders(
                template = finalTemplate,
                argsJson = argsJson,
                extraContext = dynamicContext,
                stepOutputsRaw = stepOutputsRaw,
                lastRawOutput = lastRawOutput
            )
        } else {
            val t = lastRawOutput.trim()
            when {
                t.startsWith("{") -> runCatching { JSONObject(t) }.getOrDefault(lastRawOutput)
                t.startsWith("[") -> runCatching { JSONArray(t) }.getOrDefault(lastRawOutput)
                else -> lastRawOutput
            }
        }

        return JSONObject().apply {
            put("status", "success")
            put("tool", toolName)
            put("steps_executed", stepOutputsRaw.size)
            put("step_results", stepOutputsJson)
            put("final_output", finalOutput)
        }.toString(2)
    }

    private fun resolvePipelineArguments(
        rawArgsNode: Any,
        argsJson: String,
        extraContext: Map<String, String>,
        stepOutputsRaw: Map<String, String>,
        lastRawOutput: String
    ): String {
        fun resolveValue(v: Any?): Any? = when (v) {
            is String -> {
                val exactMatch = Regex("^\\{\\{\\s*([^}]+?)\\s*}}$").matchEntire(v.trim())
                if (exactMatch != null) {
                    val expr = exactMatch.groupValues[1].trim()
                    val typed = resolveTypedPlaceholder(expr, argsJson, stepOutputsRaw, lastRawOutput)
                    typed ?: substitutePipelinePlaceholders(v, argsJson, extraContext, stepOutputsRaw, lastRawOutput)
                } else {
                    substitutePipelinePlaceholders(v, argsJson, extraContext, stepOutputsRaw, lastRawOutput)
                }
            }
            is JSONObject -> JSONObject().apply {
                val keys = v.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, resolveValue(v.opt(k)))
                }
            }
            is JSONArray -> JSONArray().apply {
                for (i in 0 until v.length()) {
                    put(resolveValue(v.opt(i)))
                }
            }
            else -> v
        }

        return when (rawArgsNode) {
            is JSONObject -> (resolveValue(rawArgsNode) as JSONObject).toString()
            is String -> substitutePipelinePlaceholders(rawArgsNode, argsJson, extraContext, stepOutputsRaw, lastRawOutput)
            else -> "{}"
        }
    }

    private fun resolveTypedPlaceholder(
        expr: String,
        argsJson: String,
        stepOutputsRaw: Map<String, String>,
        lastRawOutput: String
    ): Any? {
        if (expr.startsWith("steps.")) {
            val rest = expr.removePrefix("steps.")
            val stepId = rest.substringBefore('.')
            val path = rest.substringAfter('.', "")
            val raw = stepOutputsRaw[stepId] ?: return null
            return if (path.isBlank()) raw else extractJsonPath(raw, path)
        }
        if (expr.startsWith("prev.")) {
            val path = expr.removePrefix("prev.")
            return extractJsonPath(lastRawOutput, path)
        }
        val argsObj = runCatching { JSONObject(argsJson) }.getOrNull()
        if (argsObj != null && argsObj.has(expr)) {
            return argsObj.opt(expr)
        }
        return null
    }

    private fun substitutePipelinePlaceholders(
        template: String,
        argsJson: String,
        extraContext: Map<String, String>,
        stepOutputsRaw: Map<String, String>,
        lastRawOutput: String
    ): String {
        val placeholderRegex = Regex("\\{\\{\\s*([^}]+?)\\s*}}")
        val stepResolved = placeholderRegex.replace(template) { match ->
            val key = match.groupValues[1].trim()
            when {
                key.startsWith("steps.") -> {
                    val rest = key.removePrefix("steps.")
                    val stepId = rest.substringBefore('.')
                    val path = rest.substringAfter('.', "")
                    val raw = stepOutputsRaw[stepId]
                    if (raw == null) match.value
                    else if (path.isBlank()) raw
                    else extractJsonPath(raw, path)?.toString() ?: ""
                }
                key.startsWith("prev.") -> {
                    extractJsonPath(lastRawOutput, key.removePrefix("prev."))?.toString() ?: ""
                }
                else -> match.value
            }
        }
        return LlmToolEngine.substituteTemplatePlaceholders(stepResolved, argsJson, extraContext)
    }

    // -------------------------------------------------------------------------
    // Sandboxed Pure-Kotlin Expression Calculator (Zero DCL)
    // -------------------------------------------------------------------------

    /**
     * Normalizes double-escaped newline sequences (`\r\n`, `\n`) commonly emitted by LLMs in JSON tool arguments
     * into real line breaks outside quoted string literals so multi-line scripts split reliably on `\r?\n`.
     */
    fun normalizeCalculatorNewlines(rawScript: String): String {
        val trimmed = rawScript.trim()
        if (trimmed.startsWith("{")) return trimmed
        val sb = StringBuilder(trimmed.length)
        var inSingleQuote = false
        var inDoubleQuote = false
        var i = 0
        while (i < trimmed.length) {
            val c = trimmed[i]
            if (!inSingleQuote && !inDoubleQuote && c == '\\') {
                if (i + 3 < trimmed.length &&
                    trimmed[i + 1] == 'r' &&
                    trimmed[i + 2] == '\\' &&
                    trimmed[i + 3] == 'n'
                ) {
                    sb.append('\n')
                    i += 4
                    continue
                }
                if (i + 1 < trimmed.length && (trimmed[i + 1] == 'n' || trimmed[i + 1] == 'r')) {
                    sb.append('\n')
                    i += 2
                    continue
                }
            }
            if (c == '"' && !inSingleQuote && (i == 0 || trimmed[i - 1] != '\\')) {
                inDoubleQuote = !inDoubleQuote
            } else if (c == '\'' && !inDoubleQuote && (i == 0 || trimmed[i - 1] != '\\')) {
                inSingleQuote = !inSingleQuote
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    fun parseCalculatorFormulas(rawScript: String): List<Pair<String, String>> {
        val trimmed = normalizeCalculatorNewlines(rawScript).trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null) {
                val out = mutableListOf<Pair<String, String>>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    val v = obj.optString(k, "").trim()
                    if (k.isNotBlank() && v.isNotBlank()) out.add(k to v)
                }
                return out
            }
        }

        val lines = trimmed.split(Regex("\\r?\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
        return lines.mapIndexed { idx, line ->
            val eqIdx = line.indexOf('=')
            if (eqIdx > 0) {
                val lhs = line.substring(0, eqIdx).trim()
                val rhs = line.substring(eqIdx + 1).trim()
                lhs to rhs
            } else {
                val key = if (lines.size == 1) "result" else "step_${idx + 1}"
                key to line
            }
        }.filter { it.first.isNotBlank() && it.second.isNotBlank() }
    }

    private val RESERVED_CALC_KEYS = setOf("status", "tool", "results", "result", "error", "formula")

    private fun parseQuotedStringLiteralOrNull(expr: String): String? {
        val t = expr.trim()
        if (t.length >= 2 && ((t.startsWith("\"") && t.endsWith("\"")) || (t.startsWith("'") && t.endsWith("'")))) {
            val quote = t.first()
            val inner = t.substring(1, t.length - 1)
            // Make sure there is no unescaped matching quote inside (e.g. `"a" + "b"`)
            var idx = 0
            while (idx < inner.length) {
                if (inner[idx] == '\\') {
                    idx += 2
                    continue
                }
                if (inner[idx] == quote) return null
                idx++
            }
            return inner
                .replace("\\\"", "\"")
                .replace("\\'", "'")
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\\\", "\\")
        }
        return null
    }

    fun executeExprCalculator(
        toolName: String,
        script: String,
        argsJson: String
    ): String {
        val formulas = parseCalculatorFormulas(script)
        if (formulas.isEmpty()) {
            return JSONObject().apply {
                put("status", "error")
                put("error", "No formulas defined in EXPR_CALCULATOR '$toolName'.")
            }.toString(2)
        }

        val vars = linkedMapOf<String, Double>(
            "pi" to Math.PI,
            "e" to Math.E
        )
        val argsObj = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        val argKeys = argsObj.keys()
        while (argKeys.hasNext()) {
            val k = argKeys.next()
            val v = argsObj.opt(k)
            val num = when (v) {
                is Number -> v.toDouble()
                is String -> v.trim().toDoubleOrNull()
                is Boolean -> if (v) 1.0 else 0.0
                else -> null
            }
            if (num != null) {
                vars[k.trim().lowercase(Locale.US)] = num
            }
        }

        val resultsObj = JSONObject()
        val namedValues = linkedMapOf<String, Any>()
        var lastNumericValue: Double? = null
        var lastAnyValue: Any? = null

        for ((name, rawExpr) in formulas) {
            val substituted = LlmToolEngine.substituteTemplatePlaceholders(rawExpr, argsJson).trim()
            val quotedLiteral = parseQuotedStringLiteralOrNull(substituted)
            if (quotedLiteral != null) {
                resultsObj.put(name, quotedLiteral)
                namedValues[name] = quotedLiteral
                lastAnyValue = quotedLiteral
                continue
            }

            val value = runCatching { evaluateRichExpression(substituted, vars) }
                .getOrElse { err ->
                    return JSONObject().apply {
                        put("status", "error")
                        put("tool", toolName)
                        put("formula", "$name = $rawExpr")
                        put("error", err.message ?: "Expression evaluation failed")
                    }.toString(2)
                }
            vars[name.lowercase(Locale.US)] = value
            lastNumericValue = value
            val formatted: Any = if (value.isFinite()) {
                val asLong = value.roundToLong()
                if (abs(value - asLong.toDouble()) < 1e-9 && abs(value) < 1e15) asLong else value
            } else {
                value.toString()
            }
            resultsObj.put(name, formatted)
            namedValues[name] = formatted
            lastAnyValue = formatted
        }

        return JSONObject().apply {
            put("status", "success")
            put("tool", toolName)
            put("results", resultsObj)
            for ((k, v) in namedValues) {
                if (k.lowercase(Locale.US) !in RESERVED_CALC_KEYS) {
                    put(k, v)
                }
            }
            val explicitResult = namedValues["result"]
            when {
                explicitResult != null -> put("result", explicitResult)
                lastNumericValue != null && lastNumericValue.isFinite() -> {
                    val asLong = lastNumericValue.roundToLong()
                    if (abs(lastNumericValue - asLong.toDouble()) < 1e-9 && abs(lastNumericValue) < 1e15) {
                        put("result", asLong)
                    } else {
                        put("result", lastNumericValue)
                    }
                }
                lastAnyValue != null -> put("result", lastAnyValue)
            }
        }.toString(2)
    }

    /**
     * Pure-Kotlin recursive descent evaluator supporting `+ - * / % ^ ( )`, variables,
     * and safe math functions (`sqrt`, `abs`, `round`, `floor`, `ceil`, `min`, `max`, `pow`, `sin`, `cos`, `tan`, `log`, `ln`).
     */
    fun evaluateRichExpression(expression: String, variables: Map<String, Double> = emptyMap()): Double {
        return object {
            val src = expression.trim()
            var pos = -1
            var ch = -1

            fun nextChar() {
                ch = if (++pos < src.length) src[pos].code else -1
            }

            fun skipWhitespace() {
                while (ch == ' '.code || ch == '\t'.code || ch == '\n'.code || ch == '\r'.code) nextChar()
            }

            fun eat(target: Int): Boolean {
                skipWhitespace()
                if (ch == target) {
                    nextChar()
                    return true
                }
                return false
            }

            fun parse(): Double {
                nextChar()
                val v = parseAddSub()
                skipWhitespace()
                if (pos < src.length) {
                    throw IllegalArgumentException("Unexpected token '${src.substring(pos)}' in expression '$src'")
                }
                return v
            }

            fun parseAddSub(): Double {
                var x = parseMulDiv()
                while (true) {
                    when {
                        eat('+'.code) -> x += parseMulDiv()
                        eat('-'.code) -> x -= parseMulDiv()
                        else -> return x
                    }
                }
            }

            fun parseMulDiv(): Double {
                var x = parsePower()
                while (true) {
                    when {
                        eat('*'.code) -> x *= parsePower()
                        eat('/'.code) -> {
                            val d = parsePower()
                            if (d == 0.0) throw ArithmeticException("Division by zero")
                            x /= d
                        }
                        eat('%'.code) -> {
                            val d = parsePower()
                            if (d == 0.0) throw ArithmeticException("Modulo by zero")
                            x %= d
                        }
                        else -> return x
                    }
                }
            }

            fun parsePower(): Double {
                var x = parseUnary()
                if (eat('^'.code)) {
                    x = x.pow(parsePower())
                }
                return x
            }

            fun parseUnary(): Double {
                if (eat('+'.code)) return parseUnary()
                if (eat('-'.code)) return -parseUnary()
                return parsePrimary()
            }

            fun parsePrimary(): Double {
                skipWhitespace()
                if (eat('('.code)) {
                    val x = parseAddSub()
                    if (!eat(')'.code)) throw IllegalArgumentException("Missing closing ')' in '$src'")
                    return x
                }
                val startPos = pos
                if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                    while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                    return src.substring(startPos, pos).toDouble()
                }
                if ((ch in 'a'.code..'z'.code) || (ch in 'A'.code..'Z'.code) || ch == '_'.code) {
                    while ((ch in 'a'.code..'z'.code) || (ch in 'A'.code..'Z'.code) ||
                        (ch in '0'.code..'9'.code) || ch == '_'.code
                    ) {
                        nextChar()
                    }
                    val ident = src.substring(startPos, pos).lowercase(Locale.US)
                    if (eat('('.code)) {
                        val fnArgs = mutableListOf<Double>()
                        if (!eat(')'.code)) {
                            do {
                                fnArgs.add(parseAddSub())
                            } while (eat(','.code))
                            if (!eat(')'.code)) throw IllegalArgumentException("Missing ')' after $ident(...)")
                        }
                        return invokeMathFunction(ident, fnArgs)
                    }
                    return variables[ident]
                        ?: throw IllegalArgumentException("Unknown variable '$ident' in expression '$src'")
                }
                throw IllegalArgumentException("Unexpected character '${if (ch == -1) "EOF" else ch.toChar()}' in '$src'")
            }

            fun invokeMathFunction(name: String, args: List<Double>): Double = when (name) {
                "sqrt" -> sqrt(args.firstOrNull() ?: throw IllegalArgumentException("sqrt requires 1 arg"))
                "abs" -> abs(args.firstOrNull() ?: throw IllegalArgumentException("abs requires 1 arg"))
                "round" -> (args.firstOrNull() ?: throw IllegalArgumentException("round requires 1 arg")).roundToLong().toDouble()
                "floor" -> floor(args.firstOrNull() ?: throw IllegalArgumentException("floor requires 1 arg"))
                "ceil" -> ceil(args.firstOrNull() ?: throw IllegalArgumentException("ceil requires 1 arg"))
                "sin" -> sin(args.firstOrNull() ?: throw IllegalArgumentException("sin requires 1 arg"))
                "cos" -> cos(args.firstOrNull() ?: throw IllegalArgumentException("cos requires 1 arg"))
                "tan" -> tan(args.firstOrNull() ?: throw IllegalArgumentException("tan requires 1 arg"))
                "log" -> log10(args.firstOrNull() ?: throw IllegalArgumentException("log requires 1 arg"))
                "ln" -> ln(args.firstOrNull() ?: throw IllegalArgumentException("ln requires 1 arg"))
                "min" -> {
                    require(args.isNotEmpty()) { "min requires >= 1 arg" }
                    args.reduce { a, b -> min(a, b) }
                }
                "max" -> {
                    require(args.isNotEmpty()) { "max requires >= 1 arg" }
                    args.reduce { a, b -> max(a, b) }
                }
                "pow" -> {
                    require(args.size == 2) { "pow requires 2 args" }
                    args[0].pow(args[1])
                }
                else -> throw IllegalArgumentException("Unsupported function '$name'")
            }
        }.parse()
    }

    // -------------------------------------------------------------------------
    // Template Transform with Optional Regex Extract/Replace
    // -------------------------------------------------------------------------

    fun executeTemplateTransform(
        toolName: String,
        pluginSlug: String,
        templateOrSpec: String,
        argsJson: String,
        extraContext: Map<String, String>
    ): String {
        val trimmed = templateOrSpec.trim()
        val specObj = if (trimmed.startsWith("{")) runCatching { JSONObject(trimmed) }.getOrNull() else null
        var rendered = if (specObj != null && specObj.has("template")) {
            LlmToolEngine.substituteTemplatePlaceholders(
                template = specObj.optString("template", ""),
                argsJson = argsJson,
                extraContext = extraContext
            )
        } else {
            LlmToolEngine.substituteTemplatePlaceholders(
                template = templateOrSpec.ifBlank { "Executed $toolName with {{arguments_json}}" },
                argsJson = argsJson,
                extraContext = extraContext
            )
        }

        if (specObj != null) {
            val replacements = specObj.optJSONArray("replace")
            if (replacements != null) {
                for (i in 0 until replacements.length()) {
                    val rule = replacements.optJSONObject(i) ?: continue
                    val pat = rule.optString("pattern", "")
                    val rep = rule.optString("with", "")
                    if (pat.isNotEmpty()) {
                        runCatching { rendered = Regex(pat).replace(rendered, rep) }
                    }
                }
            }
            val regexExtract = specObj.optString("regex_extract", "").trim()
            if (regexExtract.isNotEmpty()) {
                val extracted = runCatching {
                    val m = Regex(regexExtract).find(rendered)
                    if (m == null) "" else if (m.groupValues.size > 1) m.groupValues[1] else m.value
                }.getOrDefault("")
                return JSONObject().apply {
                    put("status", "success")
                    put("tool", toolName)
                    if (pluginSlug.isNotBlank()) put("plugin", pluginSlug)
                    put("output", extracted)
                    put("matched", extracted.isNotEmpty())
                }.toString(2)
            }
        }

        return JSONObject().apply {
            put("status", "success")
            put("tool", toolName)
            if (pluginSlug.isNotBlank()) put("plugin", pluginSlug)
            put("output", rendered)
        }.toString(2)
    }

    private fun humanizeToolName(safeName: String): String =
        safeName.split('_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                }
            }
            .ifBlank { safeName }
}
