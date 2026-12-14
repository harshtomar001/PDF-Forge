## PDF Forge — Development Report

### 1. Phase Information
- Phase: 2.1
- Batch: 2A
- Objective: PDF Viewer Crash & Navigation Stabilization
- Branch: `dev_phase2`
- Date: 2026-12-07

### 2. Executive Summary
Completed Stage 1 read-only inspection, Stage 2 targeted stabilization fixes, and Stage 3 build/unit/emulator validation for Batch 2A on `dev_phase2` (starting from commit `94bec9d`). Confirmed and fixed null/inaccessible URI handling defects in `GetFileName`, `File_Size`, and `PdfViewerActivity`, standardized `Intent.FLAG_GRANT_READ_URI_PERMISSION` + `setData(uri)` across 6 PDF Viewer entry points, added native `pdfView.recycle()` + animation cancellation in `PdfViewerActivity.onDestroy()`, and verified that PDF-to-Images navigation (`Issue C`) was already fixed to target `ImgFromPDF.class`.

### 3. Issues Investigated
- **Issue A — PDF Viewer Null-Pointer Crash**: Confirmed partial defects in [GetFileName.java](app/src/main/java/com/harsh/pdfstudio/utils/GetFileName.java), [File_Size.java](app/src/main/java/com/harsh/pdfstudio/utils/File_Size.java), and [PdfViewerActivity.java](app/src/main/java/com/harsh/pdfstudio/ui/PdfViewerActivity.java) when handling null intents, inaccessible `content://` URIs, or malformed `file://` URIs.
- **Issue B — PDF Opening Flow Verification**: Confirmed 6 entry points (`HomeFragment`, `PDF_Created_Adapter`, `CreatePdfSuccessFragment`, `MergePdfResult`, `SplitPdf_Inp_Frag`, `SplitPdf_Out_Frag`) omitted `Intent.FLAG_GRANT_READ_URI_PERMISSION` and `setData(uri)`. Other entry points (`HistoryAdapter`, `MainActivity`, `ToolsFragment`, `MoreTools`, `PDF_View`, `FileSelector`, `EditPDF_Adapter`, `MergePDF_Adapter`, `BaseInpFragment_rev_rot_pdf`, `BaseOutFragment_rev_rot_pdf`, `Compress_pdf_Inp_Frag`, `Compress_pdf_Out_Frag`, `InpFrag_ImgFromPDF`) already included `FLAG_GRANT_READ_URI_PERMISSION`.
- **Issue C — PDF-to-Images Navigation Defect**: **Already fixed before this batch.** `ToolsFragment`, `MoreTools`, `HomeFragment`, and `MainActivity` all already navigate to `ImgFromPDF.class`.
- **Issue D — PDF Viewer Lifecycle and Rendering Stability**: Confirmed `PdfViewerActivity.onDestroy()` did not call `pdfView.recycle()` or cancel active `ViewPropertyAnimator` animations.

### 4. Bugs Fixed
- **Issue A — Null / Inaccessible URI Handling**
  - **Root cause**: `GetFileName.getFileName` queried `ContentResolver` without exception handling; `File_Size.getFileSize` passed `uri.getPath()` to `new File(...)` without a null check; `PdfViewerActivity.onCreate` assumed `getIntent()` was non-null and `loadPdf` `onError` left a blank screen when initial load failed (`totalPages <= 0`).
  - **Fix implemented**: Added `try/catch` + `Log.w` + path fallback in `GetFileName.getFileName`, null path guard in `File_Size.getFileSize`, null `getIntent()` guard in `PdfViewerActivity.onCreate`, and `handlePdfLoadError` (logging via `Log.e`, Toast feedback, and `finish()` when `totalPages <= 0`).
  - **Result**: Implemented and tested (`pdfViewerHandlesMissingAndInaccessibleUrisWithoutCrash`).
- **Issue B — Missing URI Read Permission Flags on Entry Points**
  - **Root cause**: 6 callers launched `PdfViewerActivity` without `Intent.FLAG_GRANT_READ_URI_PERMISSION` or `intent.setData(uri)`.
  - **Fix implemented**: Added `intent.setData(uri)` and `intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)` to `HomeFragment`, `PDF_Created_Adapter`, `CreatePdfSuccessFragment`, `MergePdfResult`, `SplitPdf_Inp_Frag` (also guarded `list.isEmpty()`), and `SplitPdf_Out_Frag`.
  - **Result**: Implemented; compiled cleanly (runtime click-through of each individual tool output screen not separately exercised in this batch).
- **Issue D — Native Resource & Animation Cleanup**
  - **Root cause**: `PdfViewerActivity.onDestroy()` did not call `pdfView.recycle()` or cancel `ViewPropertyAnimator` instances.
  - **Fix implemented**: Added `pdfView.recycle()` and `cancelViewAnimation(...)` calls in `PdfViewerActivity.onDestroy()`.
  - **Result**: Implemented and tested (`pdfViewerSurvivesRecreationAndConsecutiveOpens`).

### 5. Modified Files

| File Path | Change Description | Reason |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/ui/PdfViewerActivity.java` | Added null `getIntent()` guard, `try/catch` + `handlePdfLoadError` in `loadPdf`, `pdfView.recycle()` and `cancelViewAnimation` in `onDestroy()` | Prevent null/inaccessible URI crashes and release native PDFium resources |
| `app/src/main/java/com/harsh/pdfstudio/utils/GetFileName.java` | Added `context == null` guard and `try/catch` around `ContentResolver.query` and cursor reads | Prevent `SecurityException`/NPE on inaccessible `content://` URIs |
| `app/src/main/java/com/harsh/pdfstudio/utils/File_Size.java` | Added `context == null` and `uri.getPath() == null` guards | Prevent NPE on malformed `file://` URIs |
| `app/src/main/java/com/harsh/pdfstudio/fragments/HomeFragment.java` | Added `intent.setData(uri)` and `FLAG_GRANT_READ_URI_PERMISSION` | Propagate read permission for recent PDFs |
| `app/src/main/java/com/harsh/pdfstudio/adapter/PDF_Created_Adapter.java` | Added `intent.setData(uri)` and `FLAG_GRANT_READ_URI_PERMISSION` | Propagate read permission for created PDFs |
| `app/src/main/java/com/harsh/pdfstudio/fragments/CreatePdfSuccessFragment.java` | Added `intent.setData(output.getUri())` and `FLAG_GRANT_READ_URI_PERMISSION` | Propagate read permission for Create PDF preview |
| `app/src/main/java/com/harsh/pdfstudio/fragments/MergePdfResult.java` | Added `intent.setData(uri)` and `FLAG_GRANT_READ_URI_PERMISSION` | Propagate read permission for Merge PDF preview |
| `app/src/main/java/com/harsh/pdfstudio/fragments/SplitPdf_Inp_Frag.java` | Added `list.isEmpty()` guard, `intent.setData(uri)`, and `FLAG_GRANT_READ_URI_PERMISSION` | Prevent index/permission issues on Split PDF input preview |
| `app/src/main/java/com/harsh/pdfstudio/fragments/SplitPdf_Out_Frag.java` | Added `intent.setData(uri)` and `FLAG_GRANT_READ_URI_PERMISSION` | Propagate read permission for Split PDF output preview |
| `app/src/androidTest/java/com/harsh/pdfstudio/PdfViewerInstrumentedTest.java` | Added `pdfViewerHandlesMissingAndInaccessibleUrisWithoutCrash` and `pdfViewerSurvivesRecreationAndConsecutiveOpens`; stabilized load wait in fast-scroll test | Verify Batch 2A crash, recreation, and consecutive-open stability |

### 6. New Files
- `report.md` — Phase 2.1 Batch 2A development report.

### 7. Deleted Files
- None.

### 8. Functionality Preserved
- Existing Light & Dark theme implementation (`FontBaseActivity` + semantic tokens).
- Existing PDF Viewer UI (`pdf_viewer.xml`), fast-scroll thumb, auto-hide controls, overflow menu, thumbnails/bookmarks bottom sheet, and preview-mode download flow.
- Existing `AndroidPdfViewer:3.1.0-beta.1` rendering engine and `ImgFromPDF` navigation destinations.

### 9. Testing Results

| Test | Result | Evidence |
|---|---|---|
| Unit tests (`testDebugUnitTest`) | Pass | `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest` exited 0 (`BUILD SUCCESSFUL`). |
| Build (`assembleDebug`) | Pass | `app-debug.apk` built cleanly after final source edits (`BUILD SUCCESSFUL`). |
| Instrumented tests (`PdfViewerInstrumentedTest`) | Pass | `am instrument` on `Pixel_6_API_36` (`emulator-5554`): `OK (7 tests)` in `39.794s`. |
| Emulator QA | Pass (Targeted) | Verified via `PdfViewerInstrumentedTest` on `Pixel_6_API_36` (valid/long-filename PDFs, missing/inaccessible URIs, Activity recreation, consecutive opens, fast-scroll/auto-hide, preview mode, thumbnails/bookmarks). Separate manual gesture vs 3-button nav and Light/Dark toggle walkthrough was not re-run in this batch. |

### 10. Regression Assessment
- `GetFileName` and `File_Size` signatures remain unchanged; added guards only prevent crashes on null/inaccessible URIs.
- Adding `setData(uri)` + `FLAG_GRANT_READ_URI_PERMISSION` to viewer intents preserves `"pdf_uri"` and `"mode"` extras and is handled by `PdfViewerActivity`.

### 11. Deferred Issues
- Manual UI walkthrough of every individual PDF tool output screen, Light/Dark theme toggle, and 3-button vs gesture navigation in this batch (deferred to manual/UI QA; covered partially by `PdfViewerInstrumentedTest` on `Pixel_6_API_36`).

### 12. Git Information
- Branch: `dev_phase2`
- Starting commit: `94bec9d` (`Redesign the pdf viewer ui and restructered its backend.`)
- Final commit: Not committed (per project rules).
- Working-tree status: Modified (`PdfViewerActivity.java`, `GetFileName.java`, `File_Size.java`, `HomeFragment.java`, `PDF_Created_Adapter.java`, `CreatePdfSuccessFragment.java`, `MergePdfResult.java`, `SplitPdf_Inp_Frag.java`, `SplitPdf_Out_Frag.java`, `PdfViewerInstrumentedTest.java`); Untracked (`report.md`).


---

# Phase 2.2 — Batch 2B
## Office Conversion Networking & API Verification (Mock API Scope)

### 1. Executive Summary
Completed Stage 1–5 for Phase 2.2 Batch 2B on `dev_phase2` under the **Mock API Only** scope amendment (as the production ASP.NET Core backend is not yet deployed). Removed all three stale hardcoded private LAN IP addresses (`10.136.83.228`, `10.154.164.228`, `10.184.234.228`), fixed the misrouted DOCX endpoint (`/PdfStudio/pptx-to-pdf` -> `/PdfStudio/docx-to-pdf`), centralized configuration and multipart conversion into `OfficeApiConfig`, `OfficeConversionValidator`, and `OfficeConversionClient` (`Mode.MOCK` active by default, `Mode.REMOTE` ready for production deployment), and verified both PPTX and DOCX mock flows, error states, and PDF opening in `PdfViewerActivity` on `Pixel_6_API_36`.

### 2. Android Networking Audit
- **Inspected**: `ApiClient.java`, `Pptx_To_Pdf.java`, `Docx_to_Pdf.java`, `Pptx_Pdf_Inp_Frag.java`, `Docx_Pdf_Inp_Frag.java`, `Pptx_Pdf_Out_Frag.java`, `Docx_Pdf_Out_Frag.java`, `BaseOutFragment_rev_rot_pdf.java`, `ConversionFailed.java`, `serverDown.java`, `network_security_config.xml`.
- **Findings**:
  - `ApiClient.client` configures a shared `OkHttpClient` (60s connect, 120s write, 120s read).
  - `Pptx_To_Pdf` and `Docx_to_Pdf` duplicated multipart upload, response streaming, and `FileProvider` logic.
  - Neither activity validated `Content-Type` or the `%PDF-` magic header on HTTP 200 responses, nor did they catch `IOException` during `resp.body().byteStream()` reads (which could leave `progressbar` visible).
  - `moveON` computed `GetFileName`, `File_Size`, and `Page_Count` on the main thread.

### 3. Backend Contract Audit
- **Deferred**: Production ASP.NET Core backend (`docx_pptx_pdf_server`) is not yet deployed; per Batch 2B Scope Amendment, no production backend connection or backend modification was attempted.

### 4. Old Endpoints and Configuration Found
- `Pptx_To_Pdf.java`: `http://10.136.83.228:5291/PdfStudio/pptx-to-pdf`
- `Docx_to_Pdf.java`: `http://10.154.164.228:5291/PdfStudio/pptx-to-pdf` (wrong route for DOCX)
- `network_security_config.xml`: `10.184.234.228`

### 5. Hardcoded IP Addresses Identified
- `10.136.83.228` (removed from `Pptx_To_Pdf.java`)
- `10.154.164.228` (removed from `Docx_to_Pdf.java`)
- `10.184.234.228` (removed from `network_security_config.xml`)

### 6. Changes Implemented
- Created `OfficeApiConfig` centralizing `Mode` (`MOCK` / `REMOTE`), `baseUrl` (`https://api.pdfstudio.example` placeholder for future HTTPS deployment), and `DocumentType` (`PPTX` -> `/PdfStudio/pptx-to-pdf`, `DOCX` -> `/PdfStudio/docx-to-pdf`).
- Created `OfficeConversionValidator` for extension checks, output `.pdf` naming, `%PDF-` magic header verification, and `Content-Type` validation.
- Created `OfficeConversionClient` unifying Mock API conversion (generates a real single-page PDF via `android.graphics.pdf.PdfDocument`, validates non-empty readable input, supports simulated `SERVER_DOWN` / `CONVERSION_FAILED` / `INVALID_NON_PDF_RESPONSE` states, and computes output metadata off the main thread) and Remote OkHttp multipart conversion (with `%PDF-` header check and safe stream exception handling).
- Refactored `Pptx_To_Pdf` and `Docx_to_Pdf` to delegate to `OfficeConversionClient` and cancel `activeConversion` in `onDestroy()`.
- Updated `network_security_config.xml` to permit cleartext only on `10.0.2.2` and `localhost` for local emulator development.

### 7. Exact Modified File Paths
| File Path | Change Description | Reason |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/ui/Pptx_To_Pdf.java` | Replaced hardcoded LAN IP and inline OkHttp code with `OfficeConversionClient.convert(..., DocumentType.PPTX, ...)` | Centralize networking, remove hardcoded IP, and fix error/lifecycle handling |
| `app/src/main/java/com/harsh/pdfstudio/ui/Docx_to_Pdf.java` | Replaced hardcoded LAN IP, wrong `/PdfStudio/pptx-to-pdf` URL, and inline OkHttp code with `OfficeConversionClient.convert(..., DocumentType.DOCX, ...)` | Fix DOCX endpoint, remove hardcoded IP, and eliminate duplication |
| `app/src/main/res/xml/network_security_config.xml` | Replaced stale `10.184.234.228` with `10.0.2.2` and `localhost` | Remove obsolete developer LAN IP while preserving local emulator dev support |

### 8. New Files
- `app/src/main/java/com/harsh/pdfstudio/utils/OfficeApiConfig.java` — Centralized Office conversion API mode, base URL, and endpoint definitions.
- `app/src/main/java/com/harsh/pdfstudio/utils/OfficeConversionValidator.java` — Pure Java extension, output filename, `Content-Type`, and `%PDF-` signature validation helpers.
- `app/src/main/java/com/harsh/pdfstudio/utils/OfficeConversionClient.java` — Shared Mock & Remote conversion client with cancellation and off-main-thread metadata extraction.
- `app/src/test/java/com/harsh/pdfstudio/OfficeConversionValidatorTest.java` — Unit tests for validation and endpoint configuration.
- `app/src/androidTest/java/com/harsh/pdfstudio/OfficeConversionInstrumentedTest.java` — Instrumented tests for Mock PPTX/DOCX conversion, failure states, invalid inputs, and `PdfViewerActivity` opening.

### 9. Deleted Files
- None.

### 10. Endpoint Inventory
| Feature | HTTP method | Endpoint | Base URL source | Current status |
|---|---|---|---|---|
| PPTX to PDF | `POST` | `/PdfStudio/pptx-to-pdf` | `OfficeApiConfig.buildEndpointUrl(PPTX)` | **Verified (Mock Mode)**; Remote mode ready for backend deployment |
| DOCX to PDF | `POST` | `/PdfStudio/docx-to-pdf` | `OfficeApiConfig.buildEndpointUrl(DOCX)` | **Verified (Mock Mode)**; Remote mode ready for backend deployment |

### 11. PPTX Conversion Test Results (Mock API)
- **Tested**: `mockPptxConversionProducesValidPdfAndOpensInViewer` (valid `.pptx` input -> `%PDF-` verified `sample_deck.pdf`, `1 Pages`, opened in `PdfViewerActivity` with title `sample_deck.pdf`).
- **Tested**: Unsupported extension (`.txt`) rejected with `onConversionError`.

### 12. DOCX Conversion Test Results (Mock API)
- **Tested**: `mockDocxConversionProducesValidPdf` (valid `.docx` input -> `sample_doc.pdf`, `1 Pages`).
- **Tested**: Empty `.docx` file rejected with `onConversionError`.

### 13. Error-Handling Validation
- **Tested**: `SERVER_DOWN` -> `onNetworkError`; `INVALID_NON_PDF_RESPONSE` (`"OK: queued"`) -> rejected by `%PDF-` check (`onConversionError`); empty file & `.txt` extension -> `onConversionError`.
- **Unit tested**: `OfficeConversionValidatorTest` (`testDebugUnitTest` passed).

### 14. Emulator Integration Test Results
- `am instrument` on `Pixel_6_API_36` (`emulator-5554`): `OfficeConversionInstrumentedTest` (3 tests) + `PdfViewerInstrumentedTest` (7 tests) -> **OK (10 tests)** in `29.156s`.
- `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest` -> **BUILD SUCCESSFUL** in `43s`.

### 15. Backend Integration Evidence
- **Not tested / Deferred**: Real ASP.NET Core / Gotenberg backend conversion was not executed because the production backend is not yet deployed (per Batch 2B Scope Amendment). All conversion tests in this batch validated the Mock API workflow only.

### 16. Known Limitations
- `Mode.MOCK` generates a local preview PDF (`android.graphics.pdf.PdfDocument`) rather than rendering slide/word layouts via Gotenberg.
- `OfficeApiConfig.baseUrl` is currently set to a placeholder `https://api.pdfstudio.example` until the production HTTPS endpoint is deployed.

