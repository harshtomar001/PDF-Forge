# PDF Forge — PROD-2 Component and Data Exposure Hardening Report

- **Task ID:** `PDF_FORGE_PROD_2_COMPONENT_SECURITY_HARDENING`
- **Branch:** `dev_phase3`
- **Initial / Final HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35` (no commits or Git history changes)
- **Verdict:** **`PASS_WITH_LIMITATIONS`** *(all `PROD-2` hardening changes, debug/release builds, `24/24` JVM tests, and `12/12` `PROD-2` + `PdfViewer` instrumentation tests passed; full 153-test instrumentation regression and physical-device external-app "Open with" QA were not re-run in this batch).*

---

## 1. Initial & Final Working-Tree Status

All pre-existing Phase 3 and `PROD-1` changes were preserved untouched. No staging, committing, pushing, resetting, cleaning, reverting, or discarding was performed.

**Files modified in `PROD-2`:**
- `app/src/main/java/com/harsh/pdfstudio/ui/DocxViewerActivity.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/PDF_View.java`
- `app/src/main/res/xml/file_paths.xml`
- `app/src/main/java/com/harsh/pdfstudio/creation/GeneratePDF.java`
- `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Compression.java`
- `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Merging.java`
- `app/src/main/java/com/harsh/pdfstudio/managers/FontManager.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/CompressPDF.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/ReversePDF.java`
- `app/src/main/java/com/harsh/pdfstudio/utils/GetFileName.java`

**Files added in `PROD-2`:**
- `app/src/main/java/com/harsh/pdfstudio/utils/SafeLog.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/Prod2ComponentSecurityInstrumentedTest.java`
- `PDF_FORGE_PROD_2_REPORT.md`

---

## 2. Exported `DocxViewerActivity` & WebView Security Decisions

- **Exported status preserved:** `AndroidManifest.xml:95-108` exports `DocxViewerActivity` with `ACTION_VIEW` for `.doc` (`application/msword`) and `.docx` (`application/vnd.openxmlformats-officedocument.wordprocessingml.document`), and `ToolsFragment`/`MoreTools` also launch it internally with `file_uri`. Exported status was preserved so external "Open with PDF Forge" flows continue working.
- **URI validation (`DocxViewerActivity.isSupportedDocumentUri`):** Accepts only `content://` and `file://` URIs; rejects `http`, `https`, `javascript`, `data`, or `null` URIs before reading bytes.
- **WebView settings hardened:**
  - `setJavaScriptEnabled(true)` **preserved** (strictly required by bundled `file:///android_asset/docxviewer.html` + `mammoth.browser.min.js`).
  - `setDomStorageEnabled(false)`, `setAllowFileAccess(false)`, `setAllowContentAccess(false)`, `setAllowFileAccessFromFileURLs(false)`, `setAllowUniversalAccessFromFileURLs(false)`, and `setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW)` enforced.
- **Navigation & subresource isolation:**
  - `shouldOverrideUrlLoading(...)` blocks any navigation away from `file:///android_asset/docxviewer.html` (`isTrustedViewerAssetUri`).
  - `shouldInterceptRequest(...)` allows only `file:///android_asset/`, `data:`, `blob:`, and `about:blank` (`isAllowedSubresourceUri`), returning HTTP `403 Forbidden` for any external HTTP(S), `content://`, or arbitrary `file://` subresource request.
- **Lifecycle cleanup:** `onDestroy()` stops loading, loads `about:blank`, and calls `webView.destroy()`.

---

## 3. Exported `PDF_View` Intent & URI Validation

- **Exported status preserved:** `AndroidManifest.xml:70-87` exports `PDF_View` with `ACTION_VIEW` for `application/pdf` so external apps can open PDFs with PDF Forge.
- **Validation added (`PDF_View.isValidPdfViewIntent` + `canReadUri`):**
  - Verifies non-null `Intent`, action is `ACTION_VIEW` (or `null`), MIME type (if present) is `application/pdf`, and URI scheme is `content` or `file` (rejects `http`, `https`, `javascript`, `intent`, or missing data).
  - Probes readability via `getContentResolver().openAssetFileDescriptor(uri, "r")` in try-with-resources before forwarding to `PdfViewerActivity`, finishing cleanly with a safe Toast if inaccessible (`SecurityException`, missing file, etc.).
  - Never converts untrusted URI strings into raw filesystem paths.

---

## 4. `FileProvider` Path Narrowing (`app/src/main/res/xml/file_paths.xml`)

