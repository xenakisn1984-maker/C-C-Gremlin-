package com.example.domain

import com.example.data.local.LlmToolEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.random.Random

data class LlmToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class LlmToolParameterSpec(
    val name: String,
    val type: String = "string", // "string", "integer", "number", "boolean"
    val description: String = "",
    val required: Boolean = true
)

object LlmToolEngine {

    fun defaultBuiltInTools(): List<LlmToolEntity> = listOf(
        LlmToolEntity(
            name = "get_comfy_server_status",
            displayName = "Inspect ComfyUI Server & Models",
            description = "Returns the active ComfyUI server status, heartbeat last_seen/stale state, GPU name, free/total VRAM, queue workload, and live checkpoints, LoRAs, samplers, vae, clip, controlnet, and upscale_models.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "include_models",
                            JSONObject().apply {
                                put("type", "boolean")
                                put("description", "Whether to list available checkpoints, LoRAs, samplers, vae, clip, controlnet, and upscale_models (capped at 50 per category).")
                            }
                        )
                    }
                )
                put("required", JSONArray())
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://get_comfy_server_status",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "switch_image_model",
            displayName = "Switch Image Checkpoint & LoRA Stack",
            description = "Loads a checkpoint model and optional ordered LoRA stack into ComfyChair's Image Studio (validated against live /object_info/CheckpointLoaderSimple and LoadLoRA / LoraLoader listings) and optionally queues a render.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "checkpoint",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Checkpoint filename to load (validated against live listing from GET /object_info/CheckpointLoaderSimple).")
                            }
                        )
                        put(
                            "loras",
                            JSONObject().apply {
                                put("type", "array")
                                put("description", "Optional ordered LoRA stack; each name validated against LoadLoRA / LoraLoader object_info.")
                                put(
                                    "items",
                                    JSONObject().apply {
                                        put("type", "object")
                                        put(
                                            "properties",
                                            JSONObject().apply {
                                                put(
                                                    "name",
                                                    JSONObject().apply {
                                                        put("type", "string")
                                                        put("description", "LoRA filename.")
                                                    }
                                                )
                                                put(
                                                    "strength",
                                                    JSONObject().apply {
                                                        put("type", "number")
                                                        put("description", "LoRA strength (e.g. 0.5 to 1.2).")
                                                    }
                                                )
                                            }
                                        )
                                        put("required", JSONArray().put("name").put("strength"))
                                    }
                                )
                            }
                        )
                        put(
                            "queue_immediately",
                            JSONObject().apply {
                                put("type", "boolean")
                                put("description", "If true and a render is staged while connected, rebuilds graph loader nodes and queues immediately (default false).")
                            }
                        )
                    }
                )
                put("required", JSONArray().put("checkpoint"))
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://switch_image_model",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "configure_image_studio",
            displayName = "Configure & Queue Image Studio",
            description = "Updates ComfyChair's Image Studio generation parameters (positive prompt, negative prompt, resolution, steps, CFG, sampler, moss mode, seed where -1 randomizes at queue time, plus img2img init_image_path, denoise, and batch_size) and optionally queues an image render.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "positive_prompt",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Detailed positive diffusion prompt.")
                            }
                        )
                        put(
                            "negative_prompt",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Negative prompt tags to avoid.")
                            }
                        )
                        put(
                            "width",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Image width in pixels (e.g. 1024, 832, 1216).")
                            }
                        )
                        put(
                            "height",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Image height in pixels (e.g. 1024, 1216, 832).")
                            }
                        )
                        put(
                            "steps",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Sampling step count (e.g. 20 to 40).")
                            }
                        )
                        put(
                            "cfg",
                            JSONObject().apply {
                                put("type", "number")
                                put("description", "Classifier-Free Guidance scale (e.g. 1.0 to 8.0).")
                            }
                        )
                        put(
                            "sampler",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Sampler name such as euler, dpmpp_2m, euler_ancestral.")
                            }
                        )
                        put(
                            "moss",
                            JSONObject().apply {
                                put("type", "boolean")
                                put("description", "Enable Moss Diffusion checkpoint mode (default false).")
                            }
                        )
                        put(
                            "seed",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Generation seed (-1 = randomize at queue time, ComfyUI convention).")
                            }
                        )
                        put(
                            "init_image_path",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Optional server image filename (e.g. 'ComfyChair_00001_.png' from /upload/image or prior render) to switch the graph to Img2Img (LoadImage -> VAEEncode -> KSampler). Pass empty string '' to clear back to Txt2Img.")
                            }
                        )
                        put(
                            "denoise",
                            JSONObject().apply {
                                put("type", "number")
                                put("description", "KSampler denoising strength (0.0 to 1.0, default 1.0 for Txt2Img; 0.35 to 0.75 recommended for Img2Img iteration).")
                            }
                        )
                        put(
                            "batch_size",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Number of images to generate per queue batch (1 to 8, default 1).")
                            }
                        )
                        put(
                            "queue_immediately",
                            JSONObject().apply {
                                put("type", "boolean")
                                put("description", "If true and ComfyUI server is connected, immediately queues the image generation.")
                            }
                        )
                    }
                )
                put("required", JSONArray())
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://configure_image_studio",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "configure_video_studio",
            displayName = "Configure & Queue Video Studio",
            description = "Updates ComfyChair's Video Studio parameters for Wan 2.1 / LTX-Video (positive prompt, negative prompt, width, height, frame_count, fps, steps, cfg, and seed where -1 randomizes at queue time) and optionally queues a video job.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "positive_prompt",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Cinematic motion and scene description prompt.")
                            }
                        )
                        put(
                            "negative_prompt",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Negative prompt for video artifacts.")
                            }
                        )
                        put(
                            "width",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Video frame width (e.g. 832, 768).")
                            }
                        )
                        put(
                            "height",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Video frame height (e.g. 480, 512).")
                            }
                        )
                        put(
                            "frame_count",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Total frames to generate (e.g. 33, 49, 65, 81).")
                            }
                        )
                        put(
                            "fps",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Frames per second (e.g. 16, 24).")
                            }
                        )
                        put(
                            "steps",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Sampling step count (e.g. 20 to 40).")
                            }
                        )
                        put(
                            "cfg",
                            JSONObject().apply {
                                put("type", "number")
                                put("description", "Classifier-Free Guidance scale (e.g. 1.0 to 7.0).")
                            }
                        )
                        put(
                            "seed",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Video generation seed for reproducibility (default -1, where -1 randomizes at queue time).")
                            }
                        )
                        put(
                            "queue_immediately",
                            JSONObject().apply {
                                put("type", "boolean")
                                put("description", "If true and ComfyUI server is connected, queues the video generation.")
                            }
                        )
                    }
                )
                put("required", JSONArray())
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://configure_video_studio",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "comfy_api",
            displayName = "Scoped ComfyUI API Proxy",
            description = "Generic scoped proxy to the configured ComfyUI server API. Supports GET and POST (max 64KB JSON body; up to 4MB base64 multipart upload for POST /upload/image) on allowlisted paths (/object_info/*, /history/*, /view/*, /prompt, /queue*, /system_stats, /models/*, /experiment/*, /upload/image, /interrupt, /free, /revisions) with 15s timeout and 100KB output cap.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "method",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("GET").put("POST"))
                                put("description", "HTTP method ('GET' or 'POST').")
                            }
                        )
                        put(
                            "path",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Allowlisted ComfyUI API path starting with '/' (e.g. '/object_info/KSampler', '/queue', '/system_stats', '/history', '/prompt', '/models/checkpoints', '/upload/image', '/interrupt', '/free', '/revisions').")
                            }
                        )
                        put(
                            "body",
                            JSONObject().apply {
                                put("type", "object")
                                put("description", "Optional JSON body object for POST requests. For POST /upload/image, pass {filename, image_base64, overwrite, subfolder?, type?} to send multipart/form-data.")
                            }
                        )
                    }
                )
                put("required", JSONArray().put("method").put("path"))
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://comfy_api",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "capture_ui",
            displayName = "Capture Live Studio UI & State",
            description = "Captures live state and/or a genuine offscreen Jetpack Compose screenshot of a ComfyChair panel (FULL_APP, IMAGE_STUDIO, VIDEO_STUDIO, GALLERY, WORKFLOWS, SETTINGS) without switching the user's visible tab.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "mode",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("screenshot").put("state").put("both"))
                                put("description", "Capture mode: 'screenshot', 'state', or 'both' (default 'both').")
                            }
                        )
                        put(
                            "panel",
                            JSONObject().apply {
                                put("type", "string")
                                put(
                                    "enum",
                                    JSONArray()
                                        .put("FULL_APP")
                                        .put("IMAGE_STUDIO")
                                        .put("VIDEO_STUDIO")
                                        .put("GALLERY")
                                        .put("WORKFLOWS")
                                        .put("SETTINGS")
                                )
                                put("description", "Target ComfyChair panel to inspect offscreen without switching tabs (default 'FULL_APP').")
                            }
                        )
                        put(
                            "scroll_offset_px",
                            JSONObject().apply {
                                put("type", "integer")
                                put("minimum", 0)
                                put("description", "Optional non-negative pixel scroll offset (default 0) applied before offscreen layout capture so clipped horizontal chip rows or lower vertical sections become visible.")
                            }
                        )
                        put(
                            "scroll_target",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("first_horizontal").put("first_vertical"))
                                put("description", "Optional scroll target axis when scroll_offset_px > 0: 'first_horizontal' (default) or 'first_vertical'.")
                            }
                        )
                    }
                )
                put("required", JSONArray())
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://capture_ui",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "project_file",
            displayName = "Read Bundled Project Source Files",
            description = "Strictly read-only access to bundled project source files under APK assets/devsource/ (debug builds only) using canonical repo-root-relative paths (e.g. app/src/main/..., app/build.gradle.kts, gradle/libs.versions.toml). Supports action='list' (surfaces build-info.json with baseline_kind, git_available, and git_sha first) and action='read' (UTF-8 text, 64KB cap).",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "action",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("read").put("list"))
                                put("description", "Action to perform: 'read' or 'list'.")
                            }
                        )
                        put(
                            "path",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Relative path under devsource/ (e.g., 'build-info.json', 'src', 'app/build.gradle.kts').")
                            }
                        )
                    }
                )
                put("required", JSONArray().put("action"))
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://project_file",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "export_workflow_graph",
            displayName = "Export Structured Workflow Graph",
            description = "Exports a ComfyUI workflow preset (saved or starter) as structured nodes[], directed links[], stage groupings[], and referenced_models (checkpoints, unets, loras, vaes, clip, controlnet, upscale_models). Truncates at 80KB.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "workflow_id",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Required numeric ID of the workflow preset to export.")
                            }
                        )
                    }
                )
                put("required", JSONArray().put("workflow_id"))
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://export_workflow_graph",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "list_workflows_and_gallery",
            displayName = "List Workflows & Gallery History",
            description = "Lists saved ComfyUI workflow presets (IMAGE, VIDEO, INPAINT) and recent cached renders in the ComfyChair Gallery.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "category_filter",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Optional filter: ALL, IMAGE, VIDEO, or INPAINT.")
                            }
                        )
                    }
                )
                put("required", JSONArray())
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://list_workflows_and_gallery",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "calculate_studio_math",
            displayName = "Latent Resolution & Math Calculator",
            description = "Evaluates mathematical expressions and calculates optimal multiple-of-64 latent dimensions, megapixel budget, and video duration for SDXL, Flux, and Wan 2.1.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "expression",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Math expression to evaluate (e.g. '1024 * 1024 / 1000000' or '81 / 16').")
                            }
                        )
                        put(
                            "aspect_ratio",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Optional target aspect ratio like '16:9', '9:16', '1:1', '4:3', '21:9'.")
                            }
                        )
                        put(
                            "target_megapixels",
                            JSONObject().apply {
                                put("type", "number")
                                put("description", "Target megapixel budget (default 1.0 for SDXL/Flux).")
                            }
                        )
                    }
                )
                put("required", JSONArray())
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://calculate_studio_math",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "speak_with_chatterbox_tts",
            displayName = "Speak with Chatterbox TTS",
            description = "Synthesizes and plays expressive neural speech aloud in the chat using the Chatterbox TTS server (:8810). Supports predefined voices, zero-shot cloned voices ('clone:<file>'), prosody presets ('natural', 'expressive', 'dramatic', 'calm', 'fast'), and fine-grained exaggeration, cfg_weight, temperature, speed, and seed controls.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "text",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Spoken dialogue or narration to synthesize with Chatterbox TTS.")
                            }
                        )
                        put(
                            "voice",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Optional Chatterbox voice ID or cloned reference (e.g. 'default', 'Emily.wav', or 'clone:my_voice.wav').")
                            }
                        )
                        put(
                            "preset",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("natural").put("expressive").put("dramatic").put("calm").put("fast"))
                                put("description", "Optional prosody preset ('natural', 'expressive', 'dramatic', 'calm', 'fast').")
                            }
                        )
                        put(
                            "speed",
                            JSONObject().apply {
                                put("type", "number")
                                put("description", "Optional speech rate multiplier between 0.5 and 2.0 (default 1.0).")
                            }
                        )
                        put(
                            "exaggeration",
                            JSONObject().apply {
                                put("type", "number")
                                put("description", "Chatterbox emotional expressiveness exaggeration (0.0 to 2.0, default 0.5).")
                            }
                        )
                        put(
                            "cfg_weight",
                            JSONObject().apply {
                                put("type", "number")
                                put("description", "Chatterbox CFG weight / pacing control (0.0 to 1.0, default 0.5).")
                            }
                        )
                        put(
                            "temperature",
                            JSONObject().apply {
                                put("type", "number")
                                put("description", "Chatterbox sampling temperature (0.1 to 1.5, default 0.8).")
                            }
                        )
                        put(
                            "seed",
                            JSONObject().apply {
                                put("type", "integer")
                                put("description", "Optional deterministic seed (-1 for random, >= 0 for repeatable voice generation).")
                            }
                        )
                    }
                )
                put("required", JSONArray().put("text"))
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://speak_with_chatterbox_tts",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "configure_chatterbox_tts",
            displayName = "Configure & Inspect Chatterbox TTS",
            description = "Inspects Chatterbox TTS (:8810) server status/voices, pings the server with dialect auto-detection, or updates Chatterbox settings (voice, prosody preset, exaggeration, cfg_weight, temperature, speed, seed, auto_speak, chunk_long_responses, dialect, base_url).",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "action",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("status").put("ping").put("configure").put("clear_cache"))
                                put("description", "Action: 'status' (read config & voices), 'ping' (live probe + auto-detect dialect), 'configure' (update settings), or 'clear_cache'.")
                            }
                        )
                        put("voice", JSONObject().put("type", "string").put("description", "Voice ID or 'clone:<file>' to set active."))
                        put(
                            "preset",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("natural").put("expressive").put("dramatic").put("calm").put("fast"))
                                put("description", "Apply a prosody preset.")
                            }
                        )
                        put("base_url", JSONObject().put("type", "string").put("description", "Chatterbox server URL (e.g. 'http://100.72.60.80:8810')."))
                        put(
                            "dialect",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("chatterbox_native").put("openai_compatible").put("flat_chatterbox"))
                                put("description", "Chatterbox API dialect.")
                            }
                        )
                        put("exaggeration", JSONObject().put("type", "number").put("description", "Emotion exaggeration (0.0 to 2.0)."))
                        put("cfg_weight", JSONObject().put("type", "number").put("description", "CFG pacing weight (0.0 to 1.0)."))
                        put("temperature", JSONObject().put("type", "number").put("description", "Sampling temperature (0.1 to 1.5)."))
                        put("speed", JSONObject().put("type", "number").put("description", "Speech speed (0.5 to 2.0)."))
                        put("seed", JSONObject().put("type", "integer").put("description", "Deterministic seed (-1 for random)."))
                        put("auto_speak", JSONObject().put("type", "boolean").put("description", "Auto-speak assistant replies."))
                        put("chunk_long_responses", JSONObject().put("type", "boolean").put("description", "Enable sentence-boundary chunking for long replies."))
                    }
                )
                put("required", JSONArray().put("action"))
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://configure_chatterbox_tts",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "search_wikipedia",
            displayName = "Wikipedia Encyclopedia Lookup",
            description = "Fetches a real Wikipedia article summary for a topic or entity via the Wikimedia REST API.",
            parametersSchemaJson = buildParametersSchemaJson(
                listOf(
                    LlmToolParameterSpec(
                        name = "query",
                        type = "string",
                        description = "Article title or topic to look up on Wikipedia (e.g. 'Diffusion model' or 'Cyberpunk')",
                        required = true
                    )
                )
            ),
            executionType = "HTTP_REQUEST",
            httpMethod = "GET",
            endpointOrTemplate = "https://en.wikipedia.org/api/rest_v1/page/summary/{{query}}",
            headersJson = """{"User-Agent":"ComfyChair/1.0 (LM Studio Hub plugin; contact@comfychair.app)"}""",
            pluginSlug = "lmstudio/wikipedia",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "web_search_instant",
            displayName = "Web Search Instant Answer",
            description = "Queries DuckDuckGo Instant Answer API for live topic abstracts, definitions, and related web topics.",
            parametersSchemaJson = buildParametersSchemaJson(
                listOf(
                    LlmToolParameterSpec(
                        name = "query",
                        type = "string",
                        description = "Search query keywords",
                        required = true
                    )
                )
            ),
            executionType = "HTTP_REQUEST",
            httpMethod = "GET",
            endpointOrTemplate = "https://api.duckduckgo.com/?q={{query}}&format=json&no_html=1&skip_disambig=1",
            headersJson = """{"User-Agent":"ComfyChair/1.0 (LM Studio Hub plugin; contact@comfychair.app)"}""",
            pluginSlug = "lmstudio/web-search",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "fetch_url",
            displayName = "Fetch Public Web Page",
            description = "Fetches a public HTTP/HTTPS web page (HTML, text, Markdown, or JSON) for research. Blocks loopback, RFC1918, link-local, IPv6 ULA, and CGNAT/Tailscale ranges. Strips HTML chrome and preserves inline links (8000 char cap).",
            parametersSchemaJson = buildParametersSchemaJson(
                listOf(
                    LlmToolParameterSpec(
                        name = "url",
                        type = "string",
                        description = "Public http:// or https:// URL to fetch for research.",
                        required = true
                    )
                )
            ),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://fetch_url",
            pluginSlug = "lmstudio/web-research",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "web_search",
            displayName = "Web Search (Full Results)",
            description = "Searches the web via DuckDuckGo HTML and returns up to 5 real web results with title, url, and snippet (rate-limited).",
            parametersSchemaJson = buildParametersSchemaJson(
                listOf(
                    LlmToolParameterSpec(
                        name = "query",
                        type = "string",
                        description = "Search query keywords for web research.",
                        required = true
                    )
                )
            ),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://web_search",
            pluginSlug = "lmstudio/web-research",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = "submit_change",
            displayName = "Submit Code Change Patch",
            description = "Creates a git-apply compatible unified diff patch proposal in the app-internal Change Requests queue (never mutates live source or assets) using canonical repo-root-relative paths (e.g. app/src/main/...). Every patch header documents baseline provenance (verified git_commit SHA or workspace_state). Requires title, rationale, files array ({path, action: create|modify, content}), and acceptance_tests.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "title",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Short descriptive title of the proposed change.")
                            }
                        )
                        put(
                            "rationale",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Root-cause explanation and why this change is needed.")
                            }
                        )
                        put(
                            "files",
                            JSONObject().apply {
                                put("type", "array")
                                put("description", "List of files to create or modify against the bundled devsource baseline.")
                                put(
                                    "items",
                                    JSONObject().apply {
                                        put("type", "object")
                                        put(
                                            "properties",
                                            JSONObject().apply {
                                                put("path", JSONObject().put("type", "string").put("description", "Repo-relative file path."))
                                                put(
                                                    "action",
                                                    JSONObject()
                                                        .put("type", "string")
                                                        .put("enum", JSONArray().put("create").put("modify"))
                                                        .put("description", "Whether to create a new file or modify an existing bundled baseline file.")
                                                )
                                                put("content", JSONObject().put("type", "string").put("description", "Complete proposed file contents."))
                                            }
                                        )
                                        put("required", JSONArray().put("path").put("action").put("content"))
                                    }
                                )
                            }
                        )
                        put(
                            "acceptance_tests",
                            JSONObject().apply {
                                put("type", "array")
                                put("description", "List of verifiable acceptance criteria for this patch.")
                                put("items", JSONObject().put("type", "string"))
                            }
                        )
                    }
                )
                put("required", JSONArray().put("title").put("rationale").put("files").put("acceptance_tests"))
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://submit_change",
            pluginSlug = "lmstudio/dev-bridge",
            isEnabled = true,
            isBuiltIn = true
        ),
        LlmToolEntity(
            name = LlmToolForgeEngine.FORGE_TOOL_NAME,
            displayName = "Autonomous Tool Forge",
            description = "Autonomously creates, updates, tests, lists, inspects, or deletes reusable custom tools when existing tools cannot complete the user's request. Supports 5 sandboxed declarative engines: 'HTTP_REQUEST' (REST APIs with {{param}} URL/body templates & response_json_path), 'TOOL_PIPELINE' (chains existing ComfyChair tools via steps[] and {{steps.<id>.<path>}}), 'EXPR_CALCULATOR' (deterministic multi-formula math/unit conversions), 'STUDIO_ACTION' (Image/Video Studio prompts), and 'TEMPLATE_TRANSFORM' (text/regex transforms). Newly created tools become immediately callable on the next turn or immediately via invoke_immediately=true.",
            parametersSchemaJson = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "action",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("create").put("update").put("list").put("inspect").put("test").put("delete"))
                                put("description", "Operation: 'create' a new tool, 'update' an existing custom/AI-forged tool, 'list' tools, 'inspect' a tool's definition, 'test' a tool with test_arguments, or 'delete' an AI-forged/custom tool.")
                            }
                        )
                        put(
                            "name",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Unique snake_case tool identifier (2-64 chars, cannot overwrite built-in tools).")
                            }
                        )
                        put(
                            "display_name",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Short human-readable title shown in Tool Studio.")
                            }
                        )
                        put(
                            "description",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Clear description of what the tool does and when to invoke it.")
                            }
                        )
                        put(
                            "execution_type",
                            JSONObject().apply {
                                put("type", "string")
                                put(
                                    "enum",
                                    JSONArray()
                                        .put(LlmToolForgeEngine.EXEC_HTTP_REQUEST)
                                        .put(LlmToolForgeEngine.EXEC_TOOL_PIPELINE)
                                        .put(LlmToolForgeEngine.EXEC_EXPR_CALCULATOR)
                                        .put(LlmToolForgeEngine.EXEC_STUDIO_ACTION)
                                        .put(LlmToolForgeEngine.EXEC_TEMPLATE_TRANSFORM)
                                )
                                put("description", "Sandboxed execution backend for the forged tool.")
                            }
                        )
                        put(
                            "parameters",
                            JSONObject().apply {
                                put("type", "array")
                                put("description", "List of input parameters ({name, type, description, required}).")
                                put(
                                    "items",
                                    JSONObject().apply {
                                        put("type", "object")
                                        put(
                                            "properties",
                                            JSONObject().apply {
                                                put("name", JSONObject().put("type", "string"))
                                                put("type", JSONObject().put("type", "string").put("enum", JSONArray().put("string").put("integer").put("number").put("boolean").put("array").put("object")))
                                                put("description", JSONObject().put("type", "string"))
                                                put("required", JSONObject().put("type", "boolean"))
                                            }
                                        )
                                        put("required", JSONArray().put("name"))
                                    }
                                )
                            }
                        )
                        put(
                            "parameters_schema_json",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Optional raw OpenAI JSON Schema string (alternative to 'parameters' array).")
                            }
                        )
                        put(
                            "http_method",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("GET").put("POST").put("PUT").put("DELETE"))
                                put("description", "HTTP verb for HTTP_REQUEST tools (default GET).")
                            }
                        )
                        put(
                            "endpoint_or_template",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Implementation body: URL template for HTTP_REQUEST; JSON {\"steps\":[{\"id\":\"s1\",\"tool\":\"...\",\"arguments\":{...}}]} for TOOL_PIPELINE; newline 'var = expr' formulas for EXPR_CALCULATOR; 'image: ...'/'video: ...' for STUDIO_ACTION; or template string/JSON for TEMPLATE_TRANSFORM.")
                            }
                        )
                        put(
                            "headers",
                            JSONObject().apply {
                                put("type", "object")
                                put("description", "Optional HTTP headers map for HTTP_REQUEST tools.")
                            }
                        )
                        put(
                            "body_template",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Optional POST/PUT JSON body template with {{param}} placeholders for HTTP_REQUEST tools.")
                            }
                        )
                        put(
                            "response_json_path",
                            JSONObject().apply {
                                put("type", "string")
                                put("description", "Optional dot/index JSON path (e.g. 'data.items[0].price') to extract from HTTP_REQUEST JSON responses.")
                            }
                        )
                        put(
                            "response_mode",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("text").put("base64"))
                                put("description", "HTTP_REQUEST response decoding mode: 'text' (default) or 'base64' (returns binary body as base64 + content_type up to 2MB cap, e.g. for inspecting /view?filename=...&type=output renders).")
                            }
                        )
                        put(
                            "response_mode",
                            JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray().put("text").put("base64"))
                                put("description", "HTTP_REQUEST response decoding mode: 'text' (default) or 'base64' (returns binary body as base64 + content_type up to 2MB cap, e.g. for inspecting /view?filename=...&type=output renders).")
                            }
                        )
                        put(
                            "test_arguments",
                            JSONObject().apply {
                                put("type", "object")
                                put("description", "Optional arguments JSON to immediately execute/verify the tool on create/update/test.")
                            }
                        )
                        put(
                            "invoke_immediately",
                            JSONObject().apply {
                                put("type", "boolean")
                                put("description", "If true during create/update, immediately runs the newly forged tool using test_arguments and returns its live output.")
                            }
                        )
                        put(
                            "requires_confirmation",
                            JSONObject().apply {
                                put("type", "boolean")
                                put("description", "If true, prompts the user before future autonomous invocations of this tool (default false).")
                            }
                        )
                    }
                )
                put("required", JSONArray().put("action"))
            }.toString(),
            executionType = "BUILTIN_STUDIO",
            endpointOrTemplate = "builtin://forge_tool",
            isEnabled = true,
            isBuiltIn = true
        )
    )

    fun sanitizeToolName(rawName: String): String {
        val cleaned = rawName.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_]+"), "_")
            .trim('_')
        return cleaned.ifBlank { "custom_tool_${Random.nextInt(100, 999)}" }
    }

    fun buildParametersSchemaJson(params: List<LlmToolParameterSpec>): String {
        val props = JSONObject()
        val reqArr = JSONArray()
        params.forEach { p ->
            val safeName = sanitizeToolName(p.name)
            if (safeName.isNotBlank()) {
                props.put(
                    safeName,
                    JSONObject().apply {
                        put("type", p.type.lowercase(Locale.US))
                        put("description", p.description.ifBlank { "Parameter $safeName" })
                    }
                )
                if (p.required) {
                    reqArr.put(safeName)
                }
            }
        }
        return JSONObject().apply {
            put("type", "object")
            put("properties", props)
            put("required", reqArr)
        }.toString(2)
    }

    fun parseParametersSchemaJson(schemaJson: String): List<LlmToolParameterSpec> {
        return runCatching {
            val root = JSONObject(schemaJson)
            val props = root.optJSONObject("properties") ?: return emptyList()
            val reqSet = mutableSetOf<String>()
            val reqArr = root.optJSONArray("required")
            if (reqArr != null) {
                for (i in 0 until reqArr.length()) {
                    reqSet.add(reqArr.optString(i))
                }
            }
            val list = mutableListOf<LlmToolParameterSpec>()
            val keys = props.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val pObj = props.optJSONObject(key) ?: continue
                list.add(
                    LlmToolParameterSpec(
                        name = key,
                        type = pObj.optString("type", "string"),
                        description = pObj.optString("description", ""),
                        required = key in reqSet
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun toOpenAiToolsJsonArray(tools: List<LlmToolEntity>): JSONArray {
        val array = JSONArray()
        tools.filter { it.isEnabled }
            .distinctBy { it.name.trim().lowercase(Locale.US) }
            .forEach { tool ->
                val schemaObj = runCatching { JSONObject(tool.parametersSchemaJson) }
                    .getOrElse {
                        JSONObject().apply {
                            put("type", "object")
                            put("properties", JSONObject())
                        }
                    }
                array.put(
                    JSONObject().apply {
                        put("type", "function")
                        put(
                            "function",
                            JSONObject().apply {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", schemaObj)
                            }
                        )
                    }
                )
            }
        return array
    }

    /**
     * System prompt augmentation that enables ANY model in LM Studio (even models without native
     * OpenAI tool-call Jinja templates) to call tools using `<tool_call>{"name": "...", "arguments": {...}}</tool_call>`.
     */
    fun buildToolSystemPromptAugmentation(tools: List<LlmToolEntity>): String {
        val enabled = tools.filter { it.isEnabled }
            .distinctBy { it.name.trim().lowercase(Locale.US) }
        if (enabled.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("\n\n## Available Tools\n")
        sb.append("You have access to the following tools inside ComfyChair Studio. ")
        sb.append("If you need to invoke a tool, either use native function calling OR emit a tool call block in this exact XML format:\n")
        sb.append("<tool_call>{\"name\": \"tool_name\", \"arguments\": {\"param\": \"value\"}}</tool_call>\n\n")
        enabled.forEach { t ->
            sb.append("- **").append(t.name).append("**: ").append(t.description)
                .append(" | Schema: ").append(t.parametersSchemaJson.replace("\n", " ")).append("\n")
        }
        if (enabled.any { it.name.equals(LlmToolForgeEngine.FORGE_TOOL_NAME, ignoreCase = true) }) {
            sb.append("\n### Autonomous Tool Creation\n")
            sb.append("If the user's request requires an API query, calculation, multi-step studio workflow, or reusable automation that no existing tool provides, call `forge_tool` (`action: \"create\"`) to build a reusable custom tool (`HTTP_REQUEST`, `TOOL_PIPELINE`, `EXPR_CALCULATOR`, `STUDIO_ACTION`, or `TEMPLATE_TRANSFORM`). ")
            sb.append("Pass `invoke_immediately: true` with `test_arguments` to create and run it in one step, or invoke the new tool by name on the very next turn.\n")
        }
        return sb.toString()
    }

    /**
     * Extracts `<tool_call>{...}</tool_call>` or ```tool_call {...} ``` blocks from raw LLM text.
     * Returns a pair of (cleanedDisplayContent, extractedToolCalls).
     */
    fun extractInlineToolCalls(rawContent: String): Pair<String, List<LlmToolCall>> {
        val calls = mutableListOf<LlmToolCall>()
        var working = rawContent

        val xmlRegex = Regex("<tool_call>\\s*([\\s\\S]*?)\\s*</tool_call>", RegexOption.IGNORE_CASE)
        xmlRegex.findAll(working).forEach { match ->
            parseSingleToolCallPayload(match.groupValues[1])?.let { calls.add(it) }
        }
        working = xmlRegex.replace(working, "")

        val fenceRegex = Regex("```tool_call\\s*([\\s\\S]*?)\\s*```", RegexOption.IGNORE_CASE)
        fenceRegex.findAll(working).forEach { match ->
            parseSingleToolCallPayload(match.groupValues[1])?.let { calls.add(it) }
        }
        working = fenceRegex.replace(working, "")

        return working.trim() to calls
    }

    private fun parseSingleToolCallPayload(rawPayload: String): LlmToolCall? {
        return runCatching {
            val json = JSONObject(rawPayload.trim())
            val fnObj = json.optJSONObject("function") ?: json
            val name = fnObj.optString("name", "").trim()
            if (name.isEmpty()) return null
            val argsAny = fnObj.opt("arguments") ?: fnObj.opt("parameters") ?: JSONObject()
            val argsStr = when (argsAny) {
                is JSONObject -> argsAny.toString()
                is String -> argsAny.ifBlank { "{}" }
                else -> "{}"
            }
            val id = json.optString("id", "call_${UUID.randomUUID().toString().take(8)}")
            LlmToolCall(id = id, name = name, argumentsJson = argsStr)
        }.getOrNull()
    }

    fun serializeToolCalls(calls: List<LlmToolCall>): String {
        if (calls.isEmpty()) return ""
        val arr = JSONArray()
        calls.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("arguments", c.argumentsJson)
                }
            )
        }
        return arr.toString()
    }

    fun deserializeToolCalls(rawJson: String): List<LlmToolCall> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            val list = mutableListOf<LlmToolCall>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "call_$i")
                val name = obj.optString("name", "")
                val args = obj.optString("arguments", "{}")
                if (name.isNotBlank()) {
                    list.add(LlmToolCall(id = id, name = name, argumentsJson = args))
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    fun substituteTemplatePlaceholders(
        template: String,
        argsJson: String,
        extraContext: Map<String, String> = emptyMap()
    ): String {
        val argsObj = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        var result = template
        val keys = argsObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = argsObj.opt(k)?.toString().orEmpty()
            result = result.replace("{{$k}}", v)
        }
        extraContext.forEach { (k, v) ->
            result = result.replace("{{$k}}", v)
        }
        result = result.replace("{{random_seed}}", Random.nextLong(100_000L, 9_999_999_999L).toString())
        result = result.replace("{{timestamp}}", System.currentTimeMillis().toString())
        result = result.replace("{{arguments_json}}", argsObj.toString())
        return result
    }

    /**
     * Substitutes `{{param}}` placeholders in an HTTP URL template with URL-encoded parameter values
     * so multi-word queries or special characters never produce invalid URLs.
     */
    fun substituteUrlTemplatePlaceholders(
        urlTemplate: String,
        argsJson: String,
        extraContext: Map<String, String> = emptyMap()
    ): String {
        val argsObj = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        var result = urlTemplate
        val keys = argsObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val rawVal = argsObj.opt(k)?.toString().orEmpty().trim()
            val encodedVal = runCatching {
                java.net.URLEncoder.encode(rawVal, "UTF-8").replace("+", "%20")
            }.getOrDefault(rawVal.replace(" ", "%20"))
            result = result.replace("{{$k}}", encodedVal)
        }
        extraContext.forEach { (k, v) ->
            val encodedVal = runCatching {
                java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
            }.getOrDefault(v.replace(" ", "%20"))
            result = result.replace("{{$k}}", encodedVal)
        }
        result = result.replace("{{random_seed}}", Random.nextLong(100_000L, 9_999_999_999L).toString())
        result = result.replace("{{timestamp}}", System.currentTimeMillis().toString())
        return result
    }

    /**
     * Evaluates arithmetic expressions (+, -, *, /, parentheses) and calculates multiple-of-64 latent dimensions.
     */
    fun executeStudioMathTool(argsJson: String): String {
        val args = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        val expr = args.optString("expression", "").trim()
        val aspect = args.optString("aspect_ratio", "1:1").trim()
        val targetMp = args.optDouble("target_megapixels", 1.0).coerceIn(0.2, 4.0)

        val out = JSONObject()
        if (expr.isNotEmpty()) {
            val evalRes = runCatching { evaluateArithmetic(expr) }
            out.put("expression", expr)
            out.put("result", evalRes.getOrElse { Double.NaN })
        }

        val ratioParts = aspect.split(":")
        val rw = ratioParts.getOrNull(0)?.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val rh = ratioParts.getOrNull(1)?.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val totalPixels = targetMp * 1_048_576.0
        val rawW = kotlin.math.sqrt(totalPixels * (rw / rh))
        val rawH = kotlin.math.sqrt(totalPixels * (rh / rw))
        val alignedW = ((rawW / 64.0).roundToInt().coerceAtLeast(4)) * 64
        val alignedH = ((rawH / 64.0).roundToInt().coerceAtLeast(4)) * 64

        out.put("aspect_ratio", aspect)
        out.put("recommended_width", alignedW)
        out.put("recommended_height", alignedH)
        out.put("aligned_to_64", true)
        out.put(
            "actual_megapixels",
            String.format(Locale.US, "%.2f MP", (alignedW * alignedH) / 1_000_000.0)
        )
        return out.toString(2)
    }

    fun evaluateArithmetic(expression: String): Double {
        return object {
            val tokens = expression.replace(" ", "")
            var pos = -1
            var ch = 0

            fun nextChar() {
                ch = if (++pos < tokens.length) tokens[pos].code else -1
            }

            fun eat(charToEat: Int): Boolean {
                while (ch == ' '.code) nextChar()
                if (ch == charToEat) {
                    nextChar()
                    return true
                }
                return false
            }

            fun parse(): Double {
                nextChar()
                return parseExpression()
            }

            fun parseExpression(): Double {
                var x = parseTerm()
                while (true) {
                    when {
                        eat('+'.code) -> x += parseTerm()
                        eat('-'.code) -> x -= parseTerm()
                        else -> return x
                    }
                }
            }

            fun parseTerm(): Double {
                var x = parseFactor()
                while (true) {
                    when {
                        eat('*'.code) -> x *= parseFactor()
                        eat('/'.code) -> x /= parseFactor()
                        else -> return x
                    }
                }
            }

            fun parseFactor(): Double {
                if (eat('+'.code)) return parseFactor()
                if (eat('-'.code)) return -parseFactor()
                val x: Double
                val startPos = pos
                if (eat('('.code)) {
                    x = parseExpression()
                    eat(')'.code)
                } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                    while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                    x = tokens.substring(startPos, pos).toDouble()
                } else {
                    throw IllegalArgumentException("Unexpected character in math expression")
                }
                return x
            }
        }.parse()
    }
}