### 17. Deferred Issues
- Production ASP.NET Core backend integration (`Mode.REMOTE` against deployed Gotenberg service) — **DEFERRED** to a later batch after backend deployment.

### 18. Git Branch, Starting HEAD and Working-Tree Status
- **Branch**: `dev_phase2`
- **Starting HEAD**: `94bec9d` (`Redesign the pdf viewer ui and restructered its backend.`)
- **Working-tree status**: Contains uncommitted Batch 2A modifications, Batch 2B modifications/new files, and `report.md`; nothing committed or pushed.


---

# Phase 2.3 — Batch 2C
## Compression Bitmap Lifecycle and Memory Safety

### 1. Executive Summary
Completed Phase 2.3 Batch 2C (read-only audit, ChatGPT audit approval, targeted implementation, unit/build/emulator validation) on `dev_phase2`. Eliminated bitmap leaks, unclosed `InputStream`s, leaked temp files, and missing cancellation checks in `PDF_Compression`, added destroyed-view/lifecycle guards in `Compress_pdf_Out_Frag`, and removed the strong static UI listener reference, thread-count overwrite, and unbounded full-res decode in `ImageConversion`.

### 2. Defects Confirmed & Fixed
- **`PDF_Compression.java`**:
  - `cleanBitmap(bitmap, finalBitmap)` now recycles both `finalBitmap` (when distinct) and the original `bitmap` from `image.getImage()` safely with `!isRecycled()` checks.
  - `compressImages` now closes `image.createInputStream()` and `compressedImage.createInputStream()` using `try-with-resources`.
  - `compressPdf` validates `pdfList` / `Uri` non-null/non-empty, uses `MemoryUsageSetting.setupTempFileOnly()`, checks `Thread.currentThread().isInterrupted()` inside `compressImages`, and cleans up unused `temp_input_*` / `cmp_*` files on success, failure, and cancellation while preserving the returned output file.
- **`Compress_pdf_Out_Frag.java`**:
  - Guarded `downloadingRunnable` against destroyed/detached views (`!isAdded() || getView() == null || textloadingBar == null`) and cleared `textloadingBar = null` in `onDestroyView()` alongside existing `handler.removeCallbacksAndMessages(null)` and `executorService.shutdownNow()`.
- **`ImageConversion.java`**:
  - Replaced strong `private static onImageConverted listener` with `WeakReference<onImageConverted>` + null-safe invocation + `clearListener()` cleanup at the end of `imageConversion(...)`.
  - Restored the intended max-2 worker cap (`Math.max(1, Math.min(threadCount, 2))`), removing the overwrite that allowed unbounded concurrent decodes.
  - Added two-pass `inJustDecodeBounds` + power-of-two `inSampleSize` downsampling for oversized images exceeding `4096px` while preserving EXIF orientation and output format.

### 3. Modified & New Files
| File Path | Change Description | Reason |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Compression.java` | Null/empty guards, `setupTempFileOnly()`, `try-with-resources` stream closure, full bitmap recycling, interruption checks, temp-file cleanup | Prevent OOM, resource leaks, and leaked temp files |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Compress_pdf_Out_Frag.java` | Destroyed-view guard in `downloadingRunnable` and `textloadingBar = null` in `onDestroyView()` | Prevent callbacks from accessing destroyed views |
| `app/src/main/java/com/harsh/pdfstudio/creation/ImageConversion.java` | `WeakReference` listener + null-check + `clearListener()`, max-2 worker cap, `inSampleSize` downsampling (`>4096px`) | Eliminate static UI leak, NPE, and OOM on large images |
| `app/src/androidTest/java/com/harsh/pdfstudio/CompressionMemorySafetyInstrumentedTest.java` | **New file**: 4 instrumented tests for NORMAL/LARGE/EXTREME modes, temp cleanup, invalid input, interruption, oversized image + null listener, `CompressPDF` recreation | Verify Batch 2C memory safety & lifecycle stability |

### 4. Deleted Files
- None.

### 5. Testing & Emulator QA Results
- `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest`: **BUILD SUCCESSFUL** in `48s`.
- `am instrument` on `Pixel_6_API_36` (`emulator-5554`): **OK (14 tests)** in `43.234s`:
  - `CompressionMemorySafetyInstrumentedTest` (4 tests): `pdfCompressionModesCleanTempFilesAndProduceValidOutput`, `pdfCompressionHandlesInvalidInputsAndInterruption`, `imageConversionHandlesNullListenerAndLargeImages`, `compressPdfActivitySurvivesLaunchAndRecreation`.
  - `PdfViewerInstrumentedTest` (7 tests) & `OfficeConversionInstrumentedTest` (3 tests): all passed (no Batch 2A/2B regressions).
- **Not separately tested in this batch**: Server-side compression (>190 MB PDFs via Render backend) and manual Light/Dark UI theme toggle walkthrough on `CompressPDF`.

### 6. Known Limitations & Deferred Issues
- Large (>190 MB) server-side compression remains subject to Render backend availability (not tested in this batch).

### 7. Git Information
- Branch: `dev_phase2`
- Starting HEAD: `94bec9d`
- Working-tree status: Uncommitted Batch 2A, Batch 2B, Batch 2C changes and `report.md`; nothing committed or pushed.

---

## Phase 2.4 — Batch 2D: PDF Editor Save/Extract Functionality

### 1. Audit Summary & Root Causes
- `Edit_Pdf_Edit_Page.saveChangesToPage()` was completely commented out, so single-page edits were never committed back to `SharingPages_VM_edt_pdf` and Save/Discard could not properly commit or roll back session edits.
- `Edit_pdf_Inp_frag` had no click listeners wired for `saveChangesBtn`, `extractPageTool`, or `showPreviewBtn`, and lacked a real multi-page PDF export pipeline.
- `ExtractRenderer` triggered `Toast.makeText` from background threads (risking `RuntimeException: Can't toast on a thread that has not called Looper.prepare()`), omitted `.pdf` on `exportBitmapToPdf`, lacked filename sanitization, and did not clean up temporary `WhiteBG` bitmaps.
- `Edit_Pdf_Edit_Page.exportPage` lacked null-URI guards and `.exceptionally(...)` handling on `getBitmapForExtractPage`, risking stuck loading overlays and `ACTION_SEND` crashes on export failure.

### 2. Implemented Changes
- **`PdfEditorExporter.java`** *(new)*:
  - Added `PdfEditorExporter.exportPagesToPdf(Context, List<PageItem>, PdfRenderer, Map<Long, List<PageOperation>>, File)` supporting ordered `PDF` (`PdfRenderer`) and `IMAGE` (bounded `inSampleSize` `BitmapFactory` decode) `PageItem`s.
  - Applies per-page `PageOperation`s via `PageRenderContext`, writes pages into `PDDocument(MemoryUsageSetting.setupTempFileOnly())`, recycles intermediate bitmaps, validates `%PDF-` signature, and deletes partial output on failure.
- **`Edit_Pdf_Edit_Page.java`**:
  - Promoted `sharingDateBtwFrag` (`SharingPages_VM_edt_pdf`) to a fragment field and added `committedOpCountsByPage` snapshot tracking.
  - Implemented `saveChangesToPage()` to commit `modifiedPagesMap` snapshots to `sharingDateBtwFrag`, reset dirty flags, hide the Save button, and confirm on the main thread.
  - Implemented `rollbackUncommittedChanges()` in `discardChangesBtn_save_dis_layout` so Discard reverts only uncommitted session operations.
  - Hardened `exportPage.setOnClickListener` with null `currentPageitem` / `bitmap` / `uri` checks, `.exceptionally(...)`, guaranteed `loadingBar` dismissal on every path, and safe `ACTION_SEND` chooser handling.
- **`Edit_pdf_Inp_frag.java`**:
  - Wired `saveChangesBtn`, `extractPageTool`, and `showPreviewBtn` to `exportAndSavePages(selectedOnly, previewOnly)`.
  - Preserves displayed adapter order (`orderedAll`), filters selected `PageItem`s in order for extract, exports via `PdfEditorExporter.exportPagesToPdf(...)` on `executor`, persists via `SaveFile.savePDF(..., false)` for Save/Extract, and opens the result in `PdfViewerActivity` (`mode = "preview"` for Preview).
- **`ExtractRenderer.java`**:
  - Removed background-thread `Toast.makeText` calls, added `sanitizeBaseName`, appended `.pdf` in `exportBitmapToPdf`, enabled `MemoryUsageSetting.setupTempFileOnly()`, and recycled temporary `WhiteBG` bitmaps when distinct.

