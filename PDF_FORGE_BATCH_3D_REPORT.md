# PDF Forge — Batch 3D Report (Compression & Viewer Benchmarks)

- **Task ID:** `PDF_FORGE_BATCH_3D_COMPRESSION_AND_VIEWER_BENCHMARKS`
- **Phase:** Phase 3 — Performance & Memory Optimization
- **Branch:** `dev_phase3`
- **HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35`
- **Verdict:** **`PASS_WITH_LIMITATIONS`**

---

## 1. Repository & Working-Tree Status

Preserved all Batch 3A, 3B, and 3C changes. Batch 3D added/modified:
- **Modified:**
  - `app/src/main/java/com/harsh/pdfstudio/utils/AppExecutors.java` (Batch 3C prerequisite fix)
  - `app/src/main/java/com/harsh/pdfstudio/creation/PDF_Compression.java`
  - `app/src/test/java/com/harsh/pdfstudio/AppExecutorsTest.java` (+1 JVM test)
- **Created:**
  - `app/src/androidTest/java/com/harsh/pdfstudio/Batch3DCompressionAndViewerBenchmarkTest.java` (3 instrumented tests)
  - `PDF_FORGE_BATCH_3D_REPORT.md`

---

## 2. Batch 3C Prerequisite Audit (`AppExecutors` & `PDF_Merging`)

- **Executor Audit & Fix:**
  - Verified configured bounds: `diskIo()` (`2–4`, queue `64`), `networkIo()` (`2–4`, queue `32`), `cpu()` (`2–4`, queue `32`).
  - **Confirmed Risk Fixed:** `CallerRunsPolicy` could execute blocking disk/network/CPU tasks on Android's main UI thread if a pool + queue saturated (e.g., `HomeFragment` submits from main thread). Replaced with `mainThreadSafePolicy(OVERFLOW_EXECUTOR, ANDROID_MAIN_CHECKER)`, which offloads saturated main-thread submissions to a daemon `pdfstudio-overflow` executor while keeping caller-thread back-pressure for background callers. Added `mainThreadSafePolicy_offloadsMainThreadRejectionsAndRunsBackgroundOnCaller` in `AppExecutorsTest`.
- **Merge Resource Safety:**
  - Verified `PDF_Merging.java`: `FileOutputStream` closes via `try-with-resources`, all source `InputStream`s close in `finally`, partial `outputFile` is deleted on failure/cancellation, interruption is checked, and `countPagesDirect` closes `ParcelFileDescriptor` and `PdfRenderer`.

---

## 3. Workstream A & B Audits & Implemented Changes

- **Workstream A — `PDF_Compression.java`:**
  - **Confirmed Bottleneck (`lines 122-133`):** `compressImages(...)` previously called `IOUtils.toByteArray(image.createInputStream()).length` and `IOUtils.toByteArray(compressedImage.createInputStream()).length` for every image, allocating two full `byte[]` copies in Java heap solely to compare stream lengths (and comparing decoded Flate bytes against compressed JPEG bytes).
  - **Fix:** Replaced with `getEncodedStreamLength(PDImageXObject)` which reads `image.getCOSObject().getLength()` in O(1) with zero heap allocation, falling back to an 8 KB scratch buffer count loop if COS length is unset. Preserved `outputFile.length() > inputFile.length()` guard, `MemoryUsageSetting.setupTempFileOnly()`, and `cleanBitmap(...)` recycling.
- **Workstream B — `PdfViewerActivity.java`:**
  - Verified `pdfView.fromUri(uri)` renders asynchronously via `AndroidPdfViewer`/Pdfium; `PDDocument.load`, file save, and rename execute on `executorService`; `onDestroy()` cancels animations/handlers, shuts down `executorService`, calls `pdfView.recycle()`, and deletes `rotatedTempFile`. No unnecessary viewer UI changes required.

---

## 4. Benchmark Methodology & Results (`Pixel_6_API_36(AVD) - 16`, `debug`)

Generated deterministic mixed text+image PDFs in `Batch3DCompressionAndViewerBenchmarkTest`:

| Benchmark Case | Input Bytes | Output Bytes | Ratio | Elapsed | Heap Delta / PSS |
| --- | ---: | ---: | ---: | ---: | --- |
| `small_2p_LARGE` (2p, 200x200) | `11,563` | `11,563` | `1.000` | `225 ms` | `heapDelta = 1,956 KB` |
| `medium_6p_EXTREME` (6p, 400x300) | `16,871` | `16,871` | `1.000` | `195 ms` | `heapDelta = 4,192 KB` |
| `large_img_10p_EXTREME` (10p, 800x600) | `23,839` | `23,839` | `1.000` | `638 ms` | `heapDelta = 13,656 KB` |
| `already_compressed_NORMAL` (2p) | `11,563` | `11,563` | `1.000` | `55 ms` | `heapDelta = 532 KB` |
| `VIEWER 6p` (`PdfViewerActivity`) | `6 pages` | — | — | Open `2,527 ms`, Jump `285 ms` | `totalPss = 152,271 KB` |

- **Output Fidelity:** All compressed outputs verified readable via `PdfRenderer` with exact page count preserved (`2`, `6`, `10`) and `output <= input`.
- **Pre/Post Comparison Note:** No pre-Batch-3D baseline was captured for these synthetic multi-image fixtures prior to the `getEncodedStreamLength` edit; `NOT MEASURED` for pre-edit comparison and for physical-device 100+ page real photo PDFs.

---

## 5. Full Build & Verification Results

- **Command 1 (Compile, JVM, Focused Benchmark):**
  `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.Batch3DCompressionAndViewerBenchmarkTest" --console=plain` — **BUILD SUCCESSFUL**
  - `testDebugUnitTest`: **24 / 24 PASSED** (`23` baseline + `1` new `AppExecutorsTest` case, `0` failed, `0` skipped)
  - `Batch3DCompressionAndViewerBenchmarkTest`: **3 / 3 PASSED**
- **Command 2 (Full Instrumentation Suite):**
  `.\gradlew.bat connectedDebugAndroidTest --console=plain` — **BUILD SUCCESSFUL**
  - **147 / 147 PASSED** across **28 classes** (`144` baseline + `3` new Batch 3D tests; **`0` failed, `0` skipped, `0` errors**).

---

## 6. Remaining Limitations & Next Step

- Real-world photo-heavy 100+ page compression ratio/PSS and physical ARM64 scroll FPS remain deferred to physical-device QA.
- **Ready for Phase 3 Final Audit / Closure Review.**
