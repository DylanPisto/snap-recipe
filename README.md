# SnapRecipe

Offline-first Android recipe library and scanner built with Kotlin, Jetpack Compose (Material 3), Navigation 3, Room, CameraX, and ML Kit.

## Features (v1.3 Baseline)
- **The Library:** Organize recipes into custom, reorderable Explore Groups with configurable tile density (1–3 per row), Favourites, Unorganised inbox, and instant ingredient/title search.
- **Live Camera Scan:** Real-time ML Kit OCR with a resizable scan window, hold-steady capture, multi-page stitching, and synthesized capture chime.
- **Photo, File & Google Drive Import:** Import photos, PDFs, DOCX, plain text, and native Google Docs directly from Google Drive.
- **On-Device AI & Offline Fallback:** Runs on-device Gemini Nano (ML Kit GenAI Prompt API) where supported, with handwriting-aware OCR and deterministic `OfflineRecipeParser` fallback (plus optional cloud Gemini scanner).
- **Cooking & Scaling:** Scale recipes up to 15×, toggle Metric ↔ Imperial (including oven temperatures inside steps), and check off steps as you cook.
- **Recipe Dock QR:** Share single recipes or whole groups phone-to-phone via compressed multi-page QR codes (`RS1:`) with no cloud account required.

## Building
```bash
./gradlew assembleDebug
```
The debug APK is output to `app/build/outputs/apk/debug/app-debug.apk`.