### 3. Modified & New Files
| File Path | Change Description | Reason |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/creation/PdfEditorExporter.java` | **New file**: Multi-page PDF/image + `PageOperation` exporter with `setupTempFileOnly()`, `%PDF-` check, and cleanup | Implement real multi-page Save, Extract, and Preview export |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java` | Implemented `saveChangesToPage()`, `rollbackUncommittedChanges()`, and safe single-page `exportPage` error handling | Fix single-page Save/Discard and prevent export crashes/stuck loading |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java` | Wired `saveChangesBtn`, `extractPageTool`, and `showPreviewBtn` to `exportAndSavePages` | Enable multi-page Save, Extract, and Preview end-to-end |
| `app/src/main/java/com/harsh/pdfstudio/renderer/ExtractRenderer.java` | Removed worker-thread Toasts, added filename sanitization, `.pdf` suffix, `setupTempFileOnly()`, and `WhiteBG` recycle | Fix worker-thread crashes, `.pdf` naming, and bitmap cleanup |
| `app/src/androidTest/java/com/harsh/pdfstudio/PdfEditorSaveExtractInstrumentedTest.java` | **New file**: 4 instrumented tests for `ExtractRenderer` (PNG/JPG/PDF on worker thread) and `PdfEditorExporter` (reorder/delete/add image/rotate, subset extract, empty/null failure cleanup) | Verify Batch 2D single-page & multi-page save/extract integrity |

### 4. Deleted Files
- None.

### 5. Testing & Emulator QA Results
- `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest`: **BUILD SUCCESSFUL** in `1m 52s`.
- `am instrument` on `Pixel_6_API_36` (`emulator-5554`): **OK (18 tests)** in `47.023s`:
  - `PdfEditorSaveExtractInstrumentedTest` (4 tests): `singlePageExtractRenderer_pngJpgPdf_workOnWorkerThreadWithoutToastCrash`, `multiPageSave_reorderDeleteAddImageAndRotate_writesValidPdf`, `multiPageExtract_firstAndLastSubset_writesExpectedTwoPagePdf`, `exporter_emptyPagesOrMissingRenderer_throwsAndCleansUp`.
  - `PdfViewerInstrumentedTest` (7 tests), `CompressionMemorySafetyInstrumentedTest` (4 tests), `OfficeConversionInstrumentedTest` (3 tests): all passed (no Batch 2A/2B/2C regressions).
- **Not separately tested in this batch**: Interactive UI clicks through `Edit_Pdf_Edit_Page` (crop/add-text/watermark UI overlays) and `Edit_pdf_Inp_frag` (`ACTION_SEND` chooser / `PdfViewerActivity` launch via Espresso UI).

### 6. Known Limitations & Deferred Issues
- None blocking Batch 2D; interactive Fragment/UI Espresso coverage for `Edit_Pdf_Edit_Page` / `Edit_pdf_Inp_frag` was not added in this batch.

### 7. Git Information
- Branch: `dev_phase2`
- Starting HEAD: `94bec9d`
- Working-tree status: Uncommitted Batch 2A, Batch 2B, Batch 2C, Batch 2D changes and `report.md`; nothing committed or pushed.

---

### 8. Batch 2D Final UI Verification (`PDF_FORGE_BATCH_2D_FINAL_UI_VERIFICATION`)

Executed on `Pixel_6_API_36` (`emulator-5554`) via `PdfEditorUiVerificationInstrumentedTest` (no production files modified):

#### Scenario Classification Table
| Scenario | Status | Steps / Expected vs Actual / Evidence |
|---|---|---|
| Single-page editor launch (`Edit_Pdf_Edit_Page`) | **FAIL (P0 Defect #1)** | Expected: `Edit_Pdf_Edit_Page` opens for selected page. Actual: Process crashes immediately on `onViewCreated` -> `initializePage` (`Edit_Pdf_Edit_Page.java:824`) with `ClassCastException: android.widget.LinearLayout cannot be cast to com.google.android.material.button.MaterialButton`. |
| Single-page rotate / crop / watermark / Save / Save & Exit / Discard / Undo+Save / Repeated Save | **BLOCKED** | Blocked by Defect #1 (`Edit_Pdf_Edit_Page` cannot open without crashing). |
| Multi-page: Empty selection Extract rejection | **PASS** | Loaded 3-page PDF, cleared selection, clicked `R.id.extract_pages`. No file created in `editor_exports`. |
| Multi-page: Extract first & last pages (pages 0, 2) | **PASS** | Selected pages 0 and 2, clicked `R.id.extract_pages`. Generated PDF in `editor_exports` verified `%PDF-` signature and `2` pages via `PdfRenderer`. |
| Multi-page: Save Changes after reorder (`[2,0]`), delete (page 1), add image | **PASS** | Reordered pages, deleted page 1, added `300x150` PNG `PageItem`, clicked `R.id.saveChangesBtn`. Generated PDF in `editor_exports` verified `%PDF-` signature and `3` pages via `PdfRenderer`. |
| Multi-page: Preview button (`R.id.preview_or_save_edit_pdf`) | **FAIL (Defect #2)** | Expected: Preview button becomes `View.VISIBLE` after PDF load. Actual: `Edit_pdf_Inp_frag.onViewCreated` (line 167) calls `showPreviewBtn(false)` (`View.GONE`) and `showPreviewBtn(true)` is never called anywhere in `Edit_pdf_Inp_frag.java`, so Preview remains `View.GONE` (`8`). |
| Theme walkthrough (Light Mode `MODE_NIGHT_NO` & Dark Mode `MODE_NIGHT_YES`) | **PASS (partial)** | `saveChangesBtn` and `extractPageTool` (when pages selected) render `View.VISIBLE` with non-zero bounds in both Light and Dark modes without crash; `showPreviewBtn` remains `View.GONE` (Defect #2). |
| Failure handling (navigation away during processing, failed output write, inaccessible source) | **NOT TESTED** | Interactive UI failure-injection scenarios were not triggered in UI automation; underlying `PdfEditorExporter` empty/null cleanup was covered by `PdfEditorSaveExtractInstrumentedTest`. |

#### Discovered Defects (Unfixed — Awaiting Approval)
1. **Defect #1 (P0 — Crash on opening Single-Page Editor)**:
   - **File & Method**: `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java` in `initializePage(View)` at line `824` (`cancelEraserBtn = view.findViewById(R.id.btnCancelEraser);`).
   - **Root Cause**: `app/src/main/res/layout/color_picker_view.xml:768` declares `<include android:id="@+id/btnCancelEraser" layout="@layout/edit_pdf_opr_btns" />` (root is `LinearLayout`), colliding with `app/src/main/res/layout/edit_pdf_eraser.xml:272` (`MaterialButton` `@+id/btnCancelEraser`). `findViewById` resolves the `LinearLayout` first.
   - **Reproduction**: Launch `EditPDF` -> load any PDF -> open `Edit_Pdf_Edit_Page` for any page -> immediate `ClassCastException`.
2. **Defect #2 (P1 — Preview Button Permanently Hidden in Multi-Page Editor)**:
   - **File & Method**: `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java` in `onViewCreated` (line `167`) and `loadUi(boolean)` (line `306`).
   - **Root Cause**: `showPreviewBtn(false)` hides `R.id.preview_or_save_edit_pdf` initially, and `showPreviewBtn(true)` is never called when a PDF is loaded.
   - **Reproduction**: Launch `EditPDF` -> load any PDF -> `showPreviewBtn` remains `View.GONE` (`8`).

---

### 9. Batch 2D Defect Resolution & Re-Verification (`PDF_FORGE_BATCH_2D_DEFECT_FIXES`)

#### Defect Fixes Implemented
1. **Defect #1 (P0 `ClassCastException` on `Edit_Pdf_Edit_Page` launch)**:
   - Renamed the `<include>` ID in `app/src/main/res/layout/color_picker_view.xml` (lines 74 and 768) from `@+id/btnCancelEraser` to `@+id/colorPickerActionBtns`.
   - `Edit_Pdf_Edit_Page.initializePage` line 824 (`cancelEraserBtn = view.findViewById(R.id.btnCancelEraser);`) now resolves the `MaterialButton` in `edit_pdf_eraser.xml`.
2. **Defect #2 (P1 Hidden `Preview` button in `Edit_pdf_Inp_frag`)**:
   - Added `showPreviewBtn(isPdf_uploaded);` in `Edit_pdf_Inp_frag.loadUi(boolean)` (`app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java`) so `R.id.preview_or_save_edit_pdf` stays `View.GONE` before PDF load and becomes `View.VISIBLE` after successful PDF load.
3. **Additional User-Requested Dark-Theme & Rendering Polish (in-session user request)**:
   - Updated `add_img_bg.xml`, `rounder_border_edit_pdf.xml`, `edit_pdf_watermark.xml` (`preview_container`), `upl_img_bg.xml`, `bg_segment_container.xml`, `bg_segment_selected.xml`, and `bg_input_box_.xml` to use semantic theme tokens (`@color/color_surface`, `@color/color_surface_variant`, `@color/color_border`, `@color/color_primary`).
   - Updated `GenerateBitmapFromPDF.renderPage(...)` (up to `600px` max dimension over white canvas) and `edit_pdf_recylerview_item.xml` (`scaleType="fitCenter"`).
   - Added `ZoomController.setBaseFit(...)` and `EraserView.fitBitmapToView()` / `onSizeChanged(...)` so page bitmaps scale and center inside the entire `EraserView` card.

#### Re-Verification Results on `Pixel_6_API_36` (`emulator-5554`)
- `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest`: **BUILD SUCCESSFUL** in `1m 57s`.
- `am instrument` on `emulator-5554`: **OK (23 tests)** in `73.883s`:
  - `PdfEditorUiVerificationInstrumentedTest` (5/5 passed):
    1. `singlePageEditor_eraserCancelAndWatermark_workWithoutCrashAndSave` — opens `Edit_Pdf_Edit_Page` without crash, opens eraser overlay, taps `cancelEraserBtn` (closes eraser overlay), applies watermark, taps Save, verifies 1 operation committed.
    2. `singlePageEditor_rotateSaveRepeatedSaveAndDiscard_retainsStateAndSavesValidPdf` — rotates right, taps Save, repeats Save (no duplicate op), rotates again, taps Back -> Discard (rolls back 2nd op), taps `saveChangesBtn`, verifies `%PDF-` signature, 3 pages, and rotated landscape page 0.
    3. `singlePageEditor_saveAndExit_andUndoThenSave` — rotates, taps Back -> Save & Exit, re-opens, rotates, taps Undo, taps Save.
    4. `multiPageEditor_emptySelectionRejected_extractReorderDeleteAddImageAndPreview` — verifies `showPreviewBtn` `GONE` before load and `VISIBLE` after load, empty selection Extract rejected, Extract first & last (`%PDF-`, 2 pages), Save Changes after reorder/delete/add image (`%PDF-`, 3 pages), Preview (`%PDF-`, 3 pages).
    5. `themeWalkthrough_lightAndDarkMode_editorControlsVisible` — verifies `saveChangesBtn`, `showPreviewBtn`, and `extractPageTool` `View.VISIBLE` in both `MODE_NIGHT_NO` and `MODE_NIGHT_YES`.
  - `PdfViewerInstrumentedTest` (7/7 passed), `CompressionMemorySafetyInstrumentedTest` (4/4 passed), `OfficeConversionInstrumentedTest` (3/3 passed), `PdfEditorSaveExtractInstrumentedTest` (4/4 passed).
- **Not separately tested**: Interactive `Crop` button UI click in `PdfEditorUiVerificationInstrumentedTest` and UI failure-injection scenarios (navigation away mid-export / forced write failure via UI).

---

### 10. Batch 2D Final Scope & Crop Audit (`PDF_FORGE_BATCH_2D_FINAL_SCOPE_AND_CROP_AUDIT`)

#### A. Git & Working-Tree Audit
- **Branch**: `dev_phase2`, **HEAD**: `94bec9d`
- **No commits, pushes, or staging performed.**
- **Classification of Latest Changes**:
  1. **Originally Approved Batch 2D Defect Fixes**:
     - `app/src/main/res/layout/color_picker_view.xml` (lines 74, 768): Renamed `<include>` ID from `@+id/btnCancelEraser` to `@+id/colorPickerActionBtns`, resolving the P0 `ClassCastException` at `Edit_Pdf_Edit_Page.initializePage:824`. Verified by `PdfEditorUiVerificationInstrumentedTest`.
     - `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java` (`loadUi(boolean)`): Added `showPreviewBtn(isPdf_uploaded)` so `R.id.preview_or_save_edit_pdf` stays `View.GONE` before PDF load and becomes `View.VISIBLE` after load. Verified by `PdfEditorUiVerificationInstrumentedTest`.
  2. **Additional User-Requested Changes (same session, not in original 2-defect approval)**:
     - **Dark-theme XML/drawable tokens** (`add_img_bg.xml`, `rounder_border_edit_pdf.xml`, `upl_img_bg.xml`, `bg_segment_container.xml`, `bg_segment_selected.xml`, `bg_input_box_.xml`, `edit_pdf_watermark.xml` `preview_container`): Replaced hardcoded light hex/`@color/white` with `@color/color_surface`, `@color/color_surface_variant`, `@color/color_border`, `@color/color_primary`. New in latest session; low regression risk; verified via `assembleDebug` + Light/Dark mode test.
     - **Thumbnail rendering** (`GenerateBitmapFromPDF.renderPage` + `edit_pdf_recylerview_item.xml`): Changed scale from `0.2f` to `Math.min(2.0f, 600f / maxDim)` over white canvas and changed `ImageView` `scaleType` from `centerCrop` to `fitCenter` with `@color/color_surface_variant`. New in latest session; low regression risk (slightly larger LruCache entries, bounded at 600px); verified via `assembleDebug` + emulator launch.
     - **EraserView & ZoomController fit-to-card** (`EraserView.onSizeChanged`, `fitBitmapToView`, `setPageBitmap`, `resetEraser`; `ZoomController.setBaseFit`, `zoomAt`, `reset`): Fits & centers `workingBitmap` inside `EraserView` bounds. New in latest session; low regression risk (`ZoomController` is only used by `EraserView`); verified via `PdfEditorUiVerificationInstrumentedTest` + `assembleDebug`.
     - **Undo/Redo implementation** (`Edit_Pdf_Edit_Page.setUpUndoRedo`, `findAndRemoveOperationPageId`, `refreshPageAfterUndoRedo`, `hasModifiedCountsChanged`, `opPageIdMap`): Implemented previously commented-out `undo`/`redo` handlers. New in latest session; low regression risk; verified by `singlePageEditor_saveAndExit_andUndoThenSave`.
     - **Add Image crash fix** (`Edit_Pdf_Edit_Page.pickImagesLauncher` + `addImage_addImgLayout`): Guarded `activeOverlay.peek()` against empty stack (`EmptyStackException`) and posted `addImageView` bitmap updates to main-thread `handler` with `isAdded()`/null checks. New in latest session; low regression risk; verified by `singlePageEditor_saveAndExit_andUndoThenSave`.

#### B. Interactive Crop UI Verification (`emulator-5554` / `Pixel_6_API_36`)
- **Crop UI Opening & Controls**: **PASS** — Launched `EditPDF`, loaded 2-page `crop_qa_sample.pdf` (`400x600`), opened `Edit_Pdf_Edit_Page`, tapped `Crop` (`cropLayout`), verified `cropOverlay`, `cropInfoText` (`1280 × 1750 px`), `cropImageView`, and `applyBtnCropLayout` (`Apply Crop`) rendered and responded; `Apply Crop` closed `cropOverlay` and enabled `Save`.
- **Crop + Save/Export End-to-End**: **FAIL (Defect #3 — P1 Crop Coordinate Space Mismatch)**:
  - **Reproduction**: Open `EditPDF` -> load `crop_qa_sample.pdf` (`400x600`) -> select page 1 -> `Edit Text` -> `Crop` -> `Apply Crop` -> `Save` -> Back -> `Save Changes` (or `Preview`).
  - **Expected**: Cropped PDF exported to `editor_exports`/`editor_preview` with valid `%PDF-` header.
  - **Actual**: Export fails with `"Failed to export PDF"` toast (`NotificationService: Toast already killed` in logcat) and `0` files in `cache/editor_exports` / `cache/editor_preview`.
  - **Root Cause & Responsible Files/Methods**: `Edit_Pdf_Edit_Page.showCropLayout()` (lines 2045, 2085–2091) captures `CropOperation` coordinates in the high-res preview bitmap (`1280 × 1750 px`), whereas `PdfEditorExporter.renderPageItemBitmap()` (`PdfEditorExporter.java:140-145`) renders the `400 × 600` PDF page at `scale = 2.0f` (`800 × 1200 px`). `CropOperation.apply()` -> `CropRenderer.getCroppedBitmap()` (`CropRenderer.java:9-15`) calls `Bitmap.createBitmap(bitmap, cropRect.left, cropRect.top, cropRect.width(), cropRect.height())` without scaling or clamping `cropRect` to the target bitmap dimensions, throwing `IllegalArgumentException`.

#### C. Fresh Regression Run (After Final Source Edit)
- `adb -s emulator-5554 shell am instrument` across all 5 suites: **OK (23 tests)** in `79.922s`:
  - `PdfEditorUiVerificationInstrumentedTest`: **5/5 passed**
  - `PdfEditorSaveExtractInstrumentedTest`: **4/4 passed**
  - `PdfViewerInstrumentedTest`: **7/7 passed**
  - `CompressionMemorySafetyInstrumentedTest`: **4/4 passed**
  - `OfficeConversionInstrumentedTest`: **3/3 passed**

---

### 11. Batch 2D Defect #3 Crop Export Fix & Final Verification (`PDF_FORGE_BATCH_2D_CROP_EXPORT_FIX`)

#### Root Cause & Chosen Normalization Strategy
- **Root Cause**: `Edit_Pdf_Edit_Page.showCropLayout()` captured `CropOperation` pixel coordinates against the preview bitmap (`1280 × 1750 px`), while `PdfEditorExporter.renderPageItemBitmap()` renders PDF pages at `scale = Math.min(2.0f, 1800f / maxDim)` (e.g. `400 × 800` or `800 × 1200 px`). Passing the unscaled preview `Rect` to `CropRenderer.getCroppedBitmap()` -> `Bitmap.createBitmap()` caused `IllegalArgumentException` (`x + width > bitmap.width()`).
- **Normalization Contract**:
  - `CropImageView`: Added `getSourceBitmapWidth()` and `getSourceBitmapHeight()`.
  - `CropOperation`: Added `CropOperation(Rect coordinates, int sourceWidth, int sourceHeight)` (preserving `CropOperation(Rect)` for compatibility) that computes normalized `RectF` `[0..1]` ratios relative to the preview bitmap dimensions.
  - `CropRenderer`: Added `getCroppedBitmap(Bitmap bitmap, RectF normalizedRect)` which maps normalized ratios to the actual target bitmap dimensions with `Math.round(...)`, guarantees non-empty bounds (`>= 1px` width/height within `[0..targetW, 0..targetH]`), and validates both raw and normalized rectangles with explicit `IllegalArgumentException` on invalid inputs.
  - `Edit_Pdf_Edit_Page`: Updated `applyBtnCropLayout` (line 2091) to construct `new CropOperation(coordinates, cropImageView.getSourceBitmapWidth(), cropImageView.getSourceBitmapHeight())`.

#### Accepted Additional Changes Retained in Batch 2D
- Dark-theme semantic XML/drawable tokens (`add_img_bg.xml`, `rounder_border_edit_pdf.xml`, `upl_img_bg.xml`, `bg_segment_container.xml`, `bg_segment_selected.xml`, `bg_input_box_.xml`, `edit_pdf_watermark.xml`).
- Thumbnail rendering improvements (`GenerateBitmapFromPDF.renderPage`, `edit_pdf_recylerview_item.xml`).
- `EraserView` and `ZoomController` fit-to-card scaling.
- `Edit_Pdf_Edit_Page` Undo/Redo implementation (`setUpUndoRedo`).
- `Edit_Pdf_Edit_Page` Add Image `EmptyStackException` & main-thread callback fix.

#### Final Build & Regression Verification (After Final Source Edit)
- `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest`: **BUILD SUCCESSFUL** (unit tests + debug APK + androidTest APK).
- `adb -s emulator-5554 shell am instrument` across all 5 suites on `Pixel_6_API_36`: **OK (25 tests)** in `101.144s`:
  - `PdfEditorUiVerificationInstrumentedTest` (**6/6 passed**, including new `singlePageEditor_cropApplySaveAndExport_preservesCroppedRegionAndPreview` verifying cropped landscape page 0 in both Save Changes and Preview `%PDF-` outputs).
  - `PdfEditorSaveExtractInstrumentedTest` (**5/5 passed**, including new `cropOperation_coordinateVariationsAndInvalidBounds_mapAccuratelyWithoutCrash` covering edge, small, wide, large, and invalid crop bounds).
  - `PdfViewerInstrumentedTest` (**7/7 passed**).
  - `CompressionMemorySafetyInstrumentedTest` (**4/4 passed**).
  - `OfficeConversionInstrumentedTest` (**3/3 passed**).

#### Git Status
- Branch: `dev_phase2`, HEAD: `94bec9d`; all Batch 2A–2D changes preserved uncompressed/uncommitted; nothing staged, committed, or pushed.

---

## Phase 2.5 — Batch 2E: History Thumbnail Performance & Memory Caching

### 1. Architecture Before & After
- **Before**:
  - `HistoryAdapter.onBindViewHolder` submitted an uncached background task to `Executors.newFixedThreadPool(2)` on every bind.
  - `GetFirstPage.getFirstPageBitmap` allocated an unscaled full-resolution `ARGB_8888` bitmap (`page.getWidth() x page.getHeight()`) without `try-with-resources`, `getPageCount()` validation, or white background fill.
  - `HistoryFragment.refreshHistory()` called `adapter.updateList(list)` + a duplicate `adapter.notifyDataSetChanged()` on every `onResume()`.
  - Pending `Future<?>` tasks were not cancelled on `onViewRecycled`, concurrent duplicate requests were not deduplicated, and `executor` was never shut down on `onDestroyView()` / `onDestroy()`.
- **After**:
  - **`GetFirstPage.java`**: Added `getFirstPageThumbnail(Context, Uri, int maxDimensionPx)` (`DEFAULT_MAX_THUMBNAIL_DIM = 300`), rendering directly at `scale = Math.min(1f, (float) maxDimensionPx / Math.max(pageW, pageH))` over `Color.WHITE` with `try-with-resources` (`ParcelFileDescriptor`, `PdfRenderer`, `PdfRenderer.Page`) and `renderer.getPageCount() > 0` guard; `getFirstPageBitmap(Context, Uri)` delegates to `getFirstPageThumbnail(..., 300)` for compatibility.
  - **`HistoryAdapter.java`**:
    - Added bounded `LruCache<String, Bitmap>` (`CACHE_SIZE_KB = Math.max(1024, (int) (Runtime.getRuntime().maxMemory() / 1024L / 16L))` KB), measuring `bitmap.getByteCount() / 1024` KB, holding zero `Context`/`View` references, keyed by `uri + "|" + size + "|" + date + "|" + pages`.
    - Added in-flight request deduplication (`inFlightByKey`) and per-ViewHolder `PendingTarget` cancellation (`onViewRecycled` / rebind), preventing stale updates without `handler.removeCallbacksAndMessages(null)` and without unsafe `Bitmap.recycle()` on cached bitmaps.
    - Added `invalidateCacheKey(...)` on item delete, `clearCache()` on Clear-all, and `shutdown()` (safely re-creating executor if rebound after view recreation).
    - Stored `context.getApplicationContext()` instead of retaining Activity/Fragment `Context`.
  - **`HistoryFragment.java`**: Removed duplicate `notifyDataSetChanged()`, added `areHistoryListsEqual(...)` in `refreshHistory()` to skip unnecessary rebinds on unchanged history, called `HistoryAdapter.clearCache()` on Clear-all, and called `adapter.shutdown()` in `onDestroyView()`.
  - **`History.java`**: Stored `adapter` field, called `HistoryAdapter.clearCache()` on Clear-all, and called `adapter.shutdown()` in `onDestroy()`.

### 2. Modified & New Files
| File Path | Change Description | Reason |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/utils/GetFirstPage.java` | Added `getFirstPageThumbnail(..., maxDimensionPx)` with `try-with-resources`, white background, page-count check | Prevent full-res allocations & FD leaks |
| `app/src/main/java/com/harsh/pdfstudio/adapter/HistoryAdapter.java` | Added bounded `LruCache` (`maxMemory/16`), request deduplication, `onViewRecycled` cancellation, `shutdown()`, `appContext` | Smooth scrolling, reuse, bounded memory, safe lifecycle |
| `app/src/main/java/com/harsh/pdfstudio/fragments/HistoryFragment.java` | Removed duplicate `notifyDataSetChanged()`, added equality check in `refreshHistory()`, `clearCache()`, `onDestroyView()` `shutdown()` | Eliminate redundant `onResume` rebinds & thread leaks |
| `app/src/main/java/com/harsh/pdfstudio/ui/History.java` | `clearCache()` on Clear-all and `adapter.shutdown()` in `onDestroy()` | Prevent worker leaks and stale cache |
| `app/src/androidTest/java/com/harsh/pdfstudio/HistoryThumbnailCachingInstrumentedTest.java` | **New file**: 3 instrumented tests covering thumbnail scaling/errors, `LruCache` reuse/dedup/invalidation/shutdown, and 20-item `History` scroll/recreation | Deterministically verify Batch 2E |

