# PDF Forge — Phase 3 Initial Performance & Memory Audit Report

- **Task ID:** `PDF_FORGE_PHASE_3_INITIAL_PERFORMANCE_AUDIT`
- **Phase:** Phase 3 — Performance & Memory Optimization
- **Audit Mode:** Strictly read-only (no production code, tests, Gradle files, resources, or configs modified)
- **Date:** 2026-12-16

---

## 1. Bridge Reconnection Status

- **Previous context recovered:** Yes (Phase 2 closure `PASS_WITH_LIMITATIONS`, `18/18` JVM unit tests, `131/131` instrumented tests across 24 classes).
- **Handoff workflow re-established:** Yes (read-only audit -> report to ChatGPT -> await next authoritative batch prompt).
- **Direct ChatGPT communication:** Verified active via the `browser` subagent connected to **"PDF Formatter Phase 10 (11)"** (`https://chatgpt.com/c/6b219b13-4c78-83ec-9278-04c59fac8748`).

---

## 2. Repository & Phase 2 Baseline Verification

- **Repository Path:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
- **Current Branch:** `dev_phase3`
- **Full HEAD Commit:** `a3746ca4b0debae7ac83d38e238f38e22160eb35` (`feat(pdf-forge): complete Phase 2 core stabilization`)
- **Working-Tree Status:** Clean (`git status --short` empty before audit).
- **Phase 2 Baseline Confirmed:** Preserved in commit `a3746ca`.

---

## 3. Inspected Files & Subsystems (Areas A–I)

- **A. Startup & Navigation:** `SplashActivity.java`, `MainActivity.java`, `MainPagerAdapter.java`, `HomeFragment.java`.
- **B. PDF Rendering & Viewing:** `PdfViewerActivity.java`, `GetFirstPage.java`.
- **C. Thumbnail Generation & Caching:** `HistoryAdapter.java`, `PdfThumbnailAdapter.java`, `ExtractPdfPagesAdapter.java`, `Split_PDF_Adap_1.java`, `EditPDF_adap.java`.
- **D. Image Extraction:** `ImgFromPDF.java`, `ExtractPDF.java`.
- **E. PDF Creation & Editing:** `GeneratePDF.java`, `PDF_Merging.java`, `ReversingPDF.java`, `RotatingPDF.java`, `Spliting_PDF.java`, `Edit_Pdf_Edit_Page.java`, `PdfEditorExporter.java`, `ExtractRenderer.java`, `MergePdfRenderer.java`.
- **F. Compression & Office Conversion:** `PDF_Compression.java`, `CompressPDF.java`, `OfficeConversionClient.java`, `OfficeApiConfig.java`.
- **G. Room Database & Async:** `HistoryRepository.java`, `PdfForgeDatabase.java`, `RecentFileDao.java`, `RecentFileEntity.java`.
- **H–I. Memory & Executors:** Process-wide scan of `Executors.*`, `new Thread(...)`, `LruCache`, `MemoryUsageSetting`, `Bitmap.createBitmap`, `BitmapFactory.decodeStream`.

---

## 4. Confirmed Performance & Memory Issues (Evidence-Backed)

1. **P0/P1 — Hardcoded 3.4s Cold-Launch Splash Delay (`SplashActivity.java:16, 33-39`):**
   - `SplashActivity` posts a fixed `NAV_DELAY_MS = 3400` ms delay before launching `MainActivity`. Combined with `2,216–2,482 ms` cold-start time to `SplashActivity`, users wait **~5.6–5.9 seconds** before `MainActivity` appears.
2. **P1 — Eager Offscreen Fragment & View Inflation (`MainActivity.java:86` + `dumpsys meminfo`):**
   - `viewPager_nav_bottom.setOffscreenPageLimit(3)` eagerly instantiates all 4 tab fragments (`Home`, `Tools`, `History`, `Settings`) at startup, inflating **`574` Views** and consuming **`109,438 KB` (~106.9 MB) TOTAL PSS** (`253,804 KB` RSS) at idle.
3. **P1 — Heavy Heap Reservation in PDF Editor (`Edit_Pdf_Edit_Page.java:241-243, 310-319`):**
   - `Edit_Pdf_Edit_Page` allocates **two** separate `LruCache<Long, Bitmap>` instances (`cachedBitmap` and `modifiedBitmaps`), each sized at `maxMemory / 8` = **25% of total JVM heap** in one Fragment, alongside two additional `LruCache`s in `EditPDF_adap.java:48-49`.
4. **P1 — Unbounded Simultaneous File Descriptors in `PDF_Merging` (`PDF_Merging.java:40-70`):**
   - `mergePDFs(...)` opens an `InputStream` for every selected PDF upfront, stores all streams open in `ArrayList<InputStream>` during `mergeDocuments(...)`, and then re-opens the output PDF via `Page_Count.getPdfPageCount(...)` to count pages.
