# SnapRecipe Privacy Policy

**Last Updated:** December 30, 2026

SnapRecipe is designed from the ground up to be **private, offline-first, and account-free**.

## 1. Zero Data Collection by the Developer
- **No accounts or logins:** SnapRecipe never asks for your name, email address, phone number, or password.
- **No analytics, tracking, or ads:** SnapRecipe contains no third-party ad SDKs, crash-tracking beacons, or behavioral analytics.
- **No developer servers:** Your recipes, photos, groups, and preferences are stored strictly on your own device and are never uploaded to any server operated by SnapRecipe.

## 2. Permissions & How They Are Used
- **Camera (`CAMERA`):** Used only while you actively scan cookbook pages or Recipe Dock QR codes. Camera frames are processed locally on your device.
- **Internet (`INTERNET` / `ACCESS_NETWORK_STATE`):** Used strictly when you explicitly request one of these optional actions:
  1. Downloading a recipe file from a public HTTPS link you paste (e.g., Google Docs, Google Drive, or Dropbox) — can be disabled anytime in **Settings → Privacy, Safety & Legal → Allow Online Link Downloads**.
  2. Downloading the optional offline **Cursive Handwriting Pack** (Microsoft TrOCR ONNX model files) in Settings.
  3. Checking/downloading on-device Google ML Kit / Gemini Nano models if you tap to enable them.
  - All network connections enforce **HTTPS-only** encryption and block local/private network addresses.

## 3. Backups & Exports You Control
- **Folder Auto-Backup:** If you choose a backup folder in Settings, SnapRecipe writes a compressed text-only `.snaprecipe` file directly to the folder you selected via Android's Storage Access Framework.
- **Android Cloud Backup:** Android may automatically back up your recipe text database and groups (excluding full-res photos and sensitive settings) to your personal Google account if you have Android Backup enabled in your phone's system settings.
- **QR & `.docx` Sharing:** Only occurs when you manually choose to share a Recipe Dock QR code or export a cookbook document.

## 4. Your Control & Deletion Rights (GDPR / UK GDPR / CCPA)
Because all data lives on your device, you have full control at all times:
- **Export:** Save all your recipes anytime as a `.docx` cookbook or `.snaprecipe` backup.
- **Delete:** Delete individual recipes anytime, or wipe every recipe, scanned photo, custom group, and backup preference permanently in **Settings → Privacy, Safety & Legal → Delete All My Data**, or by uninstalling the App.

## 5. Children's Privacy
SnapRecipe does not knowingly collect personal information from anyone, including children under 13 (or 16 in the EEA/UK).

## 6. Changes to This Policy
Updates to this Privacy Policy will be posted in the App under **Settings → Privacy, Safety & Legal** and in the repository's `PRIVACY_POLICY.md`.
