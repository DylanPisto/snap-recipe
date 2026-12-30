# Contributing to SnapRecipe

Thanks for checking out **SnapRecipe**! Contributions, bug reports, OCR accuracy improvements, and UI polish are all welcome.

## Core Principles
Before opening a pull request, please keep SnapRecipe's core philosophy in mind:
1. **Zero Accounts & Offline-First:** Every core feature (scanning, organizing, scaling, cooking mode, QR sharing, folder auto-backup) must work without requiring logins, subscriptions, or developer servers.
2. **Privacy & Safety First:** Never add ads, tracking SDKs, or cleartext HTTP connections. Keep all network requests HTTPS-only and protect decoders against malformed/oversized inputs.
3. **No Auto-Sorting Surprises:** Scanned and imported recipes land in **Unorganized** by default so the user stays in control of their library.

## Local Setup
- **Android Studio** (or JDK 17 + Android SDK 36)
- Clone the repo and build:
  ```bash
  ./gradlew testDebugUnitTest assembleDebug
  ```
- For a smaller arm64-only build for modern phones:
  ```bash
  ./gradlew assembleDebug -Parm64Only=true
  ```

## Submitting a Pull Request
1. Fork the repository and create a feature branch (`git checkout -b feat/my-improvement`).
2. Add or update unit tests in `app/src/test/` for any parser, codec, security, or storage changes.
3. Make sure `./gradlew testDebugUnitTest assembleDebug` passes with zero warnings.
4. Open a Pull Request describing what changed and why.
