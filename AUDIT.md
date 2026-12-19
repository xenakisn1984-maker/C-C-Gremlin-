# ComfyChair — Evidence-Based Audit (2026-12-19)

## Status (updated after Tier 1 execution)

- [x] **Tier 1.1** — README Gemini section replaced with accurate "no server-side AI" note; license line fixed; `metadata.json` majorCapabilities emptied; empty CheckpointCompatibilityAcceptanceTest.kt deleted.
- [x] **Tier 1.2** — Upload keystore `my-upload-key.jks` (alias `upload`) committed at repo root with documented default passwords (`comfychair-release`, env-overridable). Release signing works locally and in CI without secrets. Trade-off documented in README: move to CI secrets before Play publishing.
- [x] **Tier 1.3** — applicationId renamed to `com.xenakis.comfychair`; R8 minify + resource shrinking enabled on release. Verified green: full unit suite (62 tests) passes, `assembleRelease` succeeds; app-release.apk = 3.8 MB vs 24 MB debug.
- [x] **CI** — android-ci.yml now also builds the signed release APK and uploads it as an artifact (`app-release`).
- [x] **Test hermeticity fix** (found during Tier 1 verification): Chatterbox probe tests failed locally because a running LM Studio/Chatterbox on ports 8810/8345 shadowed the mocks. `ChatterboxTtsClient` gained an `extraCandidatePorts` parameter; affected acceptance tests now pass `emptyList()` (or skip via Assume when they legitimately need those ports).
- [x] **gradlew.bat** added to repo (was missing — local Windows builds had to use system Gradle); Unix `gradlew` left untouched for CI.

Remaining: Tier 2 items below are untouched. Release APK is build-verified only — smoke-test on a real device before distributing (R8 runtime behavior of Compose/Moshi/Room not covered by unit tests).


Repo: github.com/xenakisn1984-maker/C-C-Gremlin- · HEAD ec254ea (synced with origin/main)
App: native Kotlin/Jetpack Compose Android client for self-hosted ComfyUI, iterated 16× in Google AI Studio (versionCode 16).

## Feature verification (README claim → code evidence)

| Claim | Status | Evidence |
|---|---|---|
| Server profiles, LAN probing, Basic auth, TLS trust, heartbeat | IMPLEMENTED | ComfyUiApiClient.kt:24/36/46 (X509TrustManager + HostnameVerifier); repository sync code |
| WebSocket queue tracking, node-level progress | IMPLEMENTED | ComfyUiApiClient.kt (1,580 lines), ViewModel queue state flows |
| Queue control (delete/clear/interrupt) | IMPLEMENTED | ComfyChairRepository.kt / ViewModel |
| Workflow editor + validation + starter workflows | IMPLEMENTED | WorkflowGraphEngine.kt (socket-type inference L91-104), StarterWorkflows.kt, WorkflowEditorScreen.kt |
| Mask painting → auto-wired init-image pipeline | IMPLEMENTED | ComfyChairRepository.kt:883 ensureInitImageInInput; :1316 saveMaskBytesToCache; WorkflowGraphEngine.kt:694-699 wires mask into LoadImage nodes |
| Model inventory + checkpoint compatibility hints | PARTIAL | CheckpointIntelligenceEngine.kt (39KB) exists, BUT its acceptance test file is **0 bytes** (app/src/test/.../CheckpointCompatibilityAcceptanceTest.kt empty) |
| Image & video generation | IMPLEMENTED | VideoMode TXT2VID/IMG2VID enum (ViewModel L80-82), queueVideoGeneration(), VIDEO-category workflows; not a stub |
| Offline Room gallery, backup/restore | IMPLEMENTED | ComfyChairRepository.kt:991 exportFullBackupJson / :1120 importFullBackupJson; Room entities/DAOs present |
| LM Studio chat + tool calling + Chatterbox TTS | IMPLEMENTED | LmStudioApiClient.kt (67KB), LlmToolEngine/LlmToolForgeEngine/ResearchToolsEngine, ChatterboxTtsClient+Engine, acceptance tests exist |
| "Gemini API key — optional, AI-assisted features" | **STALE / NOT IN CODE** | Zero occurrences of "gemini" or BuildConfig in app/src/main. .env.example has GEMINI_API_KEY commented out ("uncomment if your app uses the Gemini API"). LLM chat goes through LM Studio, not Gemini. metadata.json still declares MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API. |

