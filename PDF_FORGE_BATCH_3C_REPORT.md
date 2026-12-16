# PDF Forge — Batch 3C Report (Merge Stream & Executor Pooling)

- **Task ID:** `PDF_FORGE_BATCH_3C_MERGE_STREAM_AND_EXECUTOR_POOLING`
- **Phase:** Phase 3 — Performance & Memory Optimization
- **Branch:** `dev_phase3`
- **HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35`
- **Verdict:** **`PASS_WITH_LIMITATIONS`**

---

## 1. Repository & Working-Tree Status

Preserved all Batch 3A and Batch 3B changes. Batch 3C added/modified:
- **Created:**
  - `app/src/main/java/com/harsh/pdfstudio/utils/AppExecutors.java`
  - `app/src/test/java/com/harsh/pdfstudio/AppExecutorsTest.java` (3 JVM tests)
  - `app/src/androidTest/java/com/harsh/pdfstudio/Batch3CMergeAndExecutorsInstrumentedTest.java` (4 instrumented tests)
  - `PDF_FORGE_BATCH_3C_REPORT.md`
- **Modified:**
  - `app/src/main/java/com/harsh/pdfstudio/utils/EditorBitmapCacheBudget.java` (Batch 3B ceiling KB rounding fix)
  - `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Merging.java`
  - `app/src/main/java/com/harsh/pdfstudio/utils/OfficeConversionClient.java`
  - `app/src/main/java/com/harsh/pdfstudio/managers/FontManager.java`
  - `app/src/main/java/com/harsh/pdfstudio/fragments/HomeFragment.java`

---

## 2. Batch 3B Prerequisite Audit Findings

- Verified `EditorBitmapCacheBudget` partition arithmetic (`editorOriginalKb + editorModifiedKb + adapterThumbnailKb + adapterModifiedLegacyKb == aggregateBudgetKb`) and `EditPDF_adap.shutdown()` (`evictAll()`).
- **Minimal fix applied:** `EditorBitmapCacheBudget.bitmapSizeKb` previously used floor division `allocationByteCount / 1024`; updated to ceiling division `(allocationByteCount + 1023) / 1024` so byte accounting never under-reports cache usage.

---

## 3. Merge Stream Lifecycle Audit & Changes (`PDF_Merging.java`)

- **PDFBox 2.0 Constraint:** `PDFMergerUtility.addSource(InputStream)` requires source `InputStream`s to remain open until `mergeDocuments(MemoryUsageSetting.setupTempFileOnly())` completes.
- **Confirmed Issues Fixed:**
  1. `FileOutputStream` was not in a `try-with-resources` block, and partial `outputFile` was not deleted on failure or cancellation.
  2. `inputStreams` remained open through `Page_Count.getPdfPageCount(context, outputUri)` (which also re-opened the output via `FileProvider` + `ContentResolver`).
- **Implementation:**
  - Wrapped `FileOutputStream` in `try-with-resources`, closed all `inputStreams` immediately after `mergeDocuments(...)` completes, added `Thread.currentThread().isInterrupted()` checks, deleted partial `outputFile` on failure/cancellation in `finally`, and counted pages directly on `outputFile` via `ParcelFileDescriptor.open(..., MODE_READ_ONLY)` + `PdfRenderer` (`countPagesDirect`).

---

## 4. Executor Inventory, Ownership & Architecture (`AppExecutors.java`)

- **Inventory:** 32 active `Executors.new*` sites in production (`26` `newSingleThreadExecutor()`, `4` `newFixedThreadPool(...)`, `1` unbounded `newCachedThreadPool()` in `OfficeConversionClient.WORKER`, plus per-call `ExtractPDF`/`ImageConversion` pools).
- **Thread-Pool Architecture:**
  - `AppExecutors.diskIo()`: `ThreadPoolExecutor(core=2, max=4, keepAlive=30s, ArrayBlockingQueue(64), CallerRunsPolicy)`, `allowCoreThreadTimeOut(true)`, named `pdfstudio-disk-*`.
  - `AppExecutors.networkIo()`: `ThreadPoolExecutor(core=2, max=4, keepAlive=30s, ArrayBlockingQueue(32), CallerRunsPolicy)`, `allowCoreThreadTimeOut(true)`, named `pdfstudio-net-*`.
  - `AppExecutors.cpu()`: `ThreadPoolExecutor(core=max(2,min(4,cores)), max=core, keepAlive=30s, ArrayBlockingQueue(32), CallerRunsPolicy)`, named `pdfstudio-cpu-*`.
- **Migrated Callers:**
  - `OfficeConversionClient.WORKER` (`newCachedThreadPool()` -> `AppExecutors.networkIo()`, eliminating unbounded thread creation).
  - `FontManager.DOWNLOAD_EXECUTOR` (`newFixedThreadPool(2)` -> `AppExecutors.networkIo()`).
  - `HomeFragment.executors` (`newSingleThreadExecutor()` -> `AppExecutors.diskIo()`, without calling `shutdownNow()` on the shared pool in `onDestroy()`).
- **Intentionally Retained Serial/Cancellable Executors:** `HistoryRepository` (serial Room migration ordering) and per-operation `shutdownNow()` cancellation pools in `ImgFromPDF`, `CompressPDF`, `ReversePDF`, `RotatePDF`, `SplitPDF`, `Edit_Pdf_Edit_Page`, etc.

---

## 5. Measurements & Full Verification Results

- **Device / Variant:** `Pixel_6_API_36(AVD) - 16` (`sdk_gphone64_x86_64`, API 36, `debug`).
- **Observed Merge & Executor Metrics:**
  - `PDF_Merging` 3-PDF (6 pages) merge + `PdfRenderer` verification test: `0.276 s` total test time, `0` leaked FDs (`fdAfter <= fdBefore + 2`).
  - `AppExecutors` burst test: `16` concurrent tasks on a 2-thread bounded pool -> `largestPoolSize <= 2`, `active <= 2`; saturated queue (`1` active + `1` queued + `AbortPolicy`) rejects deterministically.
  - Peak PSS/RSS during 50+ file merge & real network latency under `OfficeApiConfig.Mode.MOCK`: `NOT MEASURED`.
- **Build & Full Test Suite:**
  `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest connectedDebugAndroidTest --console=plain` — **BUILD SUCCESSFUL**
  - `testDebugUnitTest`: **23 / 23 PASSED** (`20` baseline + `3` new in `AppExecutorsTest`, `0` failed, `0` skipped)
  - `connectedDebugAndroidTest`: **144 / 144 PASSED** across **27 classes** (`140` baseline + `4` new in `Batch3CMergeAndExecutorsInstrumentedTest`, **`0` failed, `0` skipped, `0` errors**).

---

## 6. Next Recommendation

- Ready for **`PDF_FORGE_BATCH_3D_COMPRESSION_AND_VIEWER_BENCHMARKS`**.
