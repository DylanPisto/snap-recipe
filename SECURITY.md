# Security Policy

## Reporting a Vulnerability
If you discover a security or privacy issue in **SnapRecipe** (for example, in link downloading, file/QR parsing, backup handling, or permissions), please report it responsibly via **GitHub Security Advisories** on this repository (or by opening a minimal issue asking for a private contact channel — please do not post exploit payloads publicly before a fix is released).

## Built-In Safety Protections
- **Zero-account, on-device storage:** No backend servers, telemetry, or analytics.
- **HTTPS-only networking:** `android:usesCleartextTraffic="false"` and `network_security_config.xml` trusting system CAs only.
- **SSRF / LAN blocking:** `OnlineRecipeDownloader` and `SafetyGuards` reject cleartext HTTP, embedded credentials, and loopback/private/link-local addresses on both initial URLs and redirects (including post-DNS verification).
- **Decompression & XXE guards:** Bounded stream caps on `.docx` XML (16 MB), QR payloads (256 KB), and `.snaprecipe` backups (50 MB), with XML DTD/entity expansion disabled.
- **Offline lockdown toggle:** Users can disable pasted online link downloads completely in **Settings → Privacy, Safety & Legal**.
- **Full local wipe:** Users can erase all recipes, photos, groups, and backup links anytime via **Settings → Privacy, Safety & Legal → Delete All My Data**.
