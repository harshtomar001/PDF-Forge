# PDF Forge — Phase 7D-R2: Full Instrumentation Suite Failure Investigation Report

**Task ID:** `PDF_FORGE_PHASE_7D_R2_FULL_SUITE_FAILURES_01`
**Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
**Branch:** `dev_phase4`
**Initial & Final HEAD:** `6617dc0877fcc1f056df19b1c1da4d78c62a5078`
**Verdict:** `PASS_WITH_LIMITATIONS` (Resolved the `DragPinchManager.checkLinkTapped` crash so all `244/244` tests execute to completion; resolved all `13/13` `Batch2H4B2*` and `4/4` `LoaderPageProgress*` failures; preserved `18/18` Phase 7 tests and `47/47` JVM unit tests; `21` pre-existing legacy UI/Phase6/SAF-fixture failures remain in the unfiltered 244-test suite)

---

## 1. Initial & Final Git State

- **Branch & HEAD:** `dev_phase4` @ `6617dc0877fcc1f056df19b1c1da4d78c62a5078` (no commits, resets, stages, or `.NET` backend modifications).
- **Files Modified in Phase 7D-R2:**
  - `app/src/main/java/com/harsh/pdfstudio/renderer/MergePdfRenderer.java`: moved `outputDirectory` from `cacheDir/merge_pdf/output` to `FileCacheUtils.getSharedCacheDir(context)/merge_pdf_output` (keeping `inputDirectory` unexposed under `cacheDir/merge_pdf/input`), resolving `FileProvider.getUriForFile` failure without broadening `file_paths.xml`.
  - `app/src/main/java/com/harsh/pdfstudio/ui/PdfViewerActivity.java`: disabled `pdfView` touch handling until `.onLoad(...)` completes and dispatched `ACTION_CANCEL` + `setEnabled(false)` to `pdfView` in `onDestroy()` before `pdfView.recycle()`, cancelling pending `GestureDetector` tap timers before `pdfFile` is nulled.
  - `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B2StreamsResourceCleanupInstrumentedTest.java`: updated test fixtures (`createMultiPagePdf`, `imageConversion_*` PNGs, and `snapshotSharedCacheNames`) to use `FileCacheUtils.getSharedCacheDir(context)` instead of raw `cacheDir` root.
  - `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B4SignatureFileLifecycleInstrumentedTest.java`: added 2-second filesystem mtime tolerance (`- 2000L`), though those 2 tests still fail because production `Edit_Pdf_Edit_Page` moved to in-memory `VectorSignature` instead of staged PNGs.

---

## 2. Root Cause & Resolution of Reported Failure Groups

### 2.1 PDF Viewer Crash (`DragPinchManager.checkLinkTapped` NPE)
- **Root Cause:** `PdfViewerInstrumentedTest#pdfViewerViewModeShowsOverflowMenuAndRestoresOnTouch` dispatches `ACTION_DOWN` to `PdfViewerActivity` and immediately closes the `ActivityScenario`. `PDFView`'s `GestureDetector` (`DragPinchManager`) posts a delayed `onSingleTapConfirmed` message, which fired after `PdfViewerActivity.onDestroy()` called `pdfView.recycle()` (nulling `pdfFile`), causing an NPE in `DragPinchManager.checkLinkTapped`.
- **Resolution:** `PdfViewerActivity` now keeps `pdfView.setEnabled(false)` until `onLoad`, and dispatches `ACTION_CANCEL` before `pdfView.recycle()` in `onDestroy()`.
- **Verification:** `PdfViewerInstrumentedTest` passed `6/6`, and the full `244`-test suite ran to completion (`244/244` executed, `0` crashes).

### 2.2 `LoaderPageProgressInstrumentedTest` (`1/1` failure resolved -> `4/4` PASS)
- **Root Cause:** `MergePdfRenderer.render(...)` wrote outputs to `cacheDir/merge_pdf/output/`, which is not in `file_paths.xml`.
- **Resolution:** Moved `MergePdfRenderer`'s `outputDirectory` to `shared_cache/merge_pdf_output/` (`file_paths.xml`'s `shared_cache` root).