5. **P1 — Over-Fetching 200 Room Rows & Bypassing Thumbnail Cache on Home (`HomeFragment.java:456-462, 516-535, 678`):**
   - `HomeFragment.onResume()` queries `HistoryRepository.getRecentFiles(...)` (loading up to 200 Room rows via `getAllNewestFirst()`) on every resume even though `HomeFragment` renders at most `Math.min(2, files.size())` items, and renders its 2 thumbnails via its own `executors` without reusing `HistoryAdapter.THUMBNAIL_CACHE`.

---

## 5. Unverified Optimization Hypotheses

1. **H1 — Thread-Pool Proliferation (25+ independent `ExecutorService` instances):**
   - Observed `Executors.newSingleThreadExecutor()` / `newFixedThreadPool(2)` across 25+ classes plus `OfficeConversionClient.WORKER` (`newCachedThreadPool()`). **Impact not yet profiled** under multi-screen navigation.
2. **H2 — `PdfViewerActivity` Duplicate `PDDocument.load` on Rotate (`PdfViewerActivity.java:844`):**
   - Loads the entire document via `PDFBox` while `AndroidPdfViewer` (Pdfium) holds its own file handle; latency on 100+ page PDFs is **not yet measured**.
3. **H3 — `PDF_Compression` Image Re-Encoding Overhead (`PDF_Compression.java:43-47`):**
   - Re-compresses XObject images sequentially; memory/time on large image-heavy PDFs is **not yet measured**.

---

## 6. Measured Performance Baseline

- **Device:** `Pixel_6_API_36(AVD) - 16` (`sdk_gphone64_x86_64`, API 36)
- **Build Variant:** `debug` (`app-debug.apk`)

| Area | Measurement | Method |
| --- | --- | --- |
| Cold Start (`SplashActivity`) | `TotalTime: 2216 ms` (Run 1), `2482 ms` (Run 2); `+ 3400 ms` `NAV_DELAY_MS` = **~5.6–5.9s** to `MainActivity` | `adb shell am start -W -n com.harsh.pdfstudio/.ui.SplashActivity` (2 runs) |
| Cold/Warm Start (`MainActivity` direct) | **NOT MEASURED** (`SecurityException`: `MainActivity` has `exported="false"`) | `adb shell am start -W` |
| Idle Memory (`MainActivity`) | `TOTAL PSS: 109,438 KB`, `TOTAL RSS: 253,804 KB`, `Java Heap: 20,584 KB` PSS (`52,084 KB` RSS), `Native Heap: 26,308 KB` PSS, `Views: 574` | `adb shell dumpsys meminfo com.harsh.pdfstudio` (after `SplashActivity` transition) |
| Thumbnails (`HistoryAdapter` 300px) | `0.167 s` for cache/dedup/shutdown test | Instrumented test XML (`HistoryThumbnailCachingInstrumentedTest`) |
| Image Extraction (12p, `0.5f` scale) | `0.092 s` total (`~7.7 ms/page`) | Instrumented test XML (`ImgFromPDFInstrumentedTest`) |
| Room DAO (205 inserts + trim) | `1.145 s` total | Instrumented test XML (`RecentFileDaoInstrumentedTest`) |
| Viewer / Merge / Split / Compression / Scroll FPS | **NOT MEASURED** | Requires dedicated Phase 3 microbenchmarks & Macrobenchmark / `gfxinfo` |

---

## 7. Measurement Limitations

- x86_64 emulator timings differ from physical ARM64 devices (especially Pdfium native rendering and thermal throttling).
- `debug` build lacks R8 optimization (`release` uses R8 `isMinifyEnabled = true`, `isShrinkResources = true`).
- `OfficeApiConfig.Mode.MOCK` prevents real network/transfer benchmarking for DOCX/PPTX conversion.
- Direct `am start -W` on `MainActivity` is blocked by `exported="false"`.

---

## 8. Existing Test Coverage & Missing Benchmarks

- **Existing Phase 2 Baseline:** `18/18` JVM unit tests (5 classes) + `131/131` instrumented tests (24 classes) covering Room DAO/migration/isolation, thumbnails, SAF, Extract Images, navigation, viewer, compression, and editor lifecycle.
- **Missing Phase 3 Coverage:**
  - Startup / `ViewPager2` inflation benchmark (`Macrobenchmark` or `MainActivity` view/memory assertions).
  - Large-PDF (100+ page) memory/time regression tests for `PDF_Merging`, `ReversingPDF`, `RotatingPDF`, `Spliting_PDF`, and `Edit_Pdf_Edit_Page`.
  - `HomeFragment` Room query count & `HistoryAdapter` shared cache-hit test.

---

## 9. Prioritized Phase 3 Implementation Roadmap

