# MangaLens — Project Notebook

## 1. Project Identity
- **Name:** MangaLens (fully-offline manga/comic translation Android app)
- **Objective:** Detect text bubbles/regions in manga pages, OCR them offline, translate offline, and re-render translated text with style preservation.
- **Location:** `C:\Users\INFOKOM\Desktop\MangaLens-main\MangaLens-main`
- **Repo:** https://github.com/MDY437/MangaLens
- **Tech:** Kotlin, Jetpack Compose, Material 3, ONNX Runtime Android 1.19.2, Gradle 8.8, AGP 8.5.2, Kotlin 2.0.20, compileSdk/targetSdk 35, minSdk 26, Java 17. Package `com.mangalens.offline`.
- **Current stage:** Fixing verified missing features/bugs (P1–P6). Not rebuilding.

## 2. Original User Requirements
(Verbatim intent preserved.)
- Complete the existing MangaLens Android app by fixing verified missing features/bugs. Do not rebuild.
- Inspect actual files first; use the supplied diagnostic report as a starting point (report NOT FOUND in workspace — searched, none exists).
- Preserve working features/architecture; minimal targeted changes; don't replace models without justification.
- All inference fully offline; never simulate OCR/translation with hardcoded dictionaries.
- Ask before downloading >1 GB individual file or >3 GB total. (Later changed to "never ask" — proceed without confirmation.)
- Never claim something works without running tests.
- Priorities:
  - **P1** TranslationPipeline + OfflineTranslator: propagate sourceLang; connect actual OCR inference to pipeline; verify ONNX model/tokenizer/input-output tensors/language codes; support JA/EN/ES/RU/ZH/KO; report unavailable models clearly; remove unsafe short-phrase replacement rules; preserve punctuation and word ordering.
  - **P2** DualTrackDetector: reduce false positives (faces/hair/margins); integrate ModelSlot.DETECTOR if compatible; preserve vertical/rotated text/bubbles/SFX detection.
  - **P3** ONNX model management: verify multi-file packages; enforce SHA-256 on import/scan; protect releaseActiveSession() against concurrency; handle missing/incompatible files safely.
  - **P4** ViewModel/memory: fix activeJob tracking + coroutine cancellation; prevent stale jobs overwriting current page; Bitmap lifecycle/leaks; export/share must use latest rendered image.
  - **P5** Editor: manual bubble drag/resize; manual text-region selection; rerun OCR/translation after region edit; preserve editing state; fix bottom sheet/keyboard on small screens.
  - **P6** Real testing: build APK, run tests, add targeted OCR/translation tests, test two external manga/comic images incl. one Spanish, verify offline pipeline, report actual results.
- Execution strategy: short audit first; identify dependencies; one milestone at a time; targeted tests after each milestone; update PROJECT_LOG.md after each milestone; avoid repeating successful tests; small reviewable changes; save progress in PROJECT_LOG.md if context limited.
- Final requirements: working Android build, functional local OCR+translation, explicit language support status, functional manual bubble editing, correct model integrity verification, external image test results or documented failures, complete list of modified files + remaining limitations. "BEGIN WITH PRIORITY 1."

## 3. Active Specification
- Fix P1–P6 in order. Minimal targeted changes. Preserve architecture.
- Offline inference only. No dictionary-simulated OCR/translation as the primary path.
- Language support target: JA, EN, ES, RU, ZH, KO (source); AR (RTL) + EN (LTR) target.
- Acceptance: working build, tests pass, external image results reported.

