# PDF Forge — Phase 7C-R1: Storage Lifecycle Critical Remediation Report

- **Task ID:** `PDF_FORGE_PHASE_7C_R1_STORAGE_REMEDIATION_01`
- **Date:** `2026-12-28`
- **Verdict:** `PASS_WITH_LIMITATIONS` *(All five Phase 7C findings P7C-01 through P7C-05 are remediated with focused tests, 43/43 JVM unit tests pass, and Debug/AndroidTest/Release R8 builds succeed; connected instrumentation tests were not executed because `adb devices` showed 0 attached devices/emulators.)*

---

## 1. Git & Files Changed

- **Branch:** `dev_phase4`, **HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078`
- **Phase 7C-R1 Modified / Added Files:**
  - Modified: `app/src/main/java/com/harsh/pdfstudio/storage/AppStorageManager.java`
  - Modified: `app/src/main/java/com/harsh/pdfstudio/processing/engines/SplitPdfEngine.java`
  - Modified: `app/src/main/java/com/harsh/pdfstudio/processing/JobStorageLifecycleManager.java`
  - Modified: `app/src/main/java/com/harsh/pdfstudio/PdfForgeApplication.java`
  - Modified: `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingWorker.java`
  - Added: `app/src/androidTest/java/com/harsh/pdfstudio/Phase7CR1StorageLifecycleInstrumentedTest.java`
  - Added: `PDF_FORGE_PHASE_7C_R1_STORAGE_REMEDIATION_REPORT.md`

---

## 2. Remediation Details (P7C-01 through P7C-05)

### P7C-01 — `FileProvider` URI Root Resolution (`AppStorageManager.java`)
- Updated `resolveAppPrivateFile(Context, Uri)` and `resolveConfiguredRootDir(Context, String)` to map every configured `res/xml/file_paths.xml` root (`generated_pdfs`, `job_outputs`, `pdfstudio_exports`, `converted_images`, `shared_cache`, `ocr_camera`, `ocr_exports`, `extract_cache`, `editor_preview`, `editor_exports`, plus legacy `cache`/`external_files` for backward compatibility).
- Added strict authority verification, `..` segment rejection, and `getCanonicalPath()` containment check (`targetCanon.startsWith(rootCanon + File.separator)`).

### P7C-02 — Completed-Output & Downloaded-File Protection (`AppStorageManager.java`)
- Replaced `deleteDirContentsExceptActiveJobs(jobOutputsDir(), activeJobIds)` during `clearCache` with `deleteNonCompletedJobOutputs(...)`, preserving `QUEUED`, `RUNNING`, and `COMPLETED` job output directories as well as any directory containing a `downloadedPaths`-marked file.
- Replaced `deleteContentsOf(appContext.getExternalFilesDir(null))` during `clearCache` with `deleteCacheDirExceptMarked(..., activeJobIds, downloadedPaths)` so downloaded files in `PDFStudio/` and `ConvertedImages/` survive ordinary cache clearing.
- Updated `clearGeneratedPdfs` to also clean marked downloaded files in `externalFilesDir` when explicitly requested by the user.

### P7C-03 — Split Intermediate Lifecycle (`SplitPdfEngine.java`)
- Wrapped both single-range (`!splitIndividual`) and multi-page (`splitIndividual`) publication loops in `try { ... } finally { ... }`:
  - Deletes each intermediate `shared_cache/pg_*_splt_*.pdf` file immediately after `validateAndPublishPdfUri(...)` succeeds.
  - Cleans up any remaining unpublished intermediate files in `finally` on error or cancellation, without touching files outside `shared_cache/`.

### P7C-04 — Abandoned Temporary-File Cleanup (`JobStorageLifecycleManager.java` & `PdfForgeApplication.java`)
- Extended `cleanupAbandonedFiles(...)` with narrow, age-gated (`>= orphanMinAgeMs`, default 15 min) cleanup of:
  - Explicit raw `cacheDir` temp prefixes (`cmp_in_`, `input_`, `sec_chk_`, `lock_src_`, `unlock_src_`, `rotated_view_`, `temp_input_`).
  - Individual aged unmarked files inside `shared_cache/`, `editor_preview/`, `editor_exports/`, `ocr_camera/`, `ocr_exports/`, and `cacheDir/<packageName>/` (skipping `downloadedPaths`, never recursively wiping directories).
- Scheduled `cleanupAbandonedFiles(...)` on `AppExecutors.diskIo()` from `PdfForgeApplication.onCreate()` so startup cleanup runs asynchronously after Room/WorkManager initialization without blocking startup or racing with active jobs.

### P7C-05 — Room `tempOutputPath` Consistency (`PdfProcessingWorker.java`)
- Updated `IOException` retry, `handleStop`, `PermanentProcessingException`, `OutOfMemoryError`, and `RuntimeException` paths to clear `tempOutputPath` in Room (`markQueuedForRetrySync(jobId, null)` / `updateTempOutputPathSync(jobId, null)`) **before** `deleteQuietly(attemptFile)` so Room never retains a path to a deleted file.

---

## 3. Verification & Confirmations

- **Added Tests (`Phase7CR1StorageLifecycleInstrumentedTest.java`):** Covers all 8 Phase 7B `FileProvider` roots + traversal/authority rejection, `clearCache` preservation of `COMPLETED` `job_outputs/` & `downloadedPaths` in `PDFStudio/`, age-gated `cleanupAbandonedFiles`, and `markQueuedForRetrySync` clearing `tempOutputPath`.
- **Latest Results:**
  - `:app:testDebugUnitTest`: **43/43 passed, 0 failed, 0 skipped**.
  - `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` (R8 + `lintVitalRelease`): **BUILD SUCCESSFUL** in 4m 38s.
  - Connected instrumentation: not executed (`adb devices` = 0).
- **Confirmations:** `.NET` DOCX/PPTX backend untouched; no destructive Git operations, commits, or pushes.
