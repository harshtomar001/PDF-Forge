# PDF Forge — Batch 3A Report (Startup & Home Optimization)

- **Task ID:** `PDF_FORGE_BATCH_3A_STARTUP_AND_HOME_OPTIMIZATION`
- **Phase:** Phase 3 — Performance & Memory Optimization
- **Branch:** `dev_phase3`
- **HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35`
- **Status:** `COMPLETED`
- **Bridge Status:** Active via `browser` subagent on `PDF Formatter Phase 10 (11)` (`https://chatgpt.com/c/6b219b13-4c78-83ec-9278-04c59fac8748`).

---

## 1. Working-Tree Status

Preserved baseline and all prior commits. Batch 3A added/modified only:
- **Created:**
  - `app/src/main/java/com/harsh/pdfstudio/utils/HistoryThumbnailCache.java`
  - `app/src/androidTest/java/com/harsh/pdfstudio/Batch3AStartupAndHomeInstrumentedTest.java` (4 tests)
  - `PDF_FORGE_BATCH_3A_REPORT.md`
- **Modified:**
  - `app/src/main/java/com/harsh/pdfstudio/ui/SplashActivity.java`
  - `app/src/main/java/com/harsh/pdfstudio/ui/MainActivity.java`
  - `app/src/main/java/com/harsh/pdfstudio/data/local/dao/RecentFileDao.java`
  - `app/src/main/java/com/harsh/pdfstudio/data/repository/HistoryRepository.java`
  - `app/src/main/java/com/harsh/pdfstudio/adapter/HistoryAdapter.java`
  - `app/src/main/java/com/harsh/pdfstudio/fragments/HomeFragment.java`

---

## 2. Files Inspected

`SplashActivity.java`, `SplashView.java`, `MainActivity.java`, `HomeFragment.java`, `RecentFileDao.java`, `RecentFileEntity.java`, `HistoryRepository.java`, `HistoryAdapter.java`, `GetFirstPage.java`.

---

## 3. Confirmed Issues, Root Causes & Implemented Changes

1. **Optimization A — Splash-screen startup (`SplashActivity.java`):**
   - **Root cause:** `SplashActivity` used `SplashScreen.installSplashScreen(this)` (which already renders the system launch screen during cold start) and then waited an additional hardcoded `NAV_DELAY_MS = 3400` ms while running a decorative `SplashView` animation, with no auth/onboarding logic.
   - **Fix:** Removed the 3,400 ms `Handler.postDelayed` block and `SplashView` inflation; `SplashActivity` now routes directly to `MainActivity` once (guarded by `STATE_NAVIGATED` across recreation) and calls `finish()`.
2. **Optimization B — `MainActivity` offscreen retention (`MainActivity.java`):**
   - **Root cause:** `viewPager_nav_bottom.setOffscreenPageLimit(3)` eagerly created and retained all 4 tab fragments (`Home`, `Tools`, `History`, `Settings`) at startup (`574` Views).
   - **Fix:** Removed `setOffscreenPageLimit(3)` to use `ViewPager2`'s default (`OFFSCREEN_PAGE_LIMIT_DEFAULT = -1`), lazily creating offscreen tabs only when visited.
3. **Optimization C — Home newest-2 Room query (`RecentFileDao.java`, `HistoryRepository.java`, `HomeFragment.java`):**
   - **Root cause:** `HomeFragment.loadRecentFiles(...)` loaded up to 200 Room records via `getAllNewestFirst()` even though it only displays `Math.min(2, files.size())`.
   - **Fix:** Added `@Query("SELECT * FROM recent_files ORDER BY createdAt DESC, id DESC LIMIT :limit") getRecentNewestFirst(int limit)` in `RecentFileDao`, `getRecentFiles(int limit, callback)` in `HistoryRepository` (sharing `mapEntitiesToItems(...)`), and updated `HomeFragment` to call `getRecentFiles(2, ...)`.
4. **Optimization D — Shared thumbnail cache (`HistoryThumbnailCache.java`, `HistoryAdapter.java`, `HomeFragment.java`):**
   - **Root cause:** `HomeFragment` rendered its 2 thumbnails directly via `GetFirstPage` without checking or populating `HistoryAdapter.THUMBNAIL_CACHE`.
   - **Fix:** Extracted `HistoryThumbnailCache` (thread-safe `LruCache<String, Bitmap>`, zero `Context`/`Activity`/`Fragment` references) and delegated both `HistoryAdapter` and `HomeFragment` to it, invalidating keys on `HomeFragment` delete and avoiding recycling cached bitmaps.

