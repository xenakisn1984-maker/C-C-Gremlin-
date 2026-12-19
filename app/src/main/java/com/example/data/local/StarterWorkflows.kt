package com.example.data.local

object StarterWorkflows {

    val sdxlTxt2ImgJson = """
{
  "3": {
    "class_type": "KSampler",
    "_meta": { "title": "KSampler" },
    "inputs": {
      "seed": 428190531,
      "steps": 24,
      "cfg": 6.5,
      "sampler_name": "dpmpp_2m",
      "scheduler": "karras",
      "denoise": 1.0,
      "model": ["4", 0],
      "positive": ["6", 0],
      "negative": ["7", 0],
      "latent_image": ["5", 0]
    }
  },
  "4": {
    "class_type": "CheckpointLoaderSimple",
    "_meta": { "title": "Load Checkpoint" },
    "inputs": {
      "ckpt_name": "sd_xl_base_1.0.safetensors"
    }
  },
  "5": {
    "class_type": "EmptyLatentImage",
    "_meta": { "title": "Empty Latent Image" },
    "inputs": {
      "width": 1024,
      "height": 1024,
      "batch_size": 1
    }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Positive Prompt" },
    "inputs": {
      "text": "architectural studio photography of a warm minimalist lounge chair bathed in golden hour sunlight, crisp shadows, natural linen and walnut wood",
      "clip": ["4", 1]
    }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Negative Prompt" },
    "inputs": {
      "text": "blurry, lowres, watermark, oversaturated, deformed",
      "clip": ["4", 1]
    }
  },
  "8": {
    "class_type": "VAEDecode",
    "_meta": { "title": "VAE Decode" },
    "inputs": {
      "samples": ["3", 0],
      "vae": ["4", 2]
    }
  },
  "9": {
    "class_type": "SaveImage",
    "_meta": { "title": "Save Image" },
    "inputs": {
      "filename_prefix": "ComfyChair_SDXL",
      "images": ["8", 0]
    }
  }
}
    """.trimIndent()

    val fluxUnetJson = """
{
  "10": {
    "class_type": "UNETLoader",
    "_meta": { "title": "Load Diffusion Model (Flux)" },
    "inputs": {
      "unet_name": "flux1-dev.safetensors",
      "weight_dtype": "fp8_e4m3fn"
    }
  },
  "11": {
    "class_type": "DualCLIPLoader",
    "_meta": { "title": "DualCLIPLoader" },
    "inputs": {
      "clip_name1": "t5xxl_fp8_e4m3fn.safetensors",
      "clip_name2": "clip_l.safetensors",
      "type": "flux"
    }
  },
  "12": {
    "class_type": "VAELoader",
    "_meta": { "title": "Load VAE" },
    "inputs": {
      "vae_name": "ae.safetensors"
    }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Positive Prompt" },
    "inputs": {
      "text": "editorial portrait in moody neon cyberpunk alley, rain reflections, 35mm film grain",
      "clip": ["11", 0]
    }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Negative Prompt" },
    "inputs": {
      "text": "",
      "clip": ["11", 0]
    }
  },
  "5": {
    "class_type": "EmptySD3LatentImage",
    "_meta": { "title": "EmptySD3LatentImage" },
    "inputs": {
      "width": 1024,
      "height": 1280,
      "batch_size": 1
    }
  },
  "3": {
    "class_type": "KSampler",
    "_meta": { "title": "KSampler" },
    "inputs": {
      "seed": 910384722,
      "steps": 20,
      "cfg": 1.0,
      "sampler_name": "euler",
      "scheduler": "simple",
      "denoise": 1.0,
      "model": ["10", 0],
      "positive": ["6", 0],
      "negative": ["7", 0],
      "latent_image": ["5", 0]
    }
  },
  "8": {
    "class_type": "VAEDecode",
    "_meta": { "title": "VAE Decode" },
    "inputs": {
      "samples": ["3", 0],
      "vae": ["12", 0]
    }
  },
  "9": {
    "class_type": "SaveImage",
    "_meta": { "title": "Save Image" },
    "inputs": {
      "filename_prefix": "ComfyChair_Flux",
      "images": ["8", 0]
    }
  }
}
    """.trimIndent()

