# PDF Forge — Phase 4D-A: Multi-Job Recovery Correction Report

**Task ID:** `PDF_FORGE_PHASE_4D_MULTI_JOB_RECOVERY_FIX`  
**Parent Phase:** `PDF_FORGE_PHASE_4_BACKGROUND_PROCESSING`  
**Status:** Completed  

## 1. Repository State

- **Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
- **Branch:** `dev_phase4`
- **HEAD:** `0b2fd143398414406e98a08d49efde50dc47be99`
- **Git Operations:** No files were staged, committed, pushed, reset, cleaned, or reverted.

## 2. Root Cause & Design Fix

Previously, `PdfProcessingManager` stored a single `activeJobId` per `operationType` in `SharedPreferences("pdf_forge_active_jobs")`. When two jobs of the same `operationType` (e.g., two `OP_MERGE` or two `OP_COMPRESS` jobs) were enqueued, the second overwrote the recovery reference for the first.

### Room-Authoritative Multi-Job Recovery Design
1. **Removed `SharedPreferences` job-ID tracking completely** from `PdfProcessingManager` (`PREFS_ACTIVE_JOBS`, `getActiveJobId`, `setActiveJobId`, `clearActiveJobId`).
2. **Added operation-scoped active queries in `ProcessingJobDao.java` and `ProcessingJobRepository.java`**:
   - `getActiveJobsByOperationSync(operationType)` (`WHERE operationType = :operationType AND status IN ('QUEUED', 'RUNNING') ORDER BY createdAt DESC`)
   - `observeActiveJobsByOperation(operationType)`
   - `getActiveJobsByOperationAsync(operationType, callback)`
   - Terminal jobs (`COMPLETED`, `FAILED`, `CANCELLED`) are excluded at the SQL level so stale terminal records can never falsely become active.
3. **Added multi-job-safe recovery in `PdfProcessingManager.java`**:
   - `observeActiveJobsForOperation(operationType)` and `getActiveJobsForOperationAsync(operationType, callback)` expose all coexisting `QUEUED`/`RUNNING` jobs of the same `operationType` from Room without overwriting one another.
   - `resolveRecoverableJobAsync(operationType, preferredJobId, callback)`:
     - When `preferredJobId` is provided (from `onSaveInstanceState` or ViewModel state), resolves that exact `jobId` from Room (validating `operationType`), preserving exact job identity across Activity recreation even when sibling jobs of the same type exist.
     - When `preferredJobId` is null (e.g., fresh launch after process death or Recents swipe), queries Room for active (`QUEUED`/`RUNNING`) jobs of `operationType` only.
4. **Updated all 7 UIs / ViewModels** (`RotatePDF.java`, `ReversePDF.java`, `SplitPDF.java`, `CompressPDF.java`, `ImgFromPDF.java`, `CreatePdfViewModel.java`, `MergePdfViewModel.java`) to preserve `activeJobId` via `onSaveInstanceState` / ViewModel state when recreated, and on fresh relaunch without a saved `preferredJobId`, query `getActiveJobsForOperationAsync(...)` and attach independent Room `observeById(jobId)` observers to **every** active job of that `operationType` (with `CreatePdfViewModel` and `MergePdfViewModel` storing per-`jobId` observers in maps rather than a single observer field).

## 3. Exact Files Modified & Created

### Modified
- `app/src/main/java/com/harsh/pdfstudio/data/local/dao/ProcessingJobDao.java`
- `app/src/main/java/com/harsh/pdfstudio/data/repository/ProcessingJobRepository.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingManager.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/RotatePDF.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/ReversePDF.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/SplitPDF.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/CompressPDF.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/ImgFromPDF.java`
- `app/src/main/java/com/harsh/pdfstudio/model/CreatePdfViewModel.java`
- `app/src/main/java/com/harsh/pdfstudio/model/MergePdfViewModel.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/processing/PdfOperationIntegrationInstrumentedTest.java`

### Created
- `app/src/androidTest/java/com/harsh/pdfstudio/processing/MultiJobRecoveryInstrumentedTest.java`
- `PDF_FORGE_PHASE_4D_MULTI_JOB_RECOVERY_REPORT.md`

## 4. Exact Test Commands & Results

1. **JVM Unit Tests + Debug Build + Release/R8 Build**
   - Command: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease --console=plain`
   - Result: `BUILD SUCCESSFUL in 6m 16s`
   - `:app:testDebugUnitTest`: **35/35 passed** (0 failed, 0 skipped)
   - `:app:assembleDebug`: **PASSED**
   - `:app:assembleRelease` (`minifyReleaseWithR8` + `lintVitalRelease`): **PASSED**

2. **Connected Instrumentation Tests (`Pixel_6_API_36`, Android 16 / API 36)**
   - Command: `.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.data.ProcessingJobDaoAndMigrationInstrumentedTest,com.harsh.pdfstudio.processing.MultiJobRecoveryInstrumentedTest,com.harsh.pdfstudio.processing.PdfOperationIntegrationInstrumentedTest,com.harsh.pdfstudio.processing.PdfForegroundNotificationAndCancelInstrumentedTest,com.harsh.pdfstudio.processing.PdfProcessingWorkerInstrumentedTest" --console=plain`
   - Result: `BUILD SUCCESSFUL in 2m 25s`
   - **37/37 passed** (0 failed, 0 skipped), covering:
     - `ProcessingJobDaoAndMigrationInstrumentedTest` (Phase 4B Room DAO & migration)
     - `PdfProcessingWorkerInstrumentedTest` (Phase 4B worker/retry/cancel/queue)
     - `PdfForegroundNotificationAndCancelInstrumentedTest` (Phase 4C foreground notifications & cancel)
     - `PdfOperationIntegrationInstrumentedTest` (Phase 4D all 7 real PDF operation adapters + cancellation)
     - `MultiJobRecoveryInstrumentedTest` (6 tests: 2 merge jobs independently recoverable, 2 compression jobs preserve distinct identity, recreated observers receive independent progress & terminal states, cancel one job without cancelling sibling, stale terminal references do not reactivate + single-job recovery, and **fresh relaunch without `preferredJobId` recovering and independently observing both `OP_MERGE` jobs and both `OP_COMPRESS` jobs to completion**)

## 5. Limitations

- **Scope Boundary:** Phase 4E (SAF permission lifecycle, atomic output publication hardening, interrupted publication reconciliation, temp-file cleanup) was not started.
- **Unmodified Systems:** DOCX/PPTX backend and Play Billing remain untouched.
