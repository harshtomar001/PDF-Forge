# PDF Forge — Background Processing Regression Audit & Fix Report

**Task ID:** `PDF_FORGE_BACKGROUND_PROCESSING_REGRESSION_FIX`  
**Parent Phase:** `PDF_FORGE_PHASE_4_BACKGROUND_PROCESSING`  
**Status:** Completed  

## 1. Preflight & Repository State

- **Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
- **Branch:** `dev_phase4`
- **HEAD:** `0b2fd143398414406e98a08d49efde50dc47be99`
- **Git Operations:** No files were staged, committed, pushed, reset, cleaned, or reverted. All pre-existing Phase 4A–4F-A modifications and untracked files were preserved.

## 2. Root Cause of Each Issue

### Issue A — Notification Behavior (Completion Notifications Shown While App Active)
- **Root Cause:** `PdfNotificationHelper.showCompletedNotification(...)` and `PdfNotificationHelper.showFailedNotification(...)` only checked `canPostNotifications(context)` and posted to `CHANNEL_RESULTS` unconditionally whenever `PdfProcessingWorker` finished—even when the user was actively viewing the app in the foreground.
- **Foreground Contract Preserved:** `PdfNotificationHelper.createForegroundInfo(...)` and `PdfNotificationHelper.updateProgressNotification(...)` on `CHANNEL_PROGRESS` remain active during foreground execution so Android's foreground-service contract is never broken.

### Issue B — Image-to-PDF Crash on Create PDF Press
- **Root Cause & Stack Trace:** Calling `CreatePdfViewModel.generatePdf(context)` (and `openJobById(...)`) reset one-shot `LiveData<Event<...>>` fields with `pdfResultEvent.setValue(null)` and `errorEvent.setValue(null)`. In `CreatePDF.observeViewModel()`, both `viewModel.getPdfResultEvent().observe(...)` and `viewModel.getErrorEvent().observe(...)` dereferenced `event` without a null check:
  ```text
  java.lang.NullPointerException: Attempt to invoke virtual method
      'java.lang.Object com.harsh.pdfstudio.utils.Event.getContentIfNotHandled()'
      on a null object reference
      at com.harsh.pdfstudio.ui.CreatePDF.lambda$observeViewModel$...(CreatePDF.java:99)
  ```
- **Secondary Issue:** `CreatePdfViewModel.generatePdf(...)` waited for `EnqueueCallback.onEnqueued` before calling `observeJob(...)`, and `CreatePDF.onTryAgainPdfClicked()` did not guard against `createPDF_inp_frag == null` after process/configuration restoration.

### Issue C — Second Execution Hangs (Merge → Merge, Compression → Compression, Alternating Sequences)
- **Root Cause (Observed in Real-WorkManager Logcat & Reproduced):**
  1. `PdfProcessingWorker.doWork()` returned `Result.success(new Data.Builder().putString(KEY_JOB_ID, jobId).build())`.
  2. `PdfProcessingManager.enqueueHeavyJobWithId(...)` chains all heavy jobs on `PdfProcessingContract.HEAVY_QUEUE_WORK_NAME` using `ExistingWorkPolicy.APPEND_OR_REPLACE` with WorkManager's default `OverwritingInputMerger`.
  3. When Job #1 succeeded and emitted `KEY_JOB_ID = jobId1` in its output `Data`, WorkManager's `OverwritingInputMerger` merged Job #1's output `KEY_JOB_ID` over Job #2's input `KEY_JOB_ID = jobId2`.
  4. Job #2's `PdfProcessingWorker` then loaded `jobId1` (`STATUS_COMPLETED`), hit `if (job.isTerminal()) return Result.success();` in ~20ms, and exited without executing Job #2's engine—leaving Job #2 permanently `STATUS_QUEUED` in Room while the UI spun indefinitely.
  5. Additionally, `PDF_Compression.compressPdf(...)` used `MemoryUsageSetting.setupTempFileOnly()` (0-byte RAM scratch buffer) without `PDFBoxResourceLoader.init(...)` or `checkInterrupted()` inside `copyUriToTempFile(...)`.

## 3. Exact Files & Methods Changed / Created

### Created
- `app/src/main/java/com/harsh/pdfstudio/processing/AppVisibilityTracker.java` (`register`, `isAppInForeground`, `setForegroundOverrideForTest`, `onActivityStarted`, `onActivityStopped`)
- `app/src/main/java/com/harsh/pdfstudio/PdfForgeApplication.java` (`onCreate`)
- `app/src/androidTest/java/com/harsh/pdfstudio/processing/BackgroundProcessingRegressionInstrumentedTest.java`
- `PDF_FORGE_BACKGROUND_PROCESSING_REGRESSION_REPORT.md`

