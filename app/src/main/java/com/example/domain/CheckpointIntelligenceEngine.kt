package com.example.domain

import com.example.data.remote.ServerCapabilities
import java.util.Locale

enum class CheckpointLoaderKind(val label: String, val primaryNodeClass: String) {
    CHECKPOINT_SIMPLE("CheckpointLoader", "CheckpointLoaderSimple"),
    MOSS_HYBRID("Moss Loader", "MossCheckpointLoader"),
    UNET_DIFFUSION("UNET / DiT Loader", "UNETLoader"),
    GGUF_QUANTIZED("GGUF Loader", "UnetLoaderGGUF")
}

enum class CheckpointPrecision(val badge: String, val vramHint: String) {
    FP16("FP16", "~6.5 GB VRAM"),
    BF16("BF16", "~6.5 GB VRAM"),
    FP8("FP8", "~4.2 GB VRAM"),
    INT8("INT8", "~5.2 GB VRAM"),
    NF4("NF4", "~3.5 GB VRAM"),
    GGUF_Q8("GGUF Q8", "~4.8 GB VRAM"),
    GGUF_Q4("GGUF Q4", "~3.1 GB VRAM"),
    STANDARD("FP16/32", "~6.0 GB VRAM")
}

enum class CheckpointFamily(
    val id: String,
    val displayName: String,
    val badge: String,
    val categoryChip: String,
    val defaultCfg: Float,
    val defaultSteps: Int,
    val defaultSampler: String,
    val defaultScheduler: String,
    val defaultWidth: Int,
    val defaultHeight: Int,
    val uses16ChannelLatent: Boolean,
    val preferredLoader: CheckpointLoaderKind,
    val description: String
) {
    ANIMA(
        id = "ANIMA",
        displayName = "Anima 2B (Cosmos DiT)",
        badge = "ANIMA",
        categoryChip = "Anima",
        defaultCfg = 4.5f,
        defaultSteps = 30,
        defaultSampler = "er_sde",
        defaultScheduler = "simple",
        defaultWidth = 1024,
        defaultHeight = 1024,
        uses16ChannelLatent = false,
        preferredLoader = CheckpointLoaderKind.UNET_DIFFUSION,
        description = "CircleStone / Comfy Org 2B anime & illustration DiT using UNETLoader + Qwen3 0.6B CLIP + Qwen Image VAE"
    ),
    MOSS_XL(
        id = "MOSS_XL",
        displayName = "Moss Diffusion XL",
        badge = "MOSS-XL",
        categoryChip = "Moss",
        defaultCfg = 5.0f,
        defaultSteps = 26,
        defaultSampler = "dpmpp_2m_sde",
        defaultScheduler = "karras",
        defaultWidth = 1024,
        defaultHeight = 1024,
        uses16ChannelLatent = false,
        preferredLoader = CheckpointLoaderKind.CHECKPOINT_SIMPLE,
        description = "High-coherence Moss XL checkpoint tuned for natural lighting, prompt adherence, and clean anatomy"
    ),
    MOSS_DIT(
        id = "MOSS_DIT",
        displayName = "MOSS-Image / DiT",
        badge = "MOSS-DiT",
        categoryChip = "Moss",
        defaultCfg = 3.5f,
        defaultSteps = 24,
        defaultSampler = "euler",
        defaultScheduler = "beta",
        defaultWidth = 1024,
        defaultHeight = 1024,
        uses16ChannelLatent = true,
        preferredLoader = CheckpointLoaderKind.UNET_DIFFUSION,
        description = "OpenMOSS / Moss Diffusion Transformer (DiT) using UNETLoader + CLIPLoader (moss_image) + VAELoader + 16-ch latent"
    ),
    FLUX(
        id = "FLUX",
        displayName = "Flux.1 DiT",
        badge = "FLUX.1",
        categoryChip = "Flux",
        defaultCfg = 1.0f,
        defaultSteps = 20,
        defaultSampler = "euler",
        defaultScheduler = "simple",
        defaultWidth = 1024,
        defaultHeight = 1280,
        uses16ChannelLatent = true,
        preferredLoader = CheckpointLoaderKind.UNET_DIFFUSION,
        description = "Rectified-flow Diffusion Transformer using CFG 1.0, T5-XXL + CLIP-L, and 16-channel latents"
    ),
    SD3_5(
        id = "SD3_5",
        displayName = "Stable Diffusion 3.5",
        badge = "SD 3.5",
        categoryChip = "SD 3.5",
        defaultCfg = 4.5f,
        defaultSteps = 28,
        defaultSampler = "euler",
        defaultScheduler = "sgm_uniform",
        defaultWidth = 1024,
        defaultHeight = 1024,
        uses16ChannelLatent = true,
        preferredLoader = CheckpointLoaderKind.CHECKPOINT_SIMPLE,
        description = "MMDiT architecture with 16-channel latent canvas and high typography accuracy"
    ),
    SDXL(
        id = "SDXL",
        displayName = "SDXL 1.0 / Fine-Tune",
        badge = "SDXL",
        categoryChip = "SDXL",
        defaultCfg = 6.5f,
        defaultSteps = 24,
        defaultSampler = "dpmpp_2m",
        defaultScheduler = "karras",
        defaultWidth = 1024,
        defaultHeight = 1024,
        uses16ChannelLatent = false,
        preferredLoader = CheckpointLoaderKind.CHECKPOINT_SIMPLE,
        description = "Dual-CLIP 1024px diffusion pipeline supporting full LoRA and ControlNet stacks"
    ),
    PONY_ILLUSTRIOUS(
        id = "PONY_ILLUSTRIOUS",
        displayName = "Illustrious / Pony XL",
        badge = "ILXL / Pony",
        categoryChip = "Anime/Pony",
        defaultCfg = 5.5f,
        defaultSteps = 26,
        defaultSampler = "euler_ancestral",
        defaultScheduler = "normal",
        defaultWidth = 896,
        defaultHeight = 1152,
        uses16ChannelLatent = false,
        preferredLoader = CheckpointLoaderKind.CHECKPOINT_SIMPLE,
        description = "Anime & stylized XL checkpoint family responsive to booru tags and quality prefixes"
    ),
    SD1_5(
        id = "SD1_5",
        displayName = "Stable Diffusion 1.5",
        badge = "SD 1.5",
        categoryChip = "SD 1.5",
        defaultCfg = 7.0f,
        defaultSteps = 25,
        defaultSampler = "dpmpp_2m",
        defaultScheduler = "karras",
        defaultWidth = 512,
        defaultHeight = 768,
        uses16ChannelLatent = false,
        preferredLoader = CheckpointLoaderKind.CHECKPOINT_SIMPLE,
        description = "Fast 512-768px classic diffusion checkpoint architecture"
    ),
    WAN_VIDEO(
        id = "WAN_VIDEO",
        displayName = "Wan 2.1 Video",
        badge = "WAN 2.1",
        categoryChip = "Video",
        defaultCfg = 6.0f,
        defaultSteps = 24,
        defaultSampler = "uni_pc",
        defaultScheduler = "simple",
        defaultWidth = 832,
        defaultHeight = 480,
        uses16ChannelLatent = true,
        preferredLoader = CheckpointLoaderKind.UNET_DIFFUSION,
        description = "Temporal video diffusion model with UMT5 conditioning"
    ),
    LTX_VIDEO(
        id = "LTX_VIDEO",
        displayName = "LTX-2 Video",
        badge = "LTX-2",
        categoryChip = "Video",
        defaultCfg = 3.5f,
        defaultSteps = 25,
        defaultSampler = "euler",
        defaultScheduler = "normal",
        defaultWidth = 768,
        defaultHeight = 512,
        uses16ChannelLatent = true,
        preferredLoader = CheckpointLoaderKind.CHECKPOINT_SIMPLE,
        description = "Real-time latent video checkpoint for image-to-video and text-to-video"
    )
}

