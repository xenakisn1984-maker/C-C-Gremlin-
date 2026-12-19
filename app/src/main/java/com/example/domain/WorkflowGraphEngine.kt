package com.example.domain

import com.example.data.remote.LoraStackItem
import com.example.data.remote.NodeDefinition
import com.example.data.remote.NodeInputSpec
import com.example.data.remote.ServerCapabilities
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

enum class SocketType(val label: String) {
    MODEL("MODEL"),
    CLIP("CLIP"),
    VAE("VAE"),
    CONDITIONING("CONDITIONING"),
    LATENT("LATENT"),
    IMAGE("IMAGE"),
    MASK("MASK"),
    ANY("ANY")
}

data class GraphLinkInput(
    val name: String,
    val sourceNodeId: String,
    val sourceOutputIndex: Int,
    val socketType: SocketType
)

data class GraphWidgetInput(
    val name: String,
    val value: String,
    val valueKind: WidgetKind
)

enum class WidgetKind {
    TEXT, INT, FLOAT, BOOLEAN
}

data class GraphNode(
    val id: String,
    val classType: String,
    val title: String,
    val x: Float,
    val y: Float,
    val widgetInputs: List<GraphWidgetInput>,
    val linkInputs: List<GraphLinkInput>,
    val outputs: List<SocketType>
)

data class GenerationParams(
    val positivePrompt: String = "",
    val negativePrompt: String = "",
    val modelName: String = "",
    val width: Int = 1024,
    val height: Int = 1024,
    val steps: Int = 24,
    val cfg: Float = 6.5f,
    val sampler: String = "dpmpp_2m",
    val scheduler: String = "karras",
    val seed: Long = 428190531L,
    val moss: Boolean = false,
    val denoise: Float = 1.0f,
    val batchSize: Int = 1,
    val frameCount: Int = 49,
    val fps: Int = 16,
    val clipName: String = "",
    val clipType: String = "",
    val vaeName: String = "",
    val weightDtype: String = ""
)

object WorkflowGraphEngine {

    fun inferOutputs(classType: String): List<SocketType> {
        return when {
            classType.contains("CheckpointLoader", true) ||
                classType.contains("MossCheckpointLoader", true) ||
                classType.equals("MOSSLoader", true) -> listOf(SocketType.MODEL, SocketType.CLIP, SocketType.VAE)
            classType.contains("UNETLoader", true) ||
                classType.contains("UnetLoaderGGUF", true) ||
                classType.contains("DiffusionModelLoader", true) ||
                classType.contains("MossDiffusionLoader", true) -> listOf(SocketType.MODEL)
            classType.contains("CLIPLoader", true) -> listOf(SocketType.CLIP)
            classType.contains("VAELoader", true) -> listOf(SocketType.VAE)
            classType.contains("LoraLoader", true) -> listOf(SocketType.MODEL, SocketType.CLIP)
            classType.contains("CLIPTextEncode", true) -> listOf(SocketType.CONDITIONING)
            classType.contains("Empty", true) && classType.contains("Latent", true) -> listOf(SocketType.LATENT)
            classType.contains("VAEEncode", true) -> listOf(SocketType.LATENT)
            classType.contains("KSampler", true) -> listOf(SocketType.LATENT)
            classType.contains("VAEDecode", true) -> listOf(SocketType.IMAGE)
            classType.contains("LoadImage", true) -> listOf(SocketType.IMAGE, SocketType.MASK)
            classType.contains("LTXVImgToVideo", true) -> listOf(SocketType.CONDITIONING, SocketType.CONDITIONING, SocketType.LATENT)
            else -> listOf(SocketType.ANY)
        }
    }

    fun inferSocketType(inputName: String): SocketType {
        return when {
            inputName.contains("model", true) -> SocketType.MODEL
            inputName.contains("clip", true) -> SocketType.CLIP
            inputName.contains("vae", true) -> SocketType.VAE
            inputName.contains("positive", true) || inputName.contains("negative", true) || inputName.contains("conditioning", true) -> SocketType.CONDITIONING
            inputName.contains("latent", true) || inputName.contains("samples", true) -> SocketType.LATENT
            inputName.contains("mask", true) -> SocketType.MASK
            inputName.contains("image", true) || inputName.contains("pixels", true) -> SocketType.IMAGE
            else -> SocketType.ANY
        }
    }

    fun parseGraph(workflowJson: String): List<GraphNode> {
        val root = runCatching { JSONObject(workflowJson) }.getOrNull() ?: return emptyList()
        val rawNodes = mutableListOf<GraphNode>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val obj = root.optJSONObject(id) ?: continue
            val classType = obj.optString("class_type", "").takeIf { it.isNotBlank() } ?: continue
            val title = obj.optJSONObject("_meta")?.optString("title")?.takeIf { it.isNotBlank() } ?: classType
            val inputsObj = obj.optJSONObject("inputs") ?: JSONObject()
            val widgets = mutableListOf<GraphWidgetInput>()
            val links = mutableListOf<GraphLinkInput>()

            val inKeys = inputsObj.keys()
            while (inKeys.hasNext()) {
                val inName = inKeys.next()
                val rawVal = inputsObj.opt(inName)
                if (rawVal is JSONArray && rawVal.length() >= 2) {
                    val srcNode = rawVal.opt(0)?.toString().orEmpty()
                    val srcSlot = rawVal.optInt(1, 0)
                    links.add(
                        GraphLinkInput(
                            name = inName,
                            sourceNodeId = srcNode,
                            sourceOutputIndex = srcSlot,
                            socketType = inferSocketType(inName)
                        )
                    )
                } else {
                    val kind = when (rawVal) {
                        is Boolean -> WidgetKind.BOOLEAN
                        is Int, is Long -> WidgetKind.INT
                        is Double, is Float -> WidgetKind.FLOAT
                        else -> WidgetKind.TEXT
                    }
                    widgets.add(
                        GraphWidgetInput(
                            name = inName,
                            value = rawVal?.toString().orEmpty(),
                            valueKind = kind
                        )
                    )
                }
            }
            rawNodes.add(
                GraphNode(
                    id = id,
                    classType = classType,
                    title = title,
                    x = 0f,
                    y = 0f,
                    widgetInputs = widgets,
                    linkInputs = links,
                    outputs = inferOutputs(classType)
                )
            )
        }

        if (rawNodes.isEmpty()) return emptyList()

        // Topological column layout for readable node graph spacing
        val depthMap = mutableMapOf<String, Int>()
        val byId = rawNodes.associateBy { it.id }

        fun computeDepth(nodeId: String, visited: Set<String> = emptySet()): Int {
            depthMap[nodeId]?.let { return it }
            if (nodeId in visited) return 0
            val node = byId[nodeId] ?: return 0
            val d = if (node.linkInputs.isEmpty()) {
                0
            } else {
                node.linkInputs.maxOf { link -> computeDepth(link.sourceNodeId, visited + nodeId) + 1 }
            }
            depthMap[nodeId] = d
            return d
        }