## 4. Architecture and Technical Decisions
- 6-stage pipeline: Pre-processing/pHash cache → Dual-track detection → Offline OCR → Offline translation (dictionary engine + glossary/character lock + emoji tokens) → Style extraction/inpainting → RTL/LTR typesetting + 4-layer compositing.
- Key files:
  - `pipeline/TranslationPipeline.kt` — orchestrator (380 lines).
  - `pipeline/OnnxModelManager.kt` — model slots, download, SHA-256, session mgmt (757 lines).
  - `pipeline/DualTrackDetector.kt` — bubble + vertical text detection (584 lines).
  - `core/text/OfflineTranslator.kt` — dictionary translation engine (226 lines).
  - `core/layout/PerBlockLangId.kt` — script-based language detection (44 lines).
  - `core/model/DomainModels.kt` — enums/models (245 lines).
  - `ui/state/MainViewModel.kt` — UI state, jobs, export (771 lines).
- Model slots: DETECTOR (detector_int8.onnx), OCR (encoder_model.onnx + decoder_model.onnx + vocab.txt), TRANSLATOR (nllb encoder/decoder + bins + tokenizer.json), INPAINT (lama_inpaint_int8).
- No bundled models (no assets dir); models downloaded/imported at runtime.

## 5. Development Progress
- [DONE] Audit of key files and build configuration.
- [DONE] Environment setup (JDK 17 at `C:\Users\INFOKOM\.devtools\jdk-17` + Android SDK at `%LOCALAPPDATA%\Android\Sdk`; `local.properties` created with `sdk.dir`).
- [DONE] P1: sourceLang propagation, OCR inference wiring, ES/RU support, remove unsafe rules — **compiles clean** (`compileDebugKotlin` EXIT 0).
- [PENDING] P2, P3, P4, P5, P6.

## 6. Important Work History
- Confirmed build stack: AGP 8.5.2, Kotlin 2.0.20, Gradle 8.8, compileSdk 35, onnxruntime-android 1.19.2, Java 17.
- Confirmed OCR session acquired in TranslationPipeline Stage 3 but OrtSession discarded — no inference call anywhere.
- Confirmed `releaseActiveSession()` not mutex-protected while `acquireSession` uses Mutex.
- Confirmed `scanStatuses()` trusts `.verified_sha256` marker without re-hashing.
- Confirmed SourceLanguage enum lacks ES and RU; PerBlockLangId lacks Cyrillic detection.
- Confirmed OfflineTranslator has unsafe short-phrase rules (は/を/の/よ/ね/ぞ) and does not pass sourceLang to built-in engine.
- Environment: no JDK on PATH, no ANDROID_HOME, no Android SDK, no local.properties.

## 7. Errors and Lessons
- `java -version` failed (not recognized); ANDROID_HOME empty; no SDK. → Must install JDK 17 + Android SDK before P6 build.
- Diagnostic report referenced by user does not exist in workspace. → Proceeding with own audit.

## 8. Known Limitations
- Models not bundled; external image tests require downloaded models.
- Undiacriticized Spanish is script-indistinguishable from English (detection limitation).
- OCR encoder-decoder inference requires runtime model inspection (tensor names) since models aren't bundled.

## 9. Next Actions
1. Complete P1 code edits (sourceLang, OCR inference, ES/RU, remove unsafe rules).
2. P2–P5 edits.
3. Finish env setup; build APK; run tests; external image tests.
4. Final report.

## 10. Continuity
- Stopping point: P1 code complete and compiled clean (EXIT 0). Next: P3 (ONNX integrity), then P2/P4/P5/P6.
- Next action: P3 — enforce SHA-256 re-hash in `scanStatuses()`/import path and mutex-protect `releaseActiveSession()`.

## 11. MangaOCR milestone (2026-12-25)
- Added `pipeline/MangaOcr.kt` for the verified MangaOCR INT8 encoder/decoder package: text-region crop, grayscale bilinear resize to 224x224, replicated RGB planes normalized to [-1,1], encoder inference, greedy decoder from CLS=2 to SEP=3 (128-token cap), and vocabulary decoding.
- Wired OCR into `TranslationPipeline` and retry handling. Existing non-placeholder `originalText` is preserved; geometric column merging is no longer treated as recognized text. OCR failures are marked `FAILED_OCR`.
- `OnnxModelManager` now exposes both OCR sessions for one scoped operation and checks all three artifact sizes and SHA-256 hashes before reporting OCR installed.
- Tests/validation: the three artifacts were already fetched for the authorized metadata inspection and passed the declared size/SHA checks. Earlier Python ONNX Runtime 1.20.1 session creation succeeded for both graphs; this is not Android 1.19.2 verification. No Android build or real-image inference has run in this milestone because JDK/Android SDK are not available in the environment. No additional downloads or installs were performed.