### 1. `PDF_FORGE_BATCH_3A_STARTUP_AND_HOME_OPTIMIZATION` (**P1**)
- **Affected Files:** `SplashActivity.java`, `MainActivity.java`, `HomeFragment.java`, `RecentFileDao.java`, `HistoryRepository.java`, `HistoryAdapter.java`.
- **Issue & Evidence:** `NAV_DELAY_MS = 3400` ms + `setOffscreenPageLimit(3)` (`574` Views, `109.4 MB` PSS) + `HomeFragment` loading 200 Room rows on every `onResume()` and bypassing `HistoryAdapter.THUMBNAIL_CACHE`.
- **Expected Benefit:** ~2.5–3.0s faster cold-start to `MainActivity`, lower startup View count/PSS, eliminated redundant 200-row Room queries on Home.
- **Regression Risk:** Low–Medium (must preserve `BottomNavigationView` tab switching and `HomeFragment` recent-2 display).
- **Approach:** Reduce/make splash transition non-blocking; use `setOffscreenPageLimit(1)` (or lazy tab creation); add `getRecentFilesLimit(int limit)` in `RecentFileDao`/`HistoryRepository` for `HomeFragment`; reuse `HistoryAdapter`'s `THUMBNAIL_CACHE` or shared helper.
- **Required Tests:** Update/run `MainActivityNavigationInstrumentedTest`, `RecentFileDaoInstrumentedTest`, `HistoryThumbnailCachingInstrumentedTest`, plus new startup/Home-query test.
- **Before/After Measurement:** `am start -W`, `dumpsys meminfo`, `Views` count, and Room query row count.

### 2. `PDF_FORGE_BATCH_3B_EDITOR_BITMAP_CACHE_BUDGETING` (**P1**)
- **Affected Files:** `Edit_Pdf_Edit_Page.java`, `EditPDF_adap.java`.
- **Issue & Evidence:** Dual `maxMemory / 8` caches in `Edit_Pdf_Edit_Page` (25% heap) + dual caches in `EditPDF_adap`.
- **Expected Benefit:** Lower peak Java/Native bitmap heap in Edit PDF on large multi-page documents; reduced OOM risk.
- **Regression Risk:** Medium (must preserve Undo/Redo and modified-page preview fidelity).
- **Approach:** Budget caches proportionally as a combined pool, evict/recycle safely when inactive, and downsample preview thumbnails where full resolution isn't needed.
- **Required Tests:** `Batch2H1`–`Batch2H4B4` & `PdfEditorUiVerificationInstrumentedTest` + new multi-page memory-bound test.
- **Before/After Measurement:** Peak `dumpsys meminfo` Java/Native heap during multi-page edit + undo/redo.

### 3. `PDF_FORGE_BATCH_3C_MERGE_STREAM_AND_EXECUTOR_POOLING` (**P1/P2**)
- **Affected Files:** `PDF_Merging.java`, shared `AppExecutors` (optional) or bounded pools in adapters/fragments.
- **Issue & Evidence:** `PDF_Merging` holds all `InputStream`s open simultaneously and re-parses output via `Page_Count`; 25+ ad-hoc executors exist.
- **Expected Benefit:** Lower FD peak on large merges, faster post-merge metadata, reduced idle thread count.
- **Regression Risk:** Low–Medium.
- **Approach:** Stream/copy or close source streams incrementally if supported by `PDFMergerUtility` / temp files, and count pages from `PDDocument` or `PdfRenderer` once without duplicate open; consolidate idle single-thread pools where safe.
- **Required Tests:** Multi-file merge instrumented test + `Batch2H4B2`.
- **Before/After Measurement:** Open FD count, merge duration, and thread count (`dumpsys` / `/proc/self/fd`).

### 4. `PDF_FORGE_BATCH_3D_COMPRESSION_AND_VIEWER_BENCHMARKS` (**P2/P3**)
- **Affected Files:** `PDF_Compression.java`, `PdfViewerActivity.java`, `ExtractPDF.java`.
- **Issue & Evidence:** Hypotheses H2/H3 require baseline benchmarks on 50–100+ page and image-heavy PDFs before changing code.
- **Expected Benefit:** Data-driven optimization of compression memory/speed and viewer rotate/render latency.
- **Regression Risk:** Low (benchmark-first).
- **Required Tests:** `CompressionMemorySafetyInstrumentedTest`, `PdfViewerInstrumentedTest`, `ImgFromPDFInstrumentedTest`.

---

## 10. Files Changed & Recommended First Batch

- **Files Changed:** `PDF_FORGE_PHASE_3_INITIAL_PERFORMANCE_AUDIT_REPORT.md` only.
- **Recommended First Implementation Batch:** **`PDF_FORGE_BATCH_3A_STARTUP_AND_HOME_OPTIMIZATION`** (highest user-visible latency and startup memory win with low regression risk).