### Modified
- `app/src/main/AndroidManifest.xml` — registered `android:name=".PdfForgeApplication"`.
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfNotificationHelper.java` — `showCompletedNotification(...)` and `showFailedNotification(...)` cancel progress notification and suppress `CHANNEL_RESULTS` notifications when `AppVisibilityTracker.isAppInForeground()` is `true`, while preserving `createForegroundInfo(...)` and `updateProgressNotification(...)` on `CHANNEL_PROGRESS`.
- `app/src/main/java/com/harsh/pdfstudio/ui/CreatePDF.java` — added `if (event == null) return;` in `observeViewModel()` for both `getPdfResultEvent()` and `getErrorEvent()`, and null-safe `createPDF_inp_frag` initialization in `onTryAgainPdfClicked()`.
- `app/src/main/java/com/harsh/pdfstudio/model/CreatePdfViewModel.java` — attached `observeJob(safeAppCtx, enqueuedJobId)` immediately in `generatePdf(...)`.
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingWorker.java` — added `resolveJobId()` (reads per-request `job:<id>` tag first, falling back to `KEY_JOB_ID`) and stopped returning `KEY_JOB_ID` in `Result.success()` so `OverwritingInputMerger` can never overwrite a subsequent queued job's ID.
- `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Compression.java` — initialized `PDFBoxResourceLoader.init(...)`, switched `MemoryUsageSetting.setupTempFileOnly()` to `MemoryUsageSetting.setupMixed(4L * 1024L * 1024L)`, and added `checkInterrupted()` in `copyUriToTempFile(...)`.

*(Also includes the concurrent `MergePreparationHangAndLargePdfInstrumentedTest` + `MergePdfRenderer` / `MergePdfEngine` / `PdfProcessingManager` / `MergePdfViewModel` merge-preparation hang fixes in the same working tree.)*

## 4. Notification Behavior Before & After

| Scenario | Before | After |
|---|---|---|
| Active foreground execution (`CHANNEL_PROGRESS`) | Foreground notification posted via `setForegroundAsync` | Preserved (`createForegroundInfo` & `updateProgressNotification` unchanged) |
| Completion while app is in foreground (`startedActivities > 0`) | `CHANNEL_RESULTS` completion notification posted unnecessarily | Suppressed (`cancelProgressNotification` still runs; Room job + UI result unaffected) |
| Completion after app moves to background (`startedActivities == 0`) | `CHANNEL_RESULTS` completion notification posted | Delivered (`CHANNEL_RESULTS` notification posted; tap opens `MainActivity` → exact result) |
| Failure while app is in foreground vs background | `CHANNEL_RESULTS` failure notification always posted | Suppressed in foreground (UI shows error); delivered in background |

## 5. Repeated Merge / Compression & Multi-Job Evidence

Verified on `Pixel_6_API_36` (`emulator-5554`) with real asynchronous WorkManager (`Executors.newFixedThreadPool(2)`) in `BackgroundProcessingRegressionInstrumentedTest.repeatedMergeCompressionCancelAndFailDoNotHang`:
1. Merge #1 (`OP_MERGE`) → `STATUS_COMPLETED` (5 pages) → Merge #2 (`OP_MERGE`) → `STATUS_COMPLETED` (5 pages).
2. Compress #1 (`OP_COMPRESS`, `LARGE`) → `STATUS_COMPLETED` → Compress #2 (`OP_COMPRESS`, `EXTREME`) → `STATUS_COMPLETED`.
3. Alternating Merge → Compress → Merge → all `STATUS_COMPLETED`.
4. Cancelled `OP_MERGE` (`STATUS_CANCELLED`) → subsequent `OP_MERGE` → `STATUS_COMPLETED`.
5. Failed `OP_MERGE` on corrupt PDF (`STATUS_FAILED`) → subsequent `OP_COMPRESS` → `STATUS_COMPLETED`.

## 6. Execution-Path Audit for All Seven Operations