### 3. Build & Regression Verification (After Final Source Edit)
- `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest` (after final production source edit) & `assembleDebugAndroidTest` (`BUILD SUCCESSFUL` in `57s` after final test edit).
- `adb -s emulator-5554 shell am instrument` across all 6 suites on `Pixel_6_API_36`: **OK (28 tests)** in `88.059s`:
  - `HistoryThumbnailCachingInstrumentedTest` (**3/3 passed**): `getFirstPageThumbnail_scalesBoundsPreservesAspectWhiteBgAndHandlesErrors` (1200×1600 -> 225×300, white pixel, missing/corrupt/null safety), `historyAdapter_cachesReusesDeduplicatesInvalidatesAndShutsDown` (1 render for duplicate concurrent keys, cache hit >= 1 on rebind, `<= CACHE_SIZE_KB`, key invalidation on size/date change, recycle/shutdown/recreate), `historyActivity_largeListScrollingAndRecreation_remainsStable` (20-item scroll + `recreate()`).
  - `PdfEditorUiVerificationInstrumentedTest` (**6/6 passed**).
  - `PdfEditorSaveExtractInstrumentedTest` (**5/5 passed**).
  - `PdfViewerInstrumentedTest` (**7/7 passed**).
  - `CompressionMemorySafetyInstrumentedTest` (**4/4 passed**).
  - `OfficeConversionInstrumentedTest` (**3/3 passed**).

### 4. Git Information
- Branch: `dev_phase2`, HEAD: `94bec9d`; all Batch 2A–2E changes preserved uncommitted; nothing staged, committed, or pushed.

---

## Phase 2.6 — Batch 2F: SAF URI Permission Persistence

### 1. Implementation Summary
- **`SafUriPermissionHelper.java`** *(new)*:
  - Added `addPersistableReadFlags(Intent)` (`FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_PERSISTABLE_URI_PERMISSION`).
  - Added `persistReadPermission(Context, Intent)` and `persistReadPermission(Context, Uri, int)` handling both `getData()` and `getClipData()`, verifying both read and persistable flags on the returned `Intent` before calling `takePersistableUriPermission`, skipping duplicate grants via `hasPersistedReadPermission`, and safely catching `SecurityException | UnsupportedOperationException | IllegalArgumentException` for non-persistable providers (`FileProvider`, `file://`, etc.).
  - Added `isUriReadable(Context, Uri)` using `openFileDescriptor(uri, "r")` / `openInputStream(uri)` with `try-with-resources`.
- **Picker Intent Flags**:
  - Updated `PDF_Picker.java`, `Image_picker.java`, and `MergePdfActivity.java` (`onAddPdfClick`) to attach `FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_PERSISTABLE_URI_PERMISSION`.
- **Picker Result Handlers**:
  - Integrated `SafUriPermissionHelper.persistReadPermission(...)` in `ToolsFragment`, `MoreTools`, `MergePdfActivity`, `SplitPdf_Inp_Frag`, `Compress_pdf_Inp_Frag`, `Edit_pdf_Inp_frag` (both `pdfLauncher` and `pickImagesLauncher`), `BaseInpFragment_rev_rot_pdf`, `InpFrag_ImgFromPDF`, `InputFrag_Edit_Img`, `CreatePDF`, `Edit_Pdf_Edit_Page`, `Docx_Pdf_Inp_Frag`, and `Pptx_Pdf_Inp_Frag`.
- **Critical History URI Fix (`SaveFile.java`)**:
  - Fixed `SaveFile.savePDF(...)` line 77 to store `downloadUri.toString()` (the newly created `MediaStore.Downloads` output URI) in `recent_files` instead of the temporary input `uri.toString()`.
- **History / Home Accessibility Feedback (`HistoryAdapter.java`, `HomeFragment.java`)**:
  - Added click-time `SafUriPermissionHelper.isUriReadable(v.getContext(), uri)` guard on `viewPdf` / `pdfView` clicks (zero scroll/thumbnail overhead) showing `"File is no longer accessible or permission was revoked"` Toast instead of launching `PdfViewerActivity` on inaccessible/revoked/deleted entries.

### 2. Modified & New Files
| File Path | Change Description | Reason |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/utils/SafUriPermissionHelper.java` | **New file**: Centralized SAF flag, persistable grant, permission check, and readability helper | Eliminate duplicated `try/catch` and unsafe grants |
| `PDF_Picker.java`, `Image_picker.java`, `MergePdfActivity.java` | Added `SafUriPermissionHelper.addPersistableReadFlags(intent)` | Enable persistable read grants from `ACTION_OPEN_DOCUMENT` |
| `ToolsFragment.java`, `MoreTools.java`, `MergePdfActivity.java`, `SplitPdf_Inp_Frag.java`, `Compress_pdf_Inp_Frag.java`, `Edit_pdf_Inp_frag.java`, `BaseInpFragment_rev_rot_pdf.java`, `InpFrag_ImgFromPDF.java`, `InputFrag_Edit_Img.java`, `CreatePDF.java`, `Edit_Pdf_Edit_Page.java`, `Docx_Pdf_Inp_Frag.java`, `Pptx_Pdf_Inp_Frag.java` | Called `SafUriPermissionHelper.persistReadPermission(...)` on single and `ClipData` picker results | Retain read access across process death/restarts |
| `app/src/main/java/com/harsh/pdfstudio/utils/SaveFile.java` | Stored `downloadUri.toString()` in `recent_files` | Ensure History references persisted `MediaStore` output |
| `HistoryAdapter.java`, `HomeFragment.java` | Added click-time `isUriReadable(...)` check + Toast feedback | Handle revoked/deleted History entries gracefully |
| `app/src/androidTest/java/com/harsh/pdfstudio/SafUriPermissionInstrumentedTest.java` | **New file**: 4 instrumented tests for picker flags, null/ClipData/non-persistable URIs, `SaveFile` MediaStore persistence after temp deletion + `History` reload, and inaccessible entry click | Verify Batch 2F on `emulator-5554` |

### 3. Build & Full Regression Verification (After Final Source Edit)
- `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest`: **BUILD SUCCESSFUL** in `1m 1s`.
- `adb -s emulator-5554 shell am instrument` across all 7 suites on `Pixel_6_API_36`: **OK (32 tests)** in `93.853s`:
  - `SafUriPermissionInstrumentedTest`: **4/4 passed**
  - `HistoryThumbnailCachingInstrumentedTest`: **3/3 passed**
  - `PdfEditorUiVerificationInstrumentedTest`: **6/6 passed**
  - `PdfEditorSaveExtractInstrumentedTest`: **5/5 passed**
  - `PdfViewerInstrumentedTest`: **7/7 passed**
  - `CompressionMemorySafetyInstrumentedTest`: **4/4 passed**
  - `OfficeConversionInstrumentedTest`: **3/3 passed**

### 4. Remaining Limitations / Manual QA Scope
- Emulator instrumentation covers picker intent flags, `SafUriPermissionHelper` non-persistable/null/`ClipData`/readability contracts, `SaveFile` `MediaStore` URI persistence across temp-cache deletion & `History` recreation, and inaccessible History click feedback. True kernel-level `DocumentsProvider` permission persistence across device reboot or cloud providers (Google Drive / external Files provider) requires manual QA on a real/external provider.

### 5. Git Information
- Branch: `dev_phase2`, HEAD: `94bec9d`; all Batch 2A–2F changes preserved uncommitted; nothing staged, committed, or pushed.


---

## Batch 2H-1 — P0 Add Image Crash, PdfRenderer Thread Safety, and Rendering Safety

- **Task ID**: `PDF_FORGE_BATCH_2H_1_P0_RENDERING_SAFETY`
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Branch / HEAD**: `dev_phase2` / `94bec9d` (unchanged; nothing staged, committed, or pushed; all prior user and Batch 2A–2F changes preserved; no Room migration files present or modified).

### 1. Files Modified & Added
| File Path | Change | Purpose |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/utils/PdfRendererLock.java` | **New file** | Per-`PdfRenderer` `WeakHashMap` monitor so all callers serialize `openPage()`/`render()`/`Page.close()` on the same renderer instance without blocking unrelated renderers |
| `app/src/main/java/com/harsh/pdfstudio/utils/GenerateBitmapFromPDF.java` | Updated | Replaced per-instance `pdfLock` with `PdfRendererLock.forRenderer(pdfRenderer)`; guarded `getPageCount()` inside lock and caught `IllegalStateException`/`IllegalArgumentException` |
| `app/src/main/java/com/harsh/pdfstudio/creation/PdfEditorExporter.java` | Updated | Switched `renderPageItemBitmap` to `PdfRendererLock.forRenderer(pdfRenderer)` with `getPageCount()` inside the critical section (lock released before PDFBox export/file I/O) |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java` | Updated | Replaced `activeOverlay = null;` in `applyAddImage` with `popOverlayIfTop(addImageOverlay);`, added `popOverlayIfTop` on cancel/back, posted `addImageView.setPageBitmap` to `handler`, and switched to `convertViewToNormalizedBounds` |
| `app/src/main/java/com/harsh/pdfstudio/custom_view/AddImageView.java` | Updated | Added `convertViewToNormalizedBounds(RectF)` mapping `(viewBounds - pageBounds.{left,top}) / pageBounds.{width,height}` and delegated `convertViewToPdfBounds` |
| `app/src/main/java/com/harsh/pdfstudio/operations/AddImageOperation.java` | Updated | Declared `throws IOException` on `apply(...)` to propagate decode/bounds failures to main-thread callers |
| `app/src/main/java/com/harsh/pdfstudio/renderer/AddImageRenderer.java` | Updated | Removed worker-thread `Toast`, threw `IOException` on missing/corrupt URI or invalid bounds, recycled decoded overlay bitmap in `finally`, and replaced `width/height` `scaleFactor` with `mapNormalizedBoundsToBitmap(normalizedBounds, bitmapWidth, bitmapHeight)` |
| `app/src/main/java/com/harsh/pdfstudio/adapter/EditPDF_adap.java` | Updated | Guarded `bitmapCache.put(itemId, bitmap)` against `null`/recycled bitmaps and checked `!cached.isRecycled()` on bind |
| `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H1RenderingSafetyInstrumentedTest.java` | **New file** | 6 instrumented tests validating all 5 Batch 2H-1 fixes on `emulator-5554` |

### 2. Build & Verification Results (After Final Source Edit)
- `.\gradlew.bat --no-daemon testDebugUnitTest installDebug installDebugAndroidTest`: **BUILD SUCCESSFUL** (`1m 5s`; `testDebugUnitTest`: **17/17 passed**, 0 failed, 0 skipped).
- `adb.exe -s emulator-5554 shell am instrument` across 3 editor suites (`Pixel_6_API_36`): **OK (17 tests)** in `57.142s`:
  - `Batch2H1RenderingSafetyInstrumentedTest`: **6/6 passed**
  - `PdfEditorUiVerificationInstrumentedTest`: **6/6 passed**
  - `PdfEditorSaveExtractInstrumentedTest`: **5/5 passed**


---

## Batch 2H-2 — P1 Editor Correctness & Undo/Redo

- **Task ID**: `PDF_FORGE_BATCH_2H_2_EDITOR_CORRECTNESS_UNDO_REDO`
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Branch / HEAD**: `dev_phase2` / `94bec9d` (unchanged; nothing staged, committed, or pushed; all prior Batch 2A–2H-1 and user changes preserved).

### 1. Files Modified & Added
| File Path | Change | Purpose |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/operations/AddImageOperation.java` | Updated | Deep-copied `List<AddImageObject>` and each mutable `RectF` bounds into `Collections.unmodifiableList(snapshot)` with zero bitmap duplication; exposed `getAddImageObjectList()` |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java` | Updated | Added null guard + `redoStack.clear()` in `addOperation(PageOperation)` and Watermark apply; added duplicate-push guard in `exportLayout()` and `popOverlayIfTop(exportLayout)` in `back_arrow_export_page` |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java` | Updated | Extracted `addImagesToPageList(List<Uri>)` to push a single `undoPagesStack` snapshot before appending single/multiple picked image URIs and clear `redoPagesStack` (no-op on empty/cancelled results) |
| `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H2EditorCorrectnessInstrumentedTest.java` | **New file** | 4 instrumented tests validating `AddImageOperation` isolation, Undo→New Edit→Redo stack clearing, multi-image page-list Undo/Redo, and `exportLayout` overlay stack synchronization |

### 2. Build & Verification Results (After Final Source Edit)
- `.\gradlew.bat --no-daemon testDebugUnitTest installDebug installDebugAndroidTest`: **BUILD SUCCESSFUL** in `1m 21s` (`testDebugUnitTest`: **17/17 passed**, 0 failed, 0 skipped).
- `adb.exe -s emulator-5554 shell am instrument` on `Pixel_6_API_36`: **OK (21 tests)** in `108.917s`:
  - `Batch2H2EditorCorrectnessInstrumentedTest`: **4/4 passed**
  - `Batch2H1RenderingSafetyInstrumentedTest`: **6/6 passed**
  - `PdfEditorUiVerificationInstrumentedTest`: **6/6 passed**
  - `PdfEditorSaveExtractInstrumentedTest`: **5/5 passed**


---

## Batch 2H-3 — Sign Functionality

- **Task ID**: `PDF_FORGE_BATCH_2H_3_SIGN_FUNCTIONALITY`
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Branch / HEAD**: `dev_phase2` / `94bec9d` (unchanged; nothing staged, committed, or pushed; all prior Batch 2A–2H-2 and user changes preserved).

### 1. Files Modified & Added
| File Path | Change | Purpose |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/custom_view/SignaturePadView.java` | **New file** | Vector `Path`-backed freehand signature view with smooth quadratic Bezier curves, configurable ink color & stroke width, `undoLastStroke()`, `clear()`, `hasSignature()`, and `exportTrimmedBitmap()` (`ARGB_8888`, transparent background, tight stroke bounds + padding) |
| `app/src/main/res/layout/dialog_signature_pad.xml` | **New file** | Material 3 light/dark-theme-aware signature drawing dialog (`Draw Signature`, Undo, Clear, Black/Blue/Red ink swatches, white drawing card, Cancel, Place Signature) |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java` | Updated | Wired `sign.setOnClickListener(...)` to `showSignatureDialog()`; saves trimmed transparent PNG atomically to `cacheDir/signatures/sig_<UUID>.png` on worker thread and preloads it into `addImageLayout(Uri)` -> `AddImageView` -> `AddImageOperation` (`undoStack`/`redoStack` + `PdfEditorExporter`); resets `addedImageUri` and `addImageView.clearTrash()` on entering `addImageLayout(...)` and after `applyAddImage` so consecutive Sign / Add Image sessions do not duplicate prior overlays; dismisses `activeSignatureDialog` in `onDestroyView()` |
| `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H3SignInstrumentedTest.java` | **New file** | 4 instrumented tests covering `SignaturePadView` (strokes, undo, clear, empty rejection, `ARGB_8888`, transparent corners, ink color, trimming), full Sign -> Cancel -> Place -> Undo/Redo -> `PdfEditorExporter` PDF ink verification, null-bitmap `IOException` safety, and consecutive signature overlay reset + stale `redoStack` clearing + 45° rotation on landscape PDF pages |

### 2. Known Architectural Limitation
- `PdfEditorExporter` rasterizes PDF pages and embeds JPEG-encoded page images; signatures composite cleanly onto the white-backed page bitmap and export visually in valid PDFs, while original selectable text/vectors are not preserved (pre-existing Batch 2D/2H limitation).
- Signature PNG files under `cacheDir/signatures/` are retained while active `AddImageOperation`s reference them; editor-wide temp-file cleanup is coordinated with Batch 2H-4.

### 3. Build & Verification Results (After Final Source Edit)
- `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug installDebug installDebugAndroidTest`: **BUILD SUCCESSFUL** (`testDebugUnitTest`: **17/17 passed**, 0 failed, 0 skipped).
- `adb.exe -s emulator-5554 shell am instrument` on `emulator-5554` (`Pixel_6_API_36`): **25/25 passed** (0 failures, 0 errors, 0 skipped):
  - `Batch2H3SignInstrumentedTest`: **OK (4 tests)** in `19.118s`
  - `Batch2H1RenderingSafetyInstrumentedTest`: **OK (6 tests)** in `9.728s`
  - `Batch2H2EditorCorrectnessInstrumentedTest`: **OK (4 tests)** in `11.278s`
  - `PdfEditorUiVerificationInstrumentedTest`: **OK (6 tests)** in `30.164s`
  - `PdfEditorSaveExtractInstrumentedTest`: **OK (5 tests)** in `1.903s`


