# PDF Forge — Phase 4E: SAF Lifecycle, Atomic Output Publication & Recovery Report

**Task ID:** `PDF_FORGE_PHASE_4E_DURABLE_OUTPUT_RECOVERY`  
**Parent Phase:** `PDF_FORGE_PHASE_4_BACKGROUND_PROCESSING`  
**Status:** Completed  

## 1. Repository State

- **Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
- **Branch:** `dev_phase4`
- **HEAD:** `0b2fd143398414406e98a08d49efde50dc47be99`
- **Git Operations:** No files were staged, committed, pushed, reset, cleaned, or reverted. No manifest changes were made (`AndroidManifest.xml` unchanged from Phase 4C).

## 2. Files Changed & Created

### Modified
- `app/src/main/java/com/harsh/pdfstudio/utils/SafUriPermissionHelper.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/JobOutputContract.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/engines/PdfEngineSupport.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingWorker.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingManager.java`

### Created
- `app/src/main/java/com/harsh/pdfstudio/processing/JobStorageLifecycleManager.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/processing/DurableOutputAndStorageLifecycleInstrumentedTest.java`
- `app/src/test/java/com/harsh/pdfstudio/processing/JobStorageAndSafLifecycleTest.java`
- `PDF_FORGE_PHASE_4E_REPORT.md`

## 3. SAF Permission Lifecycle & Shared-URI Ownership

1. **Retention Verification (`SafUriPermissionHelper.persistReadPermission`)**:
   - After calling `ContentResolver.takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)`, now verifies `hasPersistedReadPermission(context, uri)` before reporting success.
2. **Non-Persistable Input Staging (`PdfProcessingManager.enqueueHeavyJobWithStagingAsync`)**:
   - Runs off the UI thread on `AppExecutors.diskIo()`, copying non-persistable `content://` inputs into `filesDir/job_inputs/<jobId>/input_<idx>.bin` *before* inserting the Room record or enqueuing WorkManager.
   - If staging fails, `JobInputReference.cleanupJobInputs` removes partial staged copies so no orphaned job or file remains.
3. **Revoked / Unavailable Input Handling (`PdfProcessingWorker.doWork`)**:
   - Validates all `JobInputReference` entries via `JobInputReference.validateAllReadable(...)` before execution; revoked/unreadable URIs transition the job to `STATUS_FAILED` (`ERR_REVOKED_URI` / `ERR_INVALID_INPUT`) and clean up staging/input artifacts.
4. **Shared-URI Reference-Safe Release (`JobStorageLifecycleManager.releaseUnusedSafPermissions`)**:
   - On terminal job completion (`COMPLETED`, `FAILED`, `CANCELLED`), inspects `repository.getActiveJobsSync()` (all `QUEUED`/`RUNNING` jobs).
   - Calls `SafUriPermissionHelper.releasePersistableReadPermission` **only** if no other active/recoverable job still references the same `uriString`.

## 4. Atomic Output Publication Protocol

Implemented in `JobOutputContract`:
1. Engines write to per-attempt staging files (`cacheDir/job_staging/<jobId>/attempt_<n>_<ts>.pdf`).
2. `promoteValidatedPdfToFinal(context, jobId, stagedFile, finalFileName)` (used by `PdfEngineSupport` and `reconcileInterruptedPublication`) and `promoteStagingToFinal(...)` (filesystem-level atomic promotion):
   - **Idempotency**: If `finalFile` already exists in `filesDir/job_outputs/<jobId>/` and passes validation (`isValidPublishedPdf` / `isValidOutputFile`), preserves the existing valid output and deletes the duplicate staging file.
   - **Same-Directory Atomic Rename**: Copies to hidden `filesDir/job_outputs/<jobId>/.publishing_<finalFileName>.tmp`, calls `fos.getFD().sync()`, verifies exact byte length and `Page_Count.getPdfPageCount(...) > 0`, and performs an atomic same-directory `renameTo(finalFile)`. Deletes `.publishing_*.tmp` on any failure so partial PDFs are never exposed.
3. **SAF Destination Publication (`JobOutputContract.publishToSafUri`)**:
   - Validates source PDF integrity before opening `ContentResolver.openOutputStream(destUri, "w")` and never deletes user-selected destination documents on failure.
4. Room `markCompletedSync(...)` is called **only after** publication and validation succeed.

## 5. Interrupted-Publication Reconciliation