    val inpaintImg2ImgJson = """
{
  "4": {
    "class_type": "CheckpointLoaderSimple",
    "_meta": { "title": "Load Checkpoint" },
    "inputs": {
      "ckpt_name": "sd_xl_base_1.0.safetensors"
    }
  },
  "15": {
    "class_type": "LoadImage",
    "_meta": { "title": "Load Source Image" },
    "inputs": {
      "image": "source_input.png",
      "upload": "image"
    }
  },
  "16": {
    "class_type": "LoadImage",
    "_meta": { "title": "Load Inpaint Mask" },
    "inputs": {
      "image": "mask_input.png",
      "upload": "image"
    }
  },
  "17": {
    "class_type": "VAEEncodeForInpaint",
    "_meta": { "title": "VAE Encode (Inpaint)" },
    "inputs": {
      "grow_mask_by": 8,
      "pixels": ["15", 0],
      "vae": ["4", 2],
      "mask": ["16", 1]
    }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Positive Prompt" },
    "inputs": {
      "text": "replace masked area with brushed terracotta ceramic lamp, soft studio lighting",
      "clip": ["4", 1]
    }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Negative Prompt" },
    "inputs": {
      "text": "artifacts, seam, blurry, distorted",
      "clip": ["4", 1]
    }
  },
  "3": {
    "class_type": "KSampler",
    "_meta": { "title": "KSampler" },
    "inputs": {
      "seed": 77412903,
      "steps": 28,
      "cfg": 7.0,
      "sampler_name": "dpmpp_2m_sde",
      "scheduler": "karras",
      "denoise": 0.78,
      "model": ["4", 0],
      "positive": ["6", 0],
      "negative": ["7", 0],
      "latent_image": ["17", 0]
    }
  },
  "8": {
    "class_type": "VAEDecode",
    "_meta": { "title": "VAE Decode" },
    "inputs": {
      "samples": ["3", 0],
      "vae": ["4", 2]
    }
  },
  "9": {
    "class_type": "SaveImage",
    "_meta": { "title": "Save Image" },
    "inputs": {
      "filename_prefix": "ComfyChair_Inpaint",
      "images": ["8", 0]
    }
  }
}
    """.trimIndent()

    val wanTxt2VidJson = """
{
  "10": {
    "class_type": "UNETLoader",
    "_meta": { "title": "Wan 2.1 Diffusion Model" },
    "inputs": {
      "unet_name": "wan2.1_t2v_1.3B_bf16.safetensors",
      "weight_dtype": "default"
    }
  },
  "11": {
    "class_type": "CLIPLoader",
    "_meta": { "title": "Load UMT5 CLIP" },
    "inputs": {
      "clip_name": "umt5_xxl_fp8_e4m3fn_scaled.safetensors",
      "type": "wan"
    }
  },
  "12": {
    "class_type": "VAELoader",
    "_meta": { "title": "Load Wan VAE" },
    "inputs": {
      "vae_name": "wan_2.1_vae.safetensors"
    }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Video Prompt" },
    "inputs": {
      "text": "slow cinematic dolly push through a misty pine forest at dawn, volumetric sunbeams, natural camera motion",
      "clip": ["11", 0]
    }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Negative Prompt" },
    "inputs": {
      "text": "static, flicker, jitter, watermark, text",
      "clip": ["11", 0]
    }
  },
  "20": {
    "class_type": "EmptyHunyuanLatentVideo",
    "_meta": { "title": "Empty Video Latent" },
    "inputs": {
      "width": 832,
      "height": 480,
      "length": 49,
      "batch_size": 1
    }
  },
  "3": {
    "class_type": "KSampler",
    "_meta": { "title": "KSampler" },
    "inputs": {
      "seed": 55210488,
      "steps": 24,
      "cfg": 6.0,
      "sampler_name": "uni_pc",
      "scheduler": "simple",
      "denoise": 1.0,
      "model": ["10", 0],
      "positive": ["6", 0],
      "negative": ["7", 0],
      "latent_image": ["20", 0]
    }
  },
  "8": {
    "class_type": "VAEDecode",
    "_meta": { "title": "VAE Decode" },
    "inputs": {
      "samples": ["3", 0],
      "vae": ["12", 0]
    }
  },
  "21": {
    "class_type": "SaveAnimatedWEBP",
    "_meta": { "title": "Save Animated Video" },
    "inputs": {
      "filename_prefix": "ComfyChair_WanVideo",
      "fps": 16.0,
      "lossless": false,
      "quality": 88,
      "method": "default",
      "images": ["8", 0]
    }
  }
}
    """.trimIndent()

