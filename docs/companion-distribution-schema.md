# PaddleOCR Companion GitHub Distribution Architecture

## Endpoints & Repositories
- **APK Releases:** `https://github.com/harshtomar001/PDF-Forge/releases` (immutable release assets per ABI + universal APK).
- **Static Metadata (GitHub Pages):** `https://pdfstudioapp.github.io/pdfstudio.github.io/distribution/paddleocr-companion-v1.json` (hosted in `PDFStudioAPP/pdfstudio.github.io` on `main`, zero APK binaries in the Pages repo).

## Metadata JSON Schema (`paddleocr-companion-v1.json`)
```json
{
  "schemaVersion": 1,
  "productId": "pdf-forge-paddleocr-companion",
  "packageName": "com.harsh.pdfstudio.paddleocr",
  "channel": "stable",
  "latestVersionName": "<versionName>",
  "latestVersionCode": 1,
  "minPdfForgeVersionCode": 1,
  "minAndroidSdk": 26,
  "ipcProtocolVersion": 1,
  "releaseDate": "<YYYY-MM-DD>",
  "releaseNotes": "<notes>",
  "supportedAbis": ["arm64-v8a", "armeabi-v7a", "x86_64"],
  "artifacts": {
    "arm64-v8a": { "url": "https://github.com/harshtomar001/PDF-Forge/releases/download/<tag>/<arm64-apk>", "sha256": "<64-hex>" },
    "armeabi-v7a": { "url": "https://github.com/harshtomar001/PDF-Forge/releases/download/<tag>/<armeabi-apk>", "sha256": "<64-hex>" },
    "x86_64": { "url": "https://github.com/harshtomar001/PDF-Forge/releases/download/<tag>/<x86_64-apk>", "sha256": "<64-hex>" },
    "universal": { "url": "https://github.com/harshtomar001/PDF-Forge/releases/download/<tag>/<universal-apk>", "sha256": "<64-hex>" }
  }
}
```

## Android Integration (`CompanionDistributionConfig` & `CompanionApkInstaller`)
- `CompanionApkInstaller` and `CompanionDistributionConfig` remain the single download/verification path (`https://` + 64-hex SHA-256 + `PackageArchiveInfo` package-name and signing-certificate match against PDF Forge).
- Build-time Gradle/env properties (`PADDLEOCR_COMPANION_*_APK_URL` and `_SHA256`) continue to pin trusted release URLs and SHA-256 digests so unverified dynamic JSON cannot weaken APK integrity.

## Release Workflow Hardening (`.github/workflows/release-paddleocr-companion.yml`)
- **Branch & Input Validation:** Restricted to `refs/heads/dev_phase4`; `release_tag` and `release_notes` are passed via environment variables (never interpolated directly into shell scripts), with `release_tag` validated against `^paddleocr-companion-v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$`.
- **Signing & Package Verification:** Requires `RELEASE_CERT_SHA256` secret (64 hex chars, optional colons), verifies every APK with `apksigner` (1 signer + exact SHA-256 cert match) and `aapt2` (`com.harsh.pdfstudio.paddleocr` + valid `versionCode`/`versionName` + all 4 ABIs: `arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`).
- **Integrity & Cleanup:** Publishes `SHA256SUMS.txt` alongside the verified APKs and removes `$RUNNER_TEMP/release.jks` and temp files in an `if: always()` step.

## GitHub Free Usage Limits (₹0 Recurring Cost)
- **GitHub Releases:** Max 2 GiB per individual release asset; public repository releases are free with no recurring hosting fee.
- **GitHub Pages:** Soft 1 GiB repository/site limit, 100 GiB/month soft bandwidth limit, 10 builds/hour (safe because APKs live in Releases, not Pages).
- **GitHub Actions:** Free for public repositories (standard runner concurrency/minute policies apply).
