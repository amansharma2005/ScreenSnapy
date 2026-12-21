# Screenshot Organiser — Phase 1 starter

Phase 1 includes a clean Compose home screen, MediaStore screenshot scanning, runtime image permission, Room persistence, filename filtering and manual refresh. OCR, AI, semantic search and cloud integration are later phases.

## Exact setup (Windows)

1. Install the latest stable Android Studio: https://developer.android.com/studio
2. Open Android Studio → More Actions → SDK Manager.
3. Install Android SDK Platform 35 and Android SDK Build-Tools 35.x.
4. Use the bundled JDK 17 (Settings → Build Tools → Gradle → Gradle JDK).
5. Extract this ZIP.
6. Android Studio → Open → select the extracted `ScreenshotOrganiser` folder (the folder containing `settings.gradle.kts`).
7. Accept Gradle sync and wait for dependencies to download. Internet is needed for first sync.
8. Connect an Android phone with USB debugging enabled, or create an emulator API 29+.
9. On phone: Settings → About phone → tap Build number 7 times; Developer options → USB debugging.
10. Connect phone, accept the debugging prompt, select device in Android Studio and press Run ▶.
11. Tap Allow access. The app shows images in a path containing `Screenshots` or whose filename contains `Screenshot`.
12. Take a screenshot and tap Refresh to rescan.

## Build APK
Android Studio → Build → Build Bundle(s) / APK(s) → Build APK(s).
Expected output: `app/build/outputs/apk/debug/app-debug.apk`.

## Known limitations
- Android 14+ may offer selected-photo access. Grant full photo access if you want the full screenshot library indexed.
- Some manufacturers use non-standard screenshot paths/names; folder selection and improved detection come later.
- The app does not upload, move, rename, edit or delete original images.
- This phase does not yet perform OCR or AI classification. The search field currently filters filename/category/OCR fields (OCR is empty until Phase 2).

## Final architecture decision
- Android Kotlin/Compose: UI, MediaStore, permissions, Room, WorkManager, local inference and user controls.
- Offline OCR: ML Kit Text Recognition.
- Local AI: ONNX Runtime Mobile for embeddings/classification; Python/PyTorch/Sentence Transformers for experiments, training and ONNX export.
- Search: SQLite FTS5 keyword search + local vector similarity ranking.
- Hybrid cloud: optional FastAPI service for advanced enrichment. Cloud calls are opt-in; send extracted text or redacted previews only after consent. Keep API keys on the server, never in the APK.
- Data flow: MediaStore → scan queue → OCR → local classification/tags → Room + text/vector index → hybrid search. Cloud enrichment is optional; core app remains useful offline.
