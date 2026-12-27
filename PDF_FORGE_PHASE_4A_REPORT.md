# PDF Forge — Phase 4A: Background Processing Architecture Report

**Task ID:** `PDF_FORGE_PHASE_4A_BACKGROUND_PROCESSING_ARCHITECTURE`  
**Phase:** Phase 4 — Persistent Background PDF Processing (Batch 4A: Architecture & Design)  
**Mode:** Read-Only Inspection & Architecture Design (No 4B–4F implementation started)  
**Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`  
**Application ID:** `com.harsh.pdfstudio` (`minSdk = 26`, `targetSdk = 36`, Java 11, XML + Material 3)

---

## 1. Initial Branch, HEAD, and Git Status

- **Current Branch:** `dev_phase4`
- **Full HEAD Commit Hash:** `0b2fd143398414406e98a08d49efde50dc47be99`
- **Working-Tree Status:** Clean (`git status -s` returned empty — no uncommitted modifications or untracked files).

---

## 2. Existing PDF Processing Architecture

All core PDF processing algorithms live in `com.harsh.pdfstudio.creation` (plus `useCase`/`renderer` for Merge), while execution orchestration currently lives inside individual `Activity` or `ViewModel` classes:

- **Engines (`app/src/main/java/com/harsh/pdfstudio/creation/`):**
  - `PDF_Merging.java`, plus `MergePdfUseCase.java` & `MergePdfRenderer.java`
  - `PDF_Compression.java`
  - `RotatingPDF.java`
  - `ReversingPDF.java`
  - `Spliting_PDF.java`
  - `ExtractPDF.java`
  - `GeneratePDF.java`
  - *(Additional Phase 3 utilities: `PageNumberAdder.java`, `PdfSecurityHelper.java`, `PdfWatermarkHelper.java`, `PdfEditorExporter.java`, `ImageConversion.java`)*
- **Shared Bounded Thread Pools (`AppExecutors.java`):**
  - Application-owned bounded `ThreadPoolExecutor` pools:
    - `DISK_IO`: core `2`, max `4`, queue `64`
    - `NETWORK_IO`: core `2`, max `4`, queue `32`
    - `CPU`: `max(2, min(4, availableProcessors))`, queue `32`
    - `OVERFLOW_EXECUTOR`: single daemon thread (`pdfstudio-overflow`)
  - Note: Most tool `Activity` classes currently bypass `AppExecutors` and instantiate their own `Executors.newSingleThreadExecutor()`.
- **Gradle Dependencies (`app/build.gradle.kts`):**
  - `androidx.work:work-runtime` is **not yet present** in `app/build.gradle.kts` or `gradle/libs.versions.toml`.
  - `androidx.room:room-runtime` (`2.8.5`) and `com.tom-roush:pdfbox-android:2.0.27.0` are already configured.

---

## 3. Existing Room Database Structure

- **Database Class:** `com.harsh.pdfstudio.data.local.PdfForgeDatabase`
  - `DATABASE_NAME = "pdf_forge_database"`
  - `version = 1`, `exportSchema = false`
  - Entities: `{RecentFileEntity.class}`
  - DAOs: `RecentFileDao recentFileDao()`
  - Provides `getInstance(Context)` singleton and `createInMemoryForTest(Context)` for isolated instrumentation testing.
- **Entity (`RecentFileEntity.java`):**
  - `tableName = "recent_files"`, indices on `pdfUri` (unique) and `createdAt`.
  - Fields: `id`, `pdfUri`, `pdfName`, `pdfSize`, `pdfDate`, `pdfPages`, `createdAt`.
- **Repository (`HistoryRepository.java`):**
  - Owns history persistence and async callbacks for `recent_files`.
- **Phase 4 Requirement:** `ProcessingJobEntity` must be a **separate** Room table (`processing_jobs`) with a proper `Migration(1, 2)` when upgrading `PdfForgeDatabase` to `version = 2` (never `fallbackToDestructiveMigration()`, so existing `recent_files` records remain intact).

---

## 4. Analysis of Each PDF Processing Operation

| Operation | Engine Class / Method | UI-Independent Engine? | Progress & Cancellation Support | Background Worker Suitability |
|---|---|---|---|---|
| **1. Merge** | `MergePdfUseCase.execute(...)` / `MergePdfRenderer.render(...)` / `PDF_Merging.mergePDFs(...)` | Yes (`Context`, `List<MergePdfItem>`, `MergePdfOptions`) | `MergePdfRenderer.ProgressCallback`; checks thread interruption in `PDF_Merging` | **High** — multi-file I/O benefits directly from background execution |
| **2. Compression** | `PDF_Compression.compressPdf(context, pdfList, outputName, mode)` | Yes for local modes (`NORMAL`, `LARGE`, `EXTREME`) | Checks `checkInterrupted()` (`Thread.currentThread().isInterrupted()`) | **High** — image recompression on large PDFs can take tens of seconds |
| **3. Rotation** | `RotatingPDF.rotatePDF(context, uri, degrees, callback)` | Yes | `ProgressCallback.onPageProcessed(done, total)` + `Thread.currentThread().isInterrupted()` | **High** — multi-page PDFBox save |
| **4. Reverse** | `ReversingPDF.reversePDF(context, uri, callback)` | Yes | `ProgressCallback.onPageProcessed(done, total)` | **High** — multi-page PDFBox reorder/save |
| **5. Split** | `Spliting_PDF.getSplitPDF(context, uri, fromPage, toPage)` | Yes | Checks `Thread.currentThread().isInterrupted()` | **Medium-High** — large page-range extraction |
| **6. PDF-to-Image** | `ExtractPDF.extractImages(context, uri, first, last, format, quality)` | Yes (uses `PdfRenderer` + bounded threads) | Uses internal worker threads; **caveat:** `ExtractPDF` still has `private static volatile PageExtract listener` | **High** — rendering many pages to PNG/JPEG is CPU/memory intensive; needs instance/callback parameter instead of static listener |
| **7. Image-to-PDF** | `GeneratePDF` | Yes (`Context`, image `Uri` list, `PageSizeOption`, `QualityOption`) | Page-by-page bitmap decoding/PDFBox append | **High** — multi-image decoding & PDF generation |

---

## 5. Identification of UI Lifecycle Dependencies

1. **`CompressPDF.java`:** Owns `ExecutorService`, `Handler`, `WebView`, and SignalR `HubConnection` directly in the `Activity`; calls `executor.shutdownNow()` in `onDestroy()`.
2. **`RotatePDF.java`:** Owns `Executors.newSingleThreadExecutor()` and `Handler`; cancels/shuts down in `onDestroy()`.
3. **`ReversePDF.java`:** Owns `Executors.newSingleThreadExecutor()` and `Handler`; shuts down in `onDestroy()`.
4. **`SplitPDF.java`:** Owns `ExecutorService executorService`; shuts down in `onDestroy()`.
5. **`ImgFromPDF.java`:** Owns `ExecutorService service`; shuts down in `onDestroy()`.
6. **`CreatePDF.java`:** Owns UI-bound execution lifecycle and progress overlay.
7. **`MergePdfActivity.java` / `MergePdfViewModel.java`:** `MergePdfViewModel` owns `ExecutorService` (`onCleared()`), which survives configuration changes (rotation) but **terminates** if the user finishes the Activity, swipes the app from Recents, or the OS kills the process.

**Impact:** Leaving any of these Activities, swiping from Recents, or process death currently kills the running `ExecutorService` and loses job state and temporary outputs.

---

## 6. WorkManager Compatibility Analysis

- **Dependency:** Add `androidx.work:work-runtime` (Java-compatible stable release, e.g., `2.9.1` or `2.10.0`) to `gradle/libs.versions.toml` and `app/build.gradle.kts`.
- **Worker Base Class:** Subclass `androidx.work.Worker` (Java) — `doWork()` executes synchronously on WorkManager's background executor and naturally integrates with:
  - `getInputData().getString(KEY_JOB_ID)` (compact `String` UUID only — **no** document bytes or large URI arrays in `WorkData`).
  - `setForegroundAsync(createForegroundInfo(...))` for user-visible progress notifications.
  - `setProgressAsync(...)` + Room `ProcessingJobDao` updates for live UI observation (`LiveData` / polling / Room invalidation).
  - `isStopped()` + `Thread.interrupt()` propagation for cooperative cancellation.
- **Custom Configuration:** Optionally configure `WorkManager` via `Configuration.Provider` on `Application` (or default initializer) using `AppExecutors.diskIO()` / bounded concurrency so PDFBox/PdfRenderer operations do not oversubscribe CPU/RAM.
- **Unique Work:** Enqueue via `WorkManager.enqueueUniqueWork("pdf_job_" + jobId, ExistingWorkPolicy.KEEP, request)` to prevent duplicate scheduling.

---

## 7. Foreground Execution Strategy

- **AndroidManifest.xml Additions (planned for 4B/4C):**
  - `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />` (runtime-requested on Android 13+ / API 33+).
  - `<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />`
  - `<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />` (Android 14+ / API 34+ requirement for `SystemForegroundService`).
  - Explicit service declaration merging `foregroundServiceType="dataSync"` onto `androidx.work.impl.foreground.SystemForegroundService` using `tools:node="merge"`.
- **Notification Channels:**
  - `pdf_processing_progress` (`IMPORTANCE_LOW` — silent, ongoing progress bar + `Cancel` action via `WorkManager.getInstance(context).createCancelPendingIntent(getId())`).
  - `pdf_processing_results` (`IMPORTANCE_DEFAULT` — completion / failure alerts with tap-to-open `PdfViewerActivity` or result screen).
- **Android 12–16 Compliance:**
  - Using `WorkManager`'s `setForegroundAsync(...)` delegates FGS lifecycle to `SystemForegroundService`, respecting Android 12+ background FGS launch restrictions (WorkManager promotes only while active or falls back to expedited/regular work if FGS start is disallowed).
  - `dataSync` is the appropriate FGS type for user-initiated local document transformation/export under `targetSdk = 36`.

---

## 8. Job Entity and State-Transition Design

### `ProcessingJobEntity` (`tableName = "processing_jobs"`)

| Column | Type | Purpose |
|---|---|---|
| `jobId` | `String` (`@PrimaryKey`, `@NonNull`) | Unique UUID identifier |
| `operationType` | `String` (`@NonNull`) | `MERGE`, `COMPRESS`, `ROTATE`, `REVERSE`, `SPLIT`, `EXTRACT_IMAGES`, `IMAGE_TO_PDF` |
| `inputReferencesJson` | `String` (`@NonNull`) | JSON array of persisted input URIs + display names |
| `optionsJson` | `String` | JSON-serialized operation parameters (degrees, page range, quality, etc.) |
| `outputReference` | `String` (nullable) | Final validated `FileProvider` / `MediaStore` URI |
| `tempOutputPath` | `String` (nullable) | Unique staging file path for atomic cleanup on failure/cancel |
| `status` | `String` (`@NonNull`) | `QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED` |
| `progress` | `int` | `0..100` percentage |
| `pagesDone` | `int` | Current page count processed |
| `totalPages` | `int` | Total pages in job |
| `createdAt` | `long` | Creation epoch ms |
| `startedAt` | `long` | Execution start epoch ms |
| `completedAt` | `long` | Completion/failure/cancel epoch ms |
| `errorCode` | `String` (nullable) | Machine-readable error (`ERR_REVOKED_URI`, `ERR_CORRUPT_PDF`, `ERR_OOM`, `ERR_STORAGE`, `ERR_CANCELLED`, etc.) |
| `errorMessage` | `String` (nullable) | Safe user-facing failure message |
| `workRequestId` | `String` (nullable) | Associated `WorkRequest.getId().toString()` |

### Allowed State Transitions

- `QUEUED` → `RUNNING` | `CANCELLED` | `FAILED`
- `RUNNING` → `COMPLETED` | `FAILED` | `CANCELLED` | `QUEUED` *(only on WorkManager retry before terminal state)*
- **Terminal states (`COMPLETED`, `FAILED`, `CANCELLED`):** Immutable — DAO conditional update queries (`WHERE jobId = :id AND status NOT IN ('COMPLETED','FAILED','CANCELLED')`) guarantee a completed/cancelled job can never revert to `RUNNING`.

---

## 9. SAF Permission Strategy

1. **At Pick Time:** All document pickers must use `SafUriPermissionHelper.addPersistableReadFlags(...)` / `ActivityResultContracts.OpenDocument` / `OpenMultipleDocuments` and immediately call `SafUriPermissionHelper.persistReadPermission(context, uri, flags)` **before** enqueuing a job.
2. **At Worker Start:** Before invoking PDFBox/PdfRenderer, the Worker validates every URI in `inputReferencesJson` via `SafUriPermissionHelper.isUriReadable(context, uri)`.
3. **Revoked / Missing URI Handling:** If any input URI is unreadable or revoked, fail fast with `Result.failure()`, `errorCode = "ERR_REVOKED_URI"`, clean up temp files, and post a clear failure notification (never retry endlessly on revoked permissions).

---

## 10. Cancellation and Retry Design

- **Cancellation:**
  - User taps **Cancel** in Notification (`createCancelPendingIntent`) or in UI (`WorkManager.cancelUniqueWork(...)`).
  - Worker checks `isStopped()` before/during page loops and propagates interruption to the active PDF engine thread.
  - `finally` block closes all `PDDocument`, `PdfRenderer`, `ParcelFileDescriptor`, and streams, deletes `tempOutputPath`, and marks `status = CANCELLED` if not already terminal.
- **Retry Policy:**
  - Transient I/O / OS-interrupted runs (where `getRunAttemptCount() < MAX_RETRIES`, e.g. `2`) return `Result.retry()` with `BackoffPolicy.EXPONENTIAL` (starting `15s`).
  - Deterministic failures (`ERR_REVOKED_URI`, `ERR_INVALID_INPUT`, `ERR_CORRUPT_PDF`, `ERR_ENCRYPTED_PDF`, `OutOfMemoryError` after retry limit) return `Result.failure()` immediately.
  - **Idempotency:** Each attempt writes to a fresh unique staging file (`"job_" + jobId + "_attempt_" + getRunAttemptCount() + ".pdf"`), validates the output (`PdfRenderer` / `PDDocument` page count > 0, file length > 0), and only promotes/publishes to final output + `HistoryRepository` once, inside a terminal state check.

---

## 11. Concurrency and Memory Considerations

- `PdfBox` (`MemoryUsageSetting.setupTempFileOnly()`) and `PdfRenderer` + `Bitmap` allocations are memory-heavy even with `largeHeap="true"`.
- Running multiple heavy PDF jobs concurrently risks `OutOfMemoryError`.
- **Policy:**
  - Enqueue heavy PDF jobs sequentially or with bounded concurrency (`1` active heavy PDF job at a time via a shared queue name `"pdf_heavy_processing_queue"` with `ExistingWorkPolicy.APPEND_OR_REPLACE`, or `WorkManager` custom executor with max `1–2` worker threads for PDF tasks).
  - Never spawn nested `ExecutorService`s inside a Worker when single-threaded page processing is sufficient; for `ExtractPDF`, pass an explicit bounded thread count (`1` or `2`) and per-request callback.
  - Always clean up `cacheDir` staging files on success, failure, and cancellation.

---

## 12. Proposed File-by-File Implementation Plan (For Batches 4B–4F)

- **Gradle & Manifest (4B / 4C):**
  - `gradle/libs.versions.toml` & `app/build.gradle.kts` — add `androidx.work:work-runtime`.
  - `app/src/main/AndroidManifest.xml` — add `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, and `SystemForegroundService` `dataSync` merge.