        rawNodes.forEach { computeDepth(it.id) }
        val groupedByCol = rawNodes.groupBy { depthMap[it.id] ?: 0 }
        val positioned = mutableListOf<GraphNode>()
        groupedByCol.toSortedMap().forEach { (col, nodesInCol) ->
            nodesInCol.sortedBy { it.id.toIntOrNull() ?: 999 }.forEachIndexed { rowIdx, node ->
                positioned.add(
                    node.copy(
                        x = 48f + col * 310f,
                        y = 48f + rowIdx * 235f
                    )
                )
            }
        }
        return positioned
    }

    fun serializeGraph(nodes: List<GraphNode>): String {
        val root = JSONObject()
        nodes.forEach { node ->
            val inputs = JSONObject()
            node.widgetInputs.forEach { w ->
                when (w.valueKind) {
                    WidgetKind.BOOLEAN -> inputs.put(w.name, w.value.toBooleanStrictOrNull() ?: false)
                    WidgetKind.INT -> inputs.put(w.name, w.value.toLongOrNull() ?: 0L)
                    WidgetKind.FLOAT -> inputs.put(w.name, w.value.toDoubleOrNull() ?: 0.0)
                    WidgetKind.TEXT -> inputs.put(w.name, w.value)
                }
            }
            node.linkInputs.forEach { l ->
                inputs.put(l.name, JSONArray().put(l.sourceNodeId).put(l.sourceOutputIndex))
            }
            val nodeObj = JSONObject()
                .put("class_type", node.classType)
                .put("_meta", JSONObject().put("title", node.title))
                .put("inputs", inputs)
            root.put(node.id, nodeObj)
        }
        return root.toString(2)
    }

    /**
     * Resolves the upstream CLIPTextEncode node ID even if KSampler points to an intermediate
     * conditioning node such as LTXVImgToVideo or ConditioningCombine.
     */
    private fun resolveClipTextNodeId(
        root: JSONObject,
        startNodeId: String,
        branchKey: String,
        visited: Set<String> = emptySet()
    ): String {
        if (startNodeId.isBlank() || startNodeId in visited) return ""
        val obj = root.optJSONObject(startNodeId) ?: return ""
        val type = obj.optString("class_type")
        if (type.contains("CLIPTextEncode", true)) return startNodeId
        val inputs = obj.optJSONObject("inputs") ?: return ""
        val nextId = inputs.optJSONArray(branchKey)?.opt(0)?.toString()
            ?: inputs.optJSONArray("conditioning")?.opt(0)?.toString()
            ?: ""
        return if (nextId.isNotBlank()) {
            resolveClipTextNodeId(root, nextId, branchKey, visited + startNodeId)
        } else {
            ""
        }
    }

    fun extractParams(workflowJson: String): GenerationParams {
        val root = runCatching { JSONObject(workflowJson) }.getOrNull() ?: return GenerationParams()
        var positive = ""
        var negative = ""
        var model = ""
        var width = 1024
        var height = 1024
        var steps = 24
        var cfg = 6.5f
        var sampler = "euler"
        var scheduler = "normal"
        var seed = 428190531L
        var denoise = 1.0f
        var batchSize = 1
        var frames = 49
        var fps = 16
        var clipName = ""
        var clipType = ""
        var vaeName = ""
        var weightDtype = ""

        var rawPositiveId = ""
        var rawNegativeId = ""

        val keys = root.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val obj = root.optJSONObject(id) ?: continue
            val type = obj.optString("class_type")
            val inputs = obj.optJSONObject("inputs") ?: continue

            when {
                type.contains("KSampler", true) -> {
                    steps = inputs.optInt("steps", steps)
                    cfg = inputs.optDouble("cfg", cfg.toDouble()).toFloat()
                    sampler = inputs.optString("sampler_name", sampler)
                    scheduler = inputs.optString("scheduler", scheduler)
                    seed = inputs.optLong("seed", seed)
                    denoise = inputs.optDouble("denoise", denoise.toDouble()).toFloat()
                    rawPositiveId = inputs.optJSONArray("positive")?.opt(0)?.toString().orEmpty()
                    rawNegativeId = inputs.optJSONArray("negative")?.opt(0)?.toString().orEmpty()
                }
                type.contains("CheckpointLoader", true) ||
                    type.contains("MossCheckpointLoader", true) ||
                    type.equals("MOSSLoader", true) -> {
                    model = inputs.optString("ckpt_name")
                        .ifBlank { inputs.optString("moss_ckpt") }
                        .ifBlank { model }
                }
                type.contains("UNETLoader", true) ||
                    type.contains("UnetLoaderGGUF", true) ||
                    type.contains("DiffusionModelLoader", true) ||
                    type.contains("MossDiffusionLoader", true) -> {
                    model = inputs.optString("unet_name")
                        .ifBlank { inputs.optString("model_name") }
                        .ifBlank { model }
                    weightDtype = inputs.optString("weight_dtype").ifBlank { weightDtype }
                }
                type.contains("CLIPLoader", true) -> {
                    clipName = inputs.optString("clip_name")
                        .ifBlank { inputs.optString("clip_name1") }
                        .ifBlank { clipName }
                    clipType = inputs.optString("type").ifBlank { clipType }
                }
                type.contains("VAELoader", true) -> {
                    vaeName = inputs.optString("vae_name").ifBlank { vaeName }
                }
                type.contains("Empty", true) && type.contains("Latent", true) -> {
                    width = inputs.optInt("width", width)
                    height = inputs.optInt("height", height)
                    batchSize = inputs.optInt("batch_size", batchSize)
                    if (inputs.has("length")) frames = inputs.optInt("length", frames)
                }
                type.contains("LTXVImgToVideo", true) -> {
                    width = inputs.optInt("width", width)
                    height = inputs.optInt("height", height)
                    frames = inputs.optInt("length", frames)
                }
                type.contains("SaveAnimated", true) -> {
                    fps = inputs.optDouble("fps", fps.toDouble()).toInt()
                }
            }
        }

        val resolvedPosId = resolveClipTextNodeId(root, rawPositiveId, "positive")
        val resolvedNegId = resolveClipTextNodeId(root, rawNegativeId, "negative")

        val clipNodes = mutableListOf<Pair<String, JSONObject>>()
        val keys2 = root.keys()
        while (keys2.hasNext()) {
            val id = keys2.next()
            val obj = root.optJSONObject(id) ?: continue
            if (obj.optString("class_type").contains("CLIPTextEncode", true)) {
                clipNodes.add(id to obj)
            }
        }
        clipNodes.forEach { (id, obj) ->
            val title = obj.optJSONObject("_meta")?.optString("title").orEmpty()
            val txt = obj.optJSONObject("inputs")?.optString("text").orEmpty()
            when {
                id == resolvedPosId -> positive = txt
                id == resolvedNegId -> negative = txt
                title.contains("negative", true) && negative.isBlank() -> negative = txt
                !title.contains("negative", true) && positive.isBlank() -> positive = txt
            }
        }
        if (positive.isBlank() && clipNodes.isNotEmpty()) {
            positive = clipNodes.first().second.optJSONObject("inputs")?.optString("text").orEmpty()
        }
        if (negative.isBlank() && clipNodes.size > 1) {
            negative = clipNodes[1].second.optJSONObject("inputs")?.optString("text").orEmpty()
        }

        val detectedMoss = model.contains("moss", ignoreCase = true) ||
            root.keys().asSequence().any { id ->
                root.optJSONObject(id)?.optString("class_type")?.contains("Moss", ignoreCase = true) == true
            }

        return GenerationParams(
            positivePrompt = positive,
            negativePrompt = negative,
            modelName = model,
            width = width,
            height = height,
            steps = steps,
            cfg = cfg,
            sampler = sampler,
            scheduler = scheduler,
            seed = seed,
            moss = detectedMoss,
            denoise = denoise,
            batchSize = batchSize,
            frameCount = frames,
            fps = fps,
            clipName = clipName,
            clipType = clipType,
            vaeName = vaeName,
            weightDtype = weightDtype
        )
    }

    private fun isCheckpointLoaderClass(type: String): Boolean =
        type.contains("CheckpointLoader", true) ||
            type.contains("MossCheckpointLoader", true) ||
            type.equals("MOSSLoader", true)

    private fun isUnetLoaderClass(type: String): Boolean =
        type.contains("UNETLoader", true) ||
            type.contains("UnetLoaderGGUF", true) ||
            type.contains("DiffusionModelLoader", true) ||
            type.contains("MossDiffusionLoader", true)

    private fun rewriteNodeLinks(
        root: JSONObject,
        matcher: (sourceId: String, sourceSlot: Int) -> Pair<String, Int>?
    ) {
        val allIds = root.keys().asSequence().toList()
        allIds.forEach { nodeId ->
            val inputs = root.optJSONObject(nodeId)?.optJSONObject("inputs") ?: return@forEach
            val inputKeys = inputs.keys().asSequence().toList()
            inputKeys.forEach { key ->
                val arr = inputs.optJSONArray(key) ?: return@forEach
                if (arr.length() >= 2) {
                    val srcId = arr.opt(0)?.toString().orEmpty()
                    val srcSlot = arr.optInt(1, 0)
                    val replacement = matcher(srcId, srcSlot)
                    if (replacement != null) {
                        inputs.put(key, JSONArray().put(replacement.first).put(replacement.second))
                    }
                }
            }
        }
    }

    /**
     * Adapts ANY ComfyUI API workflow graph to match the selected checkpoint or diffusion model's
     * true server-side loader architecture (e.g. seamlessly converting SDXL `CheckpointLoaderSimple`
     * to `UNETLoader`/`UnetLoaderGGUF` + `CLIPLoader`/`DualCLIPLoader` + `VAELoader` for Anima,
     * MOSS-Image, Flux, or GGUF diffusion models — and converting split UNET pipelines back to
     * `CheckpointLoaderSimple` when an AIO/SDXL/Pony/SD1.5 checkpoint is chosen).
     *
     * Preserves prompts, Img2Img, Inpaint, and up to 5 LoRA adapters, and clamps samplers/schedulers
     * against live [capabilities] so `POST /prompt` never fails with `Value not in list`.
     */
    fun adaptWorkflowForCheckpoint(
        baseWorkflowJson: String,
        params: GenerationParams,
        loras: List<LoraStackItem>,
        capabilities: ServerCapabilities = ServerCapabilities(),
        uploadedSourceImageName: String? = null,
        uploadedMaskImageName: String? = null
    ): Pair<String, ModelCompatibilityResolution> {
        val resolution = CheckpointIntelligenceEngine.resolveModelCompatibility(
            modelName = params.modelName,
            capabilities = capabilities,
            params = params
        )
        val root = runCatching { JSONObject(baseWorkflowJson) }.getOrNull()
            ?: return baseWorkflowJson to resolution

        val existingIds = root.keys().asSequence().toList()
        val checkpointIds = existingIds.filter { id ->
            isCheckpointLoaderClass(root.optJSONObject(id)?.optString("class_type").orEmpty())
        }
        val unetIds = existingIds.filter { id ->
            isUnetLoaderClass(root.optJSONObject(id)?.optString("class_type").orEmpty())
        }
        val clipLoaderIds = existingIds.filter { id ->
            root.optJSONObject(id)?.optString("class_type").orEmpty().contains("CLIPLoader", true)
        }
        val vaeLoaderIds = existingIds.filter { id ->
            root.optJSONObject(id)?.optString("class_type").orEmpty().contains("VAELoader", true)
        }

        fun buildClipLoaderObject(): JSONObject {
            val clipInputs = JSONObject()
            if (resolution.usesDualClip) {
                clipInputs.put("clip_name1", resolution.clipName)
                clipInputs.put("clip_name2", resolution.clipName2.ifBlank { "clip_l.safetensors" })
                clipInputs.put("type", resolution.clipType)
            } else {
                clipInputs.put("clip_name", resolution.clipName)
                clipInputs.put("type", resolution.clipType)
            }
            return JSONObject()
                .put("class_type", resolution.clipLoaderNodeClass)
                .put("_meta", JSONObject().put("title", "Load CLIP (${resolution.descriptor.family.badge})"))
                .put("inputs", clipInputs)
        }

        fun buildUnetLoaderObject(modelFile: String): JSONObject {
            val unetInputs = JSONObject().put("unet_name", modelFile)
            if (resolution.strategy == ResolvedLoaderStrategy.UNET_SPLIT) {
                unetInputs.put("weight_dtype", resolution.weightDtype)
            }
            return JSONObject()
                .put("class_type", resolution.unetLoaderNodeClass)
                .put("_meta", JSONObject().put("title", "Load Diffusion Model (${resolution.descriptor.family.badge})"))
                .put("inputs", unetInputs)
        }

        fun buildVaeLoaderObject(): JSONObject {
            return JSONObject()
                .put("class_type", "VAELoader")
                .put("_meta", JSONObject().put("title", "Load VAE (${resolution.descriptor.family.badge})"))
                .put("inputs", JSONObject().put("vae_name", resolution.vaeName))
        }

        val targetModel = params.modelName.trim().ifBlank { resolution.descriptor.fileName }

        if (resolution.usesSplitComponents) {
            if (checkpointIds.isNotEmpty() && unetIds.isEmpty()) {
                // Convert CheckpointLoaderSimple -> UNETLoader/UnetLoaderGGUF + CLIPLoader + VAELoader
                val primaryCkptId = checkpointIds.first()
                var nextNumericId = max(300, (existingIds.mapNotNull { it.toIntOrNull() }.maxOrNull() ?: 50) + 1)
                val newClipId = if (clipLoaderIds.isNotEmpty()) {
                    clipLoaderIds.first()
                } else {
                    (nextNumericId++).toString()
                }
                val newVaeId = if (vaeLoaderIds.isNotEmpty()) {
                    vaeLoaderIds.first()
                } else {
                    (nextNumericId++).toString()
                }

                root.put(primaryCkptId, buildUnetLoaderObject(targetModel))
                root.put(newClipId, buildClipLoaderObject())
                root.put(newVaeId, buildVaeLoaderObject())

                // Rewire slot 1 (CLIP) -> newClipId:0 and slot 2 (VAE) -> newVaeId:0
                rewriteNodeLinks(root) { srcId, srcSlot ->
                    if (srcId == primaryCkptId) {
                        when (srcSlot) {
                            1 -> newClipId to 0
                            2 -> newVaeId to 0
                            else -> null
                        }
                    } else {
                        null
                    }
                }
            } else if (unetIds.isNotEmpty()) {
                // Workflow already uses a UNET loader — synchronize its node class, CLIP, and VAE
                val primaryUnetId = unetIds.first()
                root.put(primaryUnetId, buildUnetLoaderObject(targetModel))
                if (clipLoaderIds.isNotEmpty()) {
                    root.put(clipLoaderIds.first(), buildClipLoaderObject())
                }
                if (vaeLoaderIds.isNotEmpty()) {
                    root.put(vaeLoaderIds.first(), buildVaeLoaderObject())
                }
            }
        } else {
            // CheckpointLoaderSimple (or custom MossCheckpointLoader if explicitly selected)
            if (unetIds.isNotEmpty() && checkpointIds.isEmpty()) {
                val primaryUnetId = unetIds.first()
                val ckptNode = JSONObject()
                    .put("class_type", resolution.unetLoaderNodeClass)
                    .put("_meta", JSONObject().put("title", "Load Checkpoint"))
                    .put("inputs", JSONObject().put("ckpt_name", targetModel))
                root.put(primaryUnetId, ckptNode)

                val clipIdSet = clipLoaderIds.toSet()
                val vaeIdSet = vaeLoaderIds.toSet()
                rewriteNodeLinks(root) { srcId, _ ->
                    when {
                        srcId in clipIdSet -> primaryUnetId to 1
                        srcId in vaeIdSet -> primaryUnetId to 2
                        else -> null
                    }
                }
                clipLoaderIds.forEach { root.remove(it) }
                vaeLoaderIds.forEach { root.remove(it) }
            }
        }

        // Align image Empty*LatentImage node class (skip video latents that carry a `length` field)
        root.keys().asSequence().toList().forEach { id ->
            val obj = root.optJSONObject(id) ?: return@forEach
            val type = obj.optString("class_type")
            val inputs = obj.optJSONObject("inputs") ?: return@forEach
            if ((type == "EmptyLatentImage" || type == "EmptySD3LatentImage") && !inputs.has("length")) {
                obj.put("class_type", resolution.latentNodeClass)
            }
        }

        val adaptedParams = params.copy(
            modelName = targetModel,
            sampler = resolution.resolvedSampler,
            scheduler = resolution.resolvedScheduler,
            clipName = if (resolution.usesSplitComponents) resolution.clipName else params.clipName,
            clipType = if (resolution.usesSplitComponents) resolution.clipType else params.clipType,
            vaeName = if (resolution.usesSplitComponents) resolution.vaeName else params.vaeName,
            weightDtype = if (resolution.usesSplitComponents) resolution.weightDtype else params.weightDtype
        )

        val finalJson = applyParamsAndLoras(
            baseWorkflowJson = root.toString(2),
            params = adaptedParams,
            loras = loras,
            uploadedSourceImageName = uploadedSourceImageName,
            uploadedMaskImageName = uploadedMaskImageName
        )
        return finalJson to resolution
    }

    fun applyParamsAndLoras(
        baseWorkflowJson: String,
        params: GenerationParams,
        loras: List<LoraStackItem>,
        uploadedSourceImageName: String? = null,
        uploadedMaskImageName: String? = null
    ): String {
        val root = runCatching { JSONObject(baseWorkflowJson) }.getOrElse { return baseWorkflowJson }

        var ksamplerId = ""
        var rawPosId = ""
        var rawNegId = ""
        var modelSourceLink: JSONArray? = null
        var clipSourceLink: JSONArray? = null
        var vaeSourceLink: JSONArray? = null
        var loadImageCount = 0

        val keys = root.keys().asSequence().toList()
        keys.forEach { id ->
            val obj = root.optJSONObject(id) ?: return@forEach
            val type = obj.optString("class_type")
            val title = obj.optJSONObject("_meta")?.optString("title").orEmpty()
            val inputs = obj.optJSONObject("inputs") ?: return@forEach

            when {
                type.contains("KSampler", true) -> {
                    ksamplerId = id
                    inputs.put("seed", params.seed)
                    inputs.put("steps", params.steps)
                    inputs.put("cfg", params.cfg.toDouble())
                    inputs.put("sampler_name", params.sampler)
                    inputs.put("scheduler", params.scheduler)
                    inputs.put("denoise", params.denoise.toDouble())
                    rawPosId = inputs.optJSONArray("positive")?.opt(0)?.toString().orEmpty()
                    rawNegId = inputs.optJSONArray("negative")?.opt(0)?.toString().orEmpty()
                    modelSourceLink = inputs.optJSONArray("model")
                }
                type.contains("CheckpointLoader", true) ||
                    type.contains("MossCheckpointLoader", true) ||
                    type.equals("MOSSLoader", true) -> {
                    if (params.modelName.isNotBlank()) {
                        if (inputs.has("moss_ckpt") && !inputs.has("ckpt_name")) {
                            inputs.put("moss_ckpt", params.modelName)
                        } else {
                            inputs.put("ckpt_name", params.modelName)
                        }
                    }
                    if (clipSourceLink == null) clipSourceLink = JSONArray().put(id).put(1)
                    if (vaeSourceLink == null) vaeSourceLink = JSONArray().put(id).put(2)
                }
                type.contains("UNETLoader", true) ||
                    type.contains("UnetLoaderGGUF", true) ||
                    type.contains("DiffusionModelLoader", true) ||
                    type.contains("MossDiffusionLoader", true) -> {
                    if (params.modelName.isNotBlank()) {
                        inputs.put("unet_name", params.modelName)
                    }
                    if (params.weightDtype.isNotBlank() && !type.contains("GGUF", true) && inputs.has("weight_dtype")) {
                        inputs.put("weight_dtype", params.weightDtype)
                    }
                }
                type.contains("CLIPLoader", true) -> {
                    if (params.clipName.isNotBlank()) {
                        if (inputs.has("clip_name")) {
                            inputs.put("clip_name", params.clipName)
                        } else if (inputs.has("clip_name1")) {
                            inputs.put("clip_name1", params.clipName)
                        }
                    }
                    if (params.clipType.isNotBlank() && inputs.has("type")) {
                        inputs.put("type", params.clipType)
                    }
                    clipSourceLink = JSONArray().put(id).put(0)
                }
                type.contains("VAELoader", true) -> {
                    if (params.vaeName.isNotBlank() && inputs.has("vae_name")) {
                        inputs.put("vae_name", params.vaeName)
                    }
                    vaeSourceLink = JSONArray().put(id).put(0)
                }
                type.contains("Empty", true) && type.contains("Latent", true) -> {
                    inputs.put("width", params.width)
                    inputs.put("height", params.height)
                    inputs.put("batch_size", params.batchSize)
                    if (inputs.has("length")) inputs.put("length", params.frameCount)
                }
                type.contains("LTXVImgToVideo", true) -> {
                    inputs.put("width", params.width)
                    inputs.put("height", params.height)
                    inputs.put("length", params.frameCount)
                }
                type.contains("SaveAnimated", true) -> {
                    inputs.put("fps", params.fps.toDouble())
                }
                type.contains("LoadImage", true) -> {
                    if (title.contains("mask", true) && !uploadedMaskImageName.isNullOrBlank()) {
                        inputs.put("image", uploadedMaskImageName)
                    } else if (!uploadedSourceImageName.isNullOrBlank() && loadImageCount == 0) {
                        inputs.put("image", uploadedSourceImageName)
                    } else if (!uploadedMaskImageName.isNullOrBlank() && loadImageCount == 1) {
                        inputs.put("image", uploadedMaskImageName)
                    }
                    loadImageCount++
                }
            }
        }

        val resolvedPosId = resolveClipTextNodeId(root, rawPosId, "positive")
        val resolvedNegId = resolveClipTextNodeId(root, rawNegId, "negative")

        // Apply prompt texts to resolved CLIPTextEncode nodes
        keys.forEach { id ->
            val obj = root.optJSONObject(id) ?: return@forEach
            if (!obj.optString("class_type").contains("CLIPTextEncode", true)) return@forEach
            val title = obj.optJSONObject("_meta")?.optString("title").orEmpty()
            val inputs = obj.optJSONObject("inputs") ?: return@forEach
            when {
                id == resolvedPosId -> inputs.put("text", params.positivePrompt)
                id == resolvedNegId -> inputs.put("text", params.negativePrompt)
                resolvedPosId.isBlank() && !title.contains("negative", true) -> inputs.put("text", params.positivePrompt)
                resolvedNegId.isBlank() && title.contains("negative", true) -> inputs.put("text", params.negativePrompt)
            }
        }

        // Fallback: if no loader emitted vaeSourceLink, borrow the `vae` link from VAEDecode
        if (vaeSourceLink == null) {
            keys.forEach { id ->
                if (vaeSourceLink != null) return@forEach
                val obj = root.optJSONObject(id) ?: return@forEach
                if (obj.optString("class_type").contains("VAEDecode", true)) {
                    vaeSourceLink = obj.optJSONObject("inputs")?.optJSONArray("vae")
                }
            }
        }

        // Dynamic Img2Img injection if an init image is provided on a Txt2Img workflow
        if (!uploadedSourceImageName.isNullOrBlank() && loadImageCount == 0 && ksamplerId.isNotBlank() && vaeSourceLink != null) {
            val ksamplerInputs = root.optJSONObject(ksamplerId)?.optJSONObject("inputs")
            val oldLatentId = ksamplerInputs?.optJSONArray("latent_image")?.opt(0)?.toString().orEmpty()
            if (oldLatentId.isNotBlank()) {
                val oldLatentObj = root.optJSONObject(oldLatentId)
                val oldLatentType = oldLatentObj?.optString("class_type").orEmpty()
                val oldLatentInputs = oldLatentObj?.optJSONObject("inputs")
                if (oldLatentType.contains("Empty", true) &&
                    oldLatentType.contains("Latent", true) &&
                    oldLatentInputs?.has("length") != true
                ) {
                    root.remove(oldLatentId)
                }
            }

            val nextBaseId = max(200, (root.keys().asSequence().mapNotNull { it.toIntOrNull() }.maxOrNull() ?: 50) + 10)
            val loadImgId = nextBaseId.toString()
            val vaeEncodeId = (nextBaseId + 1).toString()
            root.put(
                loadImgId,
                JSONObject()
                    .put("class_type", "LoadImage")
                    .put("_meta", JSONObject().put("title", "Load Source Image"))
                    .put("inputs", JSONObject().put("image", uploadedSourceImageName).put("upload", "image"))
            )
            root.put(
                vaeEncodeId,
                JSONObject()
                    .put("class_type", "VAEEncode")
                    .put("_meta", JSONObject().put("title", "VAE Encode (Img2Img)"))
                    .put(
                        "inputs",
                        JSONObject()
                            .put("pixels", JSONArray().put(loadImgId).put(0))
                            .put("vae", vaeSourceLink)
                    )
            )
            val finalLatentRef = if (params.batchSize > 1) {
                val repeatId = (nextBaseId + 2).toString()
                root.put(
                    repeatId,
                    JSONObject()
                        .put("class_type", "RepeatLatentBatch")
                        .put("_meta", JSONObject().put("title", "Repeat Latent Batch"))
                        .put(
                            "inputs",
                            JSONObject()
                                .put("samples", JSONArray().put(vaeEncodeId).put(0))
                                .put("amount", params.batchSize)
                        )
                )
                JSONArray().put(repeatId).put(0)
            } else {
                JSONArray().put(vaeEncodeId).put(0)
            }
            ksamplerInputs?.put("latent_image", finalLatentRef)
        } else if (loadImageCount > 0 && ksamplerId.isNotBlank() && params.batchSize > 1) {
            // Update existing RepeatLatentBatch or inject one after VAEEncode when batch_size > 1 on an Img2Img template
            val existingRepeatId = root.keys().asSequence().firstOrNull { id ->
                root.optJSONObject(id)?.optString("class_type").equals("RepeatLatentBatch", ignoreCase = true)
            }
            if (existingRepeatId != null) {
                root.optJSONObject(existingRepeatId)?.optJSONObject("inputs")?.put("amount", params.batchSize)
            } else {
                val ksamplerInputs = root.optJSONObject(ksamplerId)?.optJSONObject("inputs")
                val latentRef = ksamplerInputs?.optJSONArray("latent_image")
                val latentSrcId = latentRef?.opt(0)?.toString().orEmpty()
                val latentSrcType = root.optJSONObject(latentSrcId)?.optString("class_type").orEmpty()
                if (latentRef != null && latentSrcType.contains("VAEEncode", true)) {
                    val repeatId = max(210, (root.keys().asSequence().mapNotNull { it.toIntOrNull() }.maxOrNull() ?: 50) + 10).toString()
                    root.put(
                        repeatId,
                        JSONObject()
                            .put("class_type", "RepeatLatentBatch")
                            .put("_meta", JSONObject().put("title", "Repeat Latent Batch"))
                            .put(
                                "inputs",
                                JSONObject()
                                    .put("samples", latentRef)
                                    .put("amount", params.batchSize)
                            )
                    )
                    ksamplerInputs.put("latent_image", JSONArray().put(repeatId).put(0))
                }
            }
        }

        // Chain up to 5 active LoRAs into the model & clip stream
        val activeLoras = loras.filter { it.enabled && it.loraName.isNotBlank() }.take(5)
        if (activeLoras.isNotEmpty() && modelSourceLink != null && clipSourceLink != null && ksamplerId.isNotBlank()) {
            var currentModelRef: JSONArray = modelSourceLink
            var currentClipRef: JSONArray = clipSourceLink
            val nextNumericId = max(
                100,
                (root.keys().asSequence().mapNotNull { it.toIntOrNull() }.maxOrNull() ?: 50) + 1
            )
            activeLoras.forEachIndexed { idx, lora ->
                val loraNodeId = (nextNumericId + idx).toString()
                val loraObj = JSONObject()
                    .put("class_type", "LoraLoader")
                    .put("_meta", JSONObject().put("title", "LoRA #${idx + 1}"))
                    .put(
                        "inputs",
                        JSONObject()
                            .put("lora_name", lora.loraName)
                            .put("strength_model", lora.modelStrength.toDouble())
                            .put("strength_clip", lora.clipStrength.toDouble())
                            .put("model", currentModelRef)
                            .put("clip", currentClipRef)
                    )
                root.put(loraNodeId, loraObj)
                currentModelRef = JSONArray().put(loraNodeId).put(0)
                currentClipRef = JSONArray().put(loraNodeId).put(1)
            }
            root.optJSONObject(ksamplerId)?.optJSONObject("inputs")?.put("model", currentModelRef)
            listOf(resolvedPosId, resolvedNegId).filter { it.isNotBlank() }.forEach { clipNodeId ->
                root.optJSONObject(clipNodeId)?.optJSONObject("inputs")?.put("clip", currentClipRef)
            }
        }

        return root.toString(2)
    }

    val offlineNodeCatalog: List<NodeDefinition> = listOf(
        NodeDefinition(
            classType = "CheckpointLoaderSimple",
            displayName = "Load Checkpoint",
            category = "loaders",
            description = "Loads a diffusion checkpoint model (SDXL, Moss XL, SD 3.5, Pony, SD 1.5), CLIP, and VAE.",
            inputs = listOf(NodeInputSpec("ckpt_name", "STRING", true, "sd_xl_base_1.0.safetensors")),
            outputs = listOf("MODEL", "CLIP", "VAE")
        ),
        NodeDefinition(
            classType = "MossCheckpointLoader",
            displayName = "Load Moss Checkpoint",
            category = "loaders/moss",
            description = "Dedicated loader for Moss Diffusion XL & Moss-DiT checkpoints with precision control.",
            inputs = listOf(
                NodeInputSpec("ckpt_name", "STRING", true, "moss-diffusion-v2-xl.safetensors"),
                NodeInputSpec("weight_dtype", "COMBO", false, "default", listOf("default", "fp16", "bf16", "fp8_e4m3fn"))
            ),
            outputs = listOf("MODEL", "CLIP", "VAE")
        ),
        NodeDefinition(
            classType = "UNETLoader",
            displayName = "Load Diffusion Model",
            category = "loaders",
            description = "Loads standalone UNET/DiT weights (Flux, Moss-DiT, Wan, SD3).",
            inputs = listOf(
                NodeInputSpec("unet_name", "STRING", true, "flux1-dev.safetensors"),
                NodeInputSpec("weight_dtype", "COMBO", true, "fp8_e4m3fn", listOf("default", "fp8_e4m3fn", "fp8_e5m2"))
            ),
            outputs = listOf("MODEL")
        ),
        NodeDefinition(
            classType = "UnetLoaderGGUF",
            displayName = "Load GGUF Quantized Model",
            category = "loaders/quantized",
            description = "Loads Q4_K_M / Q8_0 GGUF diffusion weights for low-VRAM GPUs.",
            inputs = listOf(
                NodeInputSpec("unet_name", "STRING", true, "flux1-dev-Q4_K_M.gguf")
            ),
            outputs = listOf("MODEL")
        ),
        NodeDefinition(
            classType = "CLIPLoader",
            displayName = "Load CLIP",
            category = "loaders",
            description = "Loads standalone text encoder (Qwen3 for Anima, Qwen/MOSS for MOSS-Image, UMT5 for Wan).",
            inputs = listOf(
                NodeInputSpec("clip_name", "STRING", true, "qwen_3_06b_base.safetensors"),
                NodeInputSpec("type", "COMBO", true, "stable_diffusion", listOf("stable_diffusion", "moss_image", "qwen_image", "flux", "sd3", "wan", "cosmos"))
            ),
            outputs = listOf("CLIP")
        ),
        NodeDefinition(
            classType = "DualCLIPLoader",
            displayName = "Dual CLIP Loader",
            category = "loaders",
            description = "Loads dual text encoders (e.g. T5-XXL + CLIP-L for Flux.1).",
            inputs = listOf(
                NodeInputSpec("clip_name1", "STRING", true, "t5xxl_fp8_e4m3fn.safetensors"),
                NodeInputSpec("clip_name2", "STRING", true, "clip_l.safetensors"),
                NodeInputSpec("type", "COMBO", true, "flux", listOf("flux", "sdxl", "sd3"))
            ),
            outputs = listOf("CLIP")
        ),
        NodeDefinition(
            classType = "VAELoader",
            displayName = "Load VAE",
            category = "loaders",
            description = "Loads standalone VAE decoder/encoder (qwen_image_vae for Anima/MOSS, ae.safetensors for Flux).",
            inputs = listOf(
                NodeInputSpec("vae_name", "STRING", true, "qwen_image_vae.safetensors")
            ),
            outputs = listOf("VAE")
        ),
        NodeDefinition(
            classType = "LoraLoader",
            displayName = "Load LoRA",
            category = "loaders",
            description = "Applies a LoRA adapter to MODEL and CLIP.",
            inputs = listOf(
                NodeInputSpec("model", "MODEL", true),
                NodeInputSpec("clip", "CLIP", true),
                NodeInputSpec("lora_name", "STRING", true, "detail_tweaker.safetensors"),
                NodeInputSpec("strength_model", "FLOAT", true, "0.85"),
                NodeInputSpec("strength_clip", "FLOAT", true, "0.85")
            ),
            outputs = listOf("MODEL", "CLIP")
        ),
        NodeDefinition(
            classType = "CLIPTextEncode",
            displayName = "CLIP Text Encode",
            category = "conditioning",
            description = "Encodes a text prompt using CLIP.",
            inputs = listOf(
                NodeInputSpec("clip", "CLIP", true),
                NodeInputSpec("text", "STRING", true, "")
            ),
            outputs = listOf("CONDITIONING")
        ),
        NodeDefinition(
            classType = "KSampler",
            displayName = "KSampler",
            category = "sampling",
            description = "Denoises latent tensors over configured steps and CFG.",
            inputs = listOf(
                NodeInputSpec("model", "MODEL", true),
                NodeInputSpec("positive", "CONDITIONING", true),
                NodeInputSpec("negative", "CONDITIONING", true),
                NodeInputSpec("latent_image", "LATENT", true),
                NodeInputSpec("seed", "INT", true, "428190531"),
                NodeInputSpec("steps", "INT", true, "24"),
                NodeInputSpec("cfg", "FLOAT", true, "6.5"),
                NodeInputSpec("sampler_name", "STRING", true, "dpmpp_2m"),
                NodeInputSpec("scheduler", "STRING", true, "karras"),
                NodeInputSpec("denoise", "FLOAT", true, "1.0")
            ),
            outputs = listOf("LATENT")
        ),
        NodeDefinition(
            classType = "EmptyLatentImage",
            displayName = "Empty Latent Image",
            category = "latent",
            description = "Creates an empty latent canvas of specified dimensions.",
            inputs = listOf(
                NodeInputSpec("width", "INT", true, "1024"),
                NodeInputSpec("height", "INT", true, "1024"),
                NodeInputSpec("batch_size", "INT", true, "1")
            ),
            outputs = listOf("LATENT")
        ),
        NodeDefinition(
            classType = "EmptySD3LatentImage",
            displayName = "Empty SD3/Flux Latent",
            category = "latent",
            description = "16-channel latent canvas for Flux and SD3.5.",
            inputs = listOf(
                NodeInputSpec("width", "INT", true, "1024"),
                NodeInputSpec("height", "INT", true, "1024"),
                NodeInputSpec("batch_size", "INT", true, "1")
            ),
            outputs = listOf("LATENT")
        ),
        NodeDefinition(
            classType = "VAEDecode",
            displayName = "VAE Decode",
            category = "latent",
            description = "Decodes latent samples back into pixel images.",
            inputs = listOf(
                NodeInputSpec("samples", "LATENT", true),
                NodeInputSpec("vae", "VAE", true)
            ),
            outputs = listOf("IMAGE")
        ),
        NodeDefinition(
            classType = "VAEEncode",
            displayName = "VAE Encode",
            category = "latent",
            description = "Encodes an input image into latent space for Img2Img.",
            inputs = listOf(
                NodeInputSpec("pixels", "IMAGE", true),
                NodeInputSpec("vae", "VAE", true)
            ),
            outputs = listOf("LATENT")
        ),
        NodeDefinition(
            classType = "VAEEncodeForInpaint",
            displayName = "VAE Encode (Inpaint)",
            category = "latent/inpaint",
            description = "Encodes image and mask for targeted inpainting.",
            inputs = listOf(
                NodeInputSpec("pixels", "IMAGE", true),
                NodeInputSpec("vae", "VAE", true),
                NodeInputSpec("mask", "MASK", true),
                NodeInputSpec("grow_mask_by", "INT", true, "8")
            ),
            outputs = listOf("LATENT")
        ),
        NodeDefinition(
            classType = "LoadImage",
            displayName = "Load Image",
            category = "image",
            description = "Loads an uploaded image and alpha mask.",
            inputs = listOf(
                NodeInputSpec("image", "STRING", true, "source_input.png")
            ),
            outputs = listOf("IMAGE", "MASK")
        ),
        NodeDefinition(
            classType = "SaveImage",
            displayName = "Save Image",
            category = "image",
            description = "Saves final generated images to ComfyUI output.",
            inputs = listOf(
                NodeInputSpec("images", "IMAGE", true),
                NodeInputSpec("filename_prefix", "STRING", true, "ComfyChair")
            ),
            outputs = emptyList()
        ),
        NodeDefinition(
            classType = "ImageScaleBy",
            displayName = "Upscale Image By",
            category = "image/upscaling",
            description = "Scales an image by a multiplier using Lanczos/Bicubic.",
            inputs = listOf(
                NodeInputSpec("image", "IMAGE", true),
                NodeInputSpec("upscale_method", "STRING", true, "lanczos"),
                NodeInputSpec("scale_by", "FLOAT", true, "1.5")
            ),
            outputs = listOf("IMAGE")
        ),
        NodeDefinition(
            classType = "SaveAnimatedWEBP",
            displayName = "Save Animated WEBP",
            category = "video",
            description = "Exports video frames as animated WEBP.",
            inputs = listOf(
                NodeInputSpec("images", "IMAGE", true),
                NodeInputSpec("filename_prefix", "STRING", true, "ComfyChair_Video"),
                NodeInputSpec("fps", "FLOAT", true, "16.0"),
                NodeInputSpec("quality", "INT", true, "88")
            ),
            outputs = emptyList()
        )
    )

    const val EXPORT_WORKFLOW_MAX_BYTES = 80 * 1024 // 80KB

    private fun classifyStageCluster(classType: String): String {
        return when {
            classType.contains("Checkpoint", true) ||
                classType.contains("UNET", true) ||
                classType.contains("DiffusionModel", true) ||
                classType.contains("Lora", true) ||
                classType.contains("CLIPLoader", true) ||
                classType.contains("VAELoader", true) ||
                classType.contains("MOSSLoader", true) ||
                classType.contains("UpscaleModelLoader", true) ||
                classType.contains("ControlNetLoader", true) -> "Model Loaders"
            classType.contains("CLIPTextEncode", true) ||
                classType.contains("Conditioning", true) ||
                classType.contains("FluxGuidance", true) -> "Prompt Conditioning"
            classType.contains("Sampler", true) ||
                classType.contains("Latent", true) ||
                classType.contains("VAEEncode", true) ||
                classType.contains("LTXVImgToVideo", true) -> "Latent & Sampling"
            classType.contains("VAEDecode", true) ||
                classType.contains("Save", true) ||
                classType.contains("Preview", true) -> "Decode & Output"
            classType.contains("ControlNet", true) ||
                classType.contains("Upscale", true) ||
                classType.contains("Scale", true) ||
                classType.contains("LoadImage", true) ||
                classType.contains("Mask", true) -> "Control & Post-Process"
            else -> "Custom / Utility"
        }
    }

    /**
     * CR v3 Section C-2 (`export_workflow_graph`):
     * Serializes a workflow preset into structured `nodes[]`, `links[]`, `groupings[]`, and
     * `referenced_models` (checkpoints, unets, loras, vaes, clip, controlnet, upscale_models),
     * truncating cleanly at [maxBytes] (default 80KB) with a node-count summary.
     */
    fun exportStructuredWorkflowGraph(
        workflowId: Long,
        workflowName: String,
        category: String,
        workflowJson: String,
        maxBytes: Int = EXPORT_WORKFLOW_MAX_BYTES
    ): String {
        val nodes = parseGraph(workflowJson)

        val checkpoints = linkedSetOf<String>()
        val unets = linkedSetOf<String>()
        val loras = linkedSetOf<String>()
        val vaes = linkedSetOf<String>()
        val clips = linkedSetOf<String>()
        val controlnets = linkedSetOf<String>()
        val upscaleModels = linkedSetOf<String>()

        val allLinks = JSONArray()
        val stageGroups = linkedMapOf<String, MutableList<String>>()
        val serializedNodes = mutableListOf<JSONObject>()

        for (node in nodes) {
            val stage = classifyStageCluster(node.classType)
            stageGroups.getOrPut(stage) { mutableListOf() }.add(node.id)

            val resolvedInputs = JSONObject()
            for (w in node.widgetInputs) {
                when (w.valueKind) {
                    WidgetKind.BOOLEAN -> resolvedInputs.put(w.name, w.value.toBooleanStrictOrNull() ?: false)
                    WidgetKind.INT -> resolvedInputs.put(w.name, w.value.toLongOrNull() ?: 0L)
                    WidgetKind.FLOAT -> resolvedInputs.put(w.name, w.value.toDoubleOrNull() ?: 0.0)
                    WidgetKind.TEXT -> resolvedInputs.put(w.name, w.value)
                }
                val v = w.value.trim()
                if (v.isNotEmpty()) {
                    val lowerKey = w.name.lowercase()
                    val lowerType = node.classType.lowercase()
                    when {
                        lowerKey == "ckpt_name" || lowerKey == "moss_ckpt" -> checkpoints.add(v)
                        lowerKey == "unet_name" -> unets.add(v)
                        lowerKey == "lora_name" -> loras.add(v)
                        lowerKey == "vae_name" -> vaes.add(v)
                        lowerKey.startsWith("clip_name") -> clips.add(v)
                        lowerKey == "control_net_name" || (lowerType.contains("controlnet") && lowerKey.contains("model")) -> controlnets.add(v)
                        (lowerType.contains("upscale") && lowerKey == "model_name") || lowerKey == "upscale_model" -> upscaleModels.add(v)
                    }
                }
            }
            for (l in node.linkInputs) {
                resolvedInputs.put(l.name, JSONArray().put(l.sourceNodeId).put(l.sourceOutputIndex))
                allLinks.put(
                    JSONObject().apply {
                        put("from_node", l.sourceNodeId)
                        put("from_slot", l.sourceOutputIndex)
                        put("to_node", node.id)
                        put("to_input", l.name)
                        put("socket_type", l.socketType.label)
                    }
                )
            }

            serializedNodes.add(
                JSONObject().apply {
                    put("id", node.id)
                    put("class_type", node.classType)
                    put("title", node.title)
                    put("inputs", resolvedInputs)
                    put("outputs", JSONArray(node.outputs.map { it.label }))
                }
            )
        }

        val groupingsArr = JSONArray()
        stageGroups.forEach { (stageName, ids) ->
            groupingsArr.put(
                JSONObject().apply {
                    put("stage", stageName)
                    put("node_ids", JSONArray(ids))
                    put("node_count", ids.size)
                }
            )
        }

        val referencedModelsObj = JSONObject().apply {
            put("checkpoints", JSONArray(checkpoints.toList()))
            put("unets", JSONArray(unets.toList()))
            put("loras", JSONArray(loras.toList()))
            put("vaes", JSONArray(vaes.toList()))
            put("clip", JSONArray(clips.toList()))
            put("controlnet", JSONArray(controlnets.toList()))
            put("upscale_models", JSONArray(upscaleModels.toList()))
        }

        fun buildPayload(includedNodes: List<JSONObject>, isTruncated: Boolean): String {
            return JSONObject().apply {
                put("workflow_id", workflowId)
                put("workflow_name", workflowName)
                put("category", category)
                put("total_nodes", nodes.size)
                put("total_links", allLinks.length())
                put("nodes", JSONArray().apply { includedNodes.forEach { put(it) } })
                put("links", allLinks)
                put("groupings", groupingsArr)
                put("referenced_models", referencedModelsObj)
                if (isTruncated) {
                    put("truncated", true)
                    put("included_nodes", includedNodes.size)
                    put(
                        "node_count_summary",
                        "Truncated to fit ${maxBytes / 1024}KB cap: showing ${includedNodes.size} of ${nodes.size} nodes across ${stageGroups.size} stages."
                    )
                }
            }.toString(2)
        }

        val fullJson = buildPayload(serializedNodes, isTruncated = false)
        if (fullJson.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return fullJson
        }

        // Progressively trim nodes until payload fits within maxBytes
        var keepCount = serializedNodes.size - 1
        while (keepCount > 0) {
            val candidate = buildPayload(serializedNodes.take(keepCount), isTruncated = true)
            if (candidate.toByteArray(Charsets.UTF_8).size <= maxBytes) {
                return candidate
            }
            keepCount = if (keepCount > 10) (keepCount * 3) / 4 else keepCount - 1
        }

        return JSONObject().apply {
            put("workflow_id", workflowId)
            put("workflow_name", workflowName)
            put("category", category)
            put("total_nodes", nodes.size)
            put("total_links", allLinks.length())
            put("nodes", JSONArray())
            put("groupings", groupingsArr)
            put("referenced_models", referencedModelsObj)
            put("truncated", true)
            put("included_nodes", 0)
            put(
                "node_count_summary",
                "Workflow exceeded ${maxBytes / 1024}KB cap (${nodes.size} nodes, ${allLinks.length()} links); returned groupings and referenced_models summary."
            )
        }.toString(2)
    }
}