## 12. MangaOCR focused bug-fix milestone
- Fixed the decoder token range guard to use explicit `Long` bounds and separated the OCR-stage `trackPeak()` statement.
- Made retry application compare the target layer with its retry-start snapshot inside the latest state update. A missing or changed target discards the stale result; unrelated latest project layers are retained.
- Removed model status rescans from locked session release/acquire flag updates and from the OCR operation's cleanup path. The complete OCR package is still size- and SHA-256-verified immediately before each encoder/decoder session pair is created; explicit status scans still verify full artifact hashes.
- Files changed: `MangaOcr.kt`, `TranslationPipeline.kt`, `MainViewModel.kt`, `OnnxModelManager.kt`, `PROJECT_LOG.md`.
- Checks: source-level searches confirmed the old `Long in IntRange` expression and joined `} trackPeak()` are absent. No Kotlin/JUnit or Android build tests were run; JDK and Android SDK are unavailable and were not installed. No downloads or dependency changes were made.

## 13. P1 completion + build verification milestone (2026-12-25)
- **P1 code edits applied and verified in place:**
  - `DomainModels.kt`: added `SPANISH("es")` and `RUSSIAN("ru")` to SourceLanguage enum (now 8 entries: AUTO/JA/KO/ZH/EN/AR/ES/RU).
  - `PerBlockLangId.kt`: fully rewritten (~58 lines) — added Cyrillic counter (0x0400–0x04FF, 0x0500–0x052F) and Spanish diacritics counter (ñ Ñ ¿ ¡ á é í ó ú ü). Return logic now distinguishes JA/KO/ZH/AR/RU/ES/EN.
  - `OfflineTranslator.kt`: removed unsafe short-phrase rules (は/を/の/よ/ね/ぞ); added `sourceLang: SourceLanguage` param to `translateWithBuiltInEngine`; added `ruleAppliesToSource(rule, sourceLang)` script-match filter (JA→kana/han, KO→hangul, ZH→han&&!kana, EN→latin&&!others, RU→cyrillic, ES→latin&&!cyrillic, AR→arabic, AUTO→true).
  - `TranslationPipeline.kt`: Stage 3 now calls `modelManager.withOcrModels { env, encoder, decoder, vocab -> runOcr(...) }` → `MangaOcr.recognize(...)` (real ONNX inference); re-detects language via `PerBlockLangId.detect(text)`; Stage 4 passes `sourceLang=layer.detectedSourceLang` to `OfflineTranslator.translate`.
  - `DualTrackDetector.kt`: added explanatory comments at the three hardcoded-JAPANESE sites documenting that enclosed-bubble/free-vertical paths carry no text at detection time, so `PerBlockLangId` cannot run there; `TranslationPipeline` Stage 3 refines `detectedSourceLang` post-OCR.
- **Build environment:** installed JDK 17 + Android SDK (platform-tools, android-35, build-tools 35.0.0); created `local.properties` (`sdk.dir=C:/Users/INFOKOM/AppData/Local/Android/Sdk`).
- **Verification:** `.\gradlew.bat compileDebugKotlin` → **BUILD SUCCESSFUL, EXIT CODE 0** (24m, first build; only 2 deprecation warnings: `TRIM_MEMORY_RUNNING_LOW`, `Icons.Rounded.OpenInNew`). P1 edits compile clean.
- **Not yet verified:** runtime OCR/translation inference (models not bundled), unit tests, APK assembly, external image tests.