---

## 4. Before / After Measurements

- **Device:** `Pixel_6_API_36(AVD) - 16` (`sdk_gphone64_x86_64`, API 36)
- **Build Variant:** `debug` (`app-debug.apk`)
- **Procedure:** Cold start measured via `adb shell am force-stop com.harsh.pdfstudio` + `am start -W -n com.harsh.pdfstudio/.ui.SplashActivity` (2 runs); idle memory/views via `adb shell dumpsys meminfo com.harsh.pdfstudio` after `MainActivity` settled.

| Metric | Before (Phase 3 Audit Baseline) | After (Batch 3A) | Delta |
| --- | --- | --- | --- |
| Cold `am start -W` reported time | `2,216 ms` / `2,482 ms` (`SplashActivity`) | `4,055 ms` / `3,680 ms` (reaches `MainActivity` directly) | Direct to `MainActivity` |
| Intentional splash delay | `3,400 ms` (`NAV_DELAY_MS`) | `0 ms` | **`-3,400 ms`** |
| Effective cold launch to `MainActivity` | `~5,616–5,882 ms` | **`3,680–4,055 ms`** | **`~1.6–2.2s` faster** |
| Warm startup (`am start -W`) | `NOT MEASURED` (`MainActivity` `exported="false"`; launcher intent unresolved in shell) | `NOT MEASURED` (same) | — |
| `MainActivity` idle `Views` | `574` | **`257`** | **`-317` (`-55.2%`)** |
| `MainActivity` idle `TOTAL PSS` | `109,438 KB` | **`97,430 KB`** | **`-12,008 KB`** (`-11.7 MB`) |
| `MainActivity` idle `TOTAL RSS` | `253,804 KB` | **`240,064 KB`** | **`-13,740 KB`** (`-13.4 MB`) |
| `Java Heap` PSS / `Native Heap` PSS | `20,584 KB` / `26,308 KB` | **`17,108 KB` / `19,076 KB`** | **`-3,476 KB` / `-7,232 KB`** |
| Home Room rows fetched | Up to `200` | **At most `2`** (`LIMIT 2`) | **-99% max rows** |
| Home <-> History thumbnail reuse | `0` shared hits | **Verified shared hit (`1` hit, `0` re-renders)** | Eliminates duplicate renders |

---

## 5. Build & Verification Results

- **Command 1 (Compile, JVM Unit Tests, Install):**
  `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest installDebug --console=plain` — **BUILD SUCCESSFUL**
  - `testDebugUnitTest`: **18 / 18 PASSED** (5 classes, `0` failed, `0` skipped)
- **Command 2 (Full Instrumentation Suite):**
  `.\gradlew.bat connectedDebugAndroidTest --console=plain` on `Pixel_6_API_36(AVD) - 16` — **BUILD SUCCESSFUL**
  - **135 / 135 PASSED** across **25 classes** (`131` Phase 2 baseline + `4` new `Batch3AStartupAndHomeInstrumentedTest` tests; **`0` failed, `0` skipped, `0` errors**):
    - `Batch3AStartupAndHomeInstrumentedTest`: **4 / 4 PASSED**
    - `MainActivityNavigationInstrumentedTest`: **10 / 10 PASSED**
    - `HistoryThumbnailCachingInstrumentedTest`: **3 / 3 PASSED**
    - `RecentFileDaoInstrumentedTest`: **8 / 8 PASSED**
    - `HistoryMigrationInstrumentedTest`: **7 / 7 PASSED**
    - `HistoryRepositoryIsolationInstrumentedTest`: **3 / 3 PASSED**
    - All remaining 19 Phase 2 classes: **100 / 100 PASSED**.

---

## 6. Warnings, Limitations & Next Recommendation

- **Warnings:** Pre-existing `android.enableJetifier=true` deprecation warning and deprecation note in `ExtractPDF.java`.
- **Limitations:** Warm startup via shell `am start -W` remains `NOT MEASURED` (`MainActivity` `exported="false"`); emulator timings are x86_64 debug-build baselines.
- **Recommended Next Batch:** **`PDF_FORGE_BATCH_3B_EDITOR_BITMAP_CACHE_BUDGETING`** (`Edit_Pdf_Edit_Page` + `EditPDF_adap` combined bitmap cache budgeting).