enum class ResolvedLoaderStrategy(val primaryNodeClass: String, val label: String) {
    CHECKPOINT_SIMPLE("CheckpointLoaderSimple", "CheckpointLoaderSimple"),
    UNET_SPLIT("UNETLoader", "UNETLoader + CLIP + VAE"),
    UNET_GGUF("UnetLoaderGGUF", "UnetLoaderGGUF + CLIP + VAE"),
    MOSS_CUSTOM_LOADER("MossCheckpointLoader", "MossCheckpointLoader")
}

data class ModelCompatibilityResolution(
    val descriptor: CheckpointDescriptor,
    val strategy: ResolvedLoaderStrategy,
    val unetLoaderNodeClass: String,
    val clipLoaderNodeClass: String,
    val clipName: String,
    val clipName2: String = "",
    val clipType: String,
    val vaeName: String,
    val weightDtype: String,
    val latentNodeClass: String,
    val resolvedSampler: String,
    val resolvedScheduler: String,
    val usesSplitComponents: Boolean,
    val usesDualClip: Boolean = false,
    val clipMatchedOnServer: Boolean = true,
    val vaeMatchedOnServer: Boolean = true,
    val warnings: List<String> = emptyList()
)

data class CheckpointDescriptor(
    val fileName: String,
    val displayTitle: String,
    val family: CheckpointFamily,
    val precision: CheckpointPrecision,
    val loaderKind: CheckpointLoaderKind,
    val isServerInstalled: Boolean = false,
    val isMossFamily: Boolean = family == CheckpointFamily.MOSS_XL || family == CheckpointFamily.MOSS_DIT,
    val isAnimaFamily: Boolean = family == CheckpointFamily.ANIMA,
    val requiresSplitComponents: Boolean = loaderKind == CheckpointLoaderKind.UNET_DIFFUSION ||
        loaderKind == CheckpointLoaderKind.GGUF_QUANTIZED,
    val recommendedPromptPrefix: String = "",
    val summary: String = family.description
)

object CheckpointIntelligenceEngine {

    val filterCategories: List<String> = listOf(
        "All",
        "Anima",
        "Moss",
        "SDXL",
        "Flux",
        "SD 3.5",
        "Anime/Pony",
        "SD 1.5",
        "Server"
    )

