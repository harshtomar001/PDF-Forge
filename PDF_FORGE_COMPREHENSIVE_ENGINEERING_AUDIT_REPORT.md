# PDF Forge — Comprehensive Engineering Audit Report

**Task ID:** `PDF_FORGE_COMPREHENSIVE_ENGINEERING_AUDIT_01`  
**Audit Mode:** Strictly Read-Only (no Java, XML, Gradle, Manifest, Room, or test files modified)  
**Repository:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`  
**Branch:** `dev_phase4`  
**HEAD Commit:** `0b2fd143398414406e98a08d49efde50dc47be99`  

---

## 1. Executive Summary

PDF Forge (`com.harsh.pdfstudio`, Java 11, XML + ViewBinding, Material 3, `minSdk 26`, `targetSdk 36`) has a solid **Phase 4 background-processing foundation** (Room v3 `ProcessingJobEntity`, WorkManager `PdfProcessingWorker`, `JobOutputContract`, `JobStorageLifecycleManager`, `PdfNotificationHelper`, and `AppVisibilityTracker`) and compiles cleanly for both Debug and Release/R8 (`:app:assembleRelease` succeeds).

However, this read-only audit identified **serious production, build, compatibility, and performance blockers** that prevent immediate release:

1. **P1 — Instrumentation Test Build Broken (`AUD-01`):** Removing `R.id.download_card_btn` from `pdf_viewer.xml` broke `PdfViewerInstrumentedTest.java` (3 compile errors in `:app:compileDebugAndroidTestJavaWithJavac`), preventing the instrumentation test suite from compiling or running.
2. **P1 — Android 8.0–9.0 (API 26–28) Crash in `SaveFile.java` (`AUD-02`):** `SaveFile.java:47` accesses `MediaStore.Downloads.EXTERNAL_CONTENT_URI` (introduced in API 29) without an `SDK_INT >= Build.VERSION_CODES.Q` guard while `minSdk` is `26`.
3. **P1 — Release Signing & Office Backend Blockers (`AUD-03`, `AUD-04`):** Release builds are **unsigned** (no keystore credentials configured), and `OfficeApiConfig.java` still defaults to `Mode.MOCK` with placeholder URL `https://api.pdfstudio.example`.
4. **P1 — Unbuffered PDFBox `setupTempFileOnly()` Still Used in 8 Classes (`AUD-05`):** While `MergePdfRenderer` and `PDF_Compression` were upgraded to `MemoryUsageSetting.setupMixed(...)`, `Spliting_PDF`, `RotatingPDF`, `ReversingPDF`, `GeneratePDF`, `PageNumberAdder`, `PdfEditorExporter`, `PdfSecurityHelper`, and `PdfWatermarkHelper` still use `setupTempFileOnly()` (0-byte RAM scratch buffer), causing severe random-access I/O amplification on large PDFs.
5. **P1 — Main-Thread PDF Parsing (`AUD-06`):** `Page_Count.getPdfPageCount(...)` (which opens `ParcelFileDescriptor` + `PdfRenderer`) is called synchronously on the UI thread across 15+ Fragments/Activities (e.g., `Compress_pdf_Inp_Frag`, `InpFrag_ImgFromPDF`, `SplitPdf_Inp_Frag`, `BaseInpFragment_rev_rot_pdf`, `LockPdfInputFragment`, `PageNumbersInputFragment`, `WatermarkPdfInputFragment`, `OcrInputFragment`).
6. **P2 — Static Lint & Code Maintainability (`AUD-07`..`AUD-11`):** `:app:lintDebug` failed with **34 errors and 2,330 warnings** (including `[ExtraText]` malformed XML attribute in `edit_pdf_add_text.xml:67`, `[NewApi]` in `AddTextView.java`, `[DiffUtilEquals]` in `MergePdfAdapter.java`, `[RecyclerView]` fixed-position bugs in `ExtractPdfPagesAdapter` and `PdfThumbnailAdapter`), plus god classes (`Edit_Pdf_Edit_Page.java` at **3,419 lines**, `AddTextView.java` at **1,303 lines**).

