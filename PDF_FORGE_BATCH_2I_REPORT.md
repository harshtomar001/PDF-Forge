# PDF Forge — Batch 2I Report (Core Shell & Navigation Regression)

- **Task ID:** `PDF_FORGE_BATCH_2I_CORE_SHELL_NAVIGATION_REGRESSION`
- **Phase:** Phase 2 — Core Stabilization
- **Branch:** `dev_phase2`
- **HEAD:** `4d77d5c` ("Added Font Manager and remove the unused resources.")
- **Status:** `COMPLETED`

---

## 1. Working-Tree Status

All existing uncommitted user modifications were preserved untouched. Only the new Batch 2I instrumented test class and this report were added:
- **Created:**
  - `app/src/androidTest/java/com/harsh/pdfstudio/ui/MainActivityNavigationInstrumentedTest.java` (10 tests)
  - `PDF_FORGE_BATCH_2I_REPORT.md`
- **Production code modified:** None (existing navigation implementation passed all regression checks).

---

## 2. Files Inspected

- `app/src/main/java/com/harsh/pdfstudio/ui/MainActivity.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/MoreTools.java`
- `app/src/main/java/com/harsh/pdfstudio/ui/ProfileActivity.java`
- `app/src/main/java/com/harsh/pdfstudio/adapter/MainPagerAdapter.java`
- `app/src/main/java/com/harsh/pdfstudio/fragments/HomeFragment.java`
- `app/src/main/res/layout/home_main_page.xml`
- `app/src/main/res/layout/drawer_layout.xml`
- `app/src/main/res/menu/bottom_home_menu.xml`

---

## 3. Navigation Behavior Verified

- **Bottom Navigation & ViewPager2:**
  - `MainActivity` sets `viewPager_nav_bottom.setUserInputEnabled(false)` by design (no user swipe between tabs).
  - `BottomNavigationView` switches all 4 tabs (`nav_home` -> `0`, `nav_tools` -> `1`, `nav_history` -> `2`, `nav_settings` -> `3`), handles reselection without crashing, survives rapid repeated switching, and preserves selected tab + `ViewPager2` position across `Activity.recreate()`.
- **Drawer Navigation:**
  - Opens via `R.id.menuBtn`, closes on back press before changing tabs, and closes on destination selection (`PrivacyPolicy` verified via `ActivityMonitor`).
- **Back Navigation Priority:**
  1. Close open `DrawerLayout` first.
  2. Handle `openedSettingsFromProfile` return flow (`Settings` tab -> `ProfileActivity` or `AuthActivity` redirect when signed out).
  3. Return to `nav_home` (`0`) when on another main tab.
  4. Exit foreground (`ON_STOP` / `moveTaskToBack` on Android 16) when already on Home.
- **MoreTools Navigation:**
  - `MoreTools` renders 13 tool cards in `RecyclerView` and launches expected target Activities (`MergePdfActivity` verified).

---

## 4. Tests Added (`MainActivityNavigationInstrumentedTest.java`, 10/10 Passed)

1. `initialState_selectsHomeTabWithClosedDrawer`
2. `bottomNavigation_switchesAllTabsAndHandlesReselect`
3. `rapidRepeatedNavigation_remainsConsistent`
4. `viewPager_userInputDisabledByDesignAndDoesNotBreakTabSync`
5. `activityRecreation_preservesSelectedBottomNavAndViewPagerTab`
6. `drawer_opensAndBackPressClosesDrawerBeforeChangingTab`
7. `drawerDestination_privacyPolicyOpensExpectedActivityAndClosesDrawer`
8. `backNavigation_returnsToHomeFromOtherTab_thenFinishesOnHome`
9. `openSettingsFromProfileIntent_selectsSettingsAndBackReturnsToProfileOrAuth`
10. `moreTools_displays13ToolsAndLaunchesTargetActivity`

---

## 5. Build & Test Results

- Command:
  `.\gradlew.bat :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestJavaWithJavac testDebugUnitTest connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.harsh.pdfstudio.ui.MainActivityNavigationInstrumentedTest" --console=plain`
- Result: **BUILD SUCCESSFUL**
  - `:app:compileDebugJavaWithJavac`: PASS
  - `:app:compileDebugAndroidTestJavaWithJavac`: PASS
  - `testDebugUnitTest`: PASS
  - `connectedDebugAndroidTest` on `Pixel_6_API_36(AVD) - 16` (`emulator-5554`): **10 / 10 PASSED** (`0` failed, `0` skipped, `0` errors)

---

## 6. Bugs, Warnings & Deferred Manual QA

- **Production bugs found:** None.
- **Warnings:** Pre-existing `WARNING: The option setting 'android.enableJetifier=true' is deprecated.`
- **Deferred Manual QA:**
  - Signed-in `ProfileActivity` -> Settings -> Back -> `ProfileActivity` (emulator test account is signed out, so `ProfileActivity.bindUserData()` redirects to `AuthActivity` as designed; both paths are covered by the test monitor).
  - External browser intents from drawer items (`About PDF Studio`, `Help`, `Terms`, `About Developer`) and SAF picker cards in `MoreTools` (`View PDF`, `View Doc`).

---

## 7. Remaining Phase 2 Work & Recommended Next Batch

- **Remaining:** **Batch 2J** (Extract Images lifecycle, concurrency, and memory testing) and **Phase 2 Final Audit**.
- **Recommended Next Batch:** **Batch 2J — Extract Images (`ImgFromPDF` / `ExtractPDF`) Lifecycle, Concurrency & Memory Verification**.
