# PDF Forge — Batch 2G–2I Test Isolation Correction Report

- **Task ID:** `PDF_FORGE_BATCH_2G_2I_TEST_ISOLATION_FIX`
- **Phase:** Phase 2 — Core Stabilization
- **Branch:** `dev_phase2`
- **HEAD:** `4d77d5c94c2404e73096920da4211cd9502dc777`
- **Status:** `COMPLETED`

---

## 1. Working-Tree Status

Preserved all existing uncommitted user changes and prior reports. Changes for this task:
- **Modified:**
  - `app/src/main/java/com/harsh/pdfstudio/data/repository/HistoryRepository.java`
  - `app/src/androidTest/java/com/harsh/pdfstudio/ui/MainActivityNavigationInstrumentedTest.java`
  - `app/src/androidTest/java/com/harsh/pdfstudio/data/HistoryMigrationInstrumentedTest.java`
- **Created:**
  - `app/src/androidTest/java/com/harsh/pdfstudio/data/HistoryRepositoryIsolationInstrumentedTest.java` (3 tests)
  - `PDF_FORGE_BATCH_2G_2I_TEST_ISOLATION_FIX_REPORT.md`

---

## 2. Confirmed Root Cause & Reproduction

- Earlier instrumented tests in the shared `androidTest` process (e.g., `SaveFile` / `History` callers) invoke `HistoryRepository.getInstance(context)` without installing a test repository, initializing `HistoryRepository.INSTANCE` as a production singleton (`testInstance = false`).
- `HistoryRepository.initializeForTests(...)` previously stored the test instance into the same `INSTANCE` field, and `HistoryRepository.resetForTests()` threw `IllegalStateException: Cannot reset the production HistoryRepository.` whenever `INSTANCE != null && !INSTANCE.testInstance`.
- When `MainActivityNavigationInstrumentedTest.setUp()` ran later in the full `connectedDebugAndroidTest` process and called `resetForTests()`, all 10 navigation tests failed with `IllegalStateException`, even though the class passed 10/10 in isolation.

---

## 3. Correction & Test Isolation Strategy

- **Production safeguard preserved (`HistoryRepository.java`):**
  - Added a separate `private static volatile HistoryRepository TEST_INSTANCE;` override slot while keeping `INSTANCE` exclusively for the production singleton.
  - `getInstance(Context)` returns `TEST_INSTANCE` when active, otherwise `INSTANCE` (zero behavioral change in production).
  - `initializeForTests(Context, PdfForgeDatabase)` sets `TEST_INSTANCE` (using `files_test` `SharedPreferences` and in-memory DB) without touching or closing `INSTANCE`.
  - `resetForTests()` shuts down `TEST_INSTANCE.executor`, closes `TEST_INSTANCE.database`, clears `files_test` prefs, and sets `TEST_INSTANCE = null` — and **still throws `IllegalStateException("Cannot reset the production HistoryRepository.")`** if called when `TEST_INSTANCE == null` and a production `INSTANCE` exists.
  - Added `isTestInstanceActive()` so `@After` teardown helpers only reset an active test instance.
- **Test setup fixes:**
  - Removed the premature `HistoryRepository.resetForTests()` call from `@Before setUp()` in `MainActivityNavigationInstrumentedTest` and `HistoryMigrationInstrumentedTest` (keeping cleanup in `@After tearDown()`).
- **New Regression Tests (`HistoryRepositoryIsolationInstrumentedTest.java`, 3/3 passed):**
  1. `productionSingleton_cannotBeResetViaResetForTests`
  2. `testRepository_isolatesFromProductionSingletonAndRestoresSafelyOnReset`
  3. `repeatedSetupAndTeardown_afterProductionInit_doesNotLeakOrFail`

---

## 4. Verification Results

- **Device:** `Pixel_6_API_36(AVD) - 16` (`emulator-5554`)
- **Commands & Results:**
  1. `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest --console=plain`
     - **BUILD SUCCESSFUL**
     - `testDebugUnitTest`: **18 / 18 PASSED** (5 classes, `0` failed, `0` skipped)
  2. `.\gradlew.bat connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.ui.MainActivityNavigationInstrumentedTest" --console=plain`
     - **BUILD SUCCESSFUL**
     - `MainActivityNavigationInstrumentedTest`: **10 / 10 PASSED** (`0` failed, `0` skipped)
  3. `.\gradlew.bat connectedDebugAndroidTest --console=plain`
     - **BUILD SUCCESSFUL**
     - **Full Instrumentation Suite (24 classes):** **131 / 131 PASSED** (`128` original tests + `3` new `HistoryRepositoryIsolationInstrumentedTest` tests; `0` failed, `0` skipped, `0` errors), including `MainActivityNavigationInstrumentedTest` (**10 / 10**).

---

## 5. Warnings & Remaining Limitations

- **Warnings:** Pre-existing `WARNING: The option setting 'android.enableJetifier=true' is deprecated.`
- **Limitations:** Production-readiness blockers documented in `PDF_FORGE_PHASE_2_FINAL_AUDIT_REPORT.md` (`OfficeApiConfig.Mode.MOCK`, `SubscriptionRepository.MOCK_IS_PREMIUM = true`, `debug` keystore on `release`, `allowBackup="true"`, deferred physical-device/SAF/OOM QA) remain outside this test-isolation fix.
- **Next:** Ready for ChatGPT's final read-only Phase 2 audit / closure decision.
