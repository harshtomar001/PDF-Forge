# PDF Forge — Phase 2 Final Audit & Stabilization Closure Report

- **Task ID:** `PDF_FORGE_PHASE_2_FINAL_AUDIT`
- **Audit Date:** 2026-12-16
- **Phase:** Phase 2 — Core Stabilization
- **Mode:** Strictly Read-Only Audit (no production, test, build, resource, or existing report files modified)

---

## 1. Repository & Working-Tree Integrity

- **Repository Path:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
- **Branch:** `dev_phase2`
- **HEAD Commit:** `4d77d5c94c2404e73096920da4211cd9502dc777` ("Added Font Manager and remove the unused resources.")
- **Working-Tree Status (`git status --short` — identical before and after audit except this new report):**
  - **Modified (`M`):** `app/build.gradle.kts`, `app/proguard-rules.pro`, `gradle/libs.versions.toml`, `HistoryThumbnailCachingInstrumentedTest.java`, `SafUriPermissionInstrumentedTest.java`, `HistoryAdapter.java`, `ExtractPDF.java`, `HistoryFragment.java`, `HomeFragment.java`, `RecentFileItem.java`, `History.java`, `ImgFromPDF.java`, `MainActivity.java`, `SaveFile.java`
  - **Deleted (`D`):** `app/build.gradle.kts~`, `DeletePDF.java`
  - **Untracked (`??`):** `PDF_FORGE_BATCH_2G_TESTS_REPORT.md`, `PDF_FORGE_BATCH_2I_REPORT.md`, `PDF_FORGE_BATCH_2J_REPORT.md`, `ImgFromPDFInstrumentedTest.java`, `app/src/androidTest/java/com/harsh/pdfstudio/data/`, `app/src/androidTest/java/com/harsh/pdfstudio/ui/`, `app/src/main/java/com/harsh/pdfstudio/data/`
  - **Audit compliance:** All existing user changes and Batch 2G/2I/2J files were preserved untouched.

---

## 2. Phase 2 Reports Cross-Check

- **Reviewed:**
  - `PDF_FORGE_BATCH_2G_TESTS_REPORT.md` *(Note: prompt referenced `PDF_FORGE_BATCH_2G_REPORT.md`; actual filename in workspace is `PDF_FORGE_BATCH_2G_TESTS_REPORT.md`.)*
  - `PDF_FORGE_BATCH_2I_REPORT.md`
  - `PDF_FORGE_BATCH_2J_REPORT.md`
- **Consistency Check:**
  - File lists, added test counts (`RecentFileDaoInstrumentedTest`: 8, `HistoryMigrationInstrumentedTest`: 7, `MainActivityNavigationInstrumentedTest`: 10, `ImgFromPDFInstrumentedTest`: 9), and isolated run results match the repository state.
  - **Critical discrepancy uncovered by full-suite execution:** `MainActivityNavigationInstrumentedTest` passed 10/10 when executed alone in Batch 2I, but **failed 10/10** during the full 128-test `connectedDebugAndroidTest` run due to `HistoryRepository` singleton state leakage across test classes in the shared instrumentation process.

---

## 3. Batch-by-Batch Audit Findings

### 3.1 Batch 2G — Room Database & Legacy Migration
- **Verified correct:**
  - `PdfForgeDatabase` (`version = 1`), `RecentFileEntity` (unique index on `pdfUri`, index on `createdAt`), `RecentFileDao` (`insertIgnore` + `updateByUri` preserving stable `id`, `@Transaction` on `saveOrUpdateAndTrim` and `importLegacy`, newest-first `ORDER BY createdAt DESC, id DESC`, 200-record trim, `deleteById`, `clearAll` leaving physical PDFs untouched).
  - `HistoryRepository`: malformed JSON throws `IllegalStateException` and preserves legacy `recent_files` key; invalid individual records (`null`/blank `pdfUri`) skipped; `PREF_KEY` removed only after `importLegacy` completes; `15/15` dedicated DAO/migration tests + `7/7` thumbnail/SAF tests passed in the full suite.
- **Confirmed defect (Test-Isolation / Singleton Leakage):**
  - `HistoryRepository.INSTANCE` is a process-wide static singleton (`HistoryRepository.java:35, 118-160`). Earlier instrumented tests in the full suite (e.g., `SaveFile` / `History` callers) initialize `INSTANCE` with `testInstance = false`. Subsequent `MainActivityNavigationInstrumentedTest.setUp()` calls `HistoryRepository.resetForTests()`, which throws `IllegalStateException: Cannot reset the production HistoryRepository.` (`HistoryRepository.java:144`).