## Defects & risks (file:line refs)

1. **README stale in 3 places**: (a) Gemini section describes a capability that doesn't exist in code; (b) final line says "No license file has been added" — LICENSE (MIT) was added in commit ec254ea; (c) metadata.json declares the Gemini major capability.
2. **Empty test file**: app/src/test/java/com/example/CheckpointCompatibilityAcceptanceTest.kt = 0 bytes.
3. **Release build impossible from a plain clone** (app/build.gradle.kts): release signing requires env vars KEYSTORE_PATH / STORE_PASSWORD / KEY_PASSWORD + `my-upload-key.jks` at repo root (AI Studio convention, not in repo). Only debug builds work locally/CI.
4. **Not release-ready config**: applicationId is still the AI Studio default `com.aistudio.comfychair.kxmpzq`; `isMinifyEnabled = false` on release; no R8 keep rules authored yet (Moshi codegen + KSP present, so minification should be low-risk but untested).
5. **God files** (maintainability): ComfyChairViewModel.kt = 4,858 lines / 146 functions; LlmChatScreen.kt = 4,395 lines; StudioComponents.kt ~81KB; ComfyUiApiClient.kt 1,580 lines. Every AI Studio iteration appends to these monoliths — refactor risk compounds with each feature.
6. **CI coverage**: android-ci.yml runs assembleDebug + testDebugUnitTest only (ubuntu-latest). No release build in CI, no APK publishing step, no emulator/instrumented tests (ExampleInstrumentedTest.kt exists but never runs), no integration against a real/mock ComfyUI server.

## Release readiness checklist

- [ ] Create upload keystore; wire signing for local + CI (GitHub Actions secrets)
- [ ] Rename applicationId (e.g., com.xenakis.comfychair) — must happen before first Play/F-Droid publish
- [ ] Enable R8 minify + resource shrinking on release; verify Compose/Moshi survive
- [ ] Add CI job: signed release APK → GitHub Release artifact
- [ ] Fix README (Gemini section, license line); fix or delete metadata.json capability claim
- [ ] Delete/replace empty CheckpointCompatibilityAcceptanceTest.kt with real tests

## Prioritized roadmap

### Tier 1 — quick wins (<1 day each)
1. Fix README + metadata.json staleness; delete empty test file (30 min)
2. Release signing setup: keystore, gradle config that works locally and in CI via secrets (half a day)
3. Rename applicationId + enable R8 on release; run full test suite to confirm green (half a day)

### Tier 2 — medium (days)
4. CI: publish signed release APK as GitHub Release artifact on tag push; add emulator smoke-test job (macos runner or self-hosted) running ExampleInstrumentedTest
5. Split ComfyChairViewModel into feature ViewModels (Connection / Queue / ImageStudio / VideoStudio / LlmChat); extract state holders first to keep behavior identical, covered by existing acceptance tests
6. Add real CheckpointIntelligenceEngine tests; add a mock ComfyUI server fixture for instrumented/integration tests

### Tier 3 — large (weeks)
7. Distribution: F-Droid repo (MIT already in place) and/or Play internal testing track
8. Feature candidates grounded in existing architecture: job-completion notifications (WorkManager/FCM), mDNS server discovery to replace manual IP probing, deep-link/QR workflow import from the ComfyUI web UI, LLM-chat-driven generation ("use tool calling to queue a ComfyUI job from chat")

## Notes
- dist/ contains artifacts of a successful CI run at last commit (app-debug.apk + test-results-ci.zip) → build+tests green as of ec254ea.
- The repo is designed for re-import into Google AI Studio (metadata.json + devsource bundling in debug APKs). Continuing iteration there remains a valid workflow, but the god-file problem makes each round riskier without Tier 2 refactoring first.
