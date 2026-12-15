# PDF Forge — Batch 2G Tests Report (Room Database & Legacy Migration)

- **Task ID:** `PDF_FORGE_BATCH_2G_TESTS_ROOM_DATABASE_AND_MIGRATION`
- **Branch:** `dev_phase2`
- **HEAD:** `4d77d5c` ("Added Font Manager and remove the unused resources.")
- **Status:** `COMPLETED`

---

## 1. Working-Tree Status

### Before & After
All existing uncommitted user modifications were preserved untouched. Only the new test package `app/src/androidTest/java/com/harsh/pdfstudio/data/` (2 test files) and this report (`PDF_FORGE_BATCH_2G_TESTS_REPORT.md`) were added:

- **Modified (`M`):** `app/build.gradle.kts`, `app/proguard-rules.pro`, `gradle/libs.versions.toml`, `HistoryThumbnailCachingInstrumentedTest.java`, `SafUriPermissionInstrumentedTest.java`, `HistoryAdapter.java`, `HistoryFragment.java`, `HomeFragment.java`, `RecentFileItem.java`, `History.java`, `MainActivity.java`, `SaveFile.java`
- **Deleted (`D`):** `app/build.gradle.kts~`, `DeletePDF.java`
- **Untracked (`??`):**
  - `app/src/main/java/com/harsh/pdfstudio/data/` (`PdfForgeDatabase.java`, `RecentFileDao.java`, `RecentFileEntity.java`, `HistoryRepository.java`)
  - `app/src/androidTest/java/com/harsh/pdfstudio/data/` (`RecentFileDaoInstrumentedTest.java`, `HistoryMigrationInstrumentedTest.java`) **(NEW)**
  - `PDF_FORGE_BATCH_2G_TESTS_REPORT.md` **(NEW)**

---

## 2. Files Inspected

- `app/src/main/java/com/harsh/pdfstudio/data/local/PdfForgeDatabase.java`
- `app/src/main/java/com/harsh/pdfstudio/data/local/dao/RecentFileDao.java`
- `app/src/main/java/com/harsh/pdfstudio/data/local/entity/RecentFileEntity.java`
- `app/src/main/java/com/harsh/pdfstudio/data/repository/HistoryRepository.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/HistoryThumbnailCachingInstrumentedTest.java`
- `app/src/androidTest/java/com/harsh/pdfstudio/SafUriPermissionInstrumentedTest.java`

---

## 3. Files Created or Modified

- **Created:**
  - `app/src/androidTest/java/com/harsh/pdfstudio/data/RecentFileDaoInstrumentedTest.java` (8 tests)
  - `app/src/androidTest/java/com/harsh/pdfstudio/data/HistoryMigrationInstrumentedTest.java` (7 tests)
  - `PDF_FORGE_BATCH_2G_TESTS_REPORT.md`
- **Production code modified:** None (existing Room DAO and `HistoryRepository` migration implementation already satisfied all verified cases).

---

## 4. Test Cases Added & Isolation Strategy

All tests use `PdfForgeDatabase.createInMemoryForTest(context)`, `HistoryRepository.initializeForTests(...)` with isolated `files_test` `SharedPreferences`, deterministic `CountDownLatch` synchronization (5s timeout, no `Thread.sleep`), and full cleanup in `@Before`/`@After` (`HistoryRepository.resetForTests()`, DB close, temp directory cleanup).

### `RecentFileDaoInstrumentedTest` (8/8 Passed)
1. `insertNewRecord_generatesPositiveStableIdAndPersistsFields`
2. `duplicateUri_updatesExistingRecordAndRetainsOriginalId`
3. `historyLimit200_evictsOldestRecordsWhenExceeded` (inserts 205 records -> verifies count == 200 and oldest 5 evicted)
4. `getAllNewestFirst_ordersByCreatedAtDescThenIdDesc`
5. `deleteById_removesOnlyMatchingRecordByStableId`
6. `clearAll_removesDatabaseRecordsWithoutDeletingPhysicalPdfFiles` (verifies physical PDF file on disk remains intact)
7. `uniqueConstraintOnPdfUri_rejectsDuplicateInsertAtDatabaseLayer` (asserts `SQLiteConstraintException` on duplicate `pdfUri`)
8. `transactionFailure_rollsBackAllWritesAtomically` (asserts `database.runInTransaction` rolls back partial writes on exception)

### `HistoryMigrationInstrumentedTest` (7/7 Passed)
1. `legacyJson_importsIntoRoomPreservingMetadataAndRemovesLegacyKey`
2. `repeatedReads_doNotDuplicateImportedRecords`
3. `duplicateUrisInLegacyJson_doNotCreateDuplicateDatabaseRows`
4. `emptyLegacyHistory_returnsEmptyAndClearsEmptyJsonArrayKey`
5. `malformedLegacyJson_reportsErrorAndPreservesLegacyData`
6. `invalidIndividualRecords_areSkippedWhileValidRecordsImport`
7. `migrationFailure_preservesRecoverableLegacyDataForSubsequentSuccess` (verifies legacy JSON survives DB failure and recovers cleanly on subsequent open DB)

---

## 5. Build & Test Results

- `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest --console=plain` — **BUILD SUCCESSFUL**
- `.\gradlew.bat connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.data.RecentFileDaoInstrumentedTest,com.harsh.pdfstudio.data.HistoryMigrationInstrumentedTest,com.harsh.pdfstudio.HistoryThumbnailCachingInstrumentedTest,com.harsh.pdfstudio.SafUriPermissionInstrumentedTest" --console=plain` on **`Pixel_6_API_36(AVD) - 16` (`emulator-5554`)**:
  - **22 / 22 PASSED** (`0` failed, `0` skipped, `0` errors):
    - `RecentFileDaoInstrumentedTest`: **8 / 8**
    - `HistoryMigrationInstrumentedTest`: **7 / 7**
    - `HistoryThumbnailCachingInstrumentedTest`: **3 / 3**
    - `SafUriPermissionInstrumentedTest`: **4 / 4**

---

## 6. Failures, Warnings & Known Limitations

- **Failures:** None.
- **Warnings:** Pre-existing `WARNING: The option setting 'android.enableJetifier=true' is deprecated.` in `gradle.properties`.
- **Known Limitations:**
  - `PdfForgeDatabase` currently sets `exportSchema = false`; schema exports should be enabled if future `version > 1` migrations are added.
  - `HistoryRepository.ensureLegacyMigrated()` clears `PREF_KEY` with `.apply()` rather than `.commit()`; same-process reads see the removal immediately in memory, though disk flush is asynchronous.

---

## 7. Remaining Phase 2 Tasks & Recommended Next Batch

- **Remaining Phase 2 Tasks:**
  1. **Batch 2I:** Core shell and navigation regression audit & tests (`MainActivity`, `MoreTools`, `HomeFragment`, drawer/bottom-nav/back-stack).
  2. **Batch 2J:** Extract Images (`ImgFromPDF` / `ExtractPDF`) lifecycle, concurrency, and memory audit & tests.
  3. **Phase 2 Final Audit:** Full integration regression and Phase 2 closure.
- **Recommended Next Batch:** **Batch 2I — Core Shell & Navigation Regression**.