    val ltxImg2VidJson = """
{
  "10": {
    "class_type": "CheckpointLoaderSimple",
    "_meta": { "title": "LTX-2 Video Checkpoint" },
    "inputs": {
      "ckpt_name": "ltx-video-2b-v0.9.5.safetensors"
    }
  },
  "15": {
    "class_type": "LoadImage",
    "_meta": { "title": "Start Keyframe Image" },
    "inputs": {
      "image": "keyframe_input.png",
      "upload": "image"
    }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Motion Prompt" },
    "inputs": {
      "text": "gentle breeze rustling leaves, subtle camera pan right, smooth realistic physics",
      "clip": ["10", 1]
    }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Negative Prompt" },
    "inputs": {
      "text": "morphing, distorted faces, flicker",
      "clip": ["10", 1]
    }
  },
  "22": {
    "class_type": "LTXVImgToVideo",
    "_meta": { "title": "LTXV Img2Vid Conditioning" },
    "inputs": {
      "width": 768,
      "height": 512,
      "length": 65,
      "batch_size": 1,
      "positive": ["6", 0],
      "negative": ["7", 0],
      "vae": ["10", 2],
      "image": ["15", 0]
    }
  },
  "3": {
    "class_type": "KSampler",
    "_meta": { "title": "KSampler" },
    "inputs": {
      "seed": 314159265,
      "steps": 25,
      "cfg": 3.5,
      "sampler_name": "euler",
      "scheduler": "normal",
      "denoise": 1.0,
      "model": ["10", 0],
      "positive": ["22", 0],
      "negative": ["22", 1],
      "latent_image": ["22", 2]
    }
  },
  "8": {
    "class_type": "VAEDecode",
    "_meta": { "title": "VAE Decode" },
    "inputs": {
      "samples": ["3", 0],
      "vae": ["10", 2]
    }
  },
  "21": {
    "class_type": "SaveAnimatedWEBP",
    "_meta": { "title": "Save Animated Video" },
    "inputs": {
      "filename_prefix": "ComfyChair_LTX",
      "fps": 24.0,
      "lossless": false,
      "quality": 90,
      "method": "default",
      "images": ["8", 0]
    }
  }
}
    """.trimIndent()

    val mossStudioJson = """
{
  "3": {
    "class_type": "KSampler",
    "_meta": { "title": "KSampler (Moss Studio)" },
    "inputs": {
      "seed": 618033988,
      "steps": 26,
      "cfg": 5.0,
      "sampler_name": "dpmpp_2m_sde",
      "scheduler": "karras",
      "denoise": 1.0,
      "model": ["4", 0],
      "positive": ["6", 0],
      "negative": ["7", 0],
      "latent_image": ["5", 0]
    }
  },
  "4": {
    "class_type": "CheckpointLoaderSimple",
    "_meta": { "title": "Load Moss Checkpoint" },
    "inputs": {
      "ckpt_name": "moss-diffusion-v2-xl.safetensors"
    }
  },
  "5": {
    "class_type": "EmptyLatentImage",
    "_meta": { "title": "Empty Latent Image" },
    "inputs": {
      "width": 1024,
      "height": 1024,
      "batch_size": 1
    }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Positive Prompt" },
    "inputs": {
      "text": "moss high-coherence studio render, natural volumetric lighting, botanical glasshouse conservatory with warm brass details and lush emerald moss textures, 8k architectural photography",
      "clip": ["4", 1]
    }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Negative Prompt" },
    "inputs": {
      "text": "blurry, lowres, watermark, oversaturated, deformed, plastic skin, artifacts",
      "clip": ["4", 1]
    }
  },
  "8": {
    "class_type": "VAEDecode",
    "_meta": { "title": "VAE Decode" },
    "inputs": {
      "samples": ["3", 0],
      "vae": ["4", 2]
    }
  },
  "9": {
    "class_type": "SaveImage",
    "_meta": { "title": "Save Image" },
    "inputs": {
      "filename_prefix": "ComfyChair_Moss",
      "images": ["8", 0]
    }
  }
}
    """.trimIndent()