Implemented in `JobOutputContract.reconcileInterruptedPublication(context, repository, job)` and invoked at the start of `PdfProcessingWorker.doWork()`:
- `ALREADY_COMPLETED`: Job is already terminal; cleans staging/input copies and temp publishing files without re-executing.
- `VALID_PUBLISHED_OUTPUT`: Process died after publication succeeded but before Room recorded `COMPLETED`; reconciles Room to `STATUS_COMPLETED` with the FileProvider URI and returns `Result.success()` without re-running the engine.
- `RECOVERABLE_STAGED_OUTPUT`: Process died after engine finished writing a valid staged PDF (`tempOutputPath`) but before publication; promotes atomically to final output, marks `STATUS_COMPLETED`, and returns `Result.success()`.
- `INCOMPLETE_TEMP_OUTPUT`: Partial/corrupt temp output found; deletes incomplete staging/publishing files and leaves the job `QUEUED` for retry.
- `MISSING_OR_INVALID_OUTPUT`: Cleans corrupt files and allows worker re-execution.

## 6. Temporary-File Lifecycle & Cleanup Rules

Implemented in `JobStorageLifecycleManager.cleanupAbandonedFiles(context, repository, orphanMinAgeMs)`:
- Sweeps `cacheDir/job_staging/*`, `filesDir/job_inputs/*`, and `filesDir/job_outputs/*` (triggered off the UI thread on `AppExecutors.diskIo()`).
- **Active Protection**: Never deletes directories belonging to `QUEUED` or `RUNNING` jobs.
- **Completed Output Protection**: Never deletes valid published PDFs in `filesDir/job_outputs/<jobId>/` for `COMPLETED` jobs; removes only `.publishing_*.tmp` artifacts and `job_staging`/`job_inputs`.
- **Orphan Age Threshold**: Directories with no matching Room job record are deleted only when `now - lastModified >= orphanMinAgeMs` (default 15 minutes) to prevent racing in-flight staging.
- **Safe Logging**: Errors are logged via `SafeLog` without exposing document URIs or private file paths.

## 7. Exact Test Commands & Results

1. **JVM Unit Tests + Debug Build + Release/R8 Build**
   - Command: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease --console=plain`
   - Result: `BUILD SUCCESSFUL in 6m 2s`
   - `:app:testDebugUnitTest`: **38/38 passed** (0 failed, 0 skipped; includes 3 new tests in `JobStorageAndSafLifecycleTest`)
   - `:app:assembleDebug`: **PASSED**
   - `:app:assembleRelease` (`minifyReleaseWithR8` + `lintVitalRelease`): **PASSED**

2. **Connected Instrumentation Tests (`Pixel_6_API_36`, Android 16 / API 36)**
   - Command: `.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.data.ProcessingJobDaoAndMigrationInstrumentedTest,com.harsh.pdfstudio.processing.DurableOutputAndStorageLifecycleInstrumentedTest,com.harsh.pdfstudio.processing.MultiJobRecoveryInstrumentedTest,com.harsh.pdfstudio.processing.PdfOperationIntegrationInstrumentedTest,com.harsh.pdfstudio.processing.PdfForegroundNotificationAndCancelInstrumentedTest,com.harsh.pdfstudio.processing.PdfProcessingWorkerInstrumentedTest" --console=plain`
   - Result: `BUILD SUCCESSFUL in 2m 18s`
   - **43/43 passed** (0 failed, 0 skipped), covering:
     - `DurableOutputAndStorageLifecycleInstrumentedTest` (6 tests: non-persistable staging & revoked URI failure cleanup, atomic publication idempotency & corrupt output rejection, SAF stream publication validation, all interrupted-publication reconciliation boundaries, cleanup active/completed/orphan-age protection, shared input preservation on sibling cancel)
     - `ProcessingJobDaoAndMigrationInstrumentedTest` (Phase 4B)
     - `PdfProcessingWorkerInstrumentedTest` (Phase 4B)
     - `PdfForegroundNotificationAndCancelInstrumentedTest` (Phase 4C)
     - `PdfOperationIntegrationInstrumentedTest` (Phase 4D)
     - `MultiJobRecoveryInstrumentedTest` (Phase 4D-A)

## 8. Unverified Physical-Device / OEM Behavior & Limitations

- Process-death and SAF publication boundaries were verified via deterministic instrumentation tests on `Pixel_6_API_36` (Android 16 / API 36) using controlled local/file-backed URIs and `TestListenableWorkerBuilder`. Physical-device OEM-specific SAF document providers (e.g. cloud-backed providers) and OS force-stop behavior are not guaranteed to behave identically to local providers.
- **Next Recommended Phase:** `PDF_FORGE_PHASE_4F_TESTING_AND_RELIABILITY` (end-to-end reliability & lifecycle testing across app minimization, screen lock, Recents swipe, reboot rescheduling, storage/corruption edge cases, and final Phase 4 closure).
