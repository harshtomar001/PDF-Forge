# PDF Forge — Phase 7D: Storage Lifecycle End-to-End Validation Report

**Task ID:** `PDF_FORGE_PHASE_7D_STORAGE_LIFECYCLE_E2E_01`
**Validation Type:** Read-Only / Non-Destructive End-to-End & Instrumentation Validation
**Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
**Branch:** `dev_phase4`
**HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078`
**Final Verdict:** `FAIL` (1 reproducible `P1` defect discovered during connected instrumentation on `Pixel_6_API_36` API 36: `AppStorageManager.clearSelectedStorage(..., clearCache=true, ...)` deletes `COMPLETED` job outputs in `filesDir/generated_pdfs/jobs/<jobId>/`)

---

## A. Environment

- **Branch & HEAD:** `dev_phase4` @ `6617dc0877fcc1f056df19b1c1da4d78c62a5078` (no source, test, manifest, Gradle, or `.NET` backend files modified during Phase 7D).
- **Emulator / Device:** `Pixel_6_API_36` (`emulator-5554`, `sdk_gphone64_x86_64`)
- **Android OS / API Level:** Android `16`, API `36` (`x86_64`)
- **Storage (`/data/user/0`):** `5.8G` total, `1.7G` used, `3.9G` available (`31%`)
- **App Build Variant:** `debug` (with `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, and `:app:assembleRelease` all verified)
- **Prerequisites & Limitations:** Live emulator instrumentation tests ran for 17 storage-lifecycle, security, and durability test cases. Manual interactive UI flows (Recents swipe, `am kill` process death during live UI) were not interactively driven via UI automation; instead, durability/recovery/lifecycle invariants were verified via connected instrumentation and static inspection.

---

## B. Architecture Verification

- **Room Job-State Authority:** `ProcessingJobDao` and `ProcessingJobRepository` persist `QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, and `CANCELLED` states with conditional transitions and terminal immutability.
- **Shared Temp Synchronization & Ownership:** `JobStorageLifecycleManager.SHARED_TEMP_CLEANUP_LOCK` coordinates `IN_FLIGHT_JOB_REGISTRATIONS`, `PROTECTED_SHARED_TEMP_REF_COUNTS`, `insertJobIfAbsentUnderLock`, `createProtectedTempFile`, and `cleanupAbandonedFilesInternal`.
- **Per-Job Isolation:** `job_staging/<jobId>`, `job_inputs/<jobId>`, `job_outputs/<jobId>`, and `generated_pdfs/jobs/<jobId>` are scoped by `jobId`.
- **Security Boundaries:** `FileProvider` (`file_paths.xml`) exposes only narrowed directories and `AppStorageManager.resolveAppPrivateFile` enforces canonical path containment.

---

## C. Scenario Results

| Scenario | Classification | Evidence Summary |
|---|---|---|
| 1. Normal job completion | `PASS_EXECUTED` (via instrumentation) / `STATICALLY_VERIFIED` (UI) | `DurableOutputAndStorageLifecycleInstrumentedTest#atomicOutputPublicationIdempotencyAndInvalidOutputRejection` & `safStreamPublicationRejectsInvalidPdfAndWritesValidPdf` passed on API 36. |
| 2. Backgrounding & foreground restoration | `STATICALLY_VERIFIED` | `PdfProcessingWorker` + Room `observeById` + `AppVisibilityTracker` verified statically; interactive Home-button UI run not executed. |
| 3. Recents removal | `STATICALLY_VERIFIED` | WorkManager foreground execution decouples job lifecycle from Activity; interactive Recents swipe not executed. |
| 4. Process death & restart | `PASS_EXECUTED` (reconciliation) / `STATICALLY_VERIFIED` (process kill) | `DurableOutputAndStorageLifecycleInstrumentedTest#interruptedPublicationReconcilesAllBoundaries` passed on API 36. |
| 5. Interrupted operation & retry | `PASS_EXECUTED` | `Phase7CR1StorageLifecycleInstrumentedTest#markQueuedForRetrySync_clearsTempOutputPath` and `cancelOneJobPreservesSharedInputForSiblingJob` passed on API 36. |
| 6. Active job vs. cleanup | `PASS_EXECUTED` | `Phase7CR2ActiveTempProtectionInstrumentedTest` (all 3 tests including `cleanupAbandonedFiles_serializesWithInFlightRegistrationAndJobInsert`) and `Phase7CR1StorageLifecycleInstrumentedTest#cleanupAbandonedFiles_respectsAgeAndTempPrefixesOnly` passed on API 36. |
| 7. Temp-file ownership lifecycle | `PASS_EXECUTED` (JVM) | `Phase7CR3CleanupConcurrencyTest#ownershipLifecycle_refCountingAndBoundedCleanup_noStaleAccumulation` (plus Scenarios A–G) passed (`47/47` JVM tests). |
| 8. SAF permission persistence | `PASS_EXECUTED` (staging/revoked failure) | `DurableOutputAndStorageLifecycleInstrumentedTest#nonPersistableUriStagingAndRevokedInputFailureCleanup` passed on API 36. |
| 9. Output recovery & downloaded-file preservation | `FAIL_EXECUTED` | **`Phase7CR1StorageLifecycleInstrumentedTest#clearCache_preservesCompletedJobOutputsAndDownloadedFiles` FAILED on API 36:** `java.lang.AssertionError: Completed job output must survive clearCache`. See Defect `DEF-7D-01`. |
| 10. Clear storage behavior | `FAIL_EXECUTED` | Exposed `DEF-7D-01`: `clearSelectedStorage(false, true, false)` (`clearCache`) deletes `COMPLETED` job output in `filesDir/generated_pdfs/jobs/<jobId>/result.pdf` because `deleteGeneratedDirByMark(generatedPdfsDir(), downloadedPaths, false)` ignores Room `COMPLETED` (and `QUEUED`/`RUNNING`) job records. |
| 11. FileProvider & external intent validation | `PASS_EXECUTED` | All 4 `Phase7BStorageSecurityInstrumentedTest` cases + `Phase7CR1StorageLifecycleInstrumentedTest#resolveAppPrivateFile_supportsAllPhase7BRootsAndRejectsTraversal` passed on API 36. |
| 12. Repeated lifecycle stability | `PASS_EXECUTED` (JVM) | `Phase7CR3CleanupConcurrencyTest` 50-cycle test passed with `0` stale protection entries. |

