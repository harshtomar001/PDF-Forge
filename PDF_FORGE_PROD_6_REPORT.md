# PDF Forge — PROD-6 Android Regression & Device QA Report

- **Task ID:** `PDF_FORGE_PROD_6_ANDROID_REGRESSION_DEVICE_QA`
- **Branch:** `dev_phase3`
- **Initial / Final HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35` (no commits or Git history changes)
- **Backend Repository (`D:\pdf_studio_backend\c_sharp\docx_pptx_pdf_server`):** Frozen / untouched.
- **Physical Device Status:** **`PHYSICAL_DEVICE_QA_NOT_PERFORMED`** *(only `emulator-5554` / `Pixel_6_API_36(AVD) - 16` was attached)*.
- **Verdict:** **`PASS_WITH_LIMITATIONS`** *(all 28 JVM unit tests, all 153 emulator instrumentation tests, and debug + R8 release builds passed with 0 failures/skips/errors; unsigned release APK cannot be installed on Android without a release keystore, and physical-device QA was not performed).*

---

## 1. Repository & Preservation Status

Zero production or test files were modified in `PROD-6`; only `PDF_FORGE_PROD_6_REPORT.md` was created. All pre-existing Phase 3, `PROD-1`, `PROD-2`, `PROD-3A`, `PROD-4A`, and `PROD-5` changes remain preserved.

---

## 2. Full Automated Regression Results

**Command executed:**
`.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --rerun-tasks :app:assembleRelease :app:connectedDebugAndroidTest --console=plain`

- **Build Status:** **PASS** (`BUILD SUCCESSFUL in 9m 28s`, `125` tasks executed)
- **Debug Compilation (`compileDebugJavaWithJavac`):** **PASS**
- **Release Compilation + R8 + LintVital (`compileReleaseJavaWithJavac`, `minifyReleaseWithR8`, `lintVitalRelease`, `packageRelease`):** **PASS**
- **Full JVM Unit Suite (`testDebugUnitTest --rerun-tasks`):** **28 / 28 PASSED** across 8 XML suites (`0` failed, `0` skipped, `0` errors)
- **Full Instrumentation Suite (`connectedDebugAndroidTest` on `Pixel_6_API_36(AVD) - 16`):** **153 / 153 PASSED** (`0` failed, `0` skipped, `0` errors; `149` post-Phase-3 tests + `4` `Prod2ComponentSecurityInstrumentedTest` tests)

---

## 3. PDF Functionality & Security Regression Matrix (Emulator Coverage)

| Area | Verification Source | Result |
|---|---|---|
| Startup & Home Room query (`<= 2` items, shared thumbnail cache) | `Batch3AStartupAndHomeInstrumentedTest` (5 tests) | **PASS** (emulator) |
| Core navigation & drawers | `MainActivityNavigationInstrumentedTest` | **PASS** (emulator) |
| SAF URI persistence & Room history CRUD/migration | `HistoryRoomMigrationInstrumentedTest`, `HistoryDaoInstrumentedTest`, `SafUriPermissionInstrumentedTest` | **PASS** (emulator; real third-party OEM SAF providers not tested) |
| PDF viewing, fast-scroll, bookmarks, long filenames, invalid URIs | `PdfViewerInstrumentedTest` (8 tests), `Batch3DCompressionAndViewerBenchmarkTest` | **PASS** (emulator) |
| PDF merging, stream/FD cleanup, `AppExecutors` bounds | `Batch3CMergeAndExecutorsInstrumentedTest`, `MergePdf*` tests, `AppExecutorsTest` | **PASS** (emulator + JVM) |
| PDF compression (on-device + `getEncodedStreamLength`) | `Batch3DCompressionAndViewerBenchmarkTest`, `PDFCompressionInstrumentedTest` | **PASS** (emulator; remote Render server >190 MB upload not tested) |
| PDF rotation, reversing, splitting, image extraction | `Batch2JExtractImagesInstrumentedTest`, rotation/reverse/split tests | **PASS** (emulator) |
| Edit PDF (crop, text, signature, watermark, undo/redo, cache budget, save/export) | `Batch2H*` suites, `EditorBitmapCacheBudgetInstrumentedTest`, `EditorBitmapCacheBudgetTest` | **PASS** (emulator + JVM) |
| `PROD-2` Component Security (`PDF_View`, `DocxViewerActivity`, `FileProvider`, `SafeLog`) | `Prod2ComponentSecurityInstrumentedTest` (4 tests) | **PASS** (emulator) |
| `PROD-3A` Mock Entitlement Release Safety | `Prod3AMockEntitlementTest` (3 tests) | **PASS** (JVM) |

---

## 4. Office Conversion Debug/Release Regression

- **Debug:** `OfficeConversionInstrumentedTest` (**3 / 3 PASSED** inside the 153-test full run) confirms `Mode.MOCK` remains functional for development/UI testing.
- **Release:** `OfficeConversionValidatorTest.releaseBuildDisablesMockAndPlaceholderEndpoints` (**PASS** inside the 28-test JVM run) + `OfficeApiConfig.isConversionEnabled` / `OfficeConversionClient.convert` source & R8 compilation confirm release builds disable mock/placeholder Office conversion and report unavailability without generating synthetic PDFs.

---

## 5. Release APK Build, Signing & Installability

- **Artifact:** `app/build/outputs/apk/release/app-release-unsigned.apk` (`34,412,977` bytes / ~32.82 MB), built cleanly with R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) and `lintVitalRelease`.
- **Signing Status:** **UNSIGNED** (no release keystore credentials configured; never falls back to debug keystore).
- **Installability & Runtime Launch on Release APK:** **NOT PERFORMED** — Android PackageManager rejects unsigned APKs (`INSTALL_PARSE_FAILED_NO_CERTIFICATES`), and creating/substituting a debug keystore is prohibited. Runtime verification of the R8-minified release APK requires a legitimate release keystore.

---

## 6. Physical-Device QA & Large-PDF / Memory Observations

- **Physical Device QA:** **`PHYSICAL_DEVICE_QA_NOT_PERFORMED`** (`adb devices -l` showed only `emulator-5554`). Multi-provider OEM SAF pickers, real reboot persistence, and physical RAM pressure remain unverified.
- **Large-PDF & Memory (Emulator):** `Batch3DCompressionAndViewerBenchmarkTest` and `EditorBitmapCacheBudgetInstrumentedTest` passed on `Pixel_6_API_36(AVD) - 16` without OOM or activity/FD leaks; physical-device >500 MB PDF stress remains unverified.

---

## 7. Files Modified / Added in `PROD-6`

- **Modified:** None.
- **Added:** `PDF_FORGE_PROD_6_REPORT.md` only.
