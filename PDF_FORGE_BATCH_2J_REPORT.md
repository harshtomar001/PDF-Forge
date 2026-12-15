# PDF Forge — Batch 2J Report (Extract Images Regression & Reliability)

- **Task ID:** `PDF_FORGE_BATCH_2J_EXTRACT_IMAGES_REGRESSION`
- **Phase:** Phase 2 — Core Stabilization
- **Branch:** `dev_phase2`
- **HEAD:** `4d77d5c` ("Added Font Manager and remove the unused resources.")
- **Status:** `COMPLETED`

---

## 1. Working-Tree Status

Preserved all existing uncommitted user changes and prior batch artifacts. Batch 2J added/modified only:
- **Modified:**
  - `app/src/main/java/com/harsh/pdfstudio/creation/ExtractPDF.java`
  - `app/src/main/java/com/harsh/pdfstudio/ui/ImgFromPDF.java`
- **Created:**
  - `app/src/androidTest/java/com/harsh/pdfstudio/ImgFromPDFInstrumentedTest.java` (9 tests)
  - `PDF_FORGE_BATCH_2J_REPORT.md`

---

## 2. Files Inspected

- `app/src/main/java/com/harsh/pdfstudio/creation/ExtractPDF.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/ImgFromPDF.java`
- `app/src/main/java/com/harsh/pdfstudio/fragments/InpFrag_ImgFromPDF.java`
- `app/src/main/java/com/harsh/pdfstudio/adapter/ExtractPdfPagesAdapter.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/Batch2H4B2StreamsResourceCleanupInstrumentedTest.java`

---

## 3. Confirmed Defects & Narrowly Scoped Fixes

1. **Shared `static volatile PageExtract listener` cross-talk in `ExtractPDF`:**
   - **Root cause:** `ExtractPDF.listener` was a single static field; concurrent or overlapping callers calling `setOnPageExtract(...)` overwrote each other's progress callback and could retain stale references.
   - **Fix:** Added per-call `PageExtract pageListener` overloads (`extractImages(..., threadCount, pageListener)` and `extractImages(..., customPool, pageListener)`), preferring the per-call listener in `runWorker` while preserving legacy `setOnPageExtract(...)` compatibility for existing callers/tests. Added input guards for `context == null`, `pdfUri == null`, and `first < 1 || last < first`.
2. **`ImgFromPDF` listener isolation, null-guard, and state-loss safety:**
   - **Root cause:** `ImgFromPDF` mutated the static `ExtractPDF.listener`, had an `&&` instead of `loader_layout == null` guard in `showProgressBar()`/`hideProgressBar()`, and called `FragmentTransaction.commit()` without checking `isStateSaved()`.
   - **Fix:** Updated `ImgFromPDF` to pass a per-request `ExtractPDF.PageExtract` instance directly to `ExtractPDF.extractImages(...)`, guarded `progressBar`/`countImgExtracted`/`loader_layout` nullability, and added `isStateSaved()` guards in `openOutputFragment()` and `conversionFailed()`.

---

## 4. Verification Results

- **Command:**
  `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.ImgFromPDFInstrumentedTest,com.harsh.pdfstudio.Batch2H4B2StreamsResourceCleanupInstrumentedTest" --console=plain`
- **Device:** `Pixel_6_API_36(AVD) - 16` (`emulator-5554`)
- **Result:** **BUILD SUCCESSFUL**
  - `:app:compileDebugJavaWithJavac`: PASS
  - `:app:compileDebugAndroidTestJavaWithJavac`: PASS
  - `testDebugUnitTest`: PASS
  - `connectedDebugAndroidTest`: **20 / 20 PASSED** (`0` failed, `0` skipped, `0` errors):
    - `ImgFromPDFInstrumentedTest`: **9 / 9 PASSED**
      - `singlePagePdf_extractsValidImageAndReportsExactProgress`
      - `multiPageMixedDimensionsPdf_extractsOrderedValidImages`
      - `malformedPdf_throwsIOException`
      - `invalidInput_nullUriAndInvalidRange_throwIOException`
      - `concurrentExtractions_isolateProgressListenersWithoutCrossTalk`
      - `repeatedExtractions_doNotTriggerPreviousListeners`
      - `midExtractionCancellation_interruptsCleanlyWithoutLeakingTempFiles`
      - `largeMultiPagePdf_scaledExtractionCompletesWithinEmulatorLimits`
      - `imgFromPdfActivity_hostsInputFragmentAndHandlesRestartAndFinishSafely`
    - `Batch2H4B2StreamsResourceCleanupInstrumentedTest`: **11 / 11 PASSED**

---

## 5. Warnings, Deferred Manual QA & Limitations

- **Warnings:** Pre-existing `android.enableJetifier=true` deprecation warning and a pre-existing deprecation note in `ExtractPDF.java`.
- **Deferred / Limitations:**
  - `ExtractPDF.setOnPageExtract(PageExtract)` remains for backwards compatibility with existing callers/tests, though `ImgFromPDF` now uses the isolated per-call overload.
  - Real-device `OutOfMemoryError` simulation under extreme memory pressure and SAF picker UI flow in `InpFrag_ImgFromPDF` remain manual QA items.

---

## 6. Phase 2 Closure Handoff Assessment

- **Batch 2G (Room Database & Legacy Migration):** Implemented (`PdfForgeDatabase`, `RecentFileEntity`, `RecentFileDao`, `HistoryRepository`) and verified (`15/15` dedicated DAO & migration tests + `7/7` migrated thumbnail/SAF tests = `22/22` passed on `Pixel_6_API_36`).
- **Batch 2I (Core Shell & Navigation Regression):** Audited and verified (`10/10` navigation tests passed on `Pixel_6_API_36`). Deferred manual QA: signed-in `ProfileActivity` return path, external browser links, and `MoreTools` SAF picker cards.
- **Batch 2J (Extract Images Regression & Reliability):** Audited, fixed per-request `PageExtract` isolation and `ImgFromPDF` lifecycle/null guards, and verified (`9/9` new tests + `11/11` `Batch2H4B2` tests = `20/20` passed on `Pixel_6_API_36`).
- **Earlier Phase 2 Known Limitations:** `OfficeApiConfig` remains in `Mode.MOCK` pending backend deployment; `SubscriptionRepository.MOCK_IS_PREMIUM` remains `true`; `app/build.gradle.kts` `release` uses `debug` `signingConfig` for local testing.
- **Next:** Ready for ChatGPT's **Phase 2 Final Audit** prompt.