- **Room & Job Repository (4B):**
  - `data/local/entity/ProcessingJobEntity.java`
  - `data/local/dao/ProcessingJobDao.java`
  - `data/local/PdfForgeDatabase.java` (bump to `version = 2`, add `MIGRATION_1_2`)
  - `data/repository/ProcessingJobRepository.java`
- **Processing Manager, Notifications & Worker (4B / 4C / 4D):**
  - `processing/PdfProcessingManager.java` (entry point called by UI; creates Room job, enqueues `OneTimeWorkRequest`, observes status)
  - `processing/PdfNotificationHelper.java` (channels, progress/cancel, completion, failure notifications)
  - `processing/PdfProcessingWorker.java` (routes `operationType` to existing `creation/*` & `useCase/*` engines, validates output, publishes to `HistoryRepository`, cleans temp files)
- **Engine & UI Integration (4D / 4E):**
  - `creation/ExtractPDF.java` (add non-static per-call `PageExtract` overload)
  - `ui/MergePdfActivity.java`, `CompressPDF.java`, `RotatePDF.java`, `ReversePDF.java`, `SplitPDF.java`, `ImgFromPDF.java`, `CreatePDF.java` (submit jobs to `PdfProcessingManager`, observe Room `LiveData` while open, survive minimization/rotation/process death)
