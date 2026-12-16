# PDF Forge — Batch 3B Report (Editor Bitmap Cache Budgeting)

- **Task ID:** `PDF_FORGE_BATCH_3B_EDITOR_BITMAP_CACHE_BUDGETING`
- **Phase:** Phase 3 — Performance & Memory Optimization
- **Branch:** `dev_phase3`
- **HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35`
- **Verdict:** **`PASS_WITH_LIMITATIONS`**

---

## 1. Repository & Working-Tree Status

Preserved all Batch 3A changes and repository baseline. Batch 3B added/modified only:
- **Created:**
  - `app/src/main/java/com/harsh/pdfstudio/utils/EditorBitmapCacheBudget.java`
  - `app/src/test/java/com/harsh/pdfstudio/EditorBitmapCacheBudgetTest.java` (2 JVM tests)
  - `app/src/androidTest/java/com/harsh/pdfstudio/EditorBitmapCacheBudgetInstrumentedTest.java` (5 instrumented tests)
  - `PDF_FORGE_BATCH_3B_REPORT.md`
- **Modified:**
  - `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java`
  - `app/src/main/java/com/harsh/pdfstudio/adapter/EditPDF_adap.java`

---

## 2. Source Audit: Cache Ownership, Accounting & Lifecycle

1. **Four independent `maxMemory / 8` caches (50% of JVM heap combined):**
   - `Edit_Pdf_Edit_Page.cachedBitmap` (`LruCache<Long, Bitmap>`): original full-res page bitmaps keyed by `PageItem.getId()`.
   - `Edit_Pdf_Edit_Page.modifiedBitmaps` (`LruCache<Long, Bitmap>`): modified full-res page bitmaps keyed by `PageItem.getId()`.
   - `EditPDF_adap.bitmapCache` (`LruCache<Long, Bitmap>`): editor grid thumbnails keyed by `PageItem.getId()`.
   - `EditPDF_adap.bitmapModfifiedPagesCache` (`LruCache<Integer, Bitmap>`): read-only lookup at line 389 (`put` calls are commented out).
2. **`sizeOf()` accounting flaw:**
   - All four caches used `bitmap.getByteCount() / 1024`, which did not check `bitmap == null || bitmap.isRecycled()` and returned `0` for bitmaps `< 1 KB` (bypassing `LruCache` size bounds).
3. **Lifecycle cleanup gap:**
   - `EditPDF_adap.shutdown()` evicted both adapter caches, but `Edit_Pdf_Edit_Page.onDestroy()` did not call `cachedBitmap.evictAll()` or `modifiedBitmaps.evictAll()`, allowing cached bitmaps to outlive the editor fragment.

---

## 3. Aggregate Memory-Budget Policy & Changes Implemented

Created [EditorBitmapCacheBudget.java](file:///C:/Users/harsh/AndroidStudioProjects/PDF_Formatter/app/src/main/java/com/harsh/pdfstudio/utils/EditorBitmapCacheBudget.java):
- **Aggregate Budget:** `maxMemoryKb / 6` (~16.7% of JVM heap), clamped to `[4,096 KB, 98,304 KB]` (`[4 MB, 96 MB]`), replacing the prior `4 * (maxMemory / 8) = 50%` combined limit.
- **Deterministic Partition (exact sum `== aggregateBudgetKb`):**
  - `editorOriginalKb`: `40%` (`Edit_Pdf_Edit_Page.cachedBitmap`)
  - `editorModifiedKb`: `40%` (`Edit_Pdf_Edit_Page.modifiedBitmaps`)
  - `adapterThumbnailKb`: `15%` (`EditPDF_adap.bitmapCache`)
  - `adapterModifiedLegacyKb`: remaining `5%` (`EditPDF_adap.bitmapModfifiedPagesCache`)
- **Accurate Byte Accounting (`bitmapSizeKb`):** Returns `0` for `null` or recycled bitmaps, otherwise `Math.max(1, bitmap.getAllocationByteCount() / 1024)`.
- **Active-Consumer Eviction & Concurrency Safety:** `LruCache` is thread-safe, and `entryRemoved` never calls `bitmap.recycle()`, ensuring active `ImageView`s or export jobs holding an evicted bitmap remain safe.
- **Session Cleanup:** Added `cachedBitmap.evictAll()` and `modifiedBitmaps.evictAll()` in `Edit_Pdf_Edit_Page.onDestroy()` after `executorService.shutdownNow()`.

---

## 4. Before / After Measurements & Limitations

- **Device / Variant:** `Pixel_6_API_36(AVD) - 16` (`sdk_gphone64_x86_64`, API 36, `debug`).
- **Configured Aggregate Cache Capacity:**
  - **Before:** `4 * (maxMemoryKb / 8)` = **`50.0%` of JVM heap** (`256 MB` on a 512 MB heap).
  - **After:** `clamp(maxMemoryKb / 6, 4 MB, 96 MB)` = **`~16.7%` of JVM heap** (`~85.3 MB` on a 512 MB heap, **-66.7% configured ceiling**).
- **Live Multi-Page Editor Runtime Peak Heap / PSS & Hit/Miss Counts:** **`NOT MEASURED`** in automated tests because `EditPDF` opens documents through an interactive SAF picker flow; actual multi-page physical-device memory profiling remains deferred QA.

---

## 5. Build, Unit & Full Instrumentation Verification

- **Command:**
  `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest connectedDebugAndroidTest --console=plain`
- **Results:** **BUILD SUCCESSFUL**
  - `:app:compileDebugJavaWithJavac`: **PASS**
  - `:app:compileDebugAndroidTestJavaWithJavac`: **PASS**
  - `testDebugUnitTest`: **20 / 20 PASSED** (`18` baseline + `2` new in `EditorBitmapCacheBudgetTest`, `0` failed, `0` skipped)
  - `connectedDebugAndroidTest` (`Pixel_6_API_36(AVD) - 16`): **140 / 140 PASSED** across **26 classes** (`135` Batch 3A baseline + `5` new in `EditorBitmapCacheBudgetInstrumentedTest`, **`0` failed, `0` skipped, `0` errors**).

---

## 6. Next Recommendation

- Ready for **`PDF_FORGE_BATCH_3C_MERGE_STREAM_AND_EXECUTOR_POOLING`**.