| Operation | UI Entry & Dispatch | Room + WorkManager Engine | Result Screen & Verified Test |
|---|---|---|---|
| **Merge PDF** | `MergePdfInputFragment` → `MergePdfViewModel.merge()` → `PdfProcessingManager.enqueueHeavyJobWithStagingAsync(OP_MERGE)` | `MergePdfEngine` → `MergePdfRenderer` | `MergePdfResult.newInstance(jobId)` (verified in `BackgroundProcessingRegressionInstrumentedTest` & `Phase4FUxAndNotificationNavigationInstrumentedTest`) |
| **Compress PDF** | `Compress_pdf_Inp_Frag` → `CompressPDF.startCompression()` → `PdfProcessingManager` (for `<= 190 MB`; server path preserved for `> 190 MB`) | `CompressPdfEngine` → `PDF_Compression.compressPdf()` | `Compress_pdf_Out_Frag` (verified local worker path in `BackgroundProcessingRegressionInstrumentedTest`) |
| **Rotate PDF** | `InputFrag_Rotate_pdf` → `RotatePDF` → `PdfProcessingManager.enqueueHeavyJobWithStagingAsync(OP_ROTATE)` | `RotatePdfEngine` | `Output_Frag_Rotate_pdf` (verified in `BackgroundProcessingRegressionInstrumentedTest` & `PdfOperationIntegrationInstrumentedTest`) |
| **Reverse PDF** | `InputFrag_Rev_pdf` → `ReversePDF.reversePdf()` → `PdfProcessingManager.enqueueHeavyJobWithStagingAsync(OP_REVERSE)` | `ReversePdfEngine` | `OutputFrag_Rev_pdf` (verified in `BackgroundProcessingRegressionInstrumentedTest` & `PdfOperationIntegrationInstrumentedTest`) |
| **Split PDF** | `SplitPdf_Inp_Frag` → `SplitPDF` → `PdfProcessingManager.enqueueHeavyJobWithStagingAsync(OP_SPLIT)` | `SplitPdfEngine` | `SplitPdf_Out_Frag` (verified in `BackgroundProcessingRegressionInstrumentedTest` & `PdfOperationIntegrationInstrumentedTest`) |
| **PDF to Images** | `InpFrag_ImgFromPDF` → `ImgFromPDF` → `PdfProcessingManager.enqueueHeavyJobWithStagingAsync(OP_EXTRACT_IMAGES)` | `ExtractImagesEngine` | `OutFrag_ImgFromPDF` (verified in `BackgroundProcessingRegressionInstrumentedTest` & `PdfOperationIntegrationInstrumentedTest`) |
| **Images to PDF** | `CreatePDF_Inp_Frag` → `CreatePdfViewModel.generatePdf()` → `PdfProcessingManager.enqueueHeavyJobWithStagingAsync(OP_IMAGE_TO_PDF)` | `ImageToPdfEngine` | `CreatePdfSuccessFragment` (verified end-to-end Activity flow in `imageToPdfCreateButtonFlowDoesNotCrashAndCompletesThroughWorker`) |

## 7. Build & Test Results

1. **Connected Instrumentation Tests (`Pixel_6_API_36`, API 36, `ANDROID_SERIAL=emulator-5554`)**
   - Command:
     `$env:ANDROID_SERIAL="emulator-5554"; .\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.data.ProcessingJobDaoAndMigrationInstrumentedTest,com.harsh.pdfstudio.processing.BackgroundProcessingRegressionInstrumentedTest,com.harsh.pdfstudio.processing.MergePreparationHangAndLargePdfInstrumentedTest,com.harsh.pdfstudio.processing.Phase4FUxAndNotificationNavigationInstrumentedTest,com.harsh.pdfstudio.processing.SafOwnershipAndDestinationPublicationInstrumentedTest,com.harsh.pdfstudio.processing.DurableOutputAndStorageLifecycleInstrumentedTest,com.harsh.pdfstudio.processing.MultiJobRecoveryInstrumentedTest,com.harsh.pdfstudio.processing.PdfOperationIntegrationInstrumentedTest,com.harsh.pdfstudio.processing.PdfForegroundNotificationAndCancelInstrumentedTest,com.harsh.pdfstudio.processing.PdfProcessingWorkerInstrumentedTest" --console=plain`
   - Result: `BUILD SUCCESSFUL in 2m 22s`
   - **61/61 tests passed** (0 failed, 0 skipped) across all 10 instrumentation test classes.
2. **JVM Unit Tests + Debug Build + Release/R8 Build**
   - Command: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease --console=plain`
   - Result: `BUILD SUCCESSFUL in 4m 42s`
   - **40/40 JVM unit tests passed** (0 failed, 0 errors, 0 skipped across 12 XML test suites).
   - `assembleDebug` and `assembleRelease` (with R8 minification & `lintVitalRelease`) succeeded (unsigned release APK per existing `build.gradle.kts` signing configuration).

## 8. Remaining Limitations & Unverified Scenarios

- Server-side compression (`> 190 MB` in `CompressPDF.uploadToServer`) was preserved and not exercised against a live remote server in instrumentation tests.
- Multi-process cold-start after OS process death or device reboot was not simulated inside instrumentation tests (`WorkManagerTestInitHelper` uses an in-process test delegate); `AppVisibilityTracker` defaults to `startedActivities == 0` (background) in a freshly spawned background process so completion notifications are still delivered.
- Release APK remains unsigned because release keystore credentials are not configured in the environment.