    /**
     * Curated catalog of supported checkpoints & diffusion models including Anima, MOSS-Image / Moss XL,
     * SDXL, Flux.1, SD 3.5, Illustrious/Pony, and SD 1.5 so users can always select,
     * configure, and test any architecture even before `/object_info` completes.
     */
    fun curatedCheckpoints(): List<CheckpointDescriptor> = listOf(
        analyzeCheckpoint("anima-base-v1.0.safetensors"),
        analyzeCheckpoint("anima-preview.safetensors"),
        analyzeCheckpoint("moss_image_sft_int8_convrot.safetensors"),
        analyzeCheckpoint("moss_image_base_int8_convrot.safetensors"),
        analyzeCheckpoint("moss-diffusion-v2-xl.safetensors"),
        analyzeCheckpoint("moss-dit-1.5b-fp16.safetensors"),
        analyzeCheckpoint("moss-cinematic-photo-xl.safetensors"),
        analyzeCheckpoint("moss-anime-illustrious-v1.safetensors"),
        analyzeCheckpoint("moss-hyper-fast-fp8.safetensors"),
        analyzeCheckpoint("sd_xl_base_1.0.safetensors"),
        analyzeCheckpoint("juggernautXL_v9Rdphoto2Lightning.safetensors"),
        analyzeCheckpoint("realvisxlV50_v50Bakedvae.safetensors"),
        analyzeCheckpoint("flux1-dev.safetensors"),
        analyzeCheckpoint("flux1-dev-fp8.safetensors"),
        analyzeCheckpoint("flux1-schnell-fp8.safetensors"),
        analyzeCheckpoint("sd3.5_large_fp8_scaled.safetensors"),
        analyzeCheckpoint("illustriousXL_v10.safetensors"),
        analyzeCheckpoint("ponyDiffusionV6XL_v6StartWithThisOne.safetensors"),
        analyzeCheckpoint("gonzalomoXLFluxPony_v70PhotoXLDMD.safetensors"),
        analyzeCheckpoint("v1-5-pruned-emaonly.safetensors")
    )

