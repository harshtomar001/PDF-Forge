# PDF Forge — Phase 7C: Temporary Files, Storage Lifecycle & Recovery Audit Report

- **Task ID:** `PDF_FORGE_PHASE_7C_STORAGE_LIFECYCLE_AUDIT_01`
- **Date:** `2026-12-28`
- **Verdict:** `PASS_WITH_LIMITATIONS` *(Strictly read-only audit complete with exact file/method/line evidence across temporary files, cleanup paths, `AppStorageManager`, and WorkManager/Room recovery; live device/emulator runtime tests were not executed since `adb devices` = 0.)*

---

## 1. Git & Bridge Preflight

- **Bridge:** Connected to `https://chatgpt.com/c/6b325d3f-2f78-83e8-a236-5f708aa3ecd9` (`"PDF Formatter Phase 10 (18)"`) via `7a1d9bff-74d1-492a-a3b3-b2404d928de1`.
- **Branch:** `dev_phase4`, **HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078` (with uncommitted Phase 6B–7B & UI review changes preserved).
- **Project Config:** `minSdk = 26`, `targetSdk = 36`, `room = 2.8.5`, `work = 2.10.0`, `pdfbox-android:2.0.27.0`.
- **Read-Only Confirmation:** Zero source, manifest, Gradle, resource, or backend files were modified during Phase 7C (`PDF_FORGE_PHASE_7C_STORAGE_LIFECYCLE_AUDIT_REPORT.md` only added).

---

## 2. Complete Temporary & Intermediate File Inventory

| Creating Class & Method | Directory & Naming Pattern | Type | Cleanup Owner | Survives Cancel / Fail / Retry / Process Death? |
|---|---|---|---|---|
| `JobOutputContract.createAttemptStagingFile` | `cacheDir/job_staging/<jobId>/attempt_<n>.pdf` | Staged | `PdfProcessingWorker` (`deleteQuietly`) + `JobStorageLifecycleManager.cleanupOnTerminalJob` | Cleaned on cancel/fail/complete; on process death, cleaned by `cleanupAbandonedFiles` (>15m) on next enqueue. |
| `JobInputReference.stageInputCopy` | `filesDir/job_inputs/<jobId>/input_<idx>_*` | Staged | `JobStorageLifecycleManager.cleanupOnTerminalJob` | Preserved across retries; cleaned on terminal job or `cleanupAbandonedFiles`. |
| `JobOutputContract` (publication) | `filesDir/job_outputs/<jobId>/.tmp_pub_*.tmp` -> final `.pdf` | Temp pub / Final | `JobOutputContract.reconcileInterruptedPublication` | Reconciled on worker restart; valid published PDFs preserved. |
| `PDF_Compression.compressPdf` | `cacheDir/cmp_in_*.pdf` (input), `cacheDir/shared_cache/cmp_*.pdf` (output) | Temp / Output | `PDF_Compression` `finally` (input & failed output); `AppStorageManager` (successful cache) | Input cleaned in `finally`; successful `shared_cache/cmp_*.pdf` not cleaned by `SplitPdfEngine`/workers after `job_outputs/` copy. |
| `Spliting_PDF.getIndividualPDFsWithPartialOom` | `cacheDir/shared_cache/pg_*_splt_*.pdf` | Intermediate | `Spliting_PDF` `finally` on fail/cancel | **Orphaned on success** when `SplitPdfEngine` copies them to `job_outputs/<jobId>/`. |
| `FileCacheUtils.copyUriToCache` (`RotatingPDF`, `ReversingPDF`, `PageNumberAdder`, `PdfWatermarkHelper`, `Spliting_PDF`) | `cacheDir/input_*.pdf` | Temp input | Caller `finally` | Cleaned on success/fail/cancel; orphaned only on hard process kill. |
| `PdfSecurityHelper` (`isPdfEncrypted`, `lockPdf`, `unlockPdf`) | `cacheDir/sec_chk_*`, `lock_src_*`, `unlock_src_*` -> `shared_cache/locked_*.pdf` / `unlocked_*.pdf` | Temp / Output | `finally` cleans source temps | Output persists in `shared_cache/` until `AppStorageManager` cache clear. |
| `GeneratePDF.createPdf` | `cacheDir/shared_cache/<fileName>` | Output | `finally` on failure/OOM | Persists on success in `shared_cache/` until `AppStorageManager` cache clear. |
| `Edit_pdf_Inp_frag` (`PdfEditorExporter`) | `cacheDir/editor_preview/*.pdf`, `cacheDir/editor_exports/*.pdf` | Preview / Export | Manual `AppStorageManager` clear | Not covered by `runAutomaticCleanup()`. |
| `OcrInputFragment` / `OcrOutputFragment` | `cacheDir/ocr_camera/ocr_scan_*.jpg`, `cacheDir/ocr_exports/*_ocr.pdf` | Temp / Export | Manual `AppStorageManager` clear | Not covered by `runAutomaticCleanup()`. |
| `ExtractPDF`, `ExtractRenderer`, `PdfToImageUri`, `SaveBitmapGetUri` | `cacheDir/shared_cache/*`, `cacheDir/<pkg>/*` | Output / Temp | `finally` on failure/cancel | Output persists in `cacheDir` until `AppStorageManager` clear. |
| `OfficeConversionClient` & `CompressPDF` (remote) & `PDF_Merging` | `externalFilesDir/PDFStudio/*`, `externalFilesDir/ConvertedImages/*` | Output | `OfficeToPdfEngine` publishes to `job_outputs/` | **Left behind** in `externalFilesDir/PDFStudio/` unless `AppStorageManager` clears external files. |
| `PdfViewerActivity.java:950` | `File.createTempFile("rotated_view_", ".pdf", ...)` | Temp view | `PdfViewerActivity` | Cleaned on viewer close/replace; orphaned on hard kill. |

---

## 3. Prioritized Findings (P0–P3)

| ID | Severity | File & Method | Evidence & Impact | Recommended Minimal Remediation |
|---|---|---|---|---|
| **P7C-01** | **P1** | `AppStorageManager.java:305-315` (`resolveFileFromProviderUri`) | Only recognizes legacy `FileProvider` root names `"cache"` and `"external_files"`. Phase 7B narrowed roots (`"shared_cache"`, `"pdfstudio_exports"`, `"converted_images"`, `"ocr_camera"`, `"ocr_exports"`, `"extract_cache"`, `"editor_preview"`, `"editor_exports"`) return `null`, breaking `markDownloadedByUri(...)` and `deleteByUri(...)` for URIs using those new roots. | Map all 8 Phase 7B `file_paths.xml` root names in `AppStorageManager.resolveFileFromProviderUri(...)` to their exact directories. |
| **P7C-02** | **P1** | `AppStorageManager.java:458-464` (`clearAppStorage` `clearCache=true`) | `deleteDirContentsExceptActiveJobs(jobOutputsDir(), activeJobIds)` deletes **all** completed `job_outputs/<jobId>/` directories (only sparing `QUEUED`/`RUNNING` jobs), destroying completed job outputs referenced by `ProcessingJobEntity` / History! Also `deleteContentsOf(appContext.getExternalFilesDir(null))` unconditionally wipes `PDFStudio/` & `ConvertedImages/` without checking `downloadedPaths`. | Preserve `COMPLETED` `job_outputs/<jobId>/` outputs referenced by `downloadedPaths` or recent history (or only delete `job_outputs/` for `FAILED`/`CANCELLED` or unmarked outputs), and apply `downloadedPaths` check to `PDFStudio/` / `ConvertedImages/`. |
| **P7C-03** | **P2** | `SplitPdfEngine.java:78-91` (`execute`) | `Spliting_PDF.getIndividualPDFsWithPartialOom()` writes N files into `cacheDir/shared_cache/pg_*_splt_*.pdf`, then `SplitPdfEngine` copies each into `job_outputs/<jobId>/split_page_<i>.pdf` without deleting the intermediate `shared_cache` files, doubling disk usage for large splits. | Delete each intermediate `shared_cache/pg_*_splt_*.pdf` file after `validateAndPublishPdfUri` succeeds (and in `finally` on failure/cancellation). |
| **P7C-04** | **P2** | `PdfForgeApplication.java` & `JobStorageLifecycleManager.java:168` (`cleanupAbandonedFiles`) | `cleanupAbandonedFiles` is only invoked when a new job is enqueued (`PdfProcessingManager:223`), never at app startup, and does not sweep aged temp files in `cacheDir/shared_cache/`, `editor_preview/`, `editor_exports/`, `ocr_camera/`, `ocr_exports/`, or `cacheDir` root (`cmp_in_*`, `input_*`). | Schedule a lightweight `AppExecutors.diskIo()` call to `cleanupAbandonedFiles(...)` on startup (and include `runAutomaticCleanup` coverage for aged unmarked `shared_cache/` / `editor_preview/`). |
| **P7C-05** | **P3** | `PdfProcessingWorker.java:256` (`IOException` retry) | On transient `IOException` retry, `attemptFile` is deleted, which is good, but `PdfNotificationHelper.cancelProgressNotification` is called before `Result.retry()` without updating Room `tempOutputPath` to `null`. | Clear `tempOutputPath` or keep consistent; low impact since next attempt overwrites `tempOutputPath`. |

---

## 4. WorkManager & Room Recovery Assessment

- `PdfProcessingWorker` + `JobOutputContract.reconcileInterruptedPublication` + `JobStorageLifecycleManager.releaseUnusedSafPermissions` handle `QUEUED → RUNNING → COMPLETED / FAILED / CANCELLED` safely:
  - Terminal states are immutable at DAO level.
  - `IN_FLIGHT_URI_RESERVATIONS` + `activeJobs` check prevents releasing persisted SAF permissions while another active job still needs the same URI.
  - `attempt_<n>.pdf` and `.tmp_pub_*.tmp` are isolated per `jobId` and reconciled on worker restart after process death.
- **Security Boundaries:** Phase 7B `file_paths.xml` narrowing remains intact; no `FileProvider` root exposure or backend/WorkManager/Room changes were made.

---

## 5. Verification & Scope Confirmations

- **Tests/Builds:** No source edits were made; latest verified baseline remains `:app:testDebugUnitTest` (**43/43 passed**) and `:app:assembleDebug` / `:app:assembleDebugAndroidTest` / `:app:assembleRelease` (**BUILD SUCCESSFUL**). Connected instrumentation not executed (`adb devices` = 0).
- **Confirmations:** Strictly read-only audit; no source, manifest, Gradle, resource, or `.NET` backend files modified; no destructive Git operations.