- **Narrowed `files-path`:** Changed `<files-path name="internal_files" path="." />` to `<files-path name="generated_pdfs" path="generated_pdfs/" />` (matching `MergePdfRenderer` and `AppStorageManager`). This blocks sharing `filesDir` root files and `filesDir/fonts_repo` while Room `databases/` and `shared_prefs/` remain inaccessible to `FileProvider`.
- **Preserved `external-files-path` & `cache-path`:** Retained `path="."` for `external-files-path` and `cache-path` because `ImageConversion`, `CompressPDF`, `OfficeConversionClient`, `PDF_Merging`, `ExtractPDF`, `GeneratePDF`, `PDF_Compression`, `ReversingPDF`, `RotatingPDF`, `Spliting_PDF`, `PdfToImageUri`, and `SaveBitmapGetUri` write directly to `getExternalFilesDir(null)` and `getCacheDir()` root.

---

## 5. Production Logging Policy (`SafeLog.java`)

- Created `SafeLog.java` rather than using broad ProGuard `-assumenosideeffects`:
  - `SafeLog.d` emits only when `BuildConfig.DEBUG` is `true`.
  - `SafeLog.w` / `SafeLog.e` log full `Throwable` in `DEBUG` and only `message + " (" + t.getClass().getSimpleName() + ")"` in release (preventing URI/path leakage via exception messages).
  - `SafeLog.redactUri(Uri)` formats URIs as `<scheme>://<redacted>`.
- **Sanitized call sites:** `GeneratePDF` (2 URI logs), `PDF_Compression` (image `name`), `PDF_Merging` (2 URI logs), `FontManager` (`getAbsolutePath()` -> `getName()`), `CompressPDF` (`jobId` and `File` path), `GetFileName` (URI), and `ReversePDF` (`outputUri`).
- **Remaining audit:** Inspected all `Log.*` calls across `app/src/main/java`; zero active `Log.*` calls log raw `Uri`, `jobId`, tokens, or full `filesDir` paths.

---

## 6. Verification Commands & Results

1. **Focused `PROD-2` + `PdfViewer` instrumentation & unit tests (`Pixel_6_API_36(AVD) - 16`):**
   - Command: `.\gradlew.bat :app:testDebugUnitTest connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.Prod2ComponentSecurityInstrumentedTest,com.harsh.pdfstudio.PdfViewerInstrumentedTest" --console=plain`
   - Result: **12 / 12 instrumentation tests PASSED** (`4` new `Prod2ComponentSecurityInstrumentedTest` + `8` `PdfViewerInstrumentedTest`, `0` failed, `0` skipped, `0` errors), `BUILD SUCCESSFUL in 1m 28s`.
2. **Release build & JVM unit tests (post-final-edit):**
   - Command: `.\gradlew.bat :app:assembleRelease :app:testDebugUnitTest --rerun-tasks --console=plain`
   - Result: **PASS** (`BUILD SUCCESSFUL in 4m 17s`), **24 / 24 JVM unit tests PASSED** across 7 XML suites (`0` failures, `0` errors, `0` skipped).
3. **Release manifest & logging inspection:**
   - Verified `app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml` preserves `SplashActivity`, `PDF_View`, and `DocxViewerActivity` as exported.
   - Verified `git grep` across `app/src/main/java` shows zero remaining raw URIs, filesystem paths, job IDs, or tokens in `Log.*` calls.

---

## 7. Manual QA, Unverified Areas & Remaining Blockers

- **Not Run in `PROD-2`:** Full 153-test `connectedDebugAndroidTest` regression (only the 12 targeted `Prod2ComponentSecurityInstrumentedTest` + `PdfViewerInstrumentedTest` tests ran) and physical-device external-app "Open with PDF Forge" / share-sheet QA across third-party apps.
- **Remaining Production-Readiness Blockers (Outside `PROD-2` Scope):**
  - `PROD-1` pending item: signed release APK verification with real keystore.
  - `PROD-002` (P0): `OfficeApiConfig.Mode.MOCK` & `https://api.pdfstudio.example`.
  - `PROD-003` (P0): `SubscriptionRepository.MOCK_IS_PREMIUM = true` & unimplemented Play Billing.
  - `PROD-006` (P1): Physical-device, signed-release-R8-APK, and large-document QA.
  - `PROD-009`..`PROD-010` (P2/P3): Compression backend SLA check and versioning/ABI/Jetifier hygiene.