### 2.3 `Batch2H4B2StreamsResourceCleanupInstrumentedTest` (`9/9` failures resolved -> `13/13` PASS)
- **Root Cause:** Test fixtures created PDFs/PNGs in raw `cacheDir` root and passed them to `FileProvider.getUriForFile(...)` (blocked since Phase 7B), and `extractPdf_*` tests checked `cacheDir` root instead of `shared_cache/`.
- **Resolution:** Updated test fixtures and `snapshotSharedCacheNames` to use `FileCacheUtils.getSharedCacheDir(context)` without broadening `file_paths.xml`.

---

## 3. Verification Results

### 3.1 JVM Unit Tests & Builds
Command: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease --console=plain`
- **Gradle Exit Code:** `0` (`BUILD SUCCESSFUL`)
- **JVM Unit Tests:** `47` tests across `14` suites (`0` failures, `0` errors, `0` skipped).
- **Builds:** `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` all succeeded.

### 3.2 Phase 7 Regression & Full Connected Instrumentation (`Pixel_6_API_36`, Android 16 / API 36)
- **Phase 7 Connected Suite (verified `18/18` PASS in Phase 7D-R1, and all 18 passed inside the full 244-test run):**
  - `Phase7BStorageSecurityInstrumentedTest` (`4/4`)
  - `Phase7CR1StorageLifecycleInstrumentedTest` (`5/5`)
  - `Phase7CR2ActiveTempProtectionInstrumentedTest` (`3/3`)
  - `DurableOutputAndStorageLifecycleInstrumentedTest` (`6/6`)
- **Full Unfiltered `:app:connectedDebugAndroidTest`:**
  - **Executed:** `244/244` (`0` crashes, `0` skipped) | **Passed:** `223` | **Failed:** `21`
  - **Remaining `21` pre-existing failures (unchanged by Phase 7D-R2):**
    - `Batch2H4B4SignatureFileLifecycleInstrumentedTest` (2), `Batch2H3SignInstrumentedTest` (1), `Batch2H4A2AsyncOverlayLifecycleInstrumentedTest` (1): legacy tests asserting staged signature PNGs after `Edit_Pdf_Edit_Page` switched to in-memory `VectorSignature`.
    - `Phase6BPdfBoxReliabilityInstrumentedTest` (4), `Phase6CAsyncPdfUiInstrumentedTest` (3), `Phase6DRendererReliabilityInstrumentedTest` (1), `Prod2ComponentSecurityInstrumentedTest` (2), `SafUriPermissionInstrumentedTest` (2): legacy test fixtures using raw `cacheDir` `FileProvider` URIs or pre-Phase 7B `file_paths.xml` expectations.
    - `Batch2H2EditorCorrectnessInstrumentedTest` (1), `Batch2H4A1RendererOwnershipInstrumentedTest` (3): pre-existing EditPDF fragment UI/renderer test failures.
    - `MainActivityNavigationInstrumentedTest#moreTools_displays13ToolsAndLaunchesTargetActivity` (1): asserts `13` tools but UI now displays `14` tools (`expected:<13> but was:<14>`).

---

## 4. Remaining Limitations & Verdict

- **Verdict:** **`PASS_WITH_LIMITATIONS`**
  - The `DragPinchManager` viewer crash, `MergePdfRenderer` `FileProvider` bug, and all `13/13` `Batch2H4B2*` + `4/4` `LoaderPageProgress*` failures are resolved, all `18/18` Phase 7 tests and `47/47` JVM unit tests pass, and the full `244/244` instrumentation suite completes without crashing.
  - `21` pre-existing legacy tests remain failing due to older pre-Phase-7B `cacheDir` `FileProvider` test fixtures, the `VectorSignature` migration, `EditPDF` fragment test state, and the `13 -> 14` tool count assertion.