- **Tests (4F):**
  - Room `MIGRATION_1_2` & `ProcessingJobDao` instrumentation tests
  - `WorkManager` `TestListenableWorkerBuilder` / `WorkManagerTestInitHelper` tests for completion, cancellation, retry, revoked SAF URI, corrupt input, idempotency, and temp cleanup.

---

## 13. Migration Risks

1. **Room Schema Migration (`1 -> 2`):** Any mismatch in `ProcessingJobEntity` column nullability or indices causes runtime `IllegalStateException` on upgrade. Mitigate with a dedicated `MigrationTestHelper` test and `exportSchema = true` (or verified SQL schema).
2. **`ExtractPDF` Static Listener:** Concurrent or retried `ExtractPDF` runs sharing `private static volatile PageExtract listener` would cross-talk progress. Mitigate by adding an instance/parameterized callback overload before 4D integration.
3. **Non-Persistable Picker URIs:** Some third-party file managers return non-persistable `content://` URIs. If a job is queued for background/reboot recovery and the URI is non-persistable, the Worker must copy the input into app-private job staging storage (`filesDir/job_inputs/<jobId>/`) at enqueue time when `persistReadPermission(...)` returns `false`.

---

## 14. Testing Strategy

- **JVM Unit Tests:** State transition validation, job JSON serialization/deserialization, idempotency guards, error code mapping.
- **Instrumentation Tests (`androidTest`):**
  - Room `MIGRATION_1_2` preserving `recent_files` rows.
  - `ProcessingJobDao` state transition and terminal-state immutability tests.
  - `WorkManagerTestInitHelper` tests for `PdfProcessingWorker`: Merge, Compress, Rotate, Reverse, Split, Extract, Image-to-PDF, cancellation cleanup, retry backoff, corrupt PDF handling, and revoked SAF URI failure.
