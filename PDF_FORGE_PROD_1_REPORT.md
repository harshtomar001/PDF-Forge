# PDF Forge — PROD-1 Release Security Configuration Report

- **Task ID:** `PDF_FORGE_PROD_1_RELEASE_SECURITY_CONFIGURATION`
- **Branch:** `dev_phase3`
- **Baseline HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35`
- **Final HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35` (no commits or Git history changes)
- **Verdict:** **`PASS_WITH_LIMITATIONS`** *(all PROD-1 configuration changes and debug/unsigned-release/manifest/XML verifications passed; signed release APK verification was not performed because no legitimate release keystore credentials are present in the environment).*

---

## 1. Initial & Final Working-Tree Status

All pre-existing Phase 3 modified and untracked files were preserved untouched. No staging, committing, pushing, resetting, cleaning, reverting, or discarding was performed.

**Files modified in `PROD-1`:**
- `app/build.gradle.kts`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/xml/backup_rules.xml`
- `app/src/main/res/xml/data_extraction_rules.xml`
- `app/src/main/res/xml/network_security_config.xml`

**Files added in `PROD-1`:**
- `app/src/debug/res/xml/network_security_config.xml`
- `PDF_FORGE_PROD_1_REPORT.md`

**Deleted files:** None.

---

## 2. Signing Configuration Design (`app/build.gradle.kts`)

### Implementation & Rationale
- Removed `signingConfig = signingConfigs.getByName("debug")` from `buildTypes.release`.
- Added `resolveSigningParam(key)` checking (in order):
  1. Environment variables (`System.getenv(key)`)
  2. Gradle properties (`providers.gradleProperty(key)`)
  3. Untracked root `local.properties` or `keystore.properties` (both listed in `.gitignore`)
- Required keys (no secrets hardcoded or printed):
  - `RELEASE_STORE_FILE` (path relative to root project or absolute path)
  - `RELEASE_STORE_PASSWORD`
  - `RELEASE_KEY_ALIAS`
  - `RELEASE_KEY_PASSWORD`
- **When all 4 credentials are present and the keystore file exists:** `signingConfigs.create("release")` is created and assigned to `buildTypes.release.signingConfig`.
- **When credentials are absent:** `signingConfig` is set to `null` (never falling back to `debug`), and Gradle logs a non-secret lifecycle notice:
  `[PDF_FORGE_SIGNING] Release signing credentials not configured (set RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD in env, Gradle properties, local.properties, or keystore.properties). Release artifacts will be UNSIGNED.`
- **Debug builds:** Continue using the standard debug keystore without requiring release credentials.

### Safe Local Setup Procedure (No Secrets Included)
Add the four keys to untracked `local.properties` or `keystore.properties` (or export them as CI/shell environment variables) before running `assembleRelease` or `bundleRelease`:
```properties
RELEASE_STORE_FILE=path/to/your-release-keystore.jks
RELEASE_STORE_PASSWORD=<your-store-password>
RELEASE_KEY_ALIAS=<your-key-alias>
RELEASE_KEY_PASSWORD=<your-key-password>
```

---

## 3. Explicit Backup Policy (`AndroidManifest.xml`, `backup_rules.xml`, `data_extraction_rules.xml`)

### Policy & Rationale
- **Manifest:** Set `android:allowBackup="false"` on `<application>` in `app/src/main/AndroidManifest.xml`, keeping `android:fullBackupContent="@xml/backup_rules"` and `android:dataExtractionRules="@xml/data_extraction_rules"`.
- **Legacy (`backup_rules.xml`) & Android 12+ (`data_extraction_rules.xml`):** Explicitly excluded `root`, `file`, `database`, `sharedpref`, and `external` across `<full-backup-content>`, `<cloud-backup>`, and `<device-transfer>` (which on Android 12+ is governed by `<device-transfer>` even when `allowBackup="false"`).
- **What is excluded:** Room database (`pdf_forge_db` / recent history & document URIs), `SharedPreferences`, auth/session state, caches, temporary files, and app-private files.
- **What is preserved:** User-created PDFs/images saved in shared storage (`Downloads`/`Documents`/SAF locations) remain untouched by app backup exclusion.
- **User-visible consequence:** Reinstalling the app or transferring to a new device will not restore in-app recent-file history, theme/UI preferences, or cached thumbnails (preventing stale/revoked SAF URI errors and private document metadata leakage).

---

## 4. Debug vs. Release Network Security (`network_security_config.xml`)

- **`app/src/main/res/xml/network_security_config.xml` (packaged into `release`):** Enforces `<base-config cleartextTrafficPermitted="false" />` — all release network traffic requires HTTPS, with no `10.0.2.2` or `localhost` exceptions.
- **`app/src/debug/res/xml/network_security_config.xml` (packaged into `debug` only):** Retains `<base-config cleartextTrafficPermitted="false" />` plus `<domain-config cleartextTrafficPermitted="true">` for `10.0.2.2` and `localhost` (`includeSubdomains="false"`) for emulator/local backend testing.

---

## 5. Verification Commands & Results

1. **Debug build, manifest merge, resource merge & signing report:**
   - Command: `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:processDebugManifest :app:processReleaseManifest :app:mergeDebugResources :app:mergeReleaseResources :app:signingReport --console=plain`
   - Result: **PASS** (`BUILD SUCCESSFUL in 1m 53s`).
   - `:app:signingReport` confirmed:
     - `Variant: debug` -> `Config: debug`
     - `Variant: release` -> `Config: null`, `Store: null`, `Alias: null`
   - Merged manifests confirmed `android:allowBackup="false"`, `android:dataExtractionRules="@xml/data_extraction_rules"`, and `android:fullBackupContent="@xml/backup_rules"` in both `debug` and `release` (`android:debuggable="true"` only in `debug`).

2. **Unsigned release APK build (credentials absent):**
   - Command: `.\gradlew.bat :app:assembleRelease --console=plain`
   - Result: **PASS** (`BUILD SUCCESSFUL in 3m 7s`). Produced `app/build/outputs/apk/release/app-release-unsigned.apk`.

3. **Packaged APK `META-INF` & compiled XML verification (`aapt2 dump xmltree`):**
   - **Debug (`app-debug.apk`):** `res/xml/network_security_config.xml` contains `base-config cleartextTrafficPermitted=false` + `domain-config cleartextTrafficPermitted=true` for `10.0.2.2` and `localhost`.
   - **Release (`app-release-unsigned.apk`):**
     - `META-INF` contains **no** `.RSA`, `.DSA`, `.EC`, or `.SF` signature files (confirmed unsigned).
     - Shrunk `network-security-config` (`res/8G.xml`) contains **only** `base-config cleartextTrafficPermitted=false` (`10.0.2.2` and `localhost` are absent).
     - Shrunk `full-backup-content` (`res/Qq.xml`) and `data-extraction-rules` (`res/4j.xml`) contain all 5 `<exclude>` rules (`root`, `file`, `database`, `sharedpref`, `external`) across `<cloud-backup>` and `<device-transfer>`.

4. **JVM Unit Tests (post-edit):**
   - Command: `.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --console=plain`
   - Result: **24 / 24 PASSED** across 7 XML test suites (`FAILURES=0`, `ERRORS=0`, `SKIPPED=0`, `BUILD SUCCESSFUL in 1m 21s`).

---

## 6. Checks Not Performed & Remaining Blockers

- **Not Performed:** Signing verification with real release keystore credentials (`apksigner verify` on a signed release APK/AAB), because no release keystore or credentials exist in this environment (and creating/requesting secrets was explicitly prohibited).
- **Remaining Production-Readiness Blockers (Outside `PROD-1` Scope):**
  - `PROD-002` (P0): `OfficeApiConfig.Mode.MOCK` & `https://api.pdfstudio.example`.
  - `PROD-003` (P0): `SubscriptionRepository.MOCK_IS_PREMIUM = true` & unimplemented Play Billing.
  - `PROD-006` (P1): Physical-device, signed-release-R8-APK, and large-document QA.
  - `PROD-007`..`PROD-010` (P2/P3): Exported `DocxViewerActivity`/`PDF_View` hardening, `file_paths.xml` scoping, release `Log.*` stripping, compression backend SLA check, and versioning/ABI/Jetifier hygiene.
