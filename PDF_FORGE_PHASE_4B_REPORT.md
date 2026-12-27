# PDF Forge — Phase 4B: Persistent Job Infrastructure Report

**Task ID:** `PDF_FORGE_PHASE_4B_PERSISTENT_JOB_INFRASTRUCTURE`  
**Parent Phase:** `PDF_FORGE_PHASE_4_BACKGROUND_PROCESSING`  
**Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`  
**Application ID:** `com.harsh.pdfstudio`

---

## 1. Branch, HEAD, and Git Status

- **Branch:** `dev_phase4`
- **HEAD Commit Hash:** `0b2fd143398414406e98a08d49efde50dc47be99`
- **Working-Tree Status (`git status -s`):**
  - Modified: `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/src/main/java/com/harsh/pdfstudio/data/local/PdfForgeDatabase.java`
  - Untracked: `PDF_FORGE_PHASE_4A_REPORT.md` (Phase 4A), `ProcessingJobEntity.java`, `ProcessingJobDao.java`, `ProcessingJobRepository.java`, `processing/*` (6 classes), `ProcessingJobContractTest.java`, `ProcessingJobDaoAndMigrationInstrumentedTest.java`, `PdfProcessingWorkerInstrumentedTest.java`.

---

## 2. Files Modified and Added

### Modified
- `gradle/libs.versions.toml` — added `work = "2.10.0"`, `androidx-work-runtime`, `androidx-work-testing`, `androidx-room-testing`.
- `app/build.gradle.kts` — added `implementation(libs.androidx.work.runtime)` and `androidTestImplementation` for `androidx.room.testing` & `androidx.work.testing`.
- `app/src/main/java/com/harsh/pdfstudio/data/local/PdfForgeDatabase.java` — bumped DB version `1 -> 2`, registered `ProcessingJobEntity`, added `processingJobDao()`, and added explicit `MIGRATION_1_2`.

### Added
- `app/src/main/java/com/harsh/pdfstudio/data/local/entity/ProcessingJobEntity.java`
- `app/src/main/java/com/harsh/pdfstudio/data/local/dao/ProcessingJobDao.java`
- `app/src/main/java/com/harsh/pdfstudio/data/repository/ProcessingJobRepository.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingContract.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/JobInputReference.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/JobOutputContract.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingEngine.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingWorker.java`
- `app/src/main/java/com/harsh/pdfstudio/processing/PdfProcessingManager.java`
- `app/src/test/java/com/harsh/pdfstudio/processing/ProcessingJobContractTest.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/data/ProcessingJobDaoAndMigrationInstrumentedTest.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/processing/PdfProcessingWorkerInstrumentedTest.java`

---

## 3. WorkManager Version and Compatibility Evidence

- **Selected Version:** `androidx.work:work-runtime:2.10.0` (+ `work-testing:2.10.0` for `androidTest`).
- **Compatibility:** Supports `minSdk = 26`, compiles cleanly against `compileSdk = 36` / `AGP 9.0.0` / `Java 11`, and uses pure Java `Worker` without Kotlin or Compose.
- **Data Payload Discipline:** Only `KEY_JOB_ID` (`String` UUID) is passed in WorkManager `Data`; all input URIs, display names, and options are persisted in Room (`processing_jobs`).

---

## 4. Room Migration Design

- Upgraded `PdfForgeDatabase` from `version = 1` to `version = 2` with `MIGRATION_1_2` (`addMigrations(MIGRATION_1_2)` on both production `getInstance` and `createInMemoryForTest`).
- `MIGRATION_1_2` executes `CREATE TABLE IF NOT EXISTS processing_jobs (...)` and creates indices `index_processing_jobs_status`, `index_processing_jobs_createdAt`, and `index_processing_jobs_operationType`.
- `recent_files` is completely untouched and no destructive migration is configured.

---

## 5. Job Entity and State Transitions

- **States:** `QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED`.
- **SQL-Enforced Terminal Immutability (`ProcessingJobDao`):**
  - `markRunningIfEligible`: updates only `WHERE status IN ('QUEUED', 'RUNNING')`.
  - `updateProgress`: updates only `WHERE status = 'RUNNING'`.
  - `markCompleted`, `markFailed`, `markCancelled`: update only `WHERE status IN ('QUEUED', 'RUNNING')`.
  - Once in `COMPLETED`, `FAILED`, or `CANCELLED`, no subsequent worker or retry can transition the row back to `RUNNING` or overwrite `outputReference`.

---

## 6. Worker Lifecycle (`PdfProcessingWorker`)

1. Reads `KEY_JOB_ID`; fails cleanly on missing ID or missing Room record.
2. Checks `job.isTerminal()`; exits idempotently without re-execution or duplicate output.
3. Validates all `JobInputReference` entries via `JobInputReference.validateAllReadable(...)` (failing fast on `ERR_REVOKED_URI` / `ERR_INVALID_INPUT`).
4. Transitions `QUEUED -> RUNNING` via `markRunningIfEligibleSync(...)`.
5. Creates an attempt-specific staging file (`JobOutputContract.createAttemptStagingFile`) and delegates to `PdfProcessingEngine.Registry.resolve(operationType)`.
6. Reports progress to both Room (`updateProgressSync`) and WorkManager (`setProgressAsync`).
7. On success, marks `COMPLETED` and cleans up staging; on permanent failure or `OutOfMemoryError`, marks `FAILED` and cleans up staging.

---

## 7. Unique Scheduling and Concurrency Implementation

- **Global Heavy-Job Queue:** `PdfProcessingManager.enqueueHeavyJobWithId(...)` schedules work using:
  `workManager.beginUniqueWork(HEAVY_QUEUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request).enqueue()`
  - Guarantees **at most 1 heavy PDF job executes at a time** regardless of independent `jobId`s.
  - Using `APPEND_OR_REPLACE` (rather than `APPEND`) ensures that a failed or cancelled earlier job does **not** permanently block subsequent queued jobs.
- **Deduplication:** `enqueueHeavyJobWithId` checks `repository.getByIdSync(jobId)` + `insertSync` (`OnConflictStrategy.IGNORE`), ignoring duplicate scheduling of the same `jobId`.
- **Lightweight Queue:** `enqueueLightweightJobWithId` uses `enqueueUniqueWork("pdf_light_" + jobId, ExistingWorkPolicy.KEEP, request)` so lightweight tasks do not contend with the heavy queue.

---

## 8. Cancellation and Retry Semantics

- **User Cancellation:** `PdfProcessingManager.cancelJob(jobId)` marks `status = CANCELLED` in Room, calls `workManager.cancelAllWorkByTag("job:" + jobId)`, and cleans up staging. In `PdfProcessingWorker.onStopped()`, the active execution thread is interrupted.
- **Distinction on Stop:** `handleStop(...)` re-reads Room status:
  - If `CANCELLED` -> cleans up staging and returns `Result.failure(ERR_CANCELLED)`.
  - If still `QUEUED`/`RUNNING` (transient OS/WorkManager stop or process preemption) -> deletes incomplete attempt file, resets `RUNNING -> QUEUED` (`markQueuedForRetrySync`), and returns `Result.retry()` with `BackoffPolicy.EXPONENTIAL` (`15s`).
- **Transient vs Permanent Errors:** `IOException` retries up to `MAX_TRANSIENT_RETRIES` (`2`); `PermanentProcessingException` (`ERR_CORRUPT_PDF`, `ERR_REVOKED_URI`, etc.) and `OutOfMemoryError` fail immediately without retry.

---

## 9. SAF Input-Reference Strategy

- `JobInputReference` records `uriString`, `displayName`, `persistedSafPermission`, and optional `stagedFilePath`.
- Supports persisted SAF permissions (`SafUriPermissionHelper.isUriReadable`) as well as `JobInputReference.stageInputCopy(...)` (`filesDir/job_inputs/<jobId>/input_<n>.bin`) for non-persistable picker URIs (designed for `AppExecutors.diskIo()`, never UI thread).
- Revoked SAF permissions are detected before execution and fail fast with `ERR_REVOKED_URI`.

---

## 10. Output Recovery Contract

- Each attempt writes to a unique staging path (`cacheDir/job_staging/<jobId>/attempt_<n>_<ts>.pdf`).
- Only validated non-empty outputs are promoted to `filesDir/job_outputs/<jobId>/` via `JobOutputContract.promoteStagingToFinal(...)`.
- Because filesystem operations and Room commits are not jointly atomic, `JobOutputContract.reconcileInterruptedPublication(...)` checks if the expected final file already exists and is valid after a crash between publication and Room commit, marking the job `COMPLETED` idempotently and cleaning staging.

---

## 11. Foreground Execution Compatibility

- `PdfProcessingWorker` uses WorkManager `Worker`, ready for `setForegroundAsync(ForegroundInfo)` in Phase 4C without architectural changes.
- Target SDK 36 considerations documented for Phase 4C:
  - **Android 13+ (API 33+):** `POST_NOTIFICATIONS` runtime permission.
  - **Android 14+ (API 34+):** `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_DATA_SYNC` on `SystemForegroundService` (`dataSync` is the appropriate type for user-initiated local document transforms).
  - **Android 15+:** 6-hour rolling 24h `dataSync` FGS quota — workers must end foreground state immediately upon completion/failure/cancellation.
  - **Android 16:** JobScheduler execution quota limits apply to long-running WorkManager jobs; WorkManager does not guarantee uninterrupted execution under OS/OEM battery restrictions.

---

## 12. Exact Tests and Results

### Executed Commands
- `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:compileDebugAndroidTestJavaWithJavac --console=plain` — **PASSED** (`BUILD SUCCESSFUL`).

### JVM Unit Tests (`:app:testDebugUnitTest`) — **31 / 31 Passed, 0 Failed, 0 Skipped**
- `ProcessingJobContractTest`: **3 / 3 passed** (terminal status immutability, `JobInputReference` JSON round-trip, malformed JSON handling).
- Existing JVM suites: **28 / 28 passed** (`AppExecutorsTest`: 4, `EditorBitmapCacheBudgetTest`: 2, `ExampleUnitTest`: 1, `GeneratePdfLayoutTest`: 6, `OfficeConversionValidatorTest`: 5, `OfficePreviewExtractorTest`: 6, `Prod3AMockEntitlementTest`: 3, `RotatingPdfAngleTest`: 1).

### Instrumentation Tests (`androidTest`) — **Compiled (`compileDebugAndroidTestJavaWithJavac` PASSED), NOT EXECUTED**
- `adb devices` showed no connected device or running emulator, so instrumentation tests could not be executed in this environment.
- Compiled and ready to run on device/emulator:
  - `ProcessingJobDaoAndMigrationInstrumentedTest` (3 tests: insert/read/update/transitions, terminal-state immutability, `MIGRATION_1_2` preserving `recent_files`).
  - `PdfProcessingWorkerInstrumentedTest` (7 tests: missing ID/record, completion + progress + staging cleanup, duplicate scheduling, revoked SAF URI, transient retry + permanent failure, explicit cancellation vs recoverable stop, shared heavy-job queue ordering + failure non-blocking, interrupted publication recovery).

---

## 13. Existing Regression-Suite Results

- All **28 / 28** pre-existing JVM unit tests passed after Phase 4B changes.
- All existing `androidTest` sources compiled cleanly alongside the new tests.

---

## 14. Known Limitations

1. **Instrumentation tests not executed:** No Android emulator/device was attached (`adb devices` empty), so `ProcessingJobDaoAndMigrationInstrumentedTest` and `PdfProcessingWorkerInstrumentedTest` were verified via compilation only.
2. **Engine Registry is test-only in 4B:** `PdfProcessingEngine.Registry.resolve(...)` returns `null` in production until Phase 4D registers the 7 PDF operation adapters.
3. **Foreground notifications & manifest FGS permissions deferred to 4C.**

---

## 15. Scope Confirmation

Confirmed:
- No existing PDF processing algorithms (`PDF_Merging`, `PDF_Compression`, `RotatingPDF`, `ReversingPDF`, `Spliting_PDF`, `ExtractPDF`, `GeneratePDF`, etc.) were modified.
- No `.NET` DOCX/PPTX backend files, Play Billing, or UI Activities/Fragments were modified.
- No Git staging, commits, or pushes were performed.

Ready for ChatGPT review before starting **Phase 4C**.
