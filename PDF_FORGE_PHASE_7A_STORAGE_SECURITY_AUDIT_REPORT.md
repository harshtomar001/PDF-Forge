# PDF Forge — Phase 7A: Storage & Security Comprehensive Audit Report

- **Task ID:** `PDF_FORGE_PHASE_7A_STORAGE_SECURITY_AUDIT_01`
- **Date:** `2026-12-28`
- **Verdict:** `READY_WITH_LIMITATIONS` *(Strictly read-only audit complete with exact file/line evidence across Manifest, FileProvider, SAF, WebView, PendingIntents, backups, and temp files; live API 26–36 device tests require a connected device/emulator.)*

---

## 1. Bridge & Git Preflight

- **Bridge:** Connected to continued ChatGPT conversation `https://chatgpt.com/c/6b325d3f-2f78-83e8-a236-5f708aa3ecd9` (`"PDF Formatter Phase 10 (18)"`) via embedded browser bridge (`7a1d9bff-74d1-492a-a3b3-b2404d928de1`).
- **Branch:** `dev_phase4`, **HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078`.
- **Read-Only Confirmation:** Zero source, resource, manifest, Gradle, or backend files were modified during Phase 7A (`PDF_FORGE_PHASE_7A_STORAGE_SECURITY_AUDIT_REPORT.md` only added).

---

## 2. Verified Security Controls Already in Place

- **Backup & Data Extraction (`AndroidManifest.xml:16-20`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`):** `android:allowBackup="false"`, and both `full-backup-content` and `data-extraction-rules` exclude `root`, `file`, `database`, `sharedpref`, and `external`.
- **Cleartext Network Blocking (`AndroidManifest.xml:25`, `res/xml/network_security_config.xml:2`):** `cleartextTrafficPermitted="false"`.
- **WebView Hardening (`DocxViewerActivity.java:46-95`):** `setJavaScriptEnabled(true)` is paired with `setAllowFileAccess(false)`, `setAllowContentAccess(false)`, `setAllowFileAccessFromFileURLs(false)`, `setAllowUniversalAccessFromFileURLs(false)`, `setDomStorageEnabled(false)`, `MIXED_CONTENT_NEVER_ALLOW`, `shouldOverrideUrlLoading` restricting to `file:///android_asset/docxviewer.html`, and `shouldInterceptRequest` returning HTTP `403` for non-allowed subresources. (`CreatePDF_Inp_Frag`, `CompressPDF`, `SplitPDF` have unused `WebView` imports only, no `WebView` instances.)
- **PendingIntents & Receivers (`PdfNotificationHelper.java:136-175`, `AndroidManifest.xml:149-151`):** Explicit intents with `setPackage(...)`, `PendingIntent.FLAG_IMMUTABLE`, unique `jobId` data URIs/request codes, and `PdfCancelJobReceiver` is `android:exported="false"`.
- **SAF Permissions (`SafUriPermissionHelper.java:25-95`, `File_Picker.java`, `PDF_Picker.java`, `Image_picker.java`):** All pickers use `Intent.ACTION_OPEN_DOCUMENT`; `persistReadPermission` checks `SCHEME_CONTENT`, `FLAG_GRANT_READ_URI_PERMISSION`, and `FLAG_GRANT_PERSISTABLE_URI_PERMISSION` before `takePersistableUriPermission`.
- **API 26–36 `SaveFile` Compatibility (`SaveFile.java:45-95, 236-298`):** Uses `MediaStore.Downloads` on API 29+ with `finally` cleanup on failed writes, and falls back to `getExternalFilesDir` / `filesDir` on API 26–28 when `WRITE_EXTERNAL_STORAGE` is absent.

---

## 3. Temporary & Cached File Inventory