- **Potential concerns, not reproduced:**
  - `HistoryRepository.ensureLegacyMigrated()` clears `PREF_KEY` with `.apply()` (async disk write) rather than `.commit()`.
  - `PdfForgeDatabase` has `exportSchema = false` (needs schema export before future `version > 1` migrations).

### 3.2 Batch 2I — Core Shell & Navigation
- **Verified correct (when run in isolation, 10/10):**
  - `MainActivity` disables `ViewPager2` swipe (`setUserInputEnabled(false)`), keeps `BottomNavigationView` and `ViewPager2` synced across all 4 tabs, rapid switches, reselections, and `recreate()`.
  - `DrawerLayout` opens via `R.id.menuBtn`, closes on back press before changing tabs, and closes when launching `PrivacyPolicy`.
  - `OnBackPressedCallback` follows the documented priority (drawer -> `openedSettingsFromProfile` -> Home tab -> exit foreground). `MoreTools` renders 13 cards and launches `MergePdfActivity`.
- **Confirmed defect:**
  - `MainActivityNavigationInstrumentedTest` fails 10/10 in the full `connectedDebugAndroidTest` suite because of the `HistoryRepository` singleton isolation conflict described in Section 3.1.
- **Deferred manual QA:**
  - Signed-in `ProfileActivity` -> Settings -> Back -> `ProfileActivity` flow (signed-out test state redirects to `AuthActivity`).
  - External browser drawer items and `MoreTools` SAF picker cards (`View PDF`, `View Doc`).

### 3.3 Batch 2J — Extract Images (`ExtractPDF` & `ImgFromPDF`)
- **Verified on emulator (9/9 `ImgFromPDFInstrumentedTest` + 11/11 `Batch2H4B2` = 20/20):**
  - Per-request `PageExtract` listener isolation prevents cross-talk between concurrent extractions.
  - Single-page, multi-page mixed dimensions, malformed PDF (`IOException`), null URI / inverted range (`IOException`), repeated extractions, mid-extraction cancellation temp-file cleanup, 12-page scaled extraction (`0.5f`), and `ImgFromPDF` Activity launch/restart lifecycle.
- **Verified through source inspection:**
  - `ImgFromPDF` posts progress updates via `Handler(Looper.getMainLooper())` with `isFinishing() || isDestroyed()` and `isStateSaved()` guards.
  - `ExtractPDF` closes `PdfRenderer`, `ParcelFileDescriptor`, `PdfRenderer.Page`, `OutputStream`, and recycles `Bitmap`s in `finally` blocks.
  - Legacy `ExtractPDF.setOnPageExtract(PageExtract)` remains for backwards compatibility; callers that still use the zero-listener overload share that static fallback if invoked concurrently.
- **Not verified / Requires physical-device or stress QA:**
  - Extreme-pressure `OutOfMemoryError` handling on low-RAM physical devices.
  - End-to-end SAF picker UI flow inside `InpFrag_ImgFromPDF`.

---

## 4. Cross-Phase Regression & Production-Readiness Concerns

| Concern | Blocks Phase 2 Closure? | Blocks Production Release? | Notes |
| --- | --- | --- | --- |
| `HistoryRepository` singleton isolation failure in full `androidTest` suite | **Yes** | No (test-harness issue) | Causes 10/10 failures in `MainActivityNavigationInstrumentedTest` during full-suite run |
| `OfficeApiConfig.Mode.MOCK` & placeholder URL (`https://api.pdfstudio.example`) | No (documented) | **Yes** | Separate backend workstream |
| `SubscriptionRepository.MOCK_IS_PREMIUM = true` | No (documented) | **Yes** | Phase 6 / Billing integration |
| `release` `signingConfig` uses `debug` keystore (`app/build.gradle.kts`) | No (local test) | **Yes** | Needs release keystore in Phase 6 |
| `android:allowBackup="true"` in `AndroidManifest.xml` | No | **Yes** (review/disable) | Phase 6 security hardening |
| Deprecated `android.enableJetifier=true` in `gradle.properties` | No | No | Phase 5/6 build cleanup |
| `PdfForgeDatabase` `exportSchema = false` | No | No (until v2) | Phase 4/5 Room hardening |
| Deferred manual QA (signed-in Profile flow, SAF pickers, OOM stress) | No | **Yes** | Pre-release QA gate |