    /**
     * Recognizes the checkpoint/diffusion-model family (including Anima, MOSS-Image / Moss DiT, Moss XL),
     * quantization precision, optimal ComfyUI loader node class, and recommended generation parameters
     * from any filename or subfolder path.
     */
    fun analyzeCheckpoint(
        rawFileName: String,
        isServerInstalled: Boolean = false
    ): CheckpointDescriptor {
        val cleaned = rawFileName.trim().ifBlank { "sd_xl_base_1.0.safetensors" }
        val baseName = cleaned.substringAfterLast('/').substringAfterLast('\\')
        val lower = baseName.lowercase(Locale.US)
        val fullLower = cleaned.lowercase(Locale.US)

        val precision = when {
            lower.endsWith(".gguf") && (lower.contains("q8") || lower.contains("q6")) -> CheckpointPrecision.GGUF_Q8
            lower.endsWith(".gguf") -> CheckpointPrecision.GGUF_Q4
            lower.contains("nf4") || lower.contains("int4") -> CheckpointPrecision.NF4
            lower.contains("int8") || lower.contains("convrot") -> CheckpointPrecision.INT8
            lower.contains("fp8") || lower.contains("e4m3fn") || lower.contains("e5m2") -> CheckpointPrecision.FP8
            lower.contains("bf16") -> CheckpointPrecision.BF16
            lower.contains("fp16") -> CheckpointPrecision.FP16
            else -> CheckpointPrecision.STANDARD
        }

        val isExplicitXl = lower.contains("-xl") || lower.contains("_xl") || lower.contains("xl.")
        val family = when {
            fullLower.contains("anima") || lower.contains("cosmos_predict2") || lower.contains("circlestone") ->
                CheckpointFamily.ANIMA
            (fullLower.contains("moss") || fullLower.contains("openmoss")) &&
                !isExplicitXl &&
                (
                    lower.contains("dit") ||
                        lower.contains("image") ||
                        lower.contains("1.5b") ||
                        lower.contains("2b") ||
                        lower.contains("5b") ||
                        lower.contains("flow") ||
                        lower.contains("convrot") ||
                        lower.contains("int8") ||
                        lower.contains("sft") ||
                        lower.endsWith(".gguf")
                    ) ->
                CheckpointFamily.MOSS_DIT
            fullLower.contains("moss") || fullLower.contains("openmoss") ->
                CheckpointFamily.MOSS_XL
            lower.contains("wan2.1") || lower.contains("wan_") || lower.contains("wan-") ->
                CheckpointFamily.WAN_VIDEO
            lower.contains("ltx-video") || lower.contains("ltxv") || lower.contains("ltx_") ->
                CheckpointFamily.LTX_VIDEO
            lower.contains("flux") || lower.contains("chroma") ->
                CheckpointFamily.FLUX
            lower.contains("sd3.5") || lower.contains("sd35") || lower.contains("sd3_") ->
                CheckpointFamily.SD3_5
            lower.contains("illustrious") || lower.contains("pony") || lower.contains("noobai") || lower.contains("animagine") ->
                CheckpointFamily.PONY_ILLUSTRIOUS
            lower.contains("v1-5") || lower.contains("sd15") || lower.contains("sd-v1") || lower.contains("realisticvision") || lower.contains("dreamshaper_8") ->
                CheckpointFamily.SD1_5
            else ->
                CheckpointFamily.SDXL
        }

        val loaderKind = when {
            lower.endsWith(".gguf") -> CheckpointLoaderKind.GGUF_QUANTIZED
            family == CheckpointFamily.ANIMA ||
                family == CheckpointFamily.MOSS_DIT ||
                family == CheckpointFamily.FLUX ||
                family == CheckpointFamily.WAN_VIDEO -> CheckpointLoaderKind.UNET_DIFFUSION
            else -> CheckpointLoaderKind.CHECKPOINT_SIMPLE
        }

        val prettyName = baseName
            .removeSuffix(".safetensors")
            .removeSuffix(".ckpt")
            .removeSuffix(".gguf")
            .removeSuffix(".pt")
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { baseName }

        val promptHint = when {
            family == CheckpointFamily.ANIMA ->
                "masterpiece, best quality, expressive anime illustration, crisp lighting, "
            family == CheckpointFamily.MOSS_XL && lower.contains("anime") ->
                "masterpiece, best quality, moss aesthetic, luminous color grading, "
            family == CheckpointFamily.MOSS_XL || family == CheckpointFamily.MOSS_DIT ->
                "moss high-coherence studio render, natural volumetric lighting, "
            family == CheckpointFamily.PONY_ILLUSTRIOUS ->
                "score_9, score_8_up, masterpiece, best quality, "
            else -> ""
        }

        val customSummary = when {
            family == CheckpointFamily.ANIMA ->
                "Anima 2B Cosmos-based anime & illustration DiT. Loads via UNETLoader + Qwen3 0.6B CLIP (type=stable_diffusion) + Qwen Image VAE."
            lower.contains("moss_image") || lower.contains("moss-image") || lower.contains("convrot") ->
                "OpenMOSS 5B MOSS-Image DiT. Loads via UNETLoader + CLIPLoader (type=moss_image) + VAELoader + 16-ch EmptySD3LatentImage."
            lower.contains("moss-diffusion-v2-xl") ->
                "Flagship Moss XL v2 checkpoint with high photoreal & artistic coherence, 1024px native resolution, and zero-artifact lighting."
            lower.contains("moss-dit") ->
                "Next-gen Moss Diffusion Transformer (DiT) with 16-channel latents, UNETLoader split pipeline, and fast Euler convergence."
            lower.contains("moss-cinematic") ->
                "Moss Cinematic Photo XL tuned for anamorphic depth of field, natural skin textures, and film color science."
            lower.contains("moss-anime") ->
                "Moss Anime Illustrious hybrid checkpoint combining Moss structural coherence with expressive 2D linework."
            lower.contains("moss-hyper-fast") ->
                "FP8 quantized Moss checkpoint capable of crisp 12-16 step generation on consumer GPUs."
            else -> family.description
        }

        return CheckpointDescriptor(
            fileName = cleaned,
            displayTitle = prettyName,
            family = family,
            precision = precision,
            loaderKind = loaderKind,
            isServerInstalled = isServerInstalled,
            isMossFamily = family == CheckpointFamily.MOSS_XL || family == CheckpointFamily.MOSS_DIT,
            isAnimaFamily = family == CheckpointFamily.ANIMA,
            requiresSplitComponents = loaderKind == CheckpointLoaderKind.UNET_DIFFUSION ||
                loaderKind == CheckpointLoaderKind.GGUF_QUANTIZED,
            recommendedPromptPrefix = promptHint,
            summary = customSummary
        )
    }