---

## D. Automated Test Results

- **Connected Instrumentation (`:app:connectedDebugAndroidTest` on `Pixel_6_API_36` API 36):**
  - **Total:** `17` tests | **Passed:** `16` | **Failed:** `1` | **Skipped:** `0`
  - **Failed:** `com.harsh.pdfstudio.Phase7CR1StorageLifecycleInstrumentedTest#clearCache_preservesCompletedJobOutputsAndDownloadedFiles` (`java.lang.AssertionError: Completed job output must survive clearCache`)
  - **Passed:**
    - `Phase7BStorageSecurityInstrumentedTest` (`4/4`)
    - `Phase7CR2ActiveTempProtectionInstrumentedTest` (`3/3`)
    - `DurableOutputAndStorageLifecycleInstrumentedTest` (`6/6`)
    - `Phase7CR1StorageLifecycleInstrumentedTest` (`3/4`)
- **JVM Unit Tests (`:app:testDebugUnitTest`):** `47` tests across `14` suites (`0` failures, `0` errors, `0` skipped).
- **Builds:** `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` all succeeded (`BUILD SUCCESSFUL`).

---

## E. Defect Register

### `DEF-7D-01` — `clearCache` Deletes `COMPLETED` (and Un-downloaded Active) Job Outputs in `generated_pdfs/`
- **Severity:** `P1` (Data loss of completed job outputs on user-initiated "Clear Cache")
- **Exact Location:** `app/src/main/java/com/harsh/pdfstudio/storage/AppStorageManager.java`, `clearSelectedStorage(...)` line `546` (`deleteGeneratedDirByMark(generatedPdfsDir(), downloadedPaths, false)`).
- **Reproduction Steps:**
  1. Complete a background PDF job whose final output is stored via `JobOutputContract.getJobFinalDir(ctx, jobId)` (`filesDir/generated_pdfs/jobs/<jobId>/result.pdf`) and recorded as `STATUS_COMPLETED` in Room, before the user marks it downloaded.
  2. Invoke `AppStorageManager.clearSelectedStorage(false, true, false, callback)` ("Clear Cache").
  3. Observe `filesDir/generated_pdfs/jobs/<jobId>/result.pdf` is deleted even though the job is `COMPLETED` in Room.
- **Evidence:** `Phase7CR1StorageLifecycleInstrumentedTest#clearCache_preservesCompletedJobOutputsAndDownloadedFiles` failed on `Pixel_6_API_36` (API 36) with `java.lang.AssertionError: Completed job output must survive clearCache`.
- **Impact:** Clearing cache in Settings deletes completed (not-yet-downloaded) job outputs referenced by Room `processing_jobs`, breaking history/result recovery and potentially deleting outputs of active `QUEUED`/`RUNNING` jobs under `generated_pdfs/jobs/`.
- **Recommended Remediation (Deferred — awaiting authorization):** Update `AppStorageManager.deleteGeneratedDirByMark` (or `clearSelectedStorage` when `clearCache == true`) to preserve files under `generated_pdfs/jobs/<jobId>/` whenever `<jobId>` corresponds to an active (`QUEUED`/`RUNNING`) or `COMPLETED` job in `ProcessingJobRepository` (matching `JobStorageLifecycleManager.cleanupDirectorySet` and `deleteNonCompletedJobOutputs`).

---

## F. Final Verdict

- **`FAIL`** — Connected instrumentation on `Pixel_6_API_36` (API 36) exposed a reproducible `P1` data-loss defect (`DEF-7D-01`) where `clearSelectedStorage(..., clearCache=true, ...)` deletes `COMPLETED` job outputs in `filesDir/generated_pdfs/jobs/<jobId>/`.

---

## G. Next Recommendation

Authorize **Phase 7D-R1: `AppStorageManager` `clearCache` Completed/Active Job Output Preservation Fix** to resolve `DEF-7D-01` in `AppStorageManager.java` and re-run `:app:connectedDebugAndroidTest` on `Pixel_6_API_36` to verify all `17/17` instrumentation tests pass.
