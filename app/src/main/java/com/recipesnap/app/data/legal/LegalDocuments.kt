package com.recipesnap.app.data.legal

enum class LegalDocumentType(val title: String) {
    EULA("End User License Agreement (EULA)"),
    PRIVACY_POLICY("Privacy Policy"),
    OPEN_SOURCE_LICENSES("Open-Source & AI Licenses"),
}

/**
 * Bundled offline legal, safety, privacy, and third-party license texts
 * so every user can inspect them inside SnapRecipe with zero internet required.
 */
object LegalDocuments {
    const val CURRENT_EULA_VERSION = 1

    fun contentFor(type: LegalDocumentType): String = when (type) {
        LegalDocumentType.EULA -> EULA_TEXT
        LegalDocumentType.PRIVACY_POLICY -> PRIVACY_POLICY_TEXT
        LegalDocumentType.OPEN_SOURCE_LICENSES -> LICENSES_TEXT
    }

    private const val EULA_TEXT = """SnapRecipe End User License Agreement (EULA)
Version 1.0 • Updated December 30, 2026

By using SnapRecipe, you agree to the following terms:

1. PERSONAL LICENSE
SnapRecipe grants you a personal, non-exclusive, revocable license to use the app on your Android devices for personal recipe organization.

2. OCR ACCURACY, FOOD SAFETY & ALLERGENS
• SnapRecipe uses on-device OCR to read printed and handwritten recipes. Automated text recognition can make mistakes (such as misreading quantities, units, temperatures, or missing allergen ingredients like nuts, gluten, dairy, eggs, soy, or shellfish).
• Always double-check scanned recipes against the original page before cooking, especially for food allergies, dietary restrictions, and safe cooking temperatures.
• SnapRecipe is an organizational tool only and does not provide medical, dietary, or food-safety advice.

3. COPYRIGHT & PERSONAL USE
• You are responsible for the recipes, photos, files, and links you scan or share.
• Scanning cookbooks is intended strictly for personal private reference. Do not redistribute copyrighted cookbook content without permission.

4. ZERO ACCOUNTS & LOCAL STORAGE
• SnapRecipe works offline with no account or cloud server operated by the developer.
• You are responsible for keeping backups (e.g., Folder Auto-Backup or Android Backup).

5. SAFE NETWORK USE
• All optional downloads use encrypted HTTPS only and block local/private network addresses.
• You can disable Online Link Downloads anytime in Settings → Privacy, Safety & Legal.

6. WARRANTY DISCLAIMER & LIABILITY
SnapRecipe is provided "AS IS" without warranties of any kind. To the maximum extent permitted by applicable law, the developer is not liable for indirect or consequential damages, data loss, or injury arising from reliance on automated recipe scans. Statutory consumer rights under applicable law (including UK/EU law) remain unaffected."""

    private const val PRIVACY_POLICY_TEXT = """SnapRecipe Privacy Policy
Updated December 30, 2026

SnapRecipe is built to be private, offline-first, and 100% account-free.

1. ZERO DATA COLLECTION
• No accounts, logins, or personal profiles.
• No ads, analytics SDKs, or behavioral tracking.
• No developer cloud servers: your recipes, scanned photos, and groups stay strictly on your device.

2. PERMISSIONS EXPLAINED
• Camera: Used only while you actively scan cookbook pages or Recipe Dock QR codes. Processing happens on your device.
• Internet: Used only when you explicitly download a recipe from a public HTTPS link you paste, download the optional offline Handwriting Pack, or check on-device Google ML Kit / Gemini Nano models. Online link downloads can be turned off completely in Settings → Privacy, Safety & Legal.

3. BACKUPS & EXPORTS YOU CONTROL
• Folder Auto-Backup writes a compressed text-only .snaprecipe file only to the folder you pick.
• Android Cloud Backup backs up your recipe text database and groups (excluding full-res photos and API settings) only if enabled in your Android system settings.
• QR sharing and .docx exports happen only when you tap to share.

4. YOUR RIGHTS & DATA DELETION
• Export your recipes anytime as .docx or .snaprecipe.
• Delete any single recipe or erase all recipes, photos, groups, and backup settings permanently via Settings → Privacy, Safety & Legal → Delete All My Data, or by uninstalling SnapRecipe."""

    private const val LICENSES_TEXT = """Third-Party Open-Source & AI Model Licenses

SnapRecipe is made possible by the following open-source libraries and on-device models:

• Android Jetpack (Core KTX, Activity Compose, Lifecycle, Room, CameraX, ExifInterface, Navigation3) — Apache License 2.0 (Google LLC)
• Jetpack Compose & Material 3 — Apache License 2.0 (Google LLC)
• Kotlin, Coroutines & Kotlinx Serialization — Apache License 2.0 (JetBrains s.r.o.)
• OkHttp — Apache License 2.0 (Square, Inc.)
• Coil Image Loader — Apache License 2.0 (Coil Contributors)
• ZXing Core — Apache License 2.0 (ZXing Authors)
• PaddleOCR v5 Mobile ONNX Models — Apache License 2.0 (Baidu, Inc.)
• ONNX Runtime for Android — MIT License (Microsoft Corporation)
• Microsoft TrOCR-small-handwritten (Optional Handwriting Pack) — MIT License (Microsoft Corporation)
• Google ML Kit (Text Recognition, Barcode Scanning, Document Scanner, GenAI Prompt / Gemini Nano) — Google ML Kit Terms of Service (Google LLC)

Full license references:
• Apache 2.0: https://www.apache.org/licenses/LICENSE-2.0
• MIT License: https://opensource.org/licenses/MIT
• Google ML Kit Terms: https://developers.google.com/ml-kit/terms"""
}