| Purpose | Directory | Naming Pattern | Cleanup Trigger |
|---|---|---|---|
| Background job staging & outputs | `filesDir/processing_jobs/<jobId>/` & `filesDir/job_outputs/` | `JobOutputContract` attempt/final files | `JobStorageLifecycleManager.cleanupOnTerminalJob` & `reconcileInterruptedPublication` |
| App-managed generated PDFs | `filesDir/generated_pdfs/` | `GenerateName` / tool output names | `AppStorageManager` / History delete / Clear Storage |
| Compression staging | `cacheDir` | `cmp_in_*.pdf`, `cmp_*.pdf` | `finally` in `PDF_Compression.compressPdf()` |
| Split intermediate PDFs | `cacheDir` | `pg_*_splt_*.pdf` | `finally` on failure/cancellation in `Spliting_PDF` |
| Rotate / Reverse / Watermark / Number / Lock / Unlock / Image-to-PDF staging | `cacheDir` | `input_*.pdf`, `rotated_*.pdf`, `rev_*.pdf`, `watermarked_*.pdf`, `numbered_*.pdf`, `locked_*.pdf`, `unlocked_*.pdf` | `finally` in each helper |
| Legacy `PDF_Merging` | `getExternalFilesDir(null)/PDFStudio/` | `mrg_*.pdf` | `finally` on failure |
| Office conversion remote output | `getExternalFilesDir(null)/` | `OfficeConversionValidator.buildOutputPdfName(...)` | Engine publishes to `job_outputs/` |

---

## 4. Prioritized Findings (P0–P3)

| ID | Severity | Status | Location | Finding & Recommended Remediation |
|---|---|---|---|---|
| **P7-01** | **P1** | Confirmed | `app/src/main/res/xml/file_paths.xml:15-24` | `<external-files-path name="external_files" path="." />` and `<cache-path name="cache" path="." />` expose the entire external-files and cache roots via `FileProvider`. **Fix:** Narrow both to dedicated sharing subdirectories (e.g. `PDFStudio/`, `shared_cache/`) or migrate remaining callers to `generated_pdfs/` / `job_outputs/`. |
| **P7-02** | **P1** | Confirmed | `app/src/main/AndroidManifest.xml:91-129` | `PDF_View` (`exported="true"`) declares `android:grantUriPermissions="true"` (only valid on `<provider>`), and both `PDF_View` and `DocxViewerActivity` (`exported="true"`) accept external `ACTION_VIEW` + `BROWSABLE` URIs. **Fix:** Remove `android:grantUriPermissions="true"` from `PDF_View` and verify strict URI/scheme/size checks in both viewers. |
| **P7-03** | **P2** | Potential Risk (API 26–28) | `SaveFile.java:83` & `ShareFiles.java:8-37` | On API 26–28, `SaveFile` records `Uri.fromFile(destFile)` (`file://`); `ShareFiles` sets `FLAG_GRANT_READ_URI_PERMISSION` without attaching `ClipData`, which can cause permission-denial on older API 26–28 share targets. **Fix:** Attach `ClipData` when sharing `content://` URIs and avoid passing `file://` URIs across IPC. |
| **P7-04** | **P2** | Confirmed | `PDF_Merging.java:87,108,126`, `ReversingPDF.java:126,145`, `ImageConversion.java:584,665`, `EditPDF_adap.java:164,228` | Raw `android.util.Log` calls remain alongside `SafeLog`, risking unredacted metadata in logs. **Fix:** Route through `SafeLog` with `redactUri(...)`. |
| **P7-05** | **P3** | Confirmed | `CreatePDF_Inp_Frag.java:9-10`, `CompressPDF.java:18-19,122`, `SplitPDF.java:9-10` | Unused `WebView`/`WebViewClient` imports and `@SuppressLint("SetJavaScriptEnabled")` annotation. **Fix:** Remove dead imports/annotations. |

---

## 5. Recommended Phase 7B Plan & Validation

1. **Phase 7B Scope:** Narrow `file_paths.xml` (`external-files-path` & `cache-path`) without breaking any `FileProvider.getUriForFile(...)` caller; clean `AndroidManifest.xml` (`PDF_View` `grantUriPermissions`); add `ClipData` in `ShareFiles` / share callers; replace raw `Log` with `SafeLog`; remove unused `WebView` imports.
2. **Tests Needed:** Verify every `FileProvider.getUriForFile` caller resolves under narrowed `file_paths.xml`, verify `DocxViewerActivity` WebView blocks `file://` / `http(s)://` / `content://` subresources, and run JVM + instrumentation + R8 release builds.
3. **Confirmations:** Read-only audit; no source/manifest/Gradle/backend files modified; no destructive Git operations.