    /**
     * Resolves the exact ComfyUI loader node, companion CLIP/VAE models, CLIP loader type,
     * weight dtype, latent node class, and server-validated sampler/scheduler for any model
     * (Anima, MOSS-Image, Flux, GGUF, SDXL, SD3.5, Pony, SD1.5, or arbitrary server UNETs).
     */
    fun resolveModelCompatibility(
        modelName: String,
        capabilities: ServerCapabilities = ServerCapabilities(),
        params: GenerationParams = GenerationParams()
    ): ModelCompatibilityResolution {
        val cleanedModel = modelName.trim().ifBlank { params.modelName.trim().ifBlank { "sd_xl_base_1.0.safetensors" } }
        val lowerModel = cleanedModel.lowercase(Locale.US)
        val inServerCheckpoints = capabilities.checkpoints.any { it.equals(cleanedModel, ignoreCase = true) }
        val inServerGguf = capabilities.ggufUnets.any { it.equals(cleanedModel, ignoreCase = true) }
        val inServerUnets = capabilities.unets.any { it.equals(cleanedModel, ignoreCase = true) }
        val isServerConnected = capabilities.checkpoints.isNotEmpty() ||
            capabilities.unets.isNotEmpty() ||
            capabilities.availableNodeClasses.isNotEmpty()

        val descriptor = analyzeCheckpoint(
            rawFileName = cleanedModel,
            isServerInstalled = inServerCheckpoints || inServerUnets || inServerGguf
        )
        val fam = descriptor.family
        val warnings = mutableListOf<String>()

        // 1. Determine exact ComfyUI loader strategy based on where the model actually lives on the server
        val hasGgufNode = capabilities.availableNodeClasses.isEmpty() ||
            "UnetLoaderGGUF" in capabilities.availableNodeClasses ||
            "UNETLoaderGGUF" in capabilities.availableNodeClasses
        val ggufNodeClass = when {
            "UnetLoaderGGUF" in capabilities.availableNodeClasses -> "UnetLoaderGGUF"
            "UNETLoaderGGUF" in capabilities.availableNodeClasses -> "UNETLoaderGGUF"
            else -> "UnetLoaderGGUF"
        }

        val strategy = when {
            // If the model is explicitly installed in models/checkpoints/, CheckpointLoaderSimple is authoritative
            // (covers AIO Anima, AIO MOSS-Image, AIO Flux, SDXL, SD3.5, Pony, SD1.5).
            inServerCheckpoints && !inServerUnets -> {
                if ("MossCheckpointLoader" in capabilities.availableNodeClasses &&
                    "CheckpointLoaderSimple" !in capabilities.availableNodeClasses &&
                    descriptor.isMossFamily
                ) {
                    ResolvedLoaderStrategy.MOSS_CUSTOM_LOADER
                } else {
                    ResolvedLoaderStrategy.CHECKPOINT_SIMPLE
                }
            }
            // GGUF diffusion models live under UnetLoaderGGUF / UNETLoaderGGUF
            inServerGguf || lowerModel.endsWith(".gguf") -> {
                if (!hasGgufNode && isServerConnected) {
                    warnings.add("GGUF model '$cleanedModel' requires ComfyUI-GGUF (UnetLoaderGGUF) on the server.")
                }
                ResolvedLoaderStrategy.UNET_GGUF
            }
            // Any model found in UNETLoader / models/diffusion_models/, OR known split-only families when offline
            inServerUnets ||
                fam == CheckpointFamily.ANIMA ||
                fam == CheckpointFamily.MOSS_DIT ||
                fam == CheckpointFamily.FLUX ||
                fam == CheckpointFamily.WAN_VIDEO -> {
                ResolvedLoaderStrategy.UNET_SPLIT
            }
            else -> ResolvedLoaderStrategy.CHECKPOINT_SIMPLE
        }

        val usesSplit = strategy == ResolvedLoaderStrategy.UNET_SPLIT || strategy == ResolvedLoaderStrategy.UNET_GGUF
        val unetLoaderNodeClass = when (strategy) {
            ResolvedLoaderStrategy.UNET_GGUF -> ggufNodeClass
            ResolvedLoaderStrategy.UNET_SPLIT -> "UNETLoader"
            ResolvedLoaderStrategy.MOSS_CUSTOM_LOADER -> "MossCheckpointLoader"
            ResolvedLoaderStrategy.CHECKPOINT_SIMPLE -> "CheckpointLoaderSimple"
        }

        fun pickFirstMatching(available: List<String>, patterns: List<String>): String? {
            if (available.isEmpty()) return null
            for (pattern in patterns) {
                val found = available.firstOrNull { it.contains(pattern, ignoreCase = true) }
                if (found != null) return found
            }
            return null
        }

        // 2. Resolve companion CLIP text encoder(s) & CLIP loader type for split-component pipelines
        var clipName = ""
        var clipName2 = ""
        var clipType = "stable_diffusion"
        var usesDualClip = false
        var clipMatchedOnServer = true

        if (usesSplit) {
            val serverClips = capabilities.clips
            val overrideClip = params.clipName.trim()
            val overrideClipValid = overrideClip.isNotBlank() &&
                (serverClips.isEmpty() || serverClips.any { it.equals(overrideClip, ignoreCase = true) })

            val preferredClipPatterns = when (fam) {
                CheckpointFamily.ANIMA -> listOf("qwen_3_06b", "qwen3_06b", "qwen3-0.6b", "qwen_3", "qwen3", "qwen")
                CheckpointFamily.MOSS_DIT, CheckpointFamily.MOSS_XL ->
                    listOf("moss", "qwen_3_5", "qwen3.5", "qwen3_5", "qwen_3", "qwen3", "qwen")
                CheckpointFamily.FLUX -> listOf("t5xxl_fp8", "t5xxl", "t5")
                CheckpointFamily.WAN_VIDEO -> listOf("umt5", "t5")
                else -> listOf("qwen", "t5", "clip_l", "clip")
            }
            val defaultClipFallback = when (fam) {
                CheckpointFamily.ANIMA -> "qwen_3_06b_base.safetensors"
                CheckpointFamily.MOSS_DIT, CheckpointFamily.MOSS_XL -> "qwen_3_5_9b_fp8.safetensors"
                CheckpointFamily.FLUX -> "t5xxl_fp8_e4m3fn.safetensors"
                CheckpointFamily.WAN_VIDEO -> "umt5_xxl_fp8_e4m3fn_scaled.safetensors"
                else -> serverClips.firstOrNull() ?: "clip_l.safetensors"
            }

            if (overrideClipValid) {
                clipName = serverClips.firstOrNull { it.equals(overrideClip, ignoreCase = true) } ?: overrideClip
            } else {
                val matched = pickFirstMatching(serverClips, preferredClipPatterns)
                if (matched != null) {
                    clipName = matched
                } else if (serverClips.isNotEmpty()) {
                    // Server has CLIPs, but none matched the expected family encoder — warn and pick best fallback
                    clipMatchedOnServer = false
                    clipName = serverClips.first()
                    when (fam) {
                        CheckpointFamily.ANIMA ->
                            warnings.add("Anima requires qwen_3_06b_base.safetensors in models/text_encoders/ (using '${clipName}' as fallback).")
                        CheckpointFamily.MOSS_DIT, CheckpointFamily.MOSS_XL ->
                            warnings.add("MOSS-Image requires a Qwen/MOSS text encoder in models/text_encoders/ (using '${clipName}' as fallback).")
                        CheckpointFamily.FLUX ->
                            warnings.add("Flux requires t5xxl + clip_l in models/text_encoders/ (using '${clipName}' as fallback).")
                        else ->
                            warnings.add("Using '${clipName}' as companion CLIP for split diffusion model.")
                    }
                } else {
                    clipName = defaultClipFallback
                    if (isServerConnected) {
                        clipMatchedOnServer = false
                        warnings.add("No text encoders reported by server CLIPLoader; expected '$defaultClipFallback' in models/text_encoders/.")
                    }
                }
            }

            // DualCLIPLoader for Flux (T5-XXL + CLIP-L)
            if (fam == CheckpointFamily.FLUX) {
                val hasDualClipNode = capabilities.availableNodeClasses.isEmpty() ||
                    "DualCLIPLoader" in capabilities.availableNodeClasses
                if (hasDualClipNode) {
                    val matchedClipL = pickFirstMatching(serverClips, listOf("clip_l", "vit_l"))
                    clipName2 = matchedClipL ?: "clip_l.safetensors"
                    usesDualClip = true
                }
            }

            // Validate CLIP `type` against live server CLIPLoader.type enum
            val serverClipTypes = capabilities.clipTypes
            val preferredClipTypes = when (fam) {
                CheckpointFamily.ANIMA -> listOf("stable_diffusion", "cosmos", "qwen_image")
                CheckpointFamily.MOSS_DIT, CheckpointFamily.MOSS_XL -> listOf("moss_image", "qwen_image", "stable_diffusion")
                CheckpointFamily.FLUX -> listOf("flux")
                CheckpointFamily.WAN_VIDEO -> listOf("wan")
                CheckpointFamily.SD3_5 -> listOf("sd3", "stable_diffusion")
                else -> listOf("stable_diffusion", "sdxl", "flux")
            }
            val overrideType = params.clipType.trim()
            clipType = when {
                overrideType.isNotBlank() && (serverClipTypes.isEmpty() || serverClipTypes.any { it.equals(overrideType, ignoreCase = true) }) ->
                    serverClipTypes.firstOrNull { it.equals(overrideType, ignoreCase = true) } ?: overrideType
                serverClipTypes.isNotEmpty() -> {
                    val matchedType = preferredClipTypes.firstOrNull { pref ->
                        serverClipTypes.any { it.equals(pref, ignoreCase = true) }
                    }
                    val chosen = matchedType?.let { pref ->
                        serverClipTypes.first { it.equals(pref, ignoreCase = true) }
                    } ?: serverClipTypes.first()
                    if (fam == CheckpointFamily.MOSS_DIT && !chosen.equals("moss_image", ignoreCase = true)) {
                        warnings.add("Server CLIPLoader lacks 'moss_image' type (update ComfyUI for native MOSS-Image support); using '$chosen'.")
                    }
                    chosen
                }
                else -> preferredClipTypes.first()
            }
        }

        val clipLoaderNodeClass = when {
            usesDualClip && clipName.endsWith(".gguf", ignoreCase = true) && "DualCLIPLoaderGGUF" in capabilities.availableNodeClasses ->
                "DualCLIPLoaderGGUF"
            usesDualClip -> "DualCLIPLoader"
            clipName.endsWith(".gguf", ignoreCase = true) && "CLIPLoaderGGUF" in capabilities.availableNodeClasses ->
                "CLIPLoaderGGUF"
            else -> "CLIPLoader"
        }

        // 3. Resolve companion VAE for split-component pipelines
        var vaeName = ""
        var vaeMatchedOnServer = true
        if (usesSplit) {
            val serverVaes = capabilities.vaes
            val overrideVae = params.vaeName.trim()
            val overrideVaeValid = overrideVae.isNotBlank() &&
                (serverVaes.isEmpty() || serverVaes.any { it.equals(overrideVae, ignoreCase = true) })

            val preferredVaePatterns = when (fam) {
                CheckpointFamily.ANIMA -> listOf("qwen_image_vae", "qwen_vae", "anima", "qwen")
                CheckpointFamily.MOSS_DIT, CheckpointFamily.MOSS_XL -> listOf("moss", "qwen_image_vae", "ae.safetensors", "ae")
                CheckpointFamily.FLUX -> listOf("ae.safetensors", "ae", "flux")
                CheckpointFamily.WAN_VIDEO -> listOf("wan_2.1_vae", "wan")
                else -> listOf("vae", "ae")
            }
            val defaultVaeFallback = when (fam) {
                CheckpointFamily.ANIMA -> "qwen_image_vae.safetensors"
                CheckpointFamily.MOSS_DIT, CheckpointFamily.MOSS_XL -> "qwen_image_vae.safetensors"
                CheckpointFamily.FLUX -> "ae.safetensors"
                CheckpointFamily.WAN_VIDEO -> "wan_2.1_vae.safetensors"
                else -> serverVaes.firstOrNull() ?: "ae.safetensors"
            }

            if (overrideVaeValid) {
                vaeName = serverVaes.firstOrNull { it.equals(overrideVae, ignoreCase = true) } ?: overrideVae
            } else {
                val matched = pickFirstMatching(serverVaes, preferredVaePatterns)
                if (matched != null) {
                    vaeName = matched
                } else if (serverVaes.isNotEmpty()) {
                    vaeMatchedOnServer = false
                    vaeName = serverVaes.first()
                    when (fam) {
                        CheckpointFamily.ANIMA ->
                            warnings.add("Anima requires qwen_image_vae.safetensors in models/vae/ (using '${vaeName}' as fallback).")
                        CheckpointFamily.MOSS_DIT, CheckpointFamily.MOSS_XL ->
                            warnings.add("MOSS-Image requires a compatible VAE in models/vae/ (using '${vaeName}' as fallback).")
                        CheckpointFamily.FLUX ->
                            warnings.add("Flux requires ae.safetensors in models/vae/ (using '${vaeName}' as fallback).")
                        else -> Unit
                    }
                } else {
                    vaeName = defaultVaeFallback
                    if (isServerConnected) {
                        vaeMatchedOnServer = false
                        warnings.add("No VAEs reported by server VAELoader; expected '$defaultVaeFallback' in models/vae/.")
                    }
                }
            }
        }

        // 4. Resolve weight_dtype for UNETLoader
        val serverDtypes = capabilities.weightDtypes
        val desiredDtype = when {
            params.weightDtype.isNotBlank() -> params.weightDtype.trim()
            lowerModel.contains("fp8_e4m3fn_fast") -> "fp8_e4m3fn_fast"
            lowerModel.contains("fp8_e5m2") -> "fp8_e5m2"
            lowerModel.contains("fp8") -> "fp8_e4m3fn"
            else -> "default"
        }
        val resolvedWeightDtype = if (serverDtypes.isNotEmpty()) {
            serverDtypes.firstOrNull { it.equals(desiredDtype, ignoreCase = true) }
                ?: serverDtypes.firstOrNull { it.equals("default", ignoreCase = true) }
                ?: serverDtypes.first()
        } else {
            desiredDtype
        }

        // 5. Resolve latent node class (Anima uses EmptyLatentImage; MOSS-Image / Flux / SD3.5 use EmptySD3LatentImage)
        val hasSd3Latent = capabilities.availableNodeClasses.isEmpty() ||
            "EmptySD3LatentImage" in capabilities.availableNodeClasses
        val latentNodeClass = if (fam.uses16ChannelLatent && hasSd3Latent) {
            "EmptySD3LatentImage"
        } else {
            "EmptyLatentImage"
        }

        // 6. Clamp sampler & scheduler to live server capabilities when connected so POST /prompt never 400s
        val validSamplers = capabilities.samplers
        val requestedSampler = params.sampler.trim().ifBlank { fam.defaultSampler }
        val samplerFallbacks = when (fam) {
            CheckpointFamily.ANIMA -> listOf(requestedSampler, "er_sde", "euler_ancestral", "euler", "dpmpp_2m")
            CheckpointFamily.MOSS_DIT, CheckpointFamily.FLUX -> listOf(requestedSampler, "euler", "dpmpp_2m")
            else -> listOf(requestedSampler, fam.defaultSampler, "euler", "dpmpp_2m")
        }
        val resolvedSampler = if (validSamplers.isNotEmpty()) {
            samplerFallbacks.firstNotNullOfOrNull { cand ->
                validSamplers.firstOrNull { it.equals(cand, ignoreCase = true) }
            } ?: validSamplers.first()
        } else {
            requestedSampler
        }

        val validSchedulers = capabilities.schedulers
        val requestedScheduler = params.scheduler.trim().ifBlank { fam.defaultScheduler }
        val schedulerFallbacks = listOf(requestedScheduler, fam.defaultScheduler, "simple", "normal", "karras", "beta")
        val resolvedScheduler = if (validSchedulers.isNotEmpty()) {
            schedulerFallbacks.firstNotNullOfOrNull { cand ->
                validSchedulers.firstOrNull { it.equals(cand, ignoreCase = true) }
            } ?: validSchedulers.first()
        } else {
            requestedScheduler
        }

        return ModelCompatibilityResolution(
            descriptor = descriptor,
            strategy = strategy,
            unetLoaderNodeClass = unetLoaderNodeClass,
            clipLoaderNodeClass = clipLoaderNodeClass,
            clipName = clipName,
            clipName2 = clipName2,
            clipType = clipType,
            vaeName = vaeName,
            weightDtype = resolvedWeightDtype,
            latentNodeClass = latentNodeClass,
            resolvedSampler = resolvedSampler,
            resolvedScheduler = resolvedScheduler,
            usesSplitComponents = usesSplit,
            usesDualClip = usesDualClip,
            clipMatchedOnServer = clipMatchedOnServer,
            vaeMatchedOnServer = vaeMatchedOnServer,
            warnings = warnings
        )
    }