    val animaStudioJson = """
{
  "3": {
    "class_type": "KSampler",
    "_meta": { "title": "KSampler (Anima 2B)" },
    "inputs": {
      "seed": 428190531,
      "steps": 30,
      "cfg": 4.5,
      "sampler_name": "er_sde",
      "scheduler": "simple",
      "denoise": 1.0,
      "model": ["12", 0],
      "positive": ["6", 0],
      "negative": ["7", 0],
      "latent_image": ["5", 0]
    }
  },
  "5": {
    "class_type": "EmptyLatentImage",
    "_meta": { "title": "Empty Latent Image" },
    "inputs": {
      "width": 1024,
      "height": 1024,
      "batch_size": 1
    }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Positive Prompt" },
    "inputs": {
      "text": "masterpiece, best quality, expressive anime illustration of a traveler overlooking a luminous coastal cliff town at golden hour, dramatic volumetric clouds, crisp linework",
      "clip": ["11", 0]
    }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Negative Prompt" },
    "inputs": {
      "text": "worst quality, low quality, blurry, watermark, extra limbs, distorted anatomy",
      "clip": ["11", 0]
    }
  },
  "8": {
    "class_type": "VAEDecode",
    "_meta": { "title": "VAE Decode" },
    "inputs": {
      "samples": ["3", 0],
      "vae": ["10", 0]
    }
  },
  "9": {
    "class_type": "SaveImage",
    "_meta": { "title": "Save Image" },
    "inputs": {
      "filename_prefix": "ComfyChair_Anima",
      "images": ["8", 0]
    }
  },
  "10": {
    "class_type": "VAELoader",
    "_meta": { "title": "Load Qwen Image VAE" },
    "inputs": {
      "vae_name": "qwen_image_vae.safetensors"
    }
  },
  "11": {
    "class_type": "CLIPLoader",
    "_meta": { "title": "Load Qwen3 0.6B CLIP" },
    "inputs": {
      "clip_name": "qwen_3_06b_base.safetensors",
      "type": "stable_diffusion"
    }
  },
  "12": {
    "class_type": "UNETLoader",
    "_meta": { "title": "Load Anima Diffusion Model" },
    "inputs": {
      "unet_name": "anima-base-v1.0.safetensors",
      "weight_dtype": "default"
    }
  }
}
    """.trimIndent()

    val mossImageDitStudioJson = """
{
  "3": {
    "class_type": "KSampler",
    "_meta": { "title": "KSampler (MOSS-Image DiT)" },
    "inputs": {
      "seed": 618033988,
      "steps": 24,
      "cfg": 3.5,
      "sampler_name": "euler",
      "scheduler": "beta",
      "denoise": 1.0,
      "model": ["12", 0],
      "positive": ["6", 0],
      "negative": ["7", 0],
      "latent_image": ["5", 0]
    }
  },
  "5": {
    "class_type": "EmptySD3LatentImage",
    "_meta": { "title": "Empty 16ch Latent" },
    "inputs": {
      "width": 1024,
      "height": 1024,
      "batch_size": 1
    }
  },
  "6": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Positive Prompt" },
    "inputs": {
      "text": "moss high-coherence studio render, natural volumetric lighting, botanical glasshouse conservatory with warm brass details and lush emerald moss textures, 8k architectural photography",
      "clip": ["11", 0]
    }
  },
  "7": {
    "class_type": "CLIPTextEncode",
    "_meta": { "title": "Negative Prompt" },
    "inputs": {
      "text": "blurry, lowres, watermark, oversaturated, deformed, plastic skin, artifacts",
      "clip": ["11", 0]
    }
  },
  "8": {
    "class_type": "VAEDecode",
    "_meta": { "title": "VAE Decode" },
    "inputs": {
      "samples": ["3", 0],
      "vae": ["10", 0]
    }
  },
  "9": {
    "class_type": "SaveImage",
    "_meta": { "title": "Save Image" },
    "inputs": {
      "filename_prefix": "ComfyChair_MossDiT",
      "images": ["8", 0]
    }
  },
  "10": {
    "class_type": "VAELoader",
    "_meta": { "title": "Load MOSS VAE" },
    "inputs": {
      "vae_name": "qwen_image_vae.safetensors"
    }
  },
  "11": {
    "class_type": "CLIPLoader",
    "_meta": { "title": "Load MOSS Text Encoder" },
    "inputs": {
      "clip_name": "qwen_3_5_9b_fp8.safetensors",
      "type": "moss_image"
    }
  },
  "12": {
    "class_type": "UNETLoader",
    "_meta": { "title": "Load MOSS-Image Diffusion Model" },
    "inputs": {
      "unet_name": "moss_image_sft_int8_convrot.safetensors",
      "weight_dtype": "default"
    }
  }
}
    """.trimIndent()

