# PDF Forge — Phase 4E-B: SAF Publication Fail-Closed Correction Report

**Task ID:** `PDF_FORGE_PHASE_4E_B_PUBLICATION_FAIL_CLOSED_FIX`  
**Parent Phase:** `PDF_FORGE_PHASE_4E_DURABLE_OUTPUT_RECOVERY`  
**Status:** Completed  

## 1. Repository State

- **Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
- **Branch:** `dev_phase4`
- **HEAD:** `0b2fd143398414406e98a08d49efde50dc47be99`
- **Git Operations:** No files were staged, committed, pushed, reset, cleaned, or reverted.

## 2. Exact Files Modified

- `app/src/main/java/com/harsh/pdfstudio/processing/JobOutputContract.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingManager.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/processing/SafOwnershipAndDestinationPublicationInstrumentedTest.java`
- Created: `PDF_FORGE_PHASE_4E_B_PUBLICATION_FAIL_CLOSED_REPORT.md`

## 3. Fail-Closed SAF Publication & No-Rename Behavior

1. **Removed Unsafe Direct Final-Name Fallback (`JobOutputContract.publishToNewSafDocument`)**:
   - Checks `gateway.childExists(context, parentTreeUri, displayName)` first and fails closed (`SafOverwriteRejectedException`) if the target exists or cannot be verified.
   - Creates a pending document (`.pending_<displayName>`), streams the validated PDF, and verifies PDF integrity via `gateway.validatePdfReadBack(context, pendingUri)`.
   - **Rename-capable providers**: Calls `gateway.renameDocument(context, pendingUri, displayName)` and returns the promoted final URI.
   - **Rename-incapable providers**: Does **NOT** delete the pending document and does **NOT** create or write `displayName` directly. Retains the validated pending document, records `pendingUri.toString()` in `repository.updateTempOutputPathSync(jobId, ...)` when provided, and throws `SafRenameUnsupportedException(pendingUri, ...)` without marking the job `COMPLETED`.
2. **Fail-Closed Overwrite Protection (`JobOutputContract.publishToSafUri`)**:
   - Checks `Boolean exists = gateway.documentExists(context, destinationUri)` and `long size = gateway.getDocumentSize(context, destinationUri)` before opening an output stream.
   - Rejects (`SafOverwriteRejectedException`) without opening `"w"` for:
     - Existing non-empty documents (`exists == true`, `size > 0`)
     - Existing zero-byte documents (`exists == true`, `size == 0`)
     - Unknown document sizes (`size < 0`)
     - Unavailable metadata (`exists == null`)
   - Never deletes existing user documents during fallback or failure cleanup.
3. **Reconciliation Distinction (`JobOutputContract.reconcileSafDestinationPublication`)**:
   - Distinguishes retained pending artifacts (`TEMP_PUBLISHING_PREFIX` -> `RECOVERABLE_STAGED_OUTPUT`, keeping job non-terminal) from final published documents (`VALID_PUBLISHED_OUTPUT` -> marks `COMPLETED` idempotently without duplicating outputs).

## 4. WorkManager Enqueue Failure Consistency

Updated `PdfProcessingManager.enqueueHeavyJobWithId` and `enqueueLightweightJobWithId`:
- Wrapped `repository.updateWorkRequestIdSync(...)` and `workManager.beginUniqueWork(...).enqueue()` / `enqueueUniqueWork(...).enqueue()` in a `try/catch`.
- If WorkManager enqueue fails after Room insertion succeeds:
  - Transitions the job out of `QUEUED` to `STATUS_FAILED` (`ERR_TRANSIENT_IO`) via `repository.markFailedSync(...)` so no job remains indefinitely `QUEUED` without scheduled work.
  - Calls `JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs)` so staging is cleaned up safely and shared persisted SAF permissions are **preserved** if any active/recoverable sibling job still references them.
  - Re-throws the exception so `enqueueHeavyJobWithStagingAsync` delivers `callback.onError(...)` and releases `JobStorageLifecycleManager.releaseUriReservation(jobId)` in `finally` exactly once.

## 5. Exact Test Commands & Results

1. **JVM Unit Tests + Debug Build + Release/R8 Build**
   - Command: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease --console=plain`
   - Result: `BUILD SUCCESSFUL in 10m 42s`
   - `:app:testDebugUnitTest`: **38/38 passed** (0 failed, 0 skipped)
   - `:app:assembleDebug`: **PASSED**
   - `:app:assembleRelease` (`minifyReleaseWithR8` + `lintVitalRelease`): **PASSED**

2. **Connected Instrumentation Tests (`Pixel_6_API_36`, Android 16 / API 36, `ANDROID_SERIAL=emulator-5554`)**
   - Command: `$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"; & $adb -s emulator-5554 wait-for-device; $env:ANDROID_SERIAL="emulator-5554"; .\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.data.ProcessingJobDaoAndMigrationInstrumentedTest,com.harsh.pdfstudio.processing.SafOwnershipAndDestinationPublicationInstrumentedTest,com.harsh.pdfstudio.processing.DurableOutputAndStorageLifecycleInstrumentedTest,com.harsh.pdfstudio.processing.MultiJobRecoveryInstrumentedTest,com.harsh.pdfstudio.processing.PdfOperationIntegrationInstrumentedTest,com.harsh.pdfstudio.processing.PdfForegroundNotificationAndCancelInstrumentedTest,com.harsh.pdfstudio.processing.PdfProcessingWorkerInstrumentedTest" --console=plain`
   - Result: `BUILD SUCCESSFUL in 1m 56s`
   - **48/48 passed** (0 failed, 0 skipped), including 5 tests in `SafOwnershipAndDestinationPublicationInstrumentedTest`:
     - `permissionReleaseRaceWithStagingJobIsPrevented`
     - `concurrentReservationsAndEnqueueFailureNeverLeakOwnership`
     - `safDestinationRefusesOverwritePreservesExistingAndDetectsInterruption` (non-empty, zero-byte, unknown size `-1L`, unavailable metadata `null`, mid-write interruption, read-back validation failure, provider unavailable)
     - `safNewDocumentHandlesRenameFallbackAndRestartReconciliation` (rename-capable promotion, rename-incapable pending retention without direct final-name write, pending vs published reconciliation, idempotent completion)
     - `workManagerEnqueueFailureAfterRoomInsertDoesNotLeaveQueuedOrLeakSharedUri`

## 6. Remaining Provider Limitations

- SAF does not provide universal atomic rename or filesystem transactions across all Android document providers; providers without rename support cannot promote pending documents atomically and therefore retain a validated pending artifact safely rather than risking partial final-name exposure.
- Phase 4F has not been started.
