# PDF Forge — Phase 4E-A: SAF Permission Ownership & Destination Publication Safety Correction Report

**Task ID:** `PDF_FORGE_PHASE_4E_SAF_PUBLICATION_CORRECTION`  
**Parent Phase:** `PDF_FORGE_PHASE_4E_DURABLE_OUTPUT_RECOVERY`  
**Status:** Completed  

## 1. Repository State

- **Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
- **Branch:** `dev_phase4`
- **HEAD:** `0b2fd143398414406e98a08d49efde50dc47be99`
- **Git Operations:** No files were staged, committed, pushed, reset, cleaned, or reverted.

## 2. Exact Files Modified & Created

### Modified
- `app/src/main/java/com/harsh/pdfstudio/processing/JobStorageLifecycleManager.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingManager.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/JobOutputContract.java`

### Created
- `app/src/androidTest/java/com/harsh/pdfstudio/processing/SafOwnershipAndDestinationPublicationInstrumentedTest.java`
- `PDF_FORGE_PHASE_4E_SAF_PUBLICATION_CORRECTION_REPORT.md`

## 3. Permission Ownership Design & Staging/Release Race Fix

1. **In-Flight Reservation + Synchronized Handoff (`JobStorageLifecycleManager` & `PdfProcessingManager`)**:
   - Added `PERMISSION_LOCK` and `IN_FLIGHT_URI_RESERVATIONS` (`Map<String, Set<String>>` mapping `uriString -> Set<jobId>`) in `JobStorageLifecycleManager`.
   - `PdfProcessingManager.enqueueHeavyJobWithStagingAsync(...)` calls `JobStorageLifecycleManager.reserveUriPermissions(jobId, uris)` synchronously *before* submitting async staging to `AppExecutors.diskIo()`.
   - `enqueueHeavyJobWithId(...)` inserts the `ProcessingJobEntity` into Room inside the `try` block, and `JobStorageLifecycleManager.releaseUriReservation(jobId)` runs in the `finally` block (covering staging failures, Room insertion failures, and WorkManager enqueue failures without leaking ownership).
   - `JobStorageLifecycleManager.releaseUnusedSafPermissions(...)` acquires `PERMISSION_LOCK` and verifies **both** `IN_FLIGHT_URI_RESERVATIONS` and `repository.getActiveJobsSync()` have no owner for a URI before releasing its persisted SAF read permission.
   - Because `IN_FLIGHT_URI_RESERVATIONS` is in-memory for the active enqueue window, a process restart naturally clears any abandoned pre-Room reservation without leaving stuck counts.

## 4. SAF Destination Publication Protocol & Provider Limitations

Implemented in `JobOutputContract`:
1. **`SafPublishGateway` Abstraction & Default `ContentResolver` Implementation**:
   - Enables deterministic testing of providers with/without rename support, mid-write interruptions, read-back validation failures, and unavailable providers.
2. **Overwrite Protection (`publishToSafUri`)**:
   - Checks `gateway.getDocumentSize(context, destinationUri)` *before* opening an output stream. If `size > 0L`, throws `SafOverwriteRejectedException` without opening `"w"` or truncating the existing user document.
   - Validates `validatedSourcePdf` before streaming, flushes and closes the stream, and requires `gateway.validatePdfReadBack(context, destinationUri)` (`Page_Count.getPdfPageCount > 0`) to succeed before returning. Never deletes the user's destination document on failure.
3. **Create-New / Pending-then-Rename Protocol (`publishToNewSafDocument`)**:
   - Attempts to create a pending document (`.pending_<displayName>`), stream the validated PDF, and validate read-back.
   - Attempts `DocumentsContract.renameDocument(...)` to promote to `<displayName>`.
   - If the provider does not support rename (`renameDocument` returns `null`), deletes **only** our own pending temp document (`deleteOwnTempDocument`) and falls back to creating `<displayName>` directly with post-write read-back validation.
4. **Restart Reconciliation (`reconcileSafDestinationPublication`)**:
   - Checks `validatePdfReadBack`: if valid, marks Room `COMPLETED` idempotently (no duplicate user-visible documents on retry).
   - If `getDocumentSize > 0` but invalid PDF, returns `INCOMPLETE_TEMP_OUTPUT` without marking `COMPLETED` and without deleting the user's document.

## 5. Exact Test Commands & Results

1. **JVM Unit Tests + Debug Build + Release/R8 Build**
   - Command: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease --console=plain`
   - Result: `BUILD SUCCESSFUL in 9m 1s`
   - `:app:testDebugUnitTest`: **38/38 passed** (0 failed, 0 skipped)
   - `:app:assembleDebug`: **PASSED**
   - `:app:assembleRelease` (`minifyReleaseWithR8` + `lintVitalRelease`): **PASSED**

2. **Connected Instrumentation Tests (`Pixel_6_API_36`, Android 16 / API 36, `ANDROID_SERIAL=emulator-5554`)**
   - Command: `$env:ANDROID_SERIAL="emulator-5554"; .\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.data.ProcessingJobDaoAndMigrationInstrumentedTest,com.harsh.pdfstudio.processing.SafOwnershipAndDestinationPublicationInstrumentedTest,com.harsh.pdfstudio.processing.DurableOutputAndStorageLifecycleInstrumentedTest,com.harsh.pdfstudio.processing.MultiJobRecoveryInstrumentedTest,com.harsh.pdfstudio.processing.PdfOperationIntegrationInstrumentedTest,com.harsh.pdfstudio.processing.PdfForegroundNotificationAndCancelInstrumentedTest,com.harsh.pdfstudio.processing.PdfProcessingWorkerInstrumentedTest" --console=plain`
   - Result: `BUILD SUCCESSFUL in 2m 10s`
   - **47/47 passed** (0 failed, 0 skipped), including 4 new tests in `SafOwnershipAndDestinationPublicationInstrumentedTest`:
     - `permissionReleaseRaceWithStagingJobIsPrevented`
     - `concurrentReservationsAndEnqueueFailureNeverLeakOwnership`
     - `safDestinationRefusesOverwritePreservesExistingAndDetectsInterruption`
     - `safNewDocumentHandlesRenameFallbackAndRestartReconciliation`

## 6. Remaining Limitations

- SAF destination tests use a deterministic `FakeSafGateway` test double to simulate mid-write interruptions, read-back validation failures, provider unavailability, and non-rename providers; physical OEM/cloud SAF providers may vary in `StatSize` or `renameDocument` behavior.
- Phase 4F has not been started.