    fun defaultPresets(): List<WorkflowPresetEntity> = listOf(
        WorkflowPresetEntity(
            name = "SDXL Studio Txt2Img",
            category = "IMAGE",
            description = "Standard CheckpointLoader -> CLIP -> KSampler -> VAEDecode pipeline.",
            workflowJson = sdxlTxt2ImgJson,
            notesMarkdown = "### SDXL Base Pipeline\n- Recommended **1024x1024** or **896x1152**\n- Works with `dpmpp_2m` + `karras`",
            isBuiltIn = true
        ),
        WorkflowPresetEntity(
            name = "Anima 2B Studio (UNET + Qwen)",
            category = "IMAGE",
            description = "Native Anima 2B Cosmos DiT pipeline: UNETLoader + Qwen3 0.6B CLIPLoader + Qwen Image VAELoader.",
            workflowJson = animaStudioJson,
            notesMarkdown = "### Anima 2B Pipeline\n- Diffusion model in `models/diffusion_models/` via `UNETLoader`\n- Text encoder `qwen_3_06b_base.safetensors` (`type=stable_diffusion`)\n- VAE `qwen_image_vae.safetensors`, CFG **4.5**, `er_sde` + `simple`",
            isBuiltIn = true
        ),
        WorkflowPresetEntity(
            name = "MOSS-Image DiT Studio",
            category = "IMAGE",
            description = "Native OpenMOSS / MOSS-Image DiT pipeline: UNETLoader + CLIPLoader (moss_image) + VAELoader + 16ch latent.",
            workflowJson = mossImageDitStudioJson,
            notesMarkdown = "### MOSS-Image DiT Pipeline\n- Diffusion model via `UNETLoader` (or `UnetLoaderGGUF` for `.gguf`)\n- Text encoder via `CLIPLoader` (`type=moss_image`)\n- 16-channel `EmptySD3LatentImage`, CFG **3.5**, `euler` + `beta`",
            isBuiltIn = true
        ),
        WorkflowPresetEntity(
            name = "Moss Checkpoint Studio",
            category = "IMAGE",
            description = "All-in-one Moss Diffusion XL checkpoint pipeline (auto-adapts to UNET split if a DiT weight is chosen).",
            workflowJson = mossStudioJson,
            notesMarkdown = "### Moss Checkpoint Pipeline\n- Native support for AIO checkpoints (`CheckpointLoaderSimple`) and automatic split-UNET adaptation for `moss_image` / `moss-dit` models",
            isBuiltIn = true
        ),
        WorkflowPresetEntity(
            name = "Flux.1 UNET Pipeline",
            category = "IMAGE",
            description = "Modern UNETLoader + DualCLIPLoader (T5-XXL & CLIP-L) + EmptySD3LatentImage.",
            workflowJson = fluxUnetJson,
            notesMarkdown = "### Flux.1 Dev/Schnell\n- Uses CFG **1.0** and `euler` + `simple`\n- Supports FP8 UNET weights",
            isBuiltIn = true
        ),
        WorkflowPresetEntity(
            name = "Inpaint & Img2Img",
            category = "INPAINT",
            description = "Source image + painted mask uploaded to ComfyUI with VAEEncodeForInpaint.",
            workflowJson = inpaintImg2ImgJson,
            notesMarkdown = "### Inpaint Workflow\n- Paint mask in the built-in **Mask Editor**\n- Adjust denoise `0.65 - 0.85`",
            isBuiltIn = true
        ),
        WorkflowPresetEntity(
            name = "Wan 2.1 Text-to-Video",
            category = "VIDEO",
            description = "Wan 2.1 UNET video pipeline with UMT5 CLIP and animated output.",
            workflowJson = wanTxt2VidJson,
            notesMarkdown = "### Wan 2.1 Video\n- Default `832x480` at **16 FPS**, 49 frames",
            isBuiltIn = true
        ),
        WorkflowPresetEntity(
            name = "LTX-2 Image-to-Video",
            category = "VIDEO",
            description = "Animate a source keyframe image using LTX-Video conditioning.",
            workflowJson = ltxImg2VidJson,
            notesMarkdown = "### LTX-2 Animate\n- Pick a keyframe image from your Gallery or Photo Picker",
            isBuiltIn = true
        )
    )
}
