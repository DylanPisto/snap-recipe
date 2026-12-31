# SnapRecipe

An **open-source, offline-first, zero-account** Android recipe scanner and cookbook manager built with Kotlin, Jetpack Compose (Material 3), Navigation 3, Room, CameraX, ML Kit, and ONNX Runtime.

Point your phone at a cookbook page, tap once, flip the page, and keep going — recipes extract offline in the background and land cleanly in your **Unorganized** inbox ready to cook, scale, export, or share.

<p align="center">
  <table>
    <tr>
      <td align="center">
        <img src="docs/screenshots/home_library.png" width="260" alt="SnapRecipe Front Page — The Library with Recipe Groups and live Unorganised scan progress" /><br/>
        <sub><b>The Library (Front Page)</b><br/>Custom pastel groups &amp; live Unorganised progress</sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/rapid_square_scan.png" width="260" alt="SnapRecipe 1-Tap Rapid Square Scanner with Google Pay checkmark and background queue" /><br/>
        <sub><b>1-Tap Rapid Square Scan</b><br/>Exact square crop, instant tick &amp; background queue</sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/recipe_detail_scale.png" width="260" alt="SnapRecipe Recipe Detail with Cooking Mode and 1½x fractional scaling" /><br/>
        <sub><b>Cooking Mode &amp; Fractional Scaling</b><br/>Auto-lowercase OCR, ¼x–15x scaling &amp; step check-off</sub>
      </td>
    </tr>
  </table>
</p>

---

## Highlights

- **1-Tap Rapid Square Scanner:** Centered square viewfinder crops out neighboring columns and clutter before OCR, plays a snappy checkmark + chime confirmation, and processes queued pages 2 at a time in the background while a live progress bar fills **Unorganized**.
- **Fast On-Device OCR (No Cloud Required):** Fast-path ML Kit + deterministic `OfflineRecipeParser` for printed pages (~150–300 ms), paired with **PaddleOCR v5 ONNX** and an optional downloadable **Microsoft TrOCR** cursive handwriting pack. Automatically normalizes scanned ALL-CAPS lines to lowercase by default.
- **Zero Accounts, Zero Ads, Zero Tracking:** Everything lives on your phone. No logins, subscriptions, or developer servers.
- **Fractional Scaling & Cooking Mode:** Scale ingredients smoothly from `¼x` to `15x`, convert Metric ↔ Imperial (including oven temperatures inside method steps), check off ingredients/steps, and keep the screen awake per recipe.
- **Home Screen Widget:** Launch Rapid Scan, Multi-Photo Import, or QR Scan directly from your Android home screen.
- **Zero-Account Auto-Backup & 1-Tap Restore:** Pick any local, SD card, or Drive/Dropbox/Syncthing-synced folder once — SnapRecipe automatically writes a debounced compressed `.snaprecipe` backup (~3–5 MB per 10,000 recipes) and restores/merges without duplicates. Also fixes Android Cloud Backup rules to stay under the 25 MB cap.
- **Editable `.docx` Cookbook & Phone-to-Phone QR Dock:** Export your entire library grouped by category into a formatted Google Docs / Word `.docx` cookbook, import from Drive/Dropbox/Docs/PDF/images, or beam recipes offline between phones using compressed `RS1:` QR codes.
- **Built-In Safety & Privacy:** HTTPS-only networking, private LAN/SSRF blocking, zip/gzip-bomb decompression limits, offline network lockdown toggle, in-app EULA/Privacy/License viewers, and 1-tap **Delete All My Data**.

---

## Tech Stack

- **UI:** Jetpack Compose, Material 3, Navigation 3
- **Storage:** Room (SQLite), Storage Access Framework (SAF)
- **Camera & Vision:** CameraX (`Preview`, `ImageCapture`, `ImageAnalysis`), ML Kit Text Recognition & Barcode Scanning, ONNX Runtime Android (PaddleOCR v5 + optional TrOCR-small-handwritten), ZXing Core
- **Language:** Kotlin + Coroutines + Kotlinx Serialization

---

## Installing (GitHub Releases / Obtainium)

1. Download the latest signed `SnapRecipe_*_arm64.apk` from the **Releases** tab (or track updates automatically using [Obtainium](https://obtainium.imranr.dev/)).
2. Install on Android 8.0+ (API 26+).

---

## Building from Source

Requires **JDK 17** and **Android SDK 36**.

### Debug Build & Unit Tests
```bash
./gradlew testDebugUnitTest assembleDebug
```
For a smaller `arm64-v8a` APK suited to modern Android phones:
```bash
./gradlew testDebugUnitTest assembleDebug -Parm64Only=true
```

### Signed Release Build (R8 Minified)
Create your own private Android signing keystore (never commit `.jks` / `.keystore` files to Git) and pass credentials via environment variables (or `local.properties`):

```bash
export RELEASE_STORE_FILE="/path/to/snaprecipe-release.jks"
export RELEASE_STORE_PASSWORD="your-store-password"
export RELEASE_KEY_ALIAS="snaprecipe"
export RELEASE_KEY_PASSWORD="your-key-password"

./gradlew assembleRelease -Parm64Only=true
```
The signed Release APK is output to `app/build/outputs/apk/release/app-release.apk`.

---

## Legal, Privacy & Licenses

- **Source License:** [MIT License](LICENSE)
- **Privacy Policy:** [PRIVACY_POLICY.md](PRIVACY_POLICY.md)
- **End User License Agreement & Food/OCR Safety Notice:** [EULA.md](EULA.md)
- **Third-Party Open-Source & Model Attributions:** [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)
- **Security Policy:** [SECURITY.md](SECURITY.md)
- **Contributing:** [CONTRIBUTING.md](CONTRIBUTING.md)
