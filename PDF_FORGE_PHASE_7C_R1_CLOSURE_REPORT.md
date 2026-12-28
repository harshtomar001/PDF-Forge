# PDF Forge — Phase 7C-R1 Final Closure Verification Report

- **Task ID:** `PDF_FORGE_PHASE_7C_R1_CLOSURE_01`
- **Date:** `2026-12-28`
- **Verdict:** `PASS_WITH_LIMITATIONS` *(P7C-01, P7C-02, P7C-03, P7C-05 are `CLOSED`; P7C-04 is `PARTIALLY_CLOSED` with one bounded residual risk when a second job is enqueued while another job has been running > 15 minutes; connected instrumentation tests require a physical device/emulator since `adb devices` = 0.)*

---

## 1. Bridge & Git Verification

- **Bridge:** Connected to `https://chatgpt.com/c/6b325d3f-2f78-83e8-a236-5f708aa3ecd9` (`"PDF Formatter Phase 10 (18)"`) via `7a1d9bff-74d1-492a-a3b3-b2404d928de1`.
- **Branch:** `dev_phase4`, **HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078`.
- **Read-Only Confirmation:** Zero source, resource, manifest, Gradle, or backend files were modified during this closure audit.

---

## 2. Finding-by-Finding Closure Verification

### P7C-01 — Exact `FileProvider` Root Verification: `CLOSED`
- **Root Count Discrepancy Resolved:** `app/src/main/res/xml/file_paths.xml` contains **10** configured `<paths>` entries (8 from Phase 7B + 2 added in Phase 7B-R1: `editor_preview` & `editor_exports`), NOT 8:
  1. `generated_pdfs` (`filesDir/generated_pdfs/`)
  2. `job_outputs` (`filesDir/job_outputs/`)
  3. `pdfstudio_exports` (`externalFilesDir/PDFStudio/`)
  4. `converted_images` (`externalFilesDir/ConvertedImages/`)
  5. `shared_cache` (`cacheDir/shared_cache/`)
  6. `ocr_camera` (`cacheDir/ocr_camera/`)
  7. `ocr_exports` (`cacheDir/ocr_exports/`)
  8. `extract_cache` (`cacheDir/com.harsh.pdfstudio/`)
  9. `editor_preview` (`cacheDir/editor_preview/`)
  10. `editor_exports` (`cacheDir/editor_exports/`)
- **`AppStorageManager.resolveAppPrivateFile` & `resolveConfiguredRootDir`:**
  - Maps all **10** exact root names (plus legacy `cache` and `external_files`).
  - Validates exact authority (`pkg + ".provider"`), rejects `null`/empty/`"."`/`".."` segments, and enforces `target.getCanonicalPath().startsWith(rootDir.getCanonicalPath() + File.separator)`.
  - `markDownloadedByUri(...)` and `deleteByUri(...)` both resolve through `resolveAppPrivateFile`.

### P7C-02 — Completed-Output Preservation: `CLOSED`
- `AppStorageManager.clearSelectedStorage(false, true, false, ...)` (`clearCache=true`):
  - `deleteNonCompletedJobOutputs(jobOutputsDir(), activeJobIds, downloadedPaths)` skips `activeJobIds` (`QUEUED`/`RUNNING`), queries `repo.getByIdSync(jobId)` to skip `STATUS_COMPLETED`, and skips any directory containing a `downloadedPaths`-marked file.
  - `deleteCacheDirExceptMarked` on `cacheDir` and `externalFilesDir(null)` (`PDFStudio/`, `ConvertedImages/`) preserves `activeJobIds` in `job_staging` and preserves all `downloadedPaths`-marked files.
  - `clearGeneratedPdfs` remains distinct and explicitly user-authorized.

### P7C-03 — Split Intermediate Lifecycle: `CLOSED`
- `PdfEngineSupport.validateAndPublishPdfFile(...)` (`PdfEngineSupport.java:56-85`) validates `%PDF-`, promotes via `JobOutputContract.promoteValidatedPdfToFinal` (`fsync` + atomic rename), and validates `pageCount > 0` **before** returning `ExecutionResult`.
- `SplitPdfEngine.java:50-108` deletes each `shared_cache/pg_*_splt_*.pdf` intermediate **only after** `validateAndPublishPdfUri` succeeds, and `finally` cleans only unpublished items from the current job's `batch.items` (scoped strictly to `cacheDir/shared_cache/`).

### P7C-04 — Startup & Abandoned-File Cleanup: `PARTIALLY_CLOSED`
- **Verified Safe:**
  - `PdfForgeApplication.onCreate()` dispatches `cleanupAbandonedFiles` off-main-thread via `AppExecutors.diskIo()`, and `cleanupDirectorySet` for `job_staging/`, `job_inputs/`, `job_outputs/`, `generated_pdfs/jobs/` queries Room `getByIdSync(jobId)` so active/completed jobs are never touched.
  - Raw `cacheDir` cleanup (`cleanupAgedRawCacheTempFiles`) only matches 7 explicit temp prefixes (`cmp_in_`, `input_`, `sec_chk_`, `lock_src_`, `unlock_src_`, `rotated_view_`, `temp_input_`), never recursively wipes directories, and respects `downloadedPaths` + `orphanMinAgeMs` (15 min).
- **Confirmed Residual Risk:**
  - `cleanupAgedRawCacheTempFiles` and `cleanupAgedTempSubdir` (`shared_cache/`, `editor_preview/`, `editor_exports/`, `ocr_camera/`, `ocr_exports/`, `cacheDir/<pkg>/`) check `downloadedPaths` and `15 min` age, but do **not** check `repository.getActiveJobsSync()`. If Job #1 runs longer than 15 minutes (e.g., splitting/compressing a huge PDF) and the user enqueues Job #2 (`PdfProcessingManager:223` calls `cleanupAbandonedFiles`), Job #1's >15-minute-old `cmp_in_*` or `shared_cache/pg_*_splt_*.pdf` could be deleted while Job #1 is still running.

### P7C-05 — Room Retry Metadata Consistency: `CLOSED`
- `PdfProcessingWorker.java` clears `tempOutputPath` in Room (`markQueuedForRetrySync(jobId, null)` / `updateTempOutputPathSync(jobId, null)`) **before** `deleteQuietly(attemptFile)` on `IOException` retry, `handleStop`, `PermanentProcessingException`, `OutOfMemoryError`, and `RuntimeException`.
- Terminal states remain immutable at DAO level.

---

## 3. Test & Build Evidence

- **`Phase7CR1StorageLifecycleInstrumentedTest.java` (4 tests, compiled in `:app:assembleDebugAndroidTest`):**
  - `resolveAppPrivateFile_supportsAllPhase7BRootsAndRejectsTraversal`: asserts 8 of the 10 `file_paths.xml` roots (`shared_cache`, `pdfstudio_exports`, `converted_images`, `ocr_camera`, `ocr_exports`, `extract_cache`, `editor_preview`, `editor_exports`; `generated_pdfs` & `job_outputs` are covered by existing Phase 4 tests) + rejects `..` traversal & foreign authority.
  - `clearCache_preservesCompletedJobOutputsAndDownloadedFiles`: inserts real `COMPLETED` `ProcessingJobEntity` + file, marks a `PDFStudio/` file downloaded, creates a disposable cache file, runs `clearSelectedStorage(false, true, false, ...)`, and asserts completed + downloaded survive while disposable is deleted.
  - `cleanupAbandonedFiles_respectsAgeAndTempPrefixesOnly`: asserts 30-min-old `cmp_in_old.pdf` is deleted while fresh `cmp_in_fresh.pdf` survives.
  - `markQueuedForRetrySync_clearsTempOutputPath`: asserts `STATUS_RUNNING` + `tempOutputPath` transitions to `STATUS_QUEUED` + `null`.
- **Latest Verified Results:**
  - `:app:testDebugUnitTest`: **43/43 passed, 0 failed, 0 skipped** (verified across 13 `TEST-*.xml` suites).
  - `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` (R8 + `lintVitalRelease`): **BUILD SUCCESSFUL**.
  - Connected instrumentation: **not executed** (`adb devices` = 0).
