# PDF Forge — Phase 7B: Storage & File Sharing Security Remediation Report

- **Task ID:** `PDF_FORGE_PHASE_7B_STORAGE_SECURITY_FIXES_01`
- **Date:** `2026-12-28`
- **Verdict:** `PASS_WITH_LIMITATIONS` *(All 43/43 JVM unit tests and Debug, AndroidTest, and R8 Release builds passed; connected instrumentation tests require a physical device or emulator since `adb devices` showed 0 attached devices.)*

---

## 1. Bridge & Git Preflight

- **Bridge:** Connected to continued ChatGPT conversation `https://chatgpt.com/c/6b325d3f-2f78-83e8-a236-5f708aa3ecd9` (`"PDF Formatter Phase 10 (18)"`) via embedded browser bridge (`7a1d9bff-74d1-492a-a3b3-b2404d928de1`).
- **Branch:** `dev_phase4`, **HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078`.
- **Phase 7B Added / Modified Files:**
  - Modified:
    - `app/src/main/res/xml/file_paths.xml`
    - `app/src/main/AndroidManifest.xml`
    - `app/src/main/java/com/harsh/pdfstudio/utils/FileCacheUtils.java`
    - `app/src/main/java/com/harsh/pdfstudio/utils/OfficeConversionClient.java`
    - `app/src/main/java/com/harsh/pdfstudio/utils/ShareFiles.java`
    - `app/src/main/java/com/harsh/pdfstudio/utils/PdfToImageUri.java`
    - `app/src/main/java/com/harsh/pdfstudio/utils/SaveBitmapGetUri.java`
    - `app/src/main/java/com/harsh/pdfstudio/ui/PDF_View.java`
    - `app/src/main/java/com/harsh/pdfstudio/ui/DocxViewerActivity.java`
    - `app/src/main/java/com/harsh/pdfstudio/ui/CompressPDF.java`
    - `app/src/main/java/com/harsh/pdfstudio/ui/SplitPDF.java`
    - `app/src/main/java/com/harsh/pdfstudio/fragments/CreatePDF_Inp_Frag.java`
    - `app/src/main/java/com/harsh/pdfstudio/fragments/MergePdfResult.java`
    - `app/src/main/java/com/harsh/pdfstudio/fragments/PageNumbersOutputFragment.java`
    - `app/src/main/java/com/harsh/pdfstudio/fragments/PdfSecurityOutputFragment.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/ExtractPDF.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/GeneratePDF.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/ImageConversion.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Compression.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Merging.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/PageNumberAdder.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/PdfSecurityHelper.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/PdfWatermarkHelper.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/ReversingPDF.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/RotatingPDF.java`
    - `app/src/main/java/com/harsh/pdfstudio/creation/Spliting_PDF.java`
    - `app/src/main/java/com/harsh/pdfstudio/adapter/EditPDF_adap.java`
  - Added:
    - `app/src/androidTest/java/com/harsh/pdfstudio/Phase7BStorageSecurityInstrumentedTest.java`
    - `PDF_FORGE_PHASE_7B_STORAGE_SECURITY_FIXES_REPORT.md`

---

## 2. Remediation Summary (P7-01 through P7-05)

### P7-01 — Narrowed `FileProvider` Exposure (`PASS`)
- **Before (`res/xml/file_paths.xml`):** Exposed `<external-files-path name="external_files" path="." />` and `<cache-path name="cache" path="." />` (entire roots).
- **After (`res/xml/file_paths.xml`):**
  - `files-path`: `generated_pdfs/`, `job_outputs/` (unchanged).
  - `external-files-path`: narrowed to `PDFStudio/` (`pdfstudio_exports`) and `ConvertedImages/` (`converted_images`).
  - `cache-path`: narrowed to `shared_cache/`, `ocr_camera/`, `ocr_exports/`, `com.harsh.pdfstudio/`.
- **Callers Updated:** Added `FileCacheUtils.getSharedCacheDir(...)` and `FileCacheUtils.getSharedExportsDir(...)`; migrated shareable outputs in `OfficeConversionClient`, `CompressPDF`, `GeneratePDF`, `PDF_Compression`, `ReversingPDF`, `RotatingPDF`, `Spliting_PDF`, `PageNumberAdder`, `PdfSecurityHelper`, `PdfWatermarkHelper`, `ExtractPDF`, `PdfToImageUri`, and `SaveBitmapGetUri` (fixing a missing dot in `.jpg` too). Temporary input copies (`cmp_in_*`, `input_*`, `sec_chk_*`, `lock_src_*`, `unlock_src_*`) remain in unexposed `cacheDir` root.

### P7-02 — External Document Intent Validation (`PASS`)
- Removed invalid `android:grantUriPermissions="true"` from `<activity android:name=".ui.PDF_View">` in `AndroidManifest.xml`.
- Strengthened `PDF_View.isValidPdfViewIntent(Context, Intent)` and `DocxViewerActivity.isSupportedDocumentUri(Context, Uri)` to reject `..` path traversal and `file://` URIs pointing inside `getApplicationInfo().dataDir` while preserving legitimate external `content://` and `file://` document opening.

### P7-03 — Legacy File Sharing & `ClipData` (`PASS`)
- Verified `SaveFile.java:83` `Uri.fromFile(destFile)` on API 26–28 is strictly internal to `AppStorageManager` / `HistoryRepository` and never shared via IPC.
- Added `ShareFiles.attachClipData(Intent, Uri)` and `ShareFiles.attachClipData(Intent, List<Uri>)` (read-only `FLAG_GRANT_READ_URI_PERMISSION`, no write flag) and wired it into `MergePdfResult`, `PageNumbersOutputFragment`, and `PdfSecurityOutputFragment`.

### P7-04 — Sensitive Logging (`PASS`)
- Replaced raw `android.util.Log` calls in `PDF_Merging`, `ReversingPDF`, `ImageConversion` (with `SafeLog.redactUri(...)`), and `EditPDF_adap` with `SafeLog.e(...)`.

### P7-05 — Unused `WebView` Imports (`PASS`)
- Removed unused `WebView` / `WebViewClient` imports from `CreatePDF_Inp_Frag`, `CompressPDF` (plus `@SuppressLint("SetJavaScriptEnabled")`), and `SplitPDF`.

---

## 3. Validation & Confirmations

- **JVM Unit Tests (`:app:testDebugUnitTest`):** `43/43` passed, `0` failed, `0` skipped.
- **Builds (`:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`):** **BUILD SUCCESSFUL** in 5m 26s (including `Phase7BStorageSecurityInstrumentedTest`, `minifyReleaseWithR8`, and `lintVitalRelease`).
- **Limitations:** Connected instrumentation tests require a physical device or emulator (`adb devices` = 0).
- **Confirmations:** DOCX/PPTX `.NET` backend untouched; no destructive Git operations, commits, or pushes.
