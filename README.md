# ComfyChair

Your mobile ComfyUI studio. Connect to a self-hosted [ComfyUI](https://github.com/comfyanonymous/ComfyUI) server, compose node graphs, paint inpainting masks, queue generations with live progress, and browse cached renders offline — plus an integrated LLM chat with LM Studio support.

<p align="center">
  <img src="public/assets/aistudio/Screenshot_20261206-095625_45d0171c.png" width="300" alt="ComfyChair screenshot" />
</p>

## Features

### ComfyUI client
- **Server management** — multiple server profiles, LAN IP candidate probing, Basic auth, optional self-signed TLS trust, 30s `/system_stats` heartbeat for reliable offline detection
- **Live queue tracking** — WebSocket (`/ws`) events: node-level execution status, sampling progress (step/max), completion; plus HTTP fallback polling
- **Queue control** — inspect running/pending jobs, delete items, clear queue, interrupt current generation
- **Workflow editor** — visual node graph editing with validation, bundled starter workflows, save/load presets locally
- **Mask painting** — paint inpainting masks on a canvas; the app uploads them and wires an init-image pipeline automatically
- **Model intelligence** — live inventory of checkpoints, LoRAs, and samplers from your server (with token validation/blocklist), checkpoint compatibility hints
- **Image & video generation** — dedicated screens for queueing and reviewing outputs
- **Offline gallery** — renders are cached to a local Room database; browse, view, and manage them without a connection
- **Backup & restore** — export/import app data

### LM Chat (integrated)
- LLM chat with streaming responses and markdown rendering
- Connect to [LM Studio](https://lmstudio.ai) servers on your network
- Tool-calling support (tool forge, research tools, project file tools)
- Chatterbox TTS studio for text-to-speech

## Requirements

| | |
| --- | --- |
| Android | 7.0+ (API 24) |
| ComfyUI server | Any recent version, started with `--listen` so your phone can reach it on the LAN |

## Building locally

Prerequisites: **JDK 21**, Android SDK (platform 36, build-tools 35/36), and Gradle (the wrapper is included).

```bash
./gradlew assembleDebug          # debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # unit + Robolectric acceptance tests
```

Open in Android Studio (Koala or newer, for AGP 9.x) and run the `app` module.

### About `.env` / Gemini

The app has **no server-side AI dependency**: LLM chat runs against your own [LM Studio](https://lmstudio.ai) server and TTS uses a local Chatterbox instance — no API key required. The `GEMINI_API_KEY` entry in `.env.example` is a leftover from the Google AI Studio template (the secrets plugin would package it into `BuildConfig`) and is not currently used by any app code.

## Release builds

Release APKs are signed with the committed upload keystore (`my-upload-key.jks`, alias `upload`; store/key password `comfychair-release` — overridable via `STORE_PASSWORD` / `KEY_PASSWORD` env vars) and minified with R8 + resource shrinking:

```bash
./gradlew assembleRelease   # -> app/build/outputs/apk/release/app-release.apk
```

The application ID is `com.xenakis.comfychair`. Note: because the keystore and its password live in this repo, anyone with read access can sign updates under this identity — fine for GitHub Releases distribution, but move them to CI secrets before publishing to Google Play. Smoke-test a release APK on device before distributing (unit tests run against unminified debug builds).

## Project layout

```
app/src/main/java/com/example/
├── MainActivity.kt              # entry point + navigation
├── data/
│   ├── ComfyChairRepository.kt  # repository: server sync, queue, gallery persistence
│   ├── local/                   # Room DB (entities, DAOs), starter workflows, prefs
│   └── remote/                  # ComfyUiApiClient, LmStudioApiClient, ChatterboxTtsClient
├── domain/                      # engines: workflow graph, checkpoint intelligence,
│                                #   LLM tools, change requests, research tools, TTS
└── ui/
    ├── ComfyChairViewModel.kt   # main ViewModel (connection, queue, generation state)
    ├── components/              # shared sheets & studio components
    └── screens/                 # Welcome, Image, Video, Gallery, MaskEditor,
                                 #   WorkflowEditor, LlmChat, Settings
```

## Notes on origin

This project was generated and iterated with [Google AI Studio](https://aistudio.google.com) (Gemini). The repo is compatible with re-importing into AI Studio: `metadata.json` describes the app, and debug builds bundle their source baseline under `assets/devsource/`.

## License

This project is licensed under the [MIT License](LICENSE).