---

## Batch 2H-4A1 — PDF Renderer & File-Descriptor Ownership and Adapter Context Fix

- **Task ID**: `PDF_FORGE_BATCH_2H_4A1_RENDERER_FD_OWNERSHIP`
- **Batch / Phase**: Phase 2 — Batch 2H-4A1
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Initial / Final Branch & HEAD**: `dev_phase2` / `94bec9dbad54af0b5205b0cf2b818c95b23cd4ad` (unchanged)
- **Initial / Final Git Status**: `79` -> `80` lines in `git status --short` (only addition outside already-untracked paths is `SplitPdf_Inp_Frag.java`); zero staged files (`git diff --cached --name-status` empty).

### 1. Exact Files Changed and Why
| File Path | Change | Purpose |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/utils/PdfRendererLock.java` | Updated (untracked `??` from 2H-1) | Added weak closed-state tracking (`isClosed(...)`) and `closeSafely(PdfRenderer, ParcelFileDescriptor)` to mark closure started immediately, wait for active renders under `forRenderer(renderer)`, close `PdfRenderer` before its `ParcelFileDescriptor` in `finally`, prevent double-close, and close partial PFDs when `renderer == null` |
| `app/src/main/java/com/harsh/pdfstudio/model/Store_pdf_VM_edt_pdf_inp_frag.java` | Modified (`M`) | Added `pdfFileDescriptor` retention, explicit ownership flag (`ownsRendererResources`), `setPdfResources(...)`, `getActivePdfRenderer()`, `releaseOwnedPdfResources()`, and `@Override onCleared()` closing VM-owned `(PdfRenderer, ParcelFileDescriptor)` without double-closing externally owned test renderers |
| `app/src/main/java/com/harsh/pdfstudio/adapter/EditPDF_adap.java` | Modified (`M`) | Removed stored `Context` field (`this.context`), updated `Glide.with(holder.pagePreview)`, added single-arg `EditPDF_adap(PdfRenderer)` plus `@Deprecated` 2-arg compatibility constructor, made `pdfRenderer` `volatile` with `clearRenderer()`, and gated background renders via `PdfRendererLock.isClosed(...)` |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java` | Modified (`M`) | Updated `settingUpAdapter()` to release prior owned VM/adapter resources, clean partial initialization failures (`PdfRendererLock.closeSafely(openedRenderer, openedPfd)` / `releaseOwnedPdfResources()`), construct `EditPDF_adap(openedRenderer)`, transfer `(openedRenderer, openedPfd)` ownership to ViewModel, and read `getActivePdfRenderer()` cleanly in `onViewCreated()` / `exportAndSavePages()` |
| `app/src/main/java/com/harsh/pdfstudio/fragments/SplitPdf_Inp_Frag.java` | Modified (`M`) | Updated `closeRendererResources()` to detach RecyclerView adapter (`setAdapter(null)`), shut down `Split_PDF_Adap_1`, and close `activePdfRenderer` + `activePfd` via `PdfRendererLock.closeSafely(...)`; added partial-open `openedPfd` cleanup in `updateUi()` `catch` |
| `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H4A1RendererOwnershipInstrumentedTest.java` | **New file** | Added 5 deterministic instrumented tests verifying `ViewModel.onCleared()`, `closeSafely` lock serialization & close ordering (`renderer` before `PFD`), PDF replacement + corrupt-file `/proc/self/fd` cleanup, zero `Context`/`Activity`/`Fragment`/`View` retention on `EditPDF_adap` + rendering functionality, and Split PDF lock-synchronized closure |
| `report.md` | Appended | Appended Batch 2H-4A1 report while preserving all earlier batch reports |

### 2. Ownership, Locking, Replacement, and Context Design
- **Renderer / PFD Ownership**: `Store_pdf_VM_edt_pdf_inp_frag` is the single lifecycle owner of `(PdfRenderer, ParcelFileDescriptor)` across `EditPDF` / `Edit_pdf_Inp_frag` / `Edit_Pdf_Edit_Page` back-stack transitions and configuration changes. `setPdfResources(...)` marks ViewModel ownership (`ownsRendererResources = true`) and atomically retires any prior owned pair. Direct external field assignment (used by legacy test fixtures) keeps `ownsRendererResources = false` so `try-with-resources` owners never suffer double-close.
- **Locking & Close Order**: `PdfRendererLock.closeSafely(renderer, pfd)` immediately records `renderer` in `CLOSED_RENDERERS` under `LOCKS` so newly scheduled adapter/export tasks bail out before calling `PdfRenderer`, then acquires `forRenderer(renderer)` to wait for any active `openPage()`/`render()`/`Page.close()`, closes `renderer` (if not already closed), and closes `pfd` in `finally` inside the same monitor.
- **Partial Initialization & Replacement**: Both `Edit_pdf_Inp_frag.settingUpAdapter()` and `SplitPdf_Inp_Frag.updateUi()` detach the old adapter and release prior resources before storing new ones, and close any opened `ParcelFileDescriptor` / `PdfRenderer` if construction or setup fails mid-way.
- **Adapter Context Removal**: `EditPDF_adap` retains no `Context`, `Activity`, `Fragment`, or `View` fields; inflation uses `viewGroup.getContext()` and image loading uses `Glide.with(holder.pagePreview)`.

### 3. Tests Added & Exact Execution Results
- **Build & Unit Tests**: `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug` -> **BUILD SUCCESSFUL**; `testDebugUnitTest`: **17/17 passed** (0 failures, 0 errors, 0 skipped: `ExampleUnitTest`=1, `GeneratePdfLayoutTest`=5, `OfficeConversionValidatorTest`=4, `OfficePreviewExtractorTest`=6, `RotatingPdfAngleTest`=1).
- **Instrumented Tests on `emulator-5554` (`Pixel_6_API_36`)**: **30/30 passed** (0 failures, 0 errors, 0 skipped):
  - `Batch2H4A1RendererOwnershipInstrumentedTest`: **OK (5 tests)** in `13.012s`
  - `Batch2H1RenderingSafetyInstrumentedTest`: **OK (6 tests)** in `13.988s`
  - `Batch2H2EditorCorrectnessInstrumentedTest`: **OK (4 tests)** in `11.447s`
  - `Batch2H3SignInstrumentedTest`: **OK (4 tests)** in `9.312s`
  - `PdfEditorUiVerificationInstrumentedTest`: **OK (6 tests)** in `29.694s`
  - `PdfEditorSaveExtractInstrumentedTest`: **OK (5 tests)** in `1.42s`
- **Tests Not Executed & Reason**: Unrelated non-editor instrumented suites (`CompressionMemorySafetyInstrumentedTest`, `HistoryThumbnailCachingInstrumentedTest`, `OfficeConversionInstrumentedTest`, `PdfViewerInstrumentedTest`, `SafUriPermissionInstrumentedTest`, `GeneratePdfAndOfficeInstrumentedTest`, `ExampleInstrumentedTest`) were not run because Batch 2H-4A1 is strictly scoped to editor and Split PDF renderer/FD/adapter ownership.

### 4. Remaining Risks, Limitations & Deferred Work
- **Executor / Fragment Lifecycle (Deferred to Batch 2H-4A2)**: `Edit_Pdf_Edit_Page.executorService` and `Edit_pdf_Inp_frag.executor` do not yet shut down on teardown, and `GenerateBitmapFromPDF.renderHighQualPage` callers inside `Edit_Pdf_Edit_Page` (`GeneratePdfBitmap`) still lack exception propagation/null-bitmap handling if `PdfRenderer` closes mid-session; `PdfRendererLock.isClosed(...)` + `IllegalStateException` guards prevent native crashes in the meantime.
- **Deferred Scope Respected (2H-4A2 / 2H-4B)**: Watermark `activeOverlay = null`, `imageLauncher` ordering, overlay/dialog lifecycle, signature temporary PNG cleanup, bitmap cache/recycle cleanup, adapter `Future` cancellation, stream leaks in unrelated utilities, and Room migrations remain untouched.

### 5. Safety Confirmations
- All Room migration / existing user-owned and prior Batch 2 changes were preserved untouched.
- Zero files staged, committed, pushed, reset, reverted, or cleaned (`git diff --cached --name-status` empty).

### 6. Corrective Implementation (`PDF_FORGE_BATCH_2H_4A1_FIX_RENDERER_CLOSE_RACE` — `DEF-4A1-1`)
- **Defect Addressed & Root Cause**: `DEF-4A1-1` — Pre-lock `PdfRendererLock.isClosed(...)` checks in callers did not prevent a worker that passed the pre-lock check (or skipped it, like `Split_PDF_Adap_1`) from entering `synchronized (lock)` after `closeSafely()` closed the `PdfRenderer` and still invoking `pdfRenderer.getPageCount()`.
- **Corrected Invariant**: Every shared `PdfRenderer`-accessing critical section now checks `PdfRendererLock.isClosed(pdfRenderer)` **immediately after acquiring `synchronized (PdfRendererLock.forRenderer(pdfRenderer))`**, before calling `getPageCount()`, `openPage()`, `render()`, or `Page.close()`.
- **Files Changed**:
  - `app/src/main/java/com/harsh/pdfstudio/utils/GenerateBitmapFromPDF.java`: Added in-lock `PdfRendererLock.isClosed(pdfRenderer)` guards inside `renderPage()` (returns `null`), `renderHighQualPage()` (returns `null`), and `getScaleFactor()` (returns `-1f`); verified callers (`EditPDF_adap`, `Split_PDF_Adap_1`, `Edit_Pdf_Edit_Page`) safely accept `null` / `-1f` without crashes.
  - `app/src/main/java/com/harsh/pdfstudio/creation/PdfEditorExporter.java`: Added in-lock `PdfRendererLock.isClosed(pdfRenderer)` guard inside `renderPageItemBitmap()` throwing `IOException("PdfRenderer is closed or unavailable")`, preserving `exportPagesToPdf()` try-with-resources and partial `outputFile` cleanup.
  - `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H4A1RendererOwnershipInstrumentedTest.java`: Added deterministic latch-synchronized test `preLockRace_closedInsideMonitor_exitsSafelyInGenerateBitmapFromPdfAndExporter` reproducing the exact `worker passes pre-lock check -> closeSafely closes renderer/PFD -> worker acquires monitor` interleaving across both `GenerateBitmapFromPDF` and `PdfEditorExporter`.
- **Corrective Build & Verification Results**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest`: **BUILD SUCCESSFUL** (`testDebugUnitTest`: **17/17 passed**, 0 failed, 0 skipped).
  - `adb.exe -s emulator-5554 shell am instrument` on `Pixel_6_API_36`: **31/31 passed** (0 failures, 0 errors, 0 skipped):
    - `Batch2H4A1RendererOwnershipInstrumentedTest`: **OK (6 tests)** in `12.01s`
    - `Batch2H1RenderingSafetyInstrumentedTest`: **OK (6 tests)** in `8.782s`
    - `Batch2H2EditorCorrectnessInstrumentedTest`: **OK (4 tests)** in `11.37s`
    - `Batch2H3SignInstrumentedTest`: **OK (4 tests)** in `9.864s`
    - `PdfEditorUiVerificationInstrumentedTest`: **OK (6 tests)** in `31.922s`
    - `PdfEditorSaveExtractInstrumentedTest`: **OK (5 tests)** in `1.744s`
- **Remaining Limitations & Scope Confirmation**: `DEF-4A1-2` (redundant `closePfdQuietly` on concurrent `closeSafely`), `Edit_Pdf_Edit_Page` executor/overlay lifecycle, bitmap recycling, and signature temp cleanup remain untouched for Batch 2H-4A2 / 2H-4B. Branch/HEAD (`dev_phase2` / `94bec9dbad54af0b5205b0cf2b818c95b23cd4ad`), Room migrations, and pre-existing user changes preserved; zero staging, commits, or pushes.


---

## Batch 2H-4A2 — Async Lifecycle, Main-Thread Safety, Signature Cancellation & Overlay Correctness

- **Task ID**: `PDF_FORGE_BATCH_2H_4A2_ASYNC_LIFECYCLE_OVERLAY_CORRECTNESS`
- **Batch / Phase**: Phase 2 — Batch 2H-4A2
- **Status**: `IMPLEMENTATION_COMPLETED_WITH_LIMITATIONS`
- **Repository / Branch / HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` / `dev_phase2` / `94bec9dbad54af0b5205b0cf2b818c95b23cd4ad` (unchanged)
- **Git Status**: `80` lines in `git status --short`; `0` staged files (`git diff --cached --name-status` empty); all Room migration and existing user-owned work preserved.