---

## 2. Repository State & Exact HEAD

- **Branch:** `dev_phase4`
- **HEAD:** `0b2fd143398414406e98a08d49efde50dc47be99` (`feat(tools,ui): redesign OCR & History UI, add Downloaded Resources manager, Page Numbers, Lock/Unlock, and Watermark PDF tools`)
- **Working Tree:** Contains uncommitted Phase 4A–4F-A infrastructure, Merge hang fix, Background Processing Regression fixes, Accent Color themes, PDF Viewer fast-scroll & download-CTA removal, Media tool UI alignment, Split PDF checkbox fix, and Edit PDF blue toolbar updates (48 modified tracked files, 14 Phase 4 report `.md` files, and new Phase 4 Java/test/drawable files). No files were modified, staged, committed, or reverted during this audit.

---

## 3. Architecture Assessment

- **Package Structure:** Organized into `ui/`, `fragments/`, `model/`, `adapter/`, `creation/`, `renderer/`, `processing/`, `data/`, `managers/`, `utils/`, `custom_view/`.
- **Oversized Classes (Maintainability Risk):**
  - `Edit_Pdf_Edit_Page.java`: **3,419 lines** (mixes view binding, touch/gesture coordination, undo/redo stacks, signature/text/watermark/crop/eraser orchestration, and export coordination).
  - `AddTextView.java`: **1,303 lines**; `PdfViewerActivity.java`: **1,035 lines**; `Edit_pdf_Inp_frag.java`: **972 lines**; `WatermarkPdfInputFragment.java`: **944 lines**; `AddImageView.java`: **903 lines**.
- **Fragment/Activity Coupling:**
  - `MergePdfActivity` and `CreatePDF` properly use `ViewModel` (`MergePdfViewModel`, `CreatePdfViewModel`) + `ProcessingJobRepository`.
  - `CompressPDF`, `RotatePDF`, `ReversePDF`, `SplitPDF`, and `ImgFromPDF` observe Room `ProcessingJobRepository` directly from the Activity without a ViewModel and retain `observe(this, ...)` observers without explicit per-job detachment on completion.
  - Standalone tools (`LockPdfActivity`, `UnlockPdfActivity`, `PageNumbersActivity`, `WatermarkPdfActivity`, `OcrActivity`, `EditPDF`, `EditImage`) still execute on Activity/Fragment-owned `ExecutorService`s rather than WorkManager.
- **Object Ownership:** `PdfProcessingManager`, `ProcessingJobRepository`, and `PdfForgeDatabase` provide `@VisibleForTesting` `setInstanceForTest` hooks; `AppExecutors` provides bounded pools (`DISK_IO` 2–4, `NETWORK_IO` 2–4, `CPU` 2–4).

---

## 4. PDF Processing Engine Audit

| Operation | Engine / Class | `MemoryUsageSetting` | `PDFBoxResourceLoader.init` | Cancellation & Cleanup | Key Audit Observation |
|---|---|---|---|---|---|
| **Merge PDF** | `MergePdfEngine` → `MergePdfRenderer` | `setupMixed(8MB)` / `setupMixed(4MB)` | Yes | `isInterrupted()` in all loops + `ownedTempFiles` cleanup | Fixed in Phase 4 hang fix; fast & bounded. |
| **Compress PDF** | `CompressPdfEngine` → `PDF_Compression` | `setupMixed(4MB)` | Yes | `checkInterrupted()` in copy & image loops | Re-encodes `PDImageXObject` via `JPEGFactory`; >190 MB uses remote server. |
| **Rotate PDF** | `RotatePdfEngine` → `RotatingPDF` | **`setupTempFileOnly()`** | **Missing** | `isInterrupted()` per page | Unbuffered temp-file scratch + missing `PDFBoxResourceLoader.init`. |
| **Reverse PDF** | `ReversePdfEngine` → `ReversingPDF` | **`setupTempFileOnly()`** | **Missing** | `isInterrupted()` per page | Unbuffered temp-file scratch + missing `PDFBoxResourceLoader.init`. |
| **Split PDF** | `SplitPdfEngine` → `Spliting_PDF` | **`setupTempFileOnly()`** | **Missing** | `isInterrupted()` per page | `getIndividualPDFs` writes N intermediate files to `cacheDir` before `SplitPdfEngine` copies them to `job_outputs/<jobId>/`. |
| **PDF to Images** | `ExtractImagesEngine` → `ExtractPDF` | Native `PdfRenderer` | N/A | Bounded worker threads + bitmap `recycle()` | Uses per-request `PageExtract` listener; `renderScale` defaults to `1.0f`. |
| **Images to PDF** | `ImageToPdfEngine` → `GeneratePDF` | **`setupTempFileOnly()`** | **Missing** | `isInterrupted()` per image + bitmap `recycle()` | Guards `SDK_INT >= P` for `ImageDecoder`, but missing `@RequiresApi(28)` lint annotation. |

