# PDF Forge — Phase 7D-R1: Preserve Job Outputs During Clear Cache Report

**Task ID:** `PDF_FORGE_PHASE_7D_R1_COMPLETED_OUTPUT_PRESERVATION_01`
**Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
**Branch:** `dev_phase4`
**Initial & Final HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078`
**Status:** `PASS` (for `DEF-7D-01` and all 18/18 Phase 7 connected instrumentation tests on `Pixel_6_API_36` API 36, 47/47 JVM unit tests, and debug/androidTest/release builds; full unfiltered `:app:connectedDebugAndroidTest` has pre-existing unrelated failures in legacy `Batch2H4B2*`/`Batch2H4B4*`/`LoaderPageProgress*` and a `DragPinchManager` crash at test 79/244)

---

## 1. Root Cause of `DEF-7D-01`

`JobOutputContract.getJobFinalDir(ctx, jobId)` stores job outputs under `filesDir/generated_pdfs/jobs/<jobId>/`. In `AppStorageManager.clearSelectedStorage(false, true, false, ...)` (`clearCache == true`), line 553 previously called:
`deleteGeneratedDirByMark(generatedPdfsDir(), downloadedPaths, false)`
which deleted every un-downloaded file under `generated_pdfs/`—including `COMPLETED`, `QUEUED`, and `RUNNING` job outputs under `generated_pdfs/jobs/<jobId>/`—without consulting Room `processing_jobs`.

---

## 2. Files Modified

- `app/src/main/java/com/harsh/pdfstudio/storage/AppStorageManager.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/Phase7CR1StorageLifecycleInstrumentedTest.java`

---

## 3. Clear Cache Remediation & Fail-Safe Room Handling

1. **Before:** `clearCache` called `deleteGeneratedDirByMark(generatedPdfsDir(), downloadedPaths, false)`, wiping `generated_pdfs/jobs/<jobId>/` for any un-downloaded job, and `getActiveJobIds()` silently caught `Exception` and returned an empty set.
2. **After:**
   - Added `tryGetActiveJobIds()` returning `@Nullable Set<String>`: returns `null` if `ProcessingJobRepository.getActiveJobsSync()` throws or returns `null`. If `activeJobIds == null`, `clearCache` fails safely (`success = false`) and skips deleting job output/input directories.
   - Replaced the blind `deleteGeneratedDirByMark(generatedPdfsDir(), downloadedPaths, false)` call with `deleteGeneratedPdfsCachePreservingJobs(generatedPdfsDir(), activeJobIds, downloadedPaths)`:
     - For `generated_pdfs/jobs/`, delegates to `deleteNonCompletedJobOutputs(child, activeJobIds, downloadedPaths)`, which preserves `COMPLETED`, `QUEUED`, and `RUNNING` job directories (plus any directory containing a `downloadedPaths` file) and fails safely (`success = false; continue;`) if `repo.getByIdSync(jobId)` throws.
     - Cleans `FAILED` and `CANCELLED` job directories and unrelated un-marked cache files normally.
     - Preserves `downloadedPaths` across all directories.

---

## 4. Test Results

1. **JVM Unit Tests (`:app:testDebugUnitTest`):** `47` tests across `14` suites (`0` failures, `0` errors, `0` skipped).
2. **Builds:** `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` all succeeded (`BUILD SUCCESSFUL`).
3. **Phase 7 Connected Instrumentation on `Pixel_6_API_36` (`emulator-5554`, Android 16 / API 36):**
   - `18` tests executed: **`18` passed, `0` failures, `0` skipped**:
     - `Phase7CR1StorageLifecycleInstrumentedTest` (`5/5` — including the previously failing `clearCache_preservesCompletedJobOutputsAndDownloadedFiles` and new `clearCache_preservesQueuedRunningCompleted_cleansFailedCancelled_andIsIdempotent`)
     - `Phase7CR2ActiveTempProtectionInstrumentedTest` (`3/3`)
     - `DurableOutputAndStorageLifecycleInstrumentedTest` (`6/6`)
     - `Phase7BStorageSecurityInstrumentedTest` (`4/4`)
4. **Full Unfiltered `:app:connectedDebugAndroidTest` on `Pixel_6_API_36`:**
   - Executed `79/244` tests before an unrelated `DragPinchManager.checkLinkTapped` NPE crash in `com.github.barteksc.pdfviewer`; `12` pre-existing failures observed in `Batch2H4B2StreamsResourceCleanupInstrumentedTest` (9 failures calling `FileProvider.getUriForFile` on raw `cache/` paths removed in Phase 7B), `Batch2H4B4SignatureFileLifecycleInstrumentedTest` (2 failures), and `LoaderPageProgressInstrumentedTest` (1 failure on `cache/merge_pdf/output/` removed in Phase 7B).

---

## 5. Regression & Scope Confirmation

- Phase 7B `FileProvider` restrictions, `P7C-01` through `P7C-05`, Phase 7C-R3 cleanup/enqueue synchronization, and Phase 7C-R3-R1 reference-counted ownership remain intact.
- `.NET` backend untouched.
