# PDF Forge — Phase 7C-R3: Shared Temporary-File Cleanup Race Remediation Report

**Task ID:** `PDF_FORGE_PHASE_7C_R3_TEMP_CLEANUP_RACE_01`
**Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
**Branch:** `dev_phase4`
**Initial & Final HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078`
**Status:** `PASS_WITH_LIMITATIONS` (All 46 JVM unit tests including deterministic concurrency tests, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, and `:app:assembleRelease` passed; connected Android instrumentation execution not run because no device/emulator is attached)

---

## 1. Executive Summary

Closed the TOCTOU race between `JobStorageLifecycleManager.cleanupAbandonedFiles(...)` and PDF job registration, enqueue, and shared temporary-file ownership. Previously, `SHARED_TEMP_CLEANUP_LOCK` only serialized concurrent cleanup sweeps. Now, cleanup sweeps, pre-Room job registration (`beginInFlightJobRegistration`/`endInFlightJobRegistration`), Room `QUEUED` insertion (`insertJobIfAbsentUnderLock`), and shared temporary-file ownership registration (`registerProtectedSharedTempFile`/`unregisterProtectedSharedTempFile`) all coordinate under `SHARED_TEMP_CLEANUP_LOCK`.

---

## 2. Files Added & Modified

- **Modified:**
  - `app/src/main/java/com/harsh/pdfstudio/processing/JobStorageLifecycleManager.java`
  - `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingManager.java`
  - `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Compression.java`
  - `app/src/main/java/com/harsh/pdfstudio/utils/FileCacheUtils.java`
  - `app/src/androidTest/java/com/harsh/pdfstudio/Phase7CR2ActiveTempProtectionInstrumentedTest.java`
- **Added:**
  - `app/src/test/java/com/harsh/pdfstudio/processing/Phase7CR3CleanupConcurrencyTest.java`

---

## 3. Synchronization Protocol & Race Prevention

### 3.1 Coordinated Protocol (`JobStorageLifecycleManager`)
1. `SHARED_TEMP_CLEANUP_LOCK` guards:
   - `IN_FLIGHT_JOB_REGISTRATIONS` (`beginInFlightJobRegistration(jobId)` / `endInFlightJobRegistration(jobId)`)
   - `PROTECTED_SHARED_TEMP_PATHS` (`registerProtectedSharedTempFile(file)` / `unregisterProtectedSharedTempFile(file)`)
   - `insertJobIfAbsentUnderLock(store/repository, entity)` (atomic `getByIdSync` + `insertSync` of `STATUS_QUEUED`)
   - `cleanupAbandonedFilesInternal(...)` (checks `!IN_FLIGHT_JOB_REGISTRATIONS.isEmpty()`, checks `!store.getActiveJobsSync().isEmpty()`, collects `downloadedPaths` + `PROTECTED_SHARED_TEMP_PATHS`, then sweeps aged raw `cacheDir` temp prefixes and shared subdirs)
2. **All enqueue & temp-file paths covered:**
   - `PdfProcessingManager.enqueueHeavyJobWithId(...)` and `enqueueLightweightJobWithId(...)` both use `JobStorageLifecycleManager.insertJobIfAbsentUnderLock(repository, entity)`.
   - `PdfProcessingManager.enqueueHeavyJobWithStagingAsync(...)` calls `beginInFlightJobRegistration(jobId)` before async SAF input staging begins and clears it in `finally` only after `enqueueHeavyJobWithId(...)` has committed `STATUS_QUEUED` to Room (or error cleanup finishes).
   - `PDF_Compression.copyUriToTempFile(...)` (`cmp_in_*.pdf`) and `FileCacheUtils.copyUriToCache(...)` (`input_*.pdf`) register created shared temp files via `registerProtectedSharedTempFile(...)`.
   - Worker transitions (`QUEUED -> RUNNING` via `markRunningIfEligibleSync` and `RUNNING -> QUEUED` via `markQueuedForRetrySync`) remain continuously visible in `getActiveJobsSync()` without releasing protection.
3. **Why the TOCTOU interleaving is prevented:**
   - Cleanup holds `SHARED_TEMP_CLEANUP_LOCK` across the entire `IN_FLIGHT_JOB_REGISTRATIONS` check, `getActiveJobsSync()` query, and shared-temp deletion loop.
   - Any concurrent enqueue (`beginInFlightJobRegistration` or `insertJobIfAbsentUnderLock`) or shared temp-file ownership registration (`registerProtectedSharedTempFile`) must acquire `SHARED_TEMP_CLEANUP_LOCK` and therefore blocks until an in-progress cleanup critical section exits—or, if registration ran first, cleanup observes the in-flight/active job or protected path and skips deletion.
   - **No deadlock / no long blocking:** Lock order is strictly `SHARED_TEMP_CLEANUP_LOCK -> notificationIdAllocLock -> SQLite`. PDF processing in `PdfProcessingWorker.doWork()` never holds `SHARED_TEMP_CLEANUP_LOCK`.

---

## 4. Test Coverage & Verification Results

### 4.1 Executed & Passed (JVM Unit Tests — `Phase7CR3CleanupConcurrencyTest`)
Executed via `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease --console=plain`:
- **Gradle Exit Code:** `0` (`BUILD SUCCESSFUL`)
- **Total JVM Unit Tests:** `46` tests across `14` suites (`0` failures, `0` errors, `0` skipped), including 3 deterministic concurrency test methods in `Phase7CR3CleanupConcurrencyTest`:
  1. `scenarioA_cleanupStartsBeforeEnqueue_enqueueBlocksUntilCleanupCriticalSectionCompletes`: uses `CleanupTestHook` + `CountDownLatch` to pause cleanup inside `SHARED_TEMP_CLEANUP_LOCK` after checking Room and before deletion; verifies concurrent `insertJobIfAbsentUnderLock` blocks until cleanup releases the lock and then succeeds cleanly.
  2. `scenarioBC_enqueueAndTempOwnershipBeforeCleanup_preservesRequiredFiles`: verifies `beginInFlightJobRegistration`, `insertJobIfAbsentUnderLock`, and `registerProtectedSharedTempFile` protect `shared_cache/` and `cmp_in_*` across pre-insert, `QUEUED`, `COMPLETED` (while still explicitly owned), and eventual deletion after `unregisterProtectedSharedTempFile`.
  3. `scenarioDEFG_activeAndTerminalCleanup_concurrentSweeps_andIsolation`: verifies `RUNNING` protection, 4-thread overlapping concurrent cleanups, per-job `job_staging/` isolation, `downloadedPaths` preservation, and cleanup resumption after `COMPLETED`.

### 4.2 Compiled Only (Android Instrumentation)
- `:app:assembleDebugAndroidTest`: **Compiled & packaged cleanly**, including the new deterministic race test `cleanupAbandonedFiles_serializesWithInFlightRegistrationAndJobInsert` in `Phase7CR2ActiveTempProtectionInstrumentedTest.java`.
- **Connected execution:** Not run (no Android device or emulator attached in this environment).

### 4.3 Regression Status
- `P7C-01` (FileProvider roots & canonical containment), `P7C-02` (completed-output & downloaded-file preservation), `P7C-03` (split intermediate publication ordering), `P7C-05` (`tempOutputPath` consistency), and Phase 7B security boundaries remain intact.
- `.NET` DOCX/PPTX backend untouched.