### 1. Exact Files Modified / Added
| File Path | Change | Reason |
|---|---|---|
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java` | Modified (`M`) | Added `isViewAlive`/`isFragmentDestroyed`/`isUiAlive()` guards; `handler` cleanup + `DecorView` insets listener cleanup in `onDestroyView()`; `executorService.shutdownNow()` in `onDestroy()`; fixed `GeneratePdfBitmap` main-thread `appContext`/`width`/`renderer` capture, `completeExceptionally`, and null-bitmap guard; fixed `loadPage()`, `handleModifiedPage()` (null `PageItem` for `Source.IMAGE`), `handleImageSelection()`, `applyOperations()`, `saveOrDiscardChanges()`, and `exportLayout()` worker-thread `requireContext()`/`Toast` crashes & `OutOfMemoryError` loader hangs; implemented monotonic `signatureRequestCounter`/`activeSignatureRequestId` cancellation token for `showSignatureDialog()`; replaced `activeOverlay = null` in `showWatermarkLayout()` with `popOverlayIfTop(watermarkOverlay)` + `pushOverlay(...)`; fixed `imageLauncher()` `ADD_IMAGE` ordering and `onBackPressedBtn()` overlay/save-discard/AddText/AddImage unwinding |
| `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java` | Modified (`M`) | Added `isDestroyed` + `onDestroy()` `executor.shutdownNow()`; removed `requireContext()` from `pdfLauncher` worker; guarded `pdfLauncher`/`exportAndSavePages` UI callbacks with `isDestroyed`/`isAdded()`/`getView() != null` and `OutOfMemoryError` recovery; detached `recyclerView.setAdapter(null)` + cleared `handler` in `onDestroyView()`; removed duplicate `shareData_adap` LiveData observers & guarded `adapter != null` on PDF replacement; shut down replaced `EditPDF_adap` |
| `app/src/main/java/com/harsh/pdfstudio/adapter/EditPDF_adap.java` | Modified (`M`) | Added `isShutdown` + `shutdown()` (`clearRenderer()`, `listener = null`, `handler.removeCallbacksAndMessages(null)`, `executorService.shutdownNow()`) and gated background renders/callbacks cleanly |
| `app/src/main/java/com/harsh/pdfstudio/model/Store_pdf_VM_edt_pdf_inp_frag.java` | Modified (`M`) | Updated `onCleared()` to call `adapter.shutdown()` when the owning ViewModel clears (preserving Batch 2H-4A1 renderer/PFD ownership) |
| `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H4A2AsyncOverlayLifecycleInstrumentedTest.java` | **New file** | Added 4 deterministic instrumented tests covering Watermark->Crop->Watermark-Back->System-Back overlay transitions, `addImageLayout(uri)` URI preservation & `AddImageOperation` commit, `CountDownLatch`-gated Sign dialog cancel-during-PNG-save, and `GeneratePdfBitmap` exceptional completion + Fragment/ViewModel executor shutdown |
| `report.md` | Appended | Appended Batch 2H-4A2 section without altering prior reports |

### 2. Design Decisions
- **Executor Ownership**: `Edit_Pdf_Edit_Page.executorService` and `Edit_pdf_Inp_frag.executor` shut down in `onDestroy()` (while `handler.removeCallbacksAndMessages(null)` runs in `onDestroyView()` so back-stack navigation preserves Fragment worker executors until permanent destruction). `EditPDF_adap.executorService` is owned by `Store_pdf_VM_edt_pdf_inp_frag` and shut down in `ViewModel.onCleared()` (or when replaced in `Edit_pdf_Inp_frag.settingUpAdapter()`).
- **Main-Thread Safety**: Captured `Application` context, view dimensions, and `PdfRenderer` snapshots on the main thread before submitting background tasks; all UI updates and `LruCache` writes run on the main thread guarded by `isUiAlive()` / `!isDestroyed && isAdded() && getView() != null`.
- **Signature Cancellation (`DEF-2H3-P2`)**: `applyBtn` increments `signatureRequestCounter` -> `activeSignatureRequestId`. Cancel button, `onCancelListener`, `onDismissListener`, or `onDestroyView()` resets `activeSignatureRequestId = -1L`. Completion checks `isUiAlive() && activeSignatureRequestId == requestId && activeSignatureDialog == dialog && dialog.isShowing()` before dismissing and opening `addImageLayout(finalSigUri)`.
- **Overlay State & `ADD_IMAGE`**: `pushOverlay(...)` + `popOverlayIfTop(...)` prevent `activeOverlay` nulling/duplication; `imageLauncher()` opens `addImageLayout(data.getData())` when `addImageOverlay` is not already top, avoiding clearing `addedImageUri` after appending.

### 3. Build & Verification Results
- **Unit Tests & Build**: `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest` -> **BUILD SUCCESSFUL**; `testDebugUnitTest`: **17/17 passed** (`ExampleUnitTest`=1, `GeneratePdfLayoutTest`=5, `OfficeConversionValidatorTest`=4, `OfficePreviewExtractorTest`=6, `RotatingPdfAngleTest`=1).
- **Instrumented Tests on `emulator-5554` (`Pixel_6_API_36`)**: **35/35 passed** (0 failures, 0 errors, 0 skipped):
  - `Batch2H4A2AsyncOverlayLifecycleInstrumentedTest`: **OK (4 tests)** in `15.585s`
  - `Batch2H4A1RendererOwnershipInstrumentedTest`: **OK (6 tests)** in `9.115s`
  - `Batch2H1RenderingSafetyInstrumentedTest`: **OK (6 tests)** in `9.578s`
  - `Batch2H2EditorCorrectnessInstrumentedTest`: **OK (4 tests)** in `9.859s`
  - `Batch2H3SignInstrumentedTest`: **OK (4 tests)** in `9.959s`
  - `PdfEditorUiVerificationInstrumentedTest`: **OK (6 tests)** in `25.953s`
  - `PdfEditorSaveExtractInstrumentedTest`: **OK (5 tests)** in `1.695s`
- **Tests Not Executed & Limitations**: Non-editor instrumented suites (`CompressionMemorySafety`, `HistoryThumbnailCaching`, `OfficeConversion`, `PdfViewer`, `SafUriPermission`, `GeneratePdfAndOffice`, `ExampleInstrumentedTest`) were not executed in this editor-scoped batch. `pickImagesLauncher` OS activity-result dispatch for `ADD_IMAGE` was verified by code inspection and via `addImageLayout(uri)` directly rather than mocking `ActivityResultLauncher`. Bitmap recycling/eviction, signature PNG cleanup (`cacheDir/signatures/`), adapter `Future` cancellation, and stream/PDFBox cleanup remain deferred to **Batch 2H-4B**.

### 4. Safety Confirmations
- Room migration files and existing user-owned changes preserved untouched.
- Zero files staged, committed, pushed, reset, reverted, or discarded (`git diff --cached --name-status` empty).

### 5. Corrective Pass (`PDF_FORGE_BATCH_2H_4A2_CORRECTIVE_ASYNC_COMPLETION_LIFECYCLE`)
- **Status**: `IMPLEMENTATION_COMPLETED_WITH_LIMITATIONS` (all 3 verified defects `DEF-4A2-1`, `DEF-4A2-2`, and `DEF-4A2-3` addressed; Batch 2H-4A2 awaits independent verification before closure).
- **Exact Files Modified**:
  - `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java`:
    - **`DEF-4A2-1` (P2)**: Updated `showCropLayout()`, `addTextLayout()`, and `eraserLayout()` to post all `modifiedBitmaps.put(...)`, `item.setDirty(...)`, and View mutations onto `handler.post(...)` guarded by `isUiAlive()`, active overlay visibility, `currentPageitem.getId() == targetItemId`, and `!bitmap.isRecycled()`, and added `.exceptionally(...)` UI Toast error handlers.
    - **`DEF-4A2-2` (P2)**: Updated `GeneratePdfBitmap()` to call `future.complete(resultBitmap)` immediately on the worker thread before posting `handler.post(() -> { if (isUiAlive() && !resultBitmap.isRecycled()) cachedBitmap.put(...); })`, ensuring `onDestroyView()`'s `handler.removeCallbacksAndMessages(null)` never leaves `CompletableFuture` callers hanging while preserving main-thread `cachedBitmap`/View ownership.
  - `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H4A2AsyncOverlayLifecycleInstrumentedTest.java`:
    - **`DEF-4A2-3` (P3)**: Extended `signatureDialog_cancelDuringBackgroundSave_andSupersededSave_neverOpensStaleOverlay` with Part B testing Request #1 cancelled -> Request #2 active -> Request #1 completing first (`waitForIdleSync()`) while Request #2's dialog & `activeSignatureRequestId` remain intact and `addImageOverlay` stays `GONE`, followed by Request #2 committing 1 `AddImageOperation`.
    - **`DEF-4A2-1` & `DEF-4A2-2`**: Added `generatePdfBitmap_completesFutureWhenHandlerCallbacksRemoved_andCropTextEraserGuardDestroyedView` using deterministic `CountDownLatch` gates and `detach().commitNow()` (`onDestroyView()`) proving `GeneratePdfBitmap` future completes when `Handler` callbacks are purged (`cachedBitmap` untouched), and destroyed-view `Crop` completion does not mutate `modifiedBitmaps` or `item.isDirty()`.
- **Corrective Build & Verification Results**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest`: **BUILD SUCCESSFUL**; `testDebugUnitTest`: **17/17 passed** (`ExampleUnitTest`=1, `GeneratePdfLayoutTest`=5, `OfficeConversionValidatorTest`=4, `OfficePreviewExtractorTest`=6, `RotatingPdfAngleTest`=1).
  - Instrumented Tests on `emulator-5554` (`Pixel_6_API_36`): **36/36 passed** (0 failures, 0 errors, 0 skipped):
    - `Batch2H4A2AsyncOverlayLifecycleInstrumentedTest`: **OK (5 tests)** in `15.893s`
    - `Batch2H4A1RendererOwnershipInstrumentedTest`: **OK (6 tests)** in `7.662s`
    - `Batch2H1RenderingSafetyInstrumentedTest`: **OK (6 tests)** in `6.887s`
    - `Batch2H2EditorCorrectnessInstrumentedTest`: **OK (4 tests)** in `8.486s`
    - `Batch2H3SignInstrumentedTest`: **OK (4 tests)** in `8.156s`
    - `PdfEditorUiVerificationInstrumentedTest`: **OK (6 tests)** in `24.179s`
    - `PdfEditorSaveExtractInstrumentedTest`: **OK (5 tests)** in `1.591s`
- **Tests Not Executed & Limitations**: Unrelated non-editor instrumented suites (`CompressionMemorySafety`, `HistoryThumbnailCaching`, `OfficeConversion`, `PdfViewer`, `SafUriPermission`, `GeneratePdfAndOffice`, `ExampleInstrumentedTest`) were not run; `Text`/`Eraser` `.exceptionally(...)` Toast error UI paths were verified by source inspection; `PdfRendererLock.java`, `EditPDF_adap.java`, `Store_pdf_VM_edt_pdf_inp_frag.java`, `Edit_pdf_Inp_frag.java`, Room migrations, and pre-existing user work remain untouched. Nothing staged, committed, or pushed (`dev_phase2` / `94bec9dbad54af0b5205b0cf2b818c95b23cd4ad`, `80` lines in `git status --short`).


---

## Batch 2H-4B1 — Core Bitmap Ownership and Export Correctness (`PDF_FORGE_BATCH_2H_4B1_BITMAP_OWNERSHIP_EXPORT_CORRECTNESS`)
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Initial / Final Branch & HEAD**: `dev_phase2` / `94bec9dbad54af0b5205b0cf2b818c95b23cd4ad` (unchanged).
- **Initial / Final Git Status**: `77` entries initially (`0` staged) -> `85` entries after implementation (`0` staged; all pre-existing user changes and Room migrations preserved).
- **Exact Files Modified / Created**:
  1. `app/src/main/java/com/harsh/pdfstudio/operations/PageRenderContext.java`
  2. `app/src/main/java/com/harsh/pdfstudio/creation/PdfEditorExporter.java`
  3. `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java`
  4. `app/src/main/java/com/harsh/pdfstudio/operations/EraseOperation.java`
  5. `app/src/main/java/com/harsh/pdfstudio/custom_view/EraserView.java`
  6. `app/src/main/java/com/harsh/pdfstudio/custom_view/AddTextView.java`
  7. `app/src/main/java/com/harsh/pdfstudio/renderer/WatermarkRenderer.java`
  8. `app/src/main/java/com/harsh/pdfstudio/utils/GenerateBitmapFromImgUri.java`
  9. *(New test)* `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H4B1BitmapOwnershipExportInstrumentedTest.java`
- **Ownership Model & Lifecycle Decisions**:
  - **Scope A (`PageRenderContext` & Pipelines)**: `PageRenderContext` never recycles `initialBitmap` (caller-owned), ignores `null`/recycled/same-reference `replaceBitmap(...)` calls, records superseded intermediate bitmaps in `replacedIntermediates`, and recycles only distinct, non-initial, non-active intermediates in `releaseOwnedIntermediates()`. Both `PdfEditorExporter.exportPagesToPdf()` and `Edit_Pdf_Edit_Page.applyOperations()` call `releaseOwnedIntermediates()` in `finally` and clean up any orphaned active/working copies on both success and failure/cancellation paths.
  - **Scope B (`EraseOperation` & `AddText` Export Correctness)**:
    - `EraserView.createEraseOperation()` exports an immutable `List<EraseOperation.StrokeData>` + `(sourceWidth, sourceHeight)`. `EraseOperation.apply()` replays strokes onto a mutable target canvas scaled by `(targetWidth / sourceWidth, targetHeight / sourceHeight)`, keeping high-res export pages at native export resolution while remaining visually identical at preview resolution.
    - `AddTextView.exportTextOverlayBitmap()` renders only placed text objects onto a transparent `ARGB_8888` overlay bitmap; `Edit_Pdf_Edit_Page` wraps it via `EraseOperation.fromOverlay(...)` and immediately recycles the temporary overlay bitmap. `EraseOperation.apply()` composites the overlay onto the high-res target canvas without replacing or downgrading the page bitmap. Legacy `EraseOperation(Bitmap)` also composites scaled if target dimensions exceed the stored bitmap.
  - **Scope C (Watermark Bitmap Ownership)**:
    - `GenerateBitmapFromImgUri.generateBitmapForTargetWidth()` decodes sampled/scaled bitmaps toward `targetWidth` (using `ImageDecoder.setTargetSize` on API >= P and recycling intermediate `raw`/`mutable` bitmaps on API < P in `finally`).
    - `WatermarkRenderer.getScaledImageBitmap()` uses `generateBitmapForTargetWidth()` and recycles `decoded` in `finally` when `createScaledBitmap` returns a new bitmap. `WatermarkRenderer.applyWatermark()` recycles its exclusively owned `watermarkBitmap` in `finally` without touching caller `pageBitmap` or UI preview bitmaps.
    - `Edit_Pdf_Edit_Page.generateBitmapFromUri()` bounds watermark preview decoding to `1024px` max dimension on API >= P and recycles `raw` on API < P; `clearWatermarkPreviewBitmap()` detaches `watermark_logo_imageView` and `selected_img_preview` before recycling `logoWatermarkBitmap` only on reset/replacement (preserving `selected_img_preview` after applying watermark).
- **Deliberately Deferred (Out of Scope for 2H-4B1)**:
  - Batch 2H-4B2 (Split/Filter/Image/Count/Save/Extract stream & PDFBox cleanup), Batch 2H-4B3 (Adapter & custom-view lifecycle / `LruCache` sizing), Batch 2H-4B4 (Signature temp-file sweeping), and Room migrations.
- **Build & Test Results**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest`: **BUILD SUCCESSFUL**; `testDebugUnitTest`: **17/17 passed** (`ExampleUnitTest`=1, `GeneratePdfLayoutTest`=5, `OfficeConversionValidatorTest`=4, `OfficePreviewExtractorTest`=6, `RotatingPdfAngleTest`=1).
  - Instrumented Tests (`task-14770` on `emulator-5554` / `Pixel_6_API_36`): **40/40 passed** (`OK (40 tests)` in `70.017s`, 0 failures, 0 errors, 0 skipped):
    - `Batch2H4B1BitmapOwnershipExportInstrumentedTest` (4 tests)
    - `Batch2H4A2AsyncOverlayLifecycleInstrumentedTest` (5 tests)
    - `Batch2H4A1RendererOwnershipInstrumentedTest` (6 tests)
    - `Batch2H1RenderingSafetyInstrumentedTest` (6 tests)
    - `Batch2H2EditorCorrectnessInstrumentedTest` (4 tests)
    - `Batch2H3SignInstrumentedTest` (4 tests)
    - `PdfEditorUiVerificationInstrumentedTest` (6 tests)
    - `PdfEditorSaveExtractInstrumentedTest` (5 tests)
  - Unrelated non-editor instrumented suites (`CompressionMemorySafety`, `HistoryThumbnailCaching`, `OfficeConversion`, `PdfViewer`, `SafUriPermission`, `GeneratePdfAndOffice`, `ExampleInstrumentedTest`) were not run.
- **Confirmation**: Nothing was staged, committed, or pushed. Room migration work and Batch 2H-4B2/4B3/4B4 remain untouched.


---

## Batch 2H-4B2 — PDF Streams and Resource Cleanup (`PDF_FORGE_BATCH_2H_4B2_PDF_STREAMS_RESOURCE_CLEANUP`)
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `94bec9dbad54af0b5205b0cf2b818c95b23cd4ad`
- **Git Status Summary**: `85` entries initially -> `93` entries after implementation (`0` staged, `76` unstaged, `17` untracked; pre-existing user work and Room migrations preserved).
- **Exact Files Modified / Created**:
  1. `app/src/main/java/com/harsh/pdfstudio/creation/Spliting_PDF.java`
  2. `app/src/main/java/com/harsh/pdfstudio/utils/PdfToFilterImgUri.java`
  3. `app/src/main/java/com/harsh/pdfstudio/utils/Page_Count.java`
  4. `app/src/main/java/com/harsh/pdfstudio/utils/SaveFile.java`
  5. `app/src/main/java/com/harsh/pdfstudio/utils/SaveBitmapGetUri.java`
  6. `app/src/main/java/com/harsh/pdfstudio/renderer/ExtractRenderer.java`
  7. `app/src/main/java/com/harsh/pdfstudio/creation/ExtractPDF.java`
  8. `app/src/main/java/com/harsh/pdfstudio/utils/PdfToImageUri.java`
  9. `app/src/main/java/com/harsh/pdfstudio/creation/ImageConversion.java`
  10. `app/src/main/java/com/harsh/pdfstudio/creation/GeneratePDF.java`
  11. *(New test)* `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B2StreamsResourceCleanupInstrumentedTest.java`
- **Resource-Lifecycle Defects Fixed & Ownership Contracts**:
  - **Split PDF (`Spliting_PDF.java`)**: `getSplitPDF` and `getIndividualPDFs` previously never closed `InputStream`, leaked `PDDocument`s on exceptions, used in-memory `PDDocument` loading/creation, ignored `isInterrupted()`, and left partial `cacheDir` files. Fixed via try-with-resources for `InputStream` and `PDDocument` (`MemoryUsageSetting.setupTempFileOnly()`), `InterruptedIOException` checks, and `finally` deletion of incomplete/partial `outputFile`s (including rolling back already-written individual pages if `getIndividualPDFs` fails mid-batch).
  - **Filter PDF (`PdfToFilterImgUri.java`)**: `filteredImages` previously lacked `try/finally` for `ParcelFileDescriptor`, `PdfRenderer`, `PdfRenderer.Page`, and transient `bitmap.recycle()`, and left created cache files on mid-loop failure. Fixed with try-with-resources for `pfd`, `renderer`, and `page`, `finally` bitmap recycle, `isInterrupted()` check, and `finally` rollback deletion of created URIs on failure.
  - **Page Count (`Page_Count.java`)**: `getPdfPageCount` was already guarded in `finally`; `getDocxPageCount` and `getPptxSlideCount` previously leaked `InputStream` and `ZipInputStream` on errors/early returns. Fixed via try-with-resources and null-input guards.
  - **Save PDF & Image (`SaveFile.java`, `SaveBitmapGetUri.java`)**:
    - `SaveFile.savePDF`: Opened `inputStream` & `outputStream` without try-with-resources and could insert/leave empty/partial MediaStore `downloadUri` rows. Now opens `inputStream` in try-with-resources before MediaStore insert, copies under try-with-resources for `outputStream`, and deletes `downloadUri` in `finally` if `!saved`. Preserves SAF/MediaStore behavior.
    - `SaveFile.saveImageFromUri`: Added `finally` deletion of `destUri` if `!saved` when `read`/`write` throws mid-copy.
    - `SaveBitmapGetUri.getBitmapUri`: Added try-with-resources for `FileOutputStream`, checked `compress()` return value, and deleted `outputFile` in `finally` on failure.
  - **Extract PDF (`ExtractRenderer.java`, `ExtractPDF.java`)**:
    - `ExtractRenderer` (`saveBitmapAsPng`, `saveBitmapAsJpg`, `exportBitmapToPdf`): Added `finally` deletion of partial `cacheDir` output files when `compress()` returns `false` or `IOException` occurs.
    - `ExtractPDF`: Added `pool.shutdownNow()` + `cancelled.set(true)` on `InterruptedException` and `finally` deletion of an in-flight `outputFile` if cancelled before `outputFiles[idx]` assignment.
  - **Image Conversion & GeneratePDF (`PdfToImageUri.java`, `ImageConversion.java`, `GeneratePDF.java`)**:
    - `PdfToImageUri.convertPdfPagesToImageUris`: Wrapped `pfd`, `pdfRenderer`, `page`, and `fos` in try-with-resources, added `isInterrupted()` check, and deleted partial/created temp files in `finally` on failure/cancellation (bitmap ownership left unchanged per scope).
    - `ImageConversion`: Added `pool.shutdownNow()` on `InterruptedException` and partial `outputFile` deletion in `OutOfMemoryError` catch.
    - `GeneratePDF.createPdf`: Added `Thread.currentThread().isInterrupted()` check per image so cancellation throws `InterruptedIOException`, closes `PDDocument`, and deletes partial `pdfFile`.
- **Tests Added & Build/Execution Evidence**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest` (`task-14871`): **BUILD SUCCESSFUL**; `testDebugUnitTest`: **17/17 passed** (`ExampleUnitTest`=1, `GeneratePdfLayoutTest`=5, `OfficeConversionValidatorTest`=4, `OfficePreviewExtractorTest`=6, `RotatingPdfAngleTest`=1).
  - Instrumented tests (`task-14871` on `emulator-5554` / `Pixel_6_API_36`): **27/27 passed** (`OK (27 tests)` in `23.531s`, 0 failures, 0 errors, 0 skipped):
    - `Batch2H4B2StreamsResourceCleanupInstrumentedTest` (4 tests: split happy/failure/cancellation, filter+pdfToImage failure/cancellation, docx/pptx/pdf page count & error paths, `SaveBitmapGetUri` / `ExtractRenderer` / `GeneratePDF` failure & cancellation)
    - `PdfEditorSaveExtractInstrumentedTest` (5 tests)
    - `CompressionMemorySafetyInstrumentedTest` (4 tests)
    - `SafUriPermissionInstrumentedTest` (4 tests)
    - `Batch2H4B1BitmapOwnershipExportInstrumentedTest` (4 tests)
    - `Batch2H4A1RendererOwnershipInstrumentedTest` (6 tests)
  - Untested by runtime instrumentation (verified by source inspection): `SaveFile.savePDF` / `saveImageFromUri` MediaStore copy failure rollback, `ExtractPDF` / `ImageConversion` worker `InterruptedException` `shutdownNow()` race, and unrelated UI/viewer instrumented suites (`PdfViewer`, `OfficeConversion`, `HistoryThumbnailCaching`, `Batch2H1`, `Batch2H2`, `Batch2H3`, `Batch2H4A2`, `PdfEditorUiVerification`).