- **Manual / Emulator Verification:** App minimized, screen locked, Activity recreated, swipe from Recents, process kill (`adb shell am kill`), device reboot, and explicit notification cancellation.

---

## 15. Known Android Execution Limitations

1. **User Force-Stop (`Settings -> Force Stop`):** Android immediately cancels all `WorkManager` jobs, alarms, and pending intents until the user manually relaunches the app. Automatic continuation after force-stop is not possible on Android.
2. **OEM Battery Optimizations & Doze:** Aggressive manufacturer background killers (e.g., MIUI/ColorOS/OneUI restricted battery mode) can defer or kill background work when the user denies unrestricted/optimized battery allowance.
3. **Android 14–16 `dataSync` FGS Quotas:** `FOREGROUND_SERVICE_DATA_SYNC` has a rolling 6-hour-in-24-hour execution quota on Android 15+; PDF jobs must stop foreground immediately upon completion/failure/cancellation so quota is never wasted.
4. **Android 13+ Denied `POST_NOTIFICATIONS`:** If the user denies notification permission, `WorkManager` still executes the job, but the ongoing progress and completion notifications will not be visible to the user.

---

**Compliance Confirmation:** No existing production, test, manifest, or Gradle files were modified, and no Git operations altered the repository. Ready for ChatGPT review before starting **Phase 4B**.