    /**
     * Merges live ComfyUI server checkpoints & UNETs with our curated Anima / Moss / SDXL / Flux / SD3.5 catalog
     * and any user-entered custom checkpoint names, de-duplicating by filename.
     */
    fun mergeCatalogWithServerModels(
        serverCheckpoints: List<String>,
        serverUnets: List<String>,
        customCheckpoints: List<String> = emptyList(),
        activeModelName: String = "",
        includeCuratedFallback: Boolean = true
    ): List<CheckpointDescriptor> {
        val byFileLower = linkedMapOf<String, CheckpointDescriptor>()

        // 1. Add all server-discovered checkpoints first with isServerInstalled = true
        (serverCheckpoints + serverUnets).forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotBlank()) {
                val key = trimmed.lowercase(Locale.US)
                byFileLower[key] = analyzeCheckpoint(trimmed, isServerInstalled = true)
            }
        }

        // 2. Add any user-registered custom checkpoints
        customCheckpoints.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotBlank()) {
                val key = trimmed.lowercase(Locale.US)
                if (!byFileLower.containsKey(key)) {
                    byFileLower[key] = analyzeCheckpoint(trimmed, isServerInstalled = true)
                }
            }
        }

        // 3. When disconnected (includeCuratedFallback = true), include curated offline catalog
        if (includeCuratedFallback) {
            if (activeModelName.isNotBlank()) {
                val key = activeModelName.trim().lowercase(Locale.US)
                if (!byFileLower.containsKey(key)) {
                    byFileLower[key] = analyzeCheckpoint(activeModelName.trim(), isServerInstalled = false)
                }
            }
            curatedCheckpoints().forEach { descriptor ->
                val key = descriptor.fileName.lowercase(Locale.US)
                if (!byFileLower.containsKey(key)) {
                    byFileLower[key] = descriptor
                }
            }
        }

        return byFileLower.values.toList()
    }

    /**
     * Applies the optimal CFG, steps, sampler, scheduler, and resolution for the given [descriptor]
     * while preserving the user's current prompts and seed.
     */
    fun applyRecommendedSettingsToParams(
        current: GenerationParams,
        descriptor: CheckpointDescriptor
    ): GenerationParams {
        val fam = descriptor.family
        val lower = descriptor.fileName.lowercase(Locale.US)
        val isFast = lower.contains("hyper-fast") ||
            lower.contains("schnell") ||
            lower.contains("lightning") ||
            lower.contains("turbo")
        val steps = when {
            fam == CheckpointFamily.ANIMA && isFast -> 10
            isFast -> 14
            else -> fam.defaultSteps
        }
        val cfg = when {
            fam == CheckpointFamily.ANIMA && isFast -> 1.0f
            lower.contains("hyper-fast") || lower.contains("lightning") -> 2.5f
            else -> fam.defaultCfg
        }
        return current.copy(
            modelName = descriptor.fileName,
            cfg = cfg,
            steps = steps,
            sampler = fam.defaultSampler,
            scheduler = fam.defaultScheduler,
            width = fam.defaultWidth,
            height = fam.defaultHeight,
            moss = descriptor.isMossFamily
        )
    }

    /**
     * Server-aware overload that applies optimal family settings AND auto-resolves companion
     * CLIP, CLIP type, VAE, weight_dtype, and server-supported sampler/scheduler.
     */
    fun applyRecommendedSettingsToParams(
        current: GenerationParams,
        descriptor: CheckpointDescriptor,
        capabilities: ServerCapabilities
    ): GenerationParams {
        val base = applyRecommendedSettingsToParams(current, descriptor)
        val resolution = resolveModelCompatibility(
            modelName = descriptor.fileName,
            capabilities = capabilities,
            params = base.copy(clipName = "", clipType = "", vaeName = "", weightDtype = "")
        )
        return base.copy(
            sampler = resolution.resolvedSampler,
            scheduler = resolution.resolvedScheduler,
            clipName = if (resolution.usesSplitComponents) resolution.clipName else "",
            clipType = if (resolution.usesSplitComponents) resolution.clipType else "",
            vaeName = if (resolution.usesSplitComponents) resolution.vaeName else "",
            weightDtype = if (resolution.usesSplitComponents) resolution.weightDtype else ""
        )
    }
}