---

## 5. Full Build & Test Verification Matrix

- **Device:** `Pixel_6_API_36(AVD) - 16` (`emulator-5554`)
- **Command:**
  `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest connectedDebugAndroidTest --console=plain`

| Suite / Task | Discovered | Passed | Failed | Skipped | Errors |
| --- | ---: | ---: | ---: | ---: | ---: |
| `:app:compileDebugJavaWithJavac` | — | PASS | — | — | — |
| `:app:compileDebugAndroidTestJavaWithJavac` | — | PASS | — | — | — |
| `testDebugUnitTest` (5 classes) | 18 | 18 | 0 | 0 | 0 |
| `connectedDebugAndroidTest` (23 classes) | 128 | 118 | 10 | 0 | 0 |

- **Passing Instrumented Classes (22/23 classes, 118/118 tests):**
  `Batch2H4B2StreamsResourceCleanupInstrumentedTest` (11/11), `Batch2H4B3AdapterViewLifecycleInstrumentedTest` (4/4), `Batch2H4B4SignatureFileLifecycleInstrumentedTest` (10/10), `CompressionMemorySafetyInstrumentedTest` (4/4), `ExampleInstrumentedTest` (1/1), `GeneratePdfAndOfficeInstrumentedTest` (3/3), `HistoryThumbnailCachingInstrumentedTest` (3/3), `ImgFromPDFInstrumentedTest` (9/9), `LoaderPageProgressInstrumentedTest` (4/4), `OfficeConversionInstrumentedTest` (3/3), `PdfEditorSaveExtractInstrumentedTest` (5/5), `PdfViewerInstrumentedTest` (7/7), `SafUriPermissionInstrumentedTest` (4/4), `HistoryMigrationInstrumentedTest` (7/7), `RecentFileDaoInstrumentedTest` (8/8), `Batch2H1RenderingSafetyInstrumentedTest` (6/6), `Batch2H2EditorCorrectnessInstrumentedTest` (4/4), `Batch2H3SignInstrumentedTest` (4/4), `Batch2H4A1RendererOwnershipInstrumentedTest` (6/6), `Batch2H4A2AsyncOverlayLifecycleInstrumentedTest` (5/5), `Batch2H4B1BitmapOwnershipExportInstrumentedTest` (4/4), `PdfEditorUiVerificationInstrumentedTest` (6/6).
- **Failing Instrumented Class (1/23 classes, 0/10 tests):**
  `MainActivityNavigationInstrumentedTest` (0/10 — all 10 failed with `IllegalStateException: Cannot reset the production HistoryRepository.` at `HistoryRepository.java:144`).

---

## 6. Final Assessments

- **A. Phase 2 Stabilization Closure:** **`FAIL`**
  - **Reason:** While 22 of 23 instrumented test classes (118 tests) and all 18 JVM unit tests pass, the full `connectedDebugAndroidTest` suite fails 10/10 tests in `MainActivityNavigationInstrumentedTest` due to `HistoryRepository` production-singleton leakage across tests in the shared instrumentation process.
- **B. Production Release Readiness:** **`NOT_READY`**
  - **Reason:** `OfficeApiConfig.Mode.MOCK`, `SubscriptionRepository.MOCK_IS_PREMIUM = true`, `debug` signingConfig on `release`, `allowBackup="true"`, and deferred physical-device/SAF/OOM manual QA.

---

## 7. Recommended Prerequisite Task Before Phase 3

- **Smallest Corrective Batch (`PDF_FORGE_BATCH_2G_2I_TEST_ISOLATION_FIX`):**
  1. Ensure `HistoryRepository` test isolation cannot be poisoned across `androidTest` classes in the shared process (e.g., allow `initializeForTests` / `resetForTests` or a test-harness `Rule` to cleanly replace a prior `INSTANCE` in `androidTest`, or avoid calling `resetForTests()` when a production `INSTANCE` is already active in `MainActivityNavigationInstrumentedTest` if an isolated DB isn't needed there).
  2. Re-run the full `.\gradlew.bat connectedDebugAndroidTest --console=plain` (all 128 tests) and verify **128/128 PASS** before closing Phase 2 and starting **Phase 3 — Performance & Memory Optimization**.