---

## 5. Background Processing & WorkManager Audit

- **Queue Serialization & Collision Fix:** `PdfProcessingManager.enqueueHeavyJobWithId(...)` chains heavy jobs on `HEAVY_QUEUE_WORK_NAME` via `ExistingWorkPolicy.APPEND_OR_REPLACE`. `PdfProcessingWorker.resolveJobId()` resolves the authoritative `jobId` from the per-request `job:<id>` tag first and no longer emits `KEY_JOB_ID` in `Result.success()`, preventing WorkManager's `OverwritingInputMerger` from overwriting subsequent jobs' IDs.
- **Terminal-State Immutability & Recovery:** `ProcessingJobDao` enforces conditional transitions; `JobOutputContract.reconcileInterruptedPublication` reconciles valid published/staged outputs before re-running.
- **Notifications:** `AppVisibilityTracker` (registered in `PdfForgeApplication`) suppresses `CHANNEL_RESULTS` completion/failure notifications while an Activity is started (`STARTED_ACTIVITIES > 0`), while preserving `CHANNEL_PROGRESS` `ForegroundInfo` (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`).
- **Android 14–16 Constraints:** `SystemForegroundService` declares `dataSync` in `AndroidManifest.xml`; on Android 15+, `dataSync` foreground services are subject to the 6-hour/24-hour quota, and Android 16 JobScheduler quotas may preempt long-running WorkManager jobs if battery-restricted. Force-stop halts WorkManager until next launch.

---

## 6. Performance Audit

- **Confirmed Main-Thread Bottlenecks (Static):** `Page_Count.getPdfPageCount(...)` (opening `ParcelFileDescriptor` + `PdfRenderer`) runs synchronously on the UI thread in 15+ UI call sites (`Compress_pdf_Inp_Frag:278`, `Compress_pdf_Out_Frag:227`, `InpFrag_ImgFromPDF:269`, `SplitPdf_Inp_Frag:450`, `SplitPdf_Out_Frag:466`, `BaseInpFragment_rev_rot_pdf:215`, `LockPdfInputFragment:125`, `PageNumbersInputFragment:748`, `WatermarkPdfInputFragment:875`, `OcrInputFragment:380`, etc.).
- **PDFBox Scratch Buffer I/O:** 8 PDFBox classes still use `MemoryUsageSetting.setupTempFileOnly()` (0-byte in-memory scratch).
- **RecyclerView Bugs (Lint):** `ExtractPdfPagesAdapter.java:77` and `PdfThumbnailAdapter.java:90` capture fixed `position` in listeners; `MergePdfAdapter.java:55` uses `DiffUtil` item equality without `MergePdfItem.equals()`.
- **Profiling Limitation:** Live CPU/heap profiler trace (`perfetto`/Android Studio Profiler) was not captured in this read-only CLI session (`NOT MEASURED` for live UI frame-drop metrics).

---

## 7. Database & Storage Assessment

- **Room Schema (`PdfForgeDatabase`, version 3):** Explicit `MIGRATION_1_2` and `MIGRATION_2_3` preserve `recent_files` and backfill unique `notificationBaseId` values. `exportSchema = false` means schema JSON snapshots are not exported to version control.
- **API 26–28 Compatibility Defect (`SaveFile.java:47`):** `MediaStore.Downloads.EXTERNAL_CONTENT_URI` is called unconditionally without an API 29 (`Build.VERSION_CODES.Q`) check (`minSdk` is `26`).
- **Storage & Atomic Publication:** `JobOutputContract` uses `.publishing_*.tmp` + `fsync` + byte-length check + same-directory rename for app-private `job_outputs/<jobId>/`, and `JobStorageLifecycleManager` protects active jobs and in-flight SAF URI reservations (`IN_FLIGHT_URI_RESERVATIONS`).

---

## 8. Security Audit

- **Manifest & Exported Components:**
  - `SplashActivity` (`exported=true`, launcher), `PDF_View` (`exported=true`, `ACTION_VIEW` `application/pdf` with `isValidPdfViewIntent` & `canReadUri` checks), `DocxViewerActivity` (`exported=true`, `ACTION_VIEW` `.doc`/`.docx`).
  - `PdfCancelJobReceiver` (`exported=false`), `FileProvider` (`exported=false`, `grantUriPermissions=true`).
- **FileProvider Paths (`res/xml/file_paths.xml`):** `generated_pdfs/` and `job_outputs/` are narrowed, while `external_files` (`.`) and `cache` (`.`) still expose the root of external files and cache directories for legacy callers.
- **Network Security (`res/xml/network_security_config.xml`):** `cleartextTrafficPermitted="false"` enforced globally.
- **WebView Security:** `DocxViewerActivity` explicitly disables `allowFileAccess`, `allowFileAccessFromFileURLs`, and `allowUniversalAccessFromFileURLs`. `CompressPDF`, `SplitPDF`, and `CreatePDF_Inp_Frag` enable `setJavaScriptEnabled(true)` for local `file:///android_asset/pdf_loader.html` without explicitly calling `setAllowFileAccess(false)` (low risk since no untrusted URL is loaded, but defense-in-depth recommends disabling file access).
- **Backup & Signing:** `android:allowBackup="false"`; Release APK is **unsigned** in the current environment (`hasReleaseSigningConfig == false`).

---

## 9. UX & Functional Assessment

- **Verified Improvements Present:** Accent colors (`Purple`, `Blue`, `Green`, `Orange` via `FontBaseActivity` theme overlays), `PdfViewerActivity` fast-scroll hit-testing & continuous `positionOffset` sync + removal of `download_card_btn`, `Convert Images` & `Extract Images` aligned to Charcoal Dark/Light themes + blue gradient toolbar, `SplitPdf` white-tick `MaterialCheckBox`, `EditPDF` blue gradient toolbar.
- **Remaining UX/Functional Gaps:**
  - `OfficeApiConfig.activeMode` defaults to `Mode.MOCK` with placeholder URL `https://api.pdfstudio.example` (DOCX/PPTX backend integration pending).
  - `edit_pdf_add_text.xml:67` has stray literal text `"android:paddingHorizontal="8dp"/>"` flagged by Lint `[ExtraText]`.
  - 8 layout `[MissingConstraints]` errors and 11 `[UseAppTint]` errors in legacy layouts (`about_pdf_studio.xml`, `change_file_type.xml`, `compress_pdf_min_storage.xml`, `create_pdf_signup.xml`, `edit_pdf_page.xml`, `fragment_forgot_password.xml`, `split_pdf_out_frag.xml`).

---

## 10. Testing & Build Assessment

| Check | Command | Result | Exact Details |
|---|---|---|---|
| **JVM Unit Tests** | `.\gradlew.bat :app:testDebugUnitTest --console=plain` | **PASS** | **40/40** tests passed, `0` failed, `0` skipped across 12 XML suites. |
| **Debug Build** | `.\gradlew.bat :app:assembleDebug --console=plain` | **PASS** | Succeeded. |
| **Release / R8 Build** | `.\gradlew.bat :app:assembleRelease --console=plain` | **PASS (Unsigned)** | `minifyReleaseWithR8`, `shrinkResources`, and `lintVitalRelease` succeeded; APK is **unsigned**. |
| **Android Lint** | `.\gradlew.bat :app:lintDebug --console=plain` | **FAIL** | **34 errors, 2,330 warnings** (see Sections 1 & 12). |
| **Connected Instrumentation** | `.\gradlew.bat :app:connectedDebugAndroidTest ...` (`emulator-5554`) | **FAIL TO COMPILE** | `:app:compileDebugAndroidTestJavaWithJavac` failed with 3 errors in `PdfViewerInstrumentedTest.java:77,124,151` (`cannot find symbol: R.id.download_card_btn`). *(Prior to the UI removal of `download_card_btn`, the 10-class Phase 4 suite passed 61/61 on `Pixel_6_API_36`.)* |

---

## 11. Android Compatibility Assessment

- **`minSdk 26` / `targetSdk 36`:**
  - `SaveFile.java:47` (`MediaStore.Downloads.EXTERNAL_CONTENT_URI`) will throw `NoClassDefFoundError` / `NoSuchFieldError` on Android 8.0–9.0 (API 26–28).
  - `AddTextView.java:1789,1802` (`android.graphics.Insets#bottom`) requires API 29 (`[NewApi]`) and risks crashing on API 26–28 if executed unguarded.
  - `GeneratePDF.java:343-349` (`ImageDecoder`) is properly guarded at runtime (`Build.VERSION.SDK_INT >= Build.VERSION_CODES.P`), though missing `@RequiresApi(28)`.
  - Android 13+ `POST_NOTIFICATIONS` and Android 14+ `FOREGROUND_SERVICE_DATA_SYNC` are properly declared and guarded (`PdfNotificationHelper.canPostNotifications`).

---

## 12. Complete Prioritized Findings Register

| ID | Severity | Title | File / Method | Status | Summary & Recommended Correction |
|---|---|---|---|---|---|
| **AUD-01** | **P1** | Instrumentation test build broken by removed `download_card_btn` | `PdfViewerInstrumentedTest.java:77,124,151` | **Reproduced** | `:app:compileDebugAndroidTestJavaWithJavac` fails with 3 `cannot find symbol` errors. Update `PdfViewerInstrumentedTest` to assert `R.id.btnMore` / overflow menu save action instead of removed `download_card_btn`. |
| **AUD-02** | **P1** | Unguarded API 29 `MediaStore.Downloads` call on `minSdk 26` | `SaveFile.java:47` | **Statically Identified (Lint `[NewApi]`)** | `MediaStore.Downloads.EXTERNAL_CONTENT_URI` is called without `SDK_INT >= Q`, risking crashes on API 26–28. Add legacy `Environment.getExternalStoragePublicDirectory(DIRECTORY_DOWNLOADS)` fallback for API 26–28. |
| **AUD-03** | **P1** | Release APK is unsigned (no keystore configured) | `app/build.gradle.kts:34-40,86-96` | **Reproduced** | Configure `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` in CI/local signing config before distribution. |
| **AUD-04** | **P1** | Office conversion defaults to `Mode.MOCK` | `OfficeApiConfig.java:42-43` | **Statically Identified** | `activeMode = Mode.MOCK` and placeholder `https://api.pdfstudio.example`. Complete .NET/Gotenberg deployment and switch release to `Mode.REMOTE`. |
| **AUD-05** | **P1** | 8 PDFBox classes still use `setupTempFileOnly()` + 4 miss `PDFBoxResourceLoader.init` | `Spliting_PDF`, `RotatingPDF`, `ReversingPDF`, `GeneratePDF`, `PageNumberAdder`, `PdfEditorExporter`, `PdfSecurityHelper`, `PdfWatermarkHelper` | **Statically Identified** | Replace `setupTempFileOnly()` with `MemoryUsageSetting.setupMixed(4MB)` and call `PDFBoxResourceLoader.init(context.getApplicationContext())` in `Spliting_PDF`, `RotatingPDF`, `ReversingPDF`, `GeneratePDF`. |
| **AUD-06** | **P1** | Synchronous `Page_Count.getPdfPageCount` on UI thread | 15+ UI classes (`Compress_pdf_Inp_Frag:278`, `InpFrag_ImgFromPDF:269`, `SplitPdf_Inp_Frag:450`, etc.) | **Statically Identified** | Move `Page_Count.getPdfPageCount` / `GetFileName` / `File_Size` off the main thread onto `AppExecutors.diskIo()` to prevent ANRs on slow SAF providers. |
| **AUD-07** | **P2** | Lint `[NewApi]` `Insets#bottom` in `AddTextView` | `AddTextView.java:1789,1802` | **Statically Identified (Lint)** | Guard `android.graphics.Insets` usage with `SDK_INT >= Q` or `WindowInsetsCompat` for API 26–28 safety. |
| **AUD-08** | **P2** | Malformed XML text `[ExtraText]` in `edit_pdf_add_text.xml` | `edit_pdf_add_text.xml:67` | **Statically Identified (Lint)** | Remove stray `"android:paddingHorizontal="8dp"/>"` text node from layout XML. |
| **AUD-09** | **P2** | `Edit_Pdf_Edit_Page.java` god class (3,419 lines) & standalone tools not on WorkManager | `Edit_Pdf_Edit_Page.java`, `LockPdfActivity`, `UnlockPdfActivity`, `PageNumbersActivity`, `WatermarkPdfActivity`, `OcrActivity` | **Statically Identified** | Incrementally extract overlay/export controllers from `Edit_Pdf_Edit_Page` and evaluate WorkManager migration for heavy standalone tools in a future phase. |
| **AUD-10** | **P2** | `SplitPdfEngine` leaves N intermediate split PDFs in `cacheDir` | `SplitPdfEngine.java:59-77` | **Statically Identified** | Delete intermediate `Spliting_PDF.getIndividualPDFs` cache files after `validateAndPublishPdfUri` succeeds/fails. |
| **AUD-11** | **P2** | Lint `RecyclerView` fixed-position & `DiffUtilEquals` & `MissingConstraints` | `ExtractPdfPagesAdapter:77`, `PdfThumbnailAdapter:90`, `MergePdfAdapter:55`, 8 layouts | **Statically Identified (Lint)** | Use `holder.getBindingAdapterPosition()`, implement `MergePdfItem.equals()`, and fix missing ConstraintLayout constraints. |
| **AUD-12** | **P3** | `PdfForgeDatabase` `exportSchema = false` & `FileProvider` broad `cache`/`.` | `PdfForgeDatabase.java:19`, `file_paths.xml:15-22` | **Statically Identified** | Enable Room `exportSchema = true` and progressively narrow `FileProvider` paths. |
| **AUD-13** | **P3** | Loader `WebView`s enable JS without `setAllowFileAccess(false)` | `CompressPDF:152`, `SplitPDF:71`, `CreatePDF_Inp_Frag:442` | **Statically Identified** | Explicitly set `setAllowFileAccess(false)` / `setAllowFileAccessFromFileURLs(false)` (only `file:///android_asset/` is used). |
| **AUD-14** | **INFO** | 2,330 Lint warnings across legacy code/resources | `lint-results-debug.txt` | **Reproduced** | Address incrementally or establish a tracked lint baseline once errors are fixed. |

---

## 13. Production-Readiness Verdict

**Verdict: `NOT_READY_FOR_PRODUCTION`**

Blocking items:
1. Fix `PdfViewerInstrumentedTest.java` (`AUD-01`) and re-run the full connected instrumentation suite (`61+` tests).
2. Fix unguarded API 29 `MediaStore.Downloads` in `SaveFile.java` (`AUD-02`) and `AddTextView.java` `Insets` (`AUD-07`).
3. Configure release signing credentials (`AUD-03`).
4. Complete physical-device QA checklist (large PDFs, repeated/alternating merge & compress, foreground/background notifications, lock screen, Recents swipe, notification cancel).
5. Resolve `OfficeApiConfig.Mode.MOCK` (`AUD-04`) if Office conversion is included in the release scope.

---

## 14. Recommended Remediation Roadmap

1. **Batch 1 — Immediate Build & API-26 Crash Fixes (P1):** Fix `PdfViewerInstrumentedTest.java` (`AUD-01`), guard `SaveFile.java:47` (`AUD-02`) and `AddTextView.java` (`AUD-07`), remove stray XML text in `edit_pdf_add_text.xml:67` (`AUD-08`).
2. **Batch 2 — PDF Engine Memory & Main-Thread I/O (P1):** Switch the 8 remaining PDFBox classes from `setupTempFileOnly()` to `setupMixed(4MB)` + `PDFBoxResourceLoader.init` (`AUD-05`), clean `SplitPdfEngine` cache files (`AUD-10`), and move `Page_Count.getPdfPageCount` off the main thread (`AUD-06`).
3. **Batch 3 — Lint Zero-Error & Signing Readiness (P1/P2):** Fix `RecyclerView` / `DiffUtil` / `MissingConstraints` / `UseAppTint` lint errors (`AUD-11`), enable Room `exportSchema = true` (`AUD-12`), configure release signing (`AUD-03`), and execute physical-device QA.

---

## 15. Overall Engineering Assessment Scorecard

| Dimension | Score | Evidence-Based Justification |
|---|---|---|
| **Architecture** | **6.5 / 10** | Clean Phase 4 `processing/` + `data/` separation, but undermined by 3,419-line `Edit_Pdf_Edit_Page.java` and standalone tools still on Activity executors. |
| **Code maintainability** | **6.0 / 10** | New Phase 4 classes are modular; legacy UI/custom views have god classes and 34 Lint errors / 2,330 warnings. |
| **PDF processing reliability** | **7.0 / 10** | `MergePdfRenderer` & `PDF_Compression` are hardened (`setupMixed` + interruption checks), but 8 other PDFBox classes still use `setupTempFileOnly()` and 4 omit `PDFBoxResourceLoader.init`. |
| **Background execution** | **8.5 / 10** | Room-backed `ProcessingJobEntity`, tag-based `resolveJobId()` fixing `OverwritingInputMerger`, `AppVisibilityTracker`, and foreground/background notification separation are strong (pending physical-device QA). |
| **Memory efficiency** | **6.5 / 10** | `largeHeap="true"` helps, bitmaps are recycled in `GeneratePDF`/`ExtractPDF`, but `setupTempFileOnly()` and synchronous `PdfRenderer` calls remain risks. |
| **Performance** | **6.5 / 10** | Merge hang resolved (`1.1–4.7s` on test large PDFs), but 15+ UI-thread `Page_Count.getPdfPageCount` calls create ANR/jank risk on slow providers. |
| **Storage and data integrity** | **7.5 / 10** | Strong `JobOutputContract` atomic staging/promotion and `JobStorageLifecycleManager` SAF reservation, offset by `SaveFile.java` API 29 crash and `exportSchema = false`. |
| **Security** | **7.5 / 10** | `cleartextTrafficPermitted="false"`, `allowBackup="false"`, `PDF_View` URI validation, and `DocxViewerActivity` hardened WebView; minor `FileProvider` broad paths and unsigned release. |
| **UX reliability** | **7.5 / 10** | Consistent Charcoal Dark/Light themes, accent colors, fixed fast-scroll and checkboxes; `OfficeApiConfig.Mode.MOCK` and `edit_pdf_add_text.xml` lint error remain. |
| **Test quality** | **6.0 / 10** | 40/40 JVM tests pass and strong Phase 4 instrumentation tests exist, but `compileDebugAndroidTestJavaWithJavac` currently fails on `PdfViewerInstrumentedTest.java`. |
| **Production readiness** | **5.0 / 10** | Blocked by broken `androidTest` compilation, unguarded API 29 `SaveFile`, unsigned release config, `Mode.MOCK` Office API, and pending physical-device QA. |