- **Confirmation**: Nothing was staged, committed, or pushed. Room migration work, unrelated user changes, Batch 2H-4B3, and Batch 2H-4B4 were not started or modified.


### Batch 2H-4B2 Corrective Pass (`PDF_FORGE_BATCH_2H_4B2_CORRECTIVE_CANCELLATION_AND_SPLIT_ERROR_HANDLING`)
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `94bec9dbad54af0b5205b0cf2b818c95b23cd4ad`
- **Git Status Summary**: `93` entries initially -> `94` entries after corrective pass (`0` staged, `77` unstaged, `17` untracked; pre-existing user changes and Room migrations preserved).
- **Exact Files Modified**:
  1. `app/src/main/java/com/harsh/pdfstudio/creation/ExtractPDF.java`
  2. `app/src/main/java/com/harsh/pdfstudio/creation/ImageConversion.java`
  3. `app/src/main/java/com/harsh/pdfstudio/ui/SplitPDF.java`
  4. `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B2StreamsResourceCleanupInstrumentedTest.java`
- **P1 Corrective Fixes**:
  - **Defect 1 — `ExtractPDF.java` Cancellation Race**:
    - On `InterruptedException` / cancellation, `extractImages()` cancels pending futures, calls `pool.shutdownNow()`, clears the caller's interrupt flag temporarily to run a bounded 10-second `pool.awaitTermination(...)` loop (and restores `Thread.currentThread().interrupt()` in `finally`), and runs shared `outputFiles` cleanup only when workers have terminated (or deletes only already-registered completed slots if a worker timed out, never touching files still owned by a live worker).
    - In `runWorker()`, `outputStream` is closed before checking `cancelled.get() || Thread.currentThread().isInterrupted()`. If cancelled before publication, the worker deletes its own `outputFile` and exits without assigning `outputFiles[idx]`, `results[idx]`, or invoking `listener.pageExtracted()`.
  - **Defect 2 — `ImageConversion.java` Cancellation Race**:
    - Applied the same bounded `awaitTermination` (10s) + interrupt-preservation + worker-owned pre-publication cancellation check (`cancelled.get() || Thread.currentThread().isInterrupted()` before assigning `outputFiles[index]`, `results[index]`, or invoking `onImageConvertedSuccess()`), preventing `cleanupFiles(outputFiles)` from racing with active workers or leaving orphaned `ConvertedImages/` files.
  - **Defect 3 — `SplitPDF.java` Background Exception Handling**:
    - Extracted `SplitPDF.executeSplitTask(...)` with `SplitTaskCallback` and wrapped `Spliting_PDF.getSplitPDF` / `getIndividualPDFs` in `try / catch (RuntimeException e)`: `InterruptedIOException` / interrupted state sets `cancelled = true` (preserving interrupt status and skipping failure/success UI); other `RuntimeException`s set `failed = true` and route to the existing `"Failed to split PDF"` UI path without escaping as an uncaught background exception.
- **Corrective Build & Test Results**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest` (`task-14955`): **BUILD SUCCESSFUL**; `testDebugUnitTest`: **17/17 passed** (`ExampleUnitTest`=1, `GeneratePdfLayoutTest`=5, `OfficeConversionValidatorTest`=4, `OfficePreviewExtractorTest`=6, `RotatingPdfAngleTest`=1).
  - Instrumented tests (`task-14955` on `emulator-5554` / `Pixel_6_API_36`): **30/30 passed** (`OK (30 tests)` in `22.438s`, 0 failures, 0 errors, 0 skipped):
    - `Batch2H4B2StreamsResourceCleanupInstrumentedTest` (**7 tests**: 4 prior + 3 new deterministic P1 regression tests: `extractPdf_midBatchCancellation_waitsForActiveWorkerAndLeavesNoOrphanedFiles`, `imageConversion_midBatchCancellation_waitsForActiveWorkerAndLeavesNoOrphanedFiles`, `splitPdfExecutorTask_deliversFailureAndCancellationWithoutUncaughtException`)
    - `PdfEditorSaveExtractInstrumentedTest` (5 tests)
    - `CompressionMemorySafetyInstrumentedTest` (4 tests)
    - `SafUriPermissionInstrumentedTest` (4 tests)
    - `Batch2H4B1BitmapOwnershipExportInstrumentedTest` (4 tests)
    - `Batch2H4A1RendererOwnershipInstrumentedTest` (6 tests)
- **Deferred & Confirmation**:
  - Previously documented P2/P3 items remain deferred per corrective scope. Unrelated UI/viewer instrumented suites were not re-run in this pass.
  - Nothing staged, committed, or pushed; Room migrations, unrelated user work, Batch 2H-4B3, and Batch 2H-4B4 were not started or modified.


### Batch 2H-4B2 Final Corrective Output Ownership (`PDF_FORGE_BATCH_2H_4B2_FINAL_CORRECTIVE_OUTPUT_OWNERSHIP`)
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `94bec9dbad54af0b5205b0cf2b818c95b23cd4ad`
- **Git Status Summary**: `94` entries (`0` staged, `77` unstaged, `17` untracked; `ui/SplitPDF.java`, Room migrations, and unrelated user changes untouched).
- **Exact Files Modified**:
  1. `app/src/main/java/com/harsh/pdfstudio/creation/ExtractPDF.java`
  2. `app/src/main/java/com/harsh/pdfstudio/creation/ImageConversion.java`
  3. `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B2StreamsResourceCleanupInstrumentedTest.java`
- **Ownership & Timeout Strategy**:
  - Replaced `if (allTerminated || firstError.get() != null)` with mutually exclusive ownership handoff via `AtomicInteger activeWorkers(threadCount)` and `AtomicBoolean cleanupClaimed(false)` plus a testable `terminationTimeoutMs` overload (default `10_000L` ms):
    - **Caller**: Waits up to `terminationTimeoutMs` in `awaitTermination(...)` (clearing and restoring interrupt status in `finally`; also checks `Thread.currentThread().isInterrupted()` after `futures` loop). Only if `allTerminated == true` does caller claim `cleanupClaimed.compareAndSet(false, true)` and run `deleteFiles(outputFiles)` / `cleanupFiles(outputFiles)`. If `awaitTermination()` times out (`allTerminated == false`), caller skips shared deletion and throws `IOException` immediately without blocking unboundedly or spawning unmanaged threads.
    - **Workers**: Each worker runs `try { runWorker(...); } finally { if (activeWorkers.decrementAndGet() == 0 && (cancelled.get() || firstError.get() != null) && cleanupClaimed.compareAndSet(false, true)) { delete/cleanup(outputFiles); } }`. If a worker was still active at timeout, the last worker to exit automatically cleans up all already-published `outputFiles` after all writes have ceased.
  - Added pre-publication `if (cancelled.get() || Thread.currentThread().isInterrupted())` re-check in `ImageConversion.runWorker()` after `FileProvider.getUriForFile(...)` and before `outputFiles[index] = outputFile`.
- **Tests & Build Results**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest` (`task-15020`): **BUILD SUCCESSFUL**; `testDebugUnitTest`: **17/17 passed** (`ExampleUnitTest`=1, `GeneratePdfLayoutTest`=5, `OfficeConversionValidatorTest`=4, `OfficePreviewExtractorTest`=6, `RotatingPdfAngleTest`=1).
  - Instrumented tests (`task-15020` on `emulator-5554` / `Pixel_6_API_36`): **32/32 passed** (`OK (32 tests)` in `17.51s`, 0 failures, 0 errors, 0 skipped):
    - `Batch2H4B2StreamsResourceCleanupInstrumentedTest` (**9 tests**: fixed `ImageConversion` test directory to `context.getExternalFilesDir(null)/ConvertedImages`, synchronized `TIMED_WAITING` cancellation handoff, and added 2-worker 50ms-timeout tests `extractPdf_twoWorkersTimeout_callerDoesNotRaceAndLastWorkerCleansOutputs` and `imageConversion_twoWorkersTimeout_callerDoesNotRaceAndLastWorkerCleansExternalDirOutputs`)
    - `PdfEditorSaveExtractInstrumentedTest` (5 tests)
    - `CompressionMemorySafetyInstrumentedTest` (4 tests)
    - `SafUriPermissionInstrumentedTest` (4 tests)
    - `Batch2H4B1BitmapOwnershipExportInstrumentedTest` (4 tests)
    - `Batch2H4A1RendererOwnershipInstrumentedTest` (6 tests)
- **Confirmation**: Nothing staged, committed, or pushed. `ui/SplitPDF.java`, Room migrations, unrelated user work, Batch 2H-4B3, and Batch 2H-4B4 were untouched.


### Batch 2H-4B2 Queued-Task Accounting (`PDF_FORGE_BATCH_2H_4B2_QUEUED_TASK_ACCOUNTING_CORRECTION`)
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `7b23bb1e16eb8b776f8004e5227230f599ab5847`
- **Exact Files Modified**:
  1. `app/src/main/java/com/harsh/pdfstudio/creation/ExtractPDF.java`
  2. `app/src/main/java/com/harsh/pdfstudio/creation/ImageConversion.java`
  3. `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B2StreamsResourceCleanupInstrumentedTest.java`
- **Accounting Correction**:
  - Replaced `activeWorkers(threadCount)` + `pending.cancel(true)` with per-task `AtomicBoolean accounted` entries mapped in `IdentityHashMap<Runnable, AtomicBoolean>` from each submitted `Future<?>`, paired with `activeWorkers` incremented per successful `pool.submit(...)` (and decremented on `submit` exception for partial submission safety).
  - Removed `pending.cancel(true)` (which could mark a queued `FutureTask` `CANCELLED` before `shutdownNow()` drained it, skipping both `drainQueue()` and `Runnable.finally`). Instead, `reconcileDrainedTasks(pool.shutdownNow(), ...)` atomically claims `accounted.compareAndSet(false, true)` once per unstarted task removed from the queue, decrementing `activeWorkers` and triggering cleanup only if `activeWorkers == 0`, `(cancelled || firstError != null)`, and `cleanupClaimed.compareAndSet(false, true)`.
  - Added `@VisibleForTesting public` `ExecutorService` overloads in `ExtractPDF` and `ImageConversion` to test 2 submitted tasks on a 1-thread `ThreadPoolExecutor` deterministically.
- **Build & Verification Results (After Final Source Edit)**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest installDebug installDebugAndroidTest`: **BUILD SUCCESSFUL** (`1m`; `testDebugUnitTest`: **17/17 passed**).
  - `adb.exe -s emulator-5554 shell am instrument -w -e class "com.harsh.pdfstudio.Batch2H4B2StreamsResourceCleanupInstrumentedTest"`: **OK (11 tests)** in `1.253s` (9 prior + 2 new deterministic queued-task tests: `extractPdf_queuedTaskRemovedByShutdownNow_activeWorkerCleansPublishedOutputs` and `imageConversion_queuedTaskRemovedByShutdownNow_activeWorkerCleansExternalDirOutputs`).
- **Confirmation**: Nothing staged, committed, or pushed; `SplitPDF.java`, Room migrations, Batch 2H-4B3, and Batch 2H-4B4 untouched.


### Batch 2H-4B3 — Adapter and Custom-View Lifecycle (`PDF_FORGE_BATCH_2H_4B3_ADAPTER_CUSTOM_VIEW_LIFECYCLE_IMPLEMENTATION`)
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `7b23bb1e16eb8b776f8004e5227230f599ab5847`
- **Files Modified & Added**:
  - `app/src/main/java/com/harsh/pdfstudio/adapter/EditPDF_adap.java`: Added per-holder `renderGeneration` + `Future<?> pendingTask`, `onViewRecycled()` cancellation/drawable-clear, stale-callback generation checks, and idempotent `shutdown()` with `bitmapCache.evictAll()` / `bitmapModfifiedPagesCache.evictAll()` (without recycling shared/displayed bitmaps).
  - `app/src/main/java/com/harsh/pdfstudio/adapter/Split_PDF_Adap_1.java`: Added `isShutdown`, `!cached.isRecycled()`, per-holder `renderGeneration` + `Future<?> pendingTask`, `onViewRecycled()`, idempotent `shutdown()` (`handler.removeCallbacksAndMessages(null)`, `executors.shutdownNow()`, `bitmapCache.evictAll()`).
  - `app/src/main/java/com/harsh/pdfstudio/adapter/ExtractPdfPagesAdapter.java`: Added per-holder `renderGeneration` + `Future<?> pendingTask`, `onViewRecycled()` cancellation/drawable-clear, and strengthened stale-callback checks.
  - `app/src/main/java/com/harsh/pdfstudio/custom_view/AddImageView.java`, `AddTextView.java`, `EraserView.java`, `CropImageView.java`, `ColorPickerView.java`, `HueSliderView.java`, `SaturationGLView.java`: Added idempotent `releaseResources()` clearing Fragment-capturing listeners and borrowed `pageBitmap` references without recycling; `EraserView.releaseResources()` recycles only its exclusively owned `workingBitmap` (`workingBitmap != pageBitmap`); `AddTextView` stores `activeShakeAnimator` and cancels/clears it in `onDetachedFromWindow()` and `releaseResources()` (using local ref before `cancel()` so `onAnimationEnd` nulling doesn't NPE).
  - `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java`: Invoked `releaseResources()` on custom views in `onDestroyView()` and `eraserView.releaseResources()` in `closeEraserOverlay()`.
  - `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B3AdapterViewLifecycleInstrumentedTest.java`: **New file** (4 instrumented tests).
- **Build & Regression Results (After Final Source Edit)**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest installDebug installDebugAndroidTest`: **BUILD SUCCESSFUL** in `1m 58s` (`testDebugUnitTest`: **17/17 passed**).
  - `adb.exe -s emulator-5554 shell am instrument` on `Pixel_6_API_36`: **OK (33 tests)** in `182.905s`:
    - `Batch2H4B3AdapterViewLifecycleInstrumentedTest`: **4/4 passed**
    - `Batch2H4B2StreamsResourceCleanupInstrumentedTest`: **11/11 passed**
    - `Batch2H4B1BitmapOwnershipExportInstrumentedTest`: **4/4 passed**
    - `Batch2H4A2AsyncOverlayLifecycleInstrumentedTest`: **5/5 passed**
    - `Batch2H4A1RendererOwnershipInstrumentedTest`: **6/6 passed**
    - `HistoryThumbnailCachingInstrumentedTest`: **3/3 passed**
- **Confirmation**: Nothing staged, committed, or pushed; prior H4B2 changes, Room migrations, Batch 2H-4B4, and Batch 2H-5 remain intact/untouched.


### Batch 2H-4B4 — Signature Temporary-File Lifecycle (`PDF_FORGE_BATCH_2H_4B4_SIGNATURE_TEMP_FILE_LIFECYCLE_IMPLEMENTATION`)
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `7b23bb1e16eb8b776f8004e5227230f599ab5847`
- **Files Added & Modified**:
  - `app/src/main/java/com/harsh/pdfstudio/utils/SignatureSaveHandle.java` (**New**): Atomic state machine (`ACTIVE -> CANCELLED | PUBLISHED -> HANDED_OFF`, terminal `CLEANED`) coordinating `tryMarkPublished(File)`, `tryClaimForUiHandoff()`, idempotent `cancel()`, and `releaseRejectedHandoff(File)`.
  - `app/src/main/java/com/harsh/pdfstudio/utils/SignatureTempFileTracker.java` (**New**): Thread-safe Activity-session-scoped tracker validating canonical paths under `cacheDir/signatures/`, tracking `staged`, `operationRefs`, `exportLeases`, and `deleting`/`deleted`, with atomic `acquireExportLease(Map<Long, List<PageOperation>>)`, idempotent `ExportLease.release()`, `reconcileOperationReferences(...)`, and `onSessionCleared()` (deferring deletion until final `ExportLease` releases).
  - `app/src/main/java/com/harsh/pdfstudio/model/SharingPages_VM_edt_pdf.java`: Added lazy `getSignatureTracker(Context)` and `onCleared()` invoking `tracker.onSessionCleared()`.
  - `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java`: In `exportAndSavePages(...)`, acquires `ExportLease` before `executor.execute(...)` (aborting cleanly if `null`), releasing in worker `finally` and `RejectedExecutionException` `catch`.
  - `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java`: Replaced `activeSignatureRequestId` with `SignatureSaveHandle activeSignatureHandle` + `stagedSignatureFiles`; wired `showSignatureDialog()`, `saveSignatureBitmapToCache(Context, Bitmap, SignatureSaveHandle)`, `releaseStagedSignatureFiles()`, and `reconcileSignatureReferences()`.
  - `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B4SignatureFileLifecycleInstrumentedTest.java` (**New**): 5 instrumented tests covering `SignatureSaveHandle`, `saveSignatureBitmapToCache`, `SignatureTempFileTracker` staged/Undo/Redo preservation, concurrent export leases + deferred `onSessionCleared()`, and end-to-end `Edit_Pdf_Edit_Page` Sign -> Cancel vs Sign -> Apply -> Undo -> Redo -> Save -> Export.
  - `app/src/androidTest/java/com/harsh/pdfstudio/fragments/Batch2H4A2AsyncOverlayLifecycleInstrumentedTest.java`: Updated reflection from `activeSignatureRequestId` to `SignatureSaveHandle activeSignatureHandle`.
- **Build & Regression Results**:
  - `.\gradlew.bat --no-daemon testDebugUnitTest --rerun-tasks installDebug installDebugAndroidTest`: **BUILD SUCCESSFUL** (`testDebugUnitTest`: **17/17 passed**).
  - `adb.exe -s emulator-5554 shell am instrument` on `Pixel_6_API_36`: **OK (39 tests)** in `33.199s` (`Batch2H4B4SignatureFileLifecycleInstrumentedTest` 5/5, `Batch2H3SignInstrumentedTest`, `Batch2H4B3AdapterViewLifecycleInstrumentedTest` 4/4, `Batch2H4B2StreamsResourceCleanupInstrumentedTest` 11/11, `Batch2H4B1BitmapOwnershipExportInstrumentedTest` 4/4, `Batch2H4A2AsyncOverlayLifecycleInstrumentedTest` 5/5, `Batch2H4A1RendererOwnershipInstrumentedTest` 6/6).
- **Confirmation**: Nothing staged, committed, or pushed; Room migrations untouched.


### Batch 2H-4B4-C1 — Async Signature Consumer Ownership & Reconciliation (`PDF_FORGE_BATCH_2H_4B4_C1_ASYNC_SIGNATURE_CONSUMER_OWNERSHIP_AND_RECONCILIATION`)
- **Status**: `IMPLEMENTATION_COMPLETED`
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `7b23bb1e16eb8b776f8004e5227230f599ab5847`
- **Async Consumer Investigation**:
  - `Edit_Pdf_Edit_Page.GeneratePdfBitmap(...)`: Asynchronous on `executorService`; reads `file://` signature URIs via `GenerateBitmapFromImgUri.generateBitmapFromUri(...)` and completes `CompletableFuture<Bitmap>` on the worker thread. Cancellation/UI destruction did not prevent an already-started worker from reading the file.
  - `Edit_Pdf_Edit_Page.applyOperations(...)`: Asynchronous on `executorService`; replays `AddImageOperation` -> `AddImageRenderer.renderImagesOnPages()` -> `GenerateBitmapFromImgUri.generateBitmapFromUri(...)` on `AddImageObject` URIs.
  - `AddImageView`: Synchronous in-memory `Bitmap` consumer only (`setImageBitmap(sigBitmap, ...)`), performs no file/URI I/O; no lease needed.
- **Files Modified**:
  - `app/src/main/java/com/harsh/pdfstudio/utils/SignatureTempFileTracker.java`: Added per-file `consumerLeases`, idempotent `ConsumerLease`, `acquireConsumerLeaseForUri(Uri)` / `acquireConsumerLeaseForOperations(Collection<PageOperation>)` sharing `acquireLeasesLocked(...)` under `synchronized (lock)`, `releaseLeases(...)`, `collectIfEligibleLocked` checking `consumerLeases <= 0`, `@VisibleForTesting getConsumerLeaseCount(File)`, and `@VisibleForTesting FileDeleter` seam for deterministic deletion-retry testing.
  - `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_Pdf_Edit_Page.java`: Wired `ConsumerLease` into `GeneratePdfBitmap(...)` and `applyOperations(...)` (acquire before submission, release in worker `finally` and `RejectedExecutionException` `catch`); added `reconcileSignatureReferences()` after `redoStack.clear()` in page-delete and after `modifiedPagesMap` update in watermark application (`DEF-4B4-1`).
  - `app/src/main/java/com/harsh/pdfstudio/fragments/Edit_pdf_Inp_frag.java`: Added `reconcileInputSignatureReferences()` in `syncPagesAfterMutation()`, preserving operations for pages in `pdfPages`, `undoPagesStack`, and `redoPagesStack` while releasing unreachable deleted-page signatures (`DEF-4B4-3`).
  - `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B4SignatureFileLifecycleInstrumentedTest.java`: Added 5 deterministic tests (`consumerLease_sessionCleanupDefersUntilFinalConsumerReleases_andRejectsAfterSessionEnd`, `consumerLease_workerCancellationMidRead_retainsLeaseUntilWorkerExits`, `signatureTempFileTracker_deletionFailureAllowsRetryAndTransitionsToDeleted`, `signatureSaveHandle_concurrentCancelVsPublishRace_neverLeaksUnownedFile`, `editPdfEditPage_redoClearOnPageDelete_andInputPageDeletion_reconcileSignatures`).
- **Build & Regression Results**:
  - `git diff --check`: clean.
  - `.\gradlew.bat --no-daemon testDebugUnitTest --rerun-tasks installDebug installDebugAndroidTest`: **BUILD SUCCESSFUL** (`testDebugUnitTest`: **17/17 passed**, `0` failures, `0` skipped).
  - `adb.exe -s emulator-5554 shell am instrument` on `Pixel_6_API_36`: **OK (44 tests)** in `40.159s` (`Batch2H4B4SignatureFileLifecycleInstrumentedTest` 10/10, `Batch2H3SignInstrumentedTest` 4/4, `Batch2H4B3AdapterViewLifecycleInstrumentedTest` 4/4, `Batch2H4B2StreamsResourceCleanupInstrumentedTest` 11/11, `Batch2H4B1BitmapOwnershipExportInstrumentedTest` 4/4, `Batch2H4A2AsyncOverlayLifecycleInstrumentedTest` 5/5, `Batch2H4A1RendererOwnershipInstrumentedTest` 6/6).
- **Remaining Limitations**: Process-death crash recovery for `.tmp`/`.png` files in `cacheDir/signatures/` remains out of scope.
- **Confirmation**: Nothing staged, committed, or pushed; Room migrations and unrelated loader-progress files untouched.


### Phase 2 — Batch 2H-5: Regression Tests and Final Verification (`PDF_FORGE_BATCH_2H_5_REGRESSION_TESTS_AND_FINAL_VERIFICATION`)
- **Date**: 2026-12-14
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `7b23bb1e16eb8b776f8004e5227230f599ab5847`
- **Initial & Final Git Status**: `36` entries in `git status --short`, `0` staged files (only `report.md` appended by this task; all pre-existing H4B2, H4B3, H4B4, H4B4-C1, Room, and loader-progress files preserved identically).
- **Environment**: `Pixel_6_API_36` (`emulator-5554`), Gradle `9.1.0`, AGP `9.0.0`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`, `Java 11`, `androidx.test.runner.AndroidJUnitRunner`.
- **Optional Test Decision (`P3-LIMITATION-2`)**: `Edit_pdf_Inp_frag.reconcileInputSignatureReferences()` (`deleteSinglePage`, `undoLastPageListChange`, `redoLastPageListChange`, `pdfPages`) uses `private` fields/methods and async thumbnail setup; per Batch 2H-5 non-invasiveness rules, no reflection-heavy UI test or production visibility change was added, and `P3-LIMITATION-2` is retained as a documented P3 limitation alongside `P3-LIMITATION-1`.
- **JVM Unit Test Results** (`.\gradlew.bat --no-daemon testDebugUnitTest --rerun-tasks`): **BUILD SUCCESSFUL** — **17/17 passed** (`0` failures, `0` skipped):
  - `ExampleUnitTest`: 1/1
  - `GeneratePdfLayoutTest`: 5/5
  - `OfficeConversionValidatorTest`: 4/4
  - `OfficePreviewExtractorTest`: 6/6
  - `RotatingPdfAngleTest`: 1/1
- **Instrumented Regression Results on `emulator-5554`**: **93/94 passed** (`1` pre-existing template test failure, `0` skipped):
  - **Group A — Core Phase 2H Stabilization (`54/54` passed in `46.722s`)**:
    - `fragments.Batch2H1RenderingSafetyInstrumentedTest`: 6/6
    - `fragments.Batch2H2EditorCorrectnessInstrumentedTest`: 4/4
    - `fragments.Batch2H3SignInstrumentedTest`: 4/4
    - `fragments.Batch2H4A1RendererOwnershipInstrumentedTest`: 6/6
    - `fragments.Batch2H4A2AsyncOverlayLifecycleInstrumentedTest`: 5/5
    - `fragments.Batch2H4B1BitmapOwnershipExportInstrumentedTest`: 4/4
    - `Batch2H4B2StreamsResourceCleanupInstrumentedTest`: 11/11
    - `Batch2H4B3AdapterViewLifecycleInstrumentedTest`: 4/4
    - `Batch2H4B4SignatureFileLifecycleInstrumentedTest`: 10/10
  - **Group B — Earlier Phase 2A–2F, UI & Loader Progress (`39/39` passed in `51.476s`)**:
    - `PdfViewerInstrumentedTest`: 7/7
    - `OfficeConversionInstrumentedTest`: 3/3
    - `CompressionMemorySafetyInstrumentedTest`: 4/4
    - `PdfEditorSaveExtractInstrumentedTest`: 5/5
    - `HistoryThumbnailCachingInstrumentedTest`: 3/3
    - `SafUriPermissionInstrumentedTest`: 4/4
    - `GeneratePdfAndOfficeInstrumentedTest`: 3/3
    - `fragments.PdfEditorUiVerificationInstrumentedTest`: 6/6
    - `LoaderPageProgressInstrumentedTest`: 4/4
  - **Group C — Example Instrumentation (`0/1` passed in `0.02s`)**:
    - `ExampleInstrumentedTest.useAppContext`: **FAILED** (`Test defect` — pre-existing template assertion `expected:<com.harsh.pdf[_formatter]> but was:<com.harsh.pdf[studio]>` vs `applicationId = "com.harsh.pdfstudio"` in `app/build.gradle.kts`).
- **Remaining P3 Limitations**: `P3-LIMITATION-1` (latch-gated worker read simulation for `ConsumerLease` cancellation) and `P3-LIMITATION-2` (`Edit_pdf_Inp_frag.reconcileInputSignatureReferences()` verified by source inspection).
- **Deferred Manual / Device QA**: Device-reboot SAF URI persistence with external `DocumentsProvider`/cloud providers, real deployed office-conversion backend round-trip, multi-hundred-page OOM stress testing on low-RAM physical devices, process-death recovery for orphaned `.tmp`/`.png` signature files, and user-owned Room migration verification.
- **Preservation & Diff Check**: `git diff --check` clean; zero staging/commit/push; Room and loader-progress files untouched.
- **Final Verdict**: `PASS_WITH_LIMITATIONS` (all `17/17` unit tests and `93/93` Phase 2 functional/stabilization instrumented tests pass; `ExampleInstrumentedTest` fails solely due to stale template package name `"com.harsh.pdf_formatter"`).


### Phase 2 — Batch 2H-5-C1: Example Instrumentation Correction and Full Regression Rerun (`PDF_FORGE_BATCH_2H_5_C1_EXAMPLE_TEST_CORRECTION_AND_FULL_REGRESSION_RERUN`)
- **Date**: 2026-12-14
- **Repository, Branch & HEAD**: `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter` | `dev_phase2` | `7b23bb1e16eb8b776f8004e5227230f599ab5847`
- **Initial -> Final Git Status**: `36` entries -> `37` entries (`0` staged); only `app/src/androidTest/java/com/harsh/pdfstudio/ExampleInstrumentedTest.java` and `report.md` modified by this corrective task. All H4B2, H4B3, H4B4, H4B4-C1, Room, and loader-progress changes remain preserved.
- **Reason for Correction**: `ExampleInstrumentedTest.useAppContext` (`L24`) asserted `"com.harsh.pdf_formatter"`, whereas `app/build.gradle.kts` (`L16`) configures `applicationId = "com.harsh.pdfstudio"`. Updated `ExampleInstrumentedTest.java:24` to `"com.harsh.pdfstudio"` without modifying `app/build.gradle.kts` or any production code.
- **Individual Verification of Corrected Test**: `ExampleInstrumentedTest.useAppContext` on `emulator-5554` (`Pixel_6_API_36`): **OK (1 test)** in `0.017s`.
- **Full JVM Unit-Test Rerun** (`.\gradlew.bat --no-daemon testDebugUnitTest --rerun-tasks`): **BUILD SUCCESSFUL** — **17/17 passed** (`0` failures, `0` skipped):
  - `ExampleUnitTest`: 1/1
  - `GeneratePdfLayoutTest`: 5/5
  - `OfficeConversionValidatorTest`: 4/4
  - `OfficePreviewExtractorTest`: 6/6
  - `RotatingPdfAngleTest`: 1/1
- **Complete Instrumented Regression Rerun (`emulator-5554`)**: **94/94 passed** (`0` failures, `0` skipped):
  - **Group A — Core Phase 2H Stabilization (`54/54` passed in `55.764s`)**:
    - `fragments.Batch2H1RenderingSafetyInstrumentedTest`: 6/6
    - `fragments.Batch2H2EditorCorrectnessInstrumentedTest`: 4/4
    - `fragments.Batch2H3SignInstrumentedTest`: 4/4
    - `fragments.Batch2H4A1RendererOwnershipInstrumentedTest`: 6/6
    - `fragments.Batch2H4A2AsyncOverlayLifecycleInstrumentedTest`: 5/5
    - `fragments.Batch2H4B1BitmapOwnershipExportInstrumentedTest`: 4/4
    - `Batch2H4B2StreamsResourceCleanupInstrumentedTest`: 11/11
    - `Batch2H4B3AdapterViewLifecycleInstrumentedTest`: 4/4
    - `Batch2H4B4SignatureFileLifecycleInstrumentedTest`: 10/10
  - **Group B — Earlier Phase 2A–2F, UI & Loader Progress (`39/39` passed in `53.195s`)**:
    - `PdfViewerInstrumentedTest`: 7/7
    - `OfficeConversionInstrumentedTest`: 3/3
    - `CompressionMemorySafetyInstrumentedTest`: 4/4
    - `PdfEditorSaveExtractInstrumentedTest`: 5/5
    - `HistoryThumbnailCachingInstrumentedTest`: 3/3
    - `SafUriPermissionInstrumentedTest`: 4/4
    - `GeneratePdfAndOfficeInstrumentedTest`: 3/3
    - `fragments.PdfEditorUiVerificationInstrumentedTest`: 6/6
    - `LoaderPageProgressInstrumentedTest`: 4/4
  - **Group C — Example Instrumentation (`1/1` passed in `0.008s`)**:
    - `ExampleInstrumentedTest`: 1/1
- **Aggregate Authoritative Result**: **111/111 passed** (`17/17` unit + `94/94` instrumented, `0` failures, `0` skipped).
- **Remaining P3 Limitations**: `P3-LIMITATION-1` (latch-gated `ConsumerLease` cancellation) and `P3-LIMITATION-2` (`Edit_pdf_Inp_frag.reconcileInputSignatureReferences()` verified by source inspection).
- **Deferred Manual / Device QA**: Device-reboot SAF URI persistence, real backend office conversion, large-PDF OOM stress on low-RAM devices, process-death `.tmp`/`.png` recovery, and Room migration verification.
- **Preservation & Diff Check**: `git diff --check` clean; zero staging/commit/push.
- **Final Verdict**: `PASS_WITH_LIMITATIONS`.
