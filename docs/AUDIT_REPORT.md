# BxB (Blackbox) — Phase 1 Read-Only Technical & Security Audit Report
# BxB (Blackbox) — Phase 1 Historical Audit Archive

> Generated from read-only inspection of the repository at commit/workspace state (`9,348` main Kotlin LOC + `190` unit test Kotlin LOC = `9,538` Kotlin LOC across `45` `.kt` files) plus `:app:dependencies`, `lintDebug`, and merged `AndroidManifest.xml`.
> Read-only technical baseline performed before multi-module refactor (original single-module `:app` with `9,348` main Kotlin LOC + `190` test Kotlin LOC). All findings below were resolved across Phases 1–9.

---
## 1. Historical Findings & Remediations Applied

## 1. Repository Hygiene & IP Cleanliness

| Finding | Location | Severity | Fix Action |
|---|---|---|---|
| Personal username & absolute machine path in docs | `README.md:14` (`<HOME>/.../BxB`) | **High** (Sale/IP hygiene) | Replace with generic relative path instructions. |
| Personal full name in unit test fixture | `app/src/test/java/com/bxb/blackbox/CardOcrParserTest.kt:18,24` | **Medium** (IP hygiene) | Replace with generic test placeholder (e.g. `ALEX MERCER`). |
| Unignored `.kotlin/` & stray parent workspace files | `.gitignore`, parent directory (`/BxB.zip`, `.idea/`, `.DS_Store`) | **Medium** | Add `/.kotlin/`, `**/.DS_Store`, `__MACOSX/`, `*.apk`, `*.aab` to `.gitignore`; ensure release/transfer zips exclude `local.properties`, `.idea/`, `.gradle/`, `.kotlin/`, `build/`. |
| Hardcoded realistic bank IIN PANs in production & tests | `CardRepository.kt:62,80`, `EncryptedBackupManagerTest.kt:21,38`, `BinLookupRepositoryTest.kt:24,28,35,40` | **High** (`BXB_RULES` §3.3) | Replace Ghost Vault seed data & test PANs with published Stripe/EMV/ISO test ranges (`400000...`, `4111...`, `5555...`, `378282...`) or synthetic placeholders cleanly separated from issuer rules. |
| Prohibited "un-retrievable" phrasing in 6 locations | `README.md:1`, `strings.xml:3`, `BlackholeSingularityHero.kt:389`, `AuthAndOnboardingScreens.kt:122,447`, `SecurityBackupSettingsScreen.kt:376` | **High** (`BXB_RULES` §3.2 & §3.9) | Replace every occurrence with `"encrypted on your device; only you hold the keys"`. |
| Leftover legacy backup format prefixes | `EncryptedBackupManager.kt:49-50` (`"VX1:"`, `"CV1:"`) | **Low** | Remove legacy `VX1:`/`CV1:` or isolate explicitly when `BxB Vault Format v1` is implemented. |

---

## 2. Module & Class Inventory (Current Single-Module `:app`)

**Main Source (`9,348` lines across 40 `.kt` files):**

| Package / Layer | File | Lines | Notes / Audit Observation |
|---|---|---|---|
| App / Entry | `BxBApplication.kt` | 38 | Eagerly loads `sqlcipher`, constructs all singletons (`Billing`, `Tink`, `BinRepo`), schedules WorkManager on startup. |
| App / Entry | `MainActivity.kt` | 393 | Large single-activity router (`VaultRoute`), missing `BackHandler` + `enableOnBackInvokedCallback`, locks on `ON_PAUSE`. |
| UI / ViewModel | `ui/viewmodel/VaultViewModel.kt` | **1,192** | **God-object**: mixes Gate 1/2 auth, lockouts, biometrics, Ghost Vault, card CRUD, keypad state, BIN lookup, NFC, OCR, clipboard ticker, billing listener, backup/QR, reminders. Also contains `EmptySuperCall` lint warning (`L1176`). |
| UI / Screens | `ui/screens/HomeAndListScreens.kt` | **787** | **Giant screen**: duplicates `HorizontalPager` + `pageOffset` carousel logic; reads `currentPageOffsetFraction` in composition (`FrequentlyChangingValue` warnings). |
| UI / Screens | `ui/screens/AuthAndOnboardingScreens.kt` | **648** | Used legacy blackhole hero, deprecated password transform, legacy phrasing. |
| UI / Screens | `ui/screens/CardEditorScreen.kt` | **604** | Monolithic form + keypad dock + scanner overlay; card-only fields (`Bank`, `CVV`, `Expiry`, `Credit/Debit`). |
| UI / Screens | `ui/screens/SecurityBackupSettingsScreen.kt` | **583** | Mixes palettes, posture audit, switches, ghost setup, SAF export/import, QR display/scan dialogs. |
| UI / Screens | `ui/screens/CardDetailScreen.kt` | 311 | Calls `authenticateSimpleGate` (no `CryptoObject`), revealed secret does not auto-hide on timer. |
| UI / Screens | `ui/screens/SupportProSheet.kt` | 206 | Coupled directly to `OfflinePlayBillingManager` inside `:app` without flavor boundary. |
| UI / Components | `ui/components/InteractiveFlippableCard.kt` | **512** | Gyroscope metallic shimmer always active; `Modifier` parameter ordering warning (`L78`). |
| UI / Components | `ui/components/BlackholeSingularityHero.kt` | **415** | Ran continuous `withFrameNanos` animation over a 732 KB PNG bitmap (`blackhole_singularity.png`); legacy phrasing (`L389`). |
| UI / Components | `ui/components/ObsidianSurfaceComponents.kt` | 301 | Decodes 871 KB `blackhole_horizon_bg.png` on auth backdrop; uses `spring()` bounce; `Modifier` parameter warnings (`L56,227`); non-lambda `.offset` (`L184`). |
| UI / Components | `ui/components/GhostScannerSheet.kt` | 293 | CameraX + ML Kit + ZXing overlay; OCR only, no document scanner capture/dewarp/lossless save mode. |
| UI / Components | `ui/components/CardsHubButton.kt` | 290 | `DampingRatioMediumBouncy` spring expand; non-lambda `.offset` warning (`L101`). |
| UI / Components | `ui/components/CustomSecureKeypad.kt` | 185 | Good anti-keylogger foundation; `Modifier` order warning (`L45`), non-lambda `.offset` (`L167`), uses bouncy default `spring()`. |
| UI / Theme | `ui/theme/VaultTheme.kt` | 160 | Matte obsidian tokens; currently lacks STILL `Archival Paper` light palette, `Plus Jakarta Sans` / tabular mono tokens, and critically-damped motion spec. |
| UI / Theme | `ui/theme/TactileHaptics.kt` | 64 | Custom `Vibrator` service wrapper (`VIBRATE` permission required); separate from Compose `HapticFeedback`. |
| Crypto | `data/crypto/VaultSecurityRepository.kt` | 268 | Implements Gate 1 PIN verify + MVK `OR`-slot envelope + Ghost Vault + wall-clock lockout counter (`currentTimeMillis()`). |
| Crypto | `data/crypto/EncryptedBackupManager.kt` | 147 | `BxB1:` AES-256-GCM uses PBKDF2-HMAC-SHA256 instead of Argon2id; card-only JSON DTO; keeps legacy `VX1:`/`CV1:` prefixes. |
| Crypto | `data/crypto/BiometricAuthHelper.kt` | 128 | Has both `CryptoObject` unlock (`authenticateWithCrypto`) AND weaker `authenticateSimpleGate` (`CardDetailScreen`). |
| Crypto | `data/crypto/KeystoreManager.kt` | 111 | `BIOMETRIC_STRONG` + StrongBox fallback + `setInvalidatedByBiometricEnrollment(true)`. |
| Crypto | `data/crypto/TinkPreferencesStore.kt` | 104 | DataStore encrypted via Tink AES256-GCM wrapped by Keystore; `loadMetadata()` silently falls back to blank defaults on decryption error (risk of state reset!). |
| Crypto | `data/crypto/Argon2KeyDeriver.kt` | 94 | Fixed 32 MiB / t=3 (`M_COST_KIB = 32768`); not yet 64 MiB + device-calibrated; wipes UTF-8 byte buffers properly. |
| Crypto | `data/crypto/DeviceSecurityScanner.kt` | 67 | Checks `su`/Magisk paths, test-keys, emulator props, `Debug.isDebuggerConnected()`, `/proc/self/maps` Frida, manifest `INTERNET`. |
| Crypto | `data/crypto/SecureClipboardHelper.kt` | 52 | Sets `EXTRA_IS_SENSITIVE` on API 33+ and auto-wipes via coroutine `delay`. |
| DB | `data/db/CardRepository.kt` | 158 | Manages single active SQLCipher DB + MVK copy; holds full decrypted `List<VaultCard>` in `StateFlow`. |
| DB | `data/db/CardEntity.kt` | 75 | Payment-card-only schema (`vault_cards`). |
| DB | `data/db/CardDatabase.kt` | 34 | Room + SQLCipher `SupportOpenHelperFactory`, `exportSchema = true`, `.fallbackToDestructiveMigration(dropAllTables = false)` (actually still needs explicit `Migration` objects once v2 lands). |
| DB | `data/db/CardDao.kt` | 32 | Methods `getCardById()` (`L19`) and `wipeAllCards()` (`L31`) are **unused**. |
| Billing | `data/billing/OfflinePlayBillingManager.kt` | 261 | Eagerly constructed and initialized at app startup (`reconnection failed` logcat when sideloaded); pulls Play Services Location & Datatransport transitively. |
| Features | `data/nfc/EmvNfcReader.kt` | 228 | Clean `IsoDep` APDU + TLV parser for VISA/MC/RuPay/Amex AIDs. |
| Features | `data/reminders/CardReminderWorker.kt` | 86 | Stores prebuilt `summary` string including bank name in unencrypted SharedPreferences (`bxb_local_reminders`)! (`L78-83`, violates Privacy rules!). Also triggers `[UseKtx]` warning (`L79`). |
| Features | `data/sensors/VaultSensorManager.kt` | 94 | Registers rotation vector + accelerometer; tilt vector always emitted when resumed (drains battery unnecessarily unless gated/off by default). |
| Features | `data/bin/BinLookupRepository.kt` | 73 | Loads 91-row JSON synchronously into `Map` via `lazy`; lacks binary/SQLite O(log n) index, encrypted user-override DB, or signed updates. |
| Features | `data/bin/BinEntry.kt` | 20 | Data models for BIN entry and lookup result. |
| Features | `data/ocr/CardOcrParser.kt` | 67 | Offline regex card line / expiry / uppercase holder parser. |
| Features | `data/qr/QrCodeGenerator.kt` | 32 | ZXing QR bitmap generator; triggers `[UseKtx]` warning (`L27`). |
| Domain | `domain/model/CardModels.kt` | 109 | Card-only models (`CardCategory`, `CardNetwork` lacks Discover/Diners/JCB/UnionPay lengths cleanly, `VaultCard`, `LockStage`, `SecurityPosture`). |
| Domain | `domain/util/CardNumberUtils.kt` | 109 | Luhn + prefix network detection (missing UnionPay, JCB, Maestro per Section 9.1). |
| Domain | `domain/util/SensitiveBuffer.kt` | 17 | Array zeroing helper (`Arrays.fill`). |

**Tests (`190` lines across 5 `.kt` files):**
- `BinLookupRepositoryTest.kt` (45), `CardNumberUtilsTest.kt` (43), `EncryptedBackupManagerTest.kt` (43), `CardOcrParserTest.kt` (32), `EmvNfcParserTest.kt` (27). Zero tests for crypto wrapping/tampering, Argon2 calibration, lockout state machine, `TinkPreferencesStore`, ID validators, Room migrations, or `FLAG_SECURE`.

---

## 3. Direct & Critical Transitive Dependencies (with Licence & Commercial Notes)

Observed via `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`:

| Dependency | Version | Purpose | Licence | Commercial / Telemetry Risk |
|---|---|---|---|---|
| Kotlin Stdlib / Serialization | `2.4.21` / `1.13.0` | Language runtime & JSON DTOs | Apache-2.0 | Low |
| AndroidX Core / AppCompat / Lifecycle / Activity / Navigation | `1.19.0` / `1.8.0` / `2.11.0` / `1.13.0` / `2.10.2` | Jetpack architecture | Apache-2.0 | Low |
| Compose BOM + Material3 + Material Icons Extended | `2026.11.01` | UI toolkit & Material icons | Apache-2.0 | **High APK size bloat** from `material-icons-extended` (~10+ MB dex/resources before R8); replace with custom STILL 24×24 SVGs + minimal vector subset! |
| `androidx.biometric:biometric` | `1.1.0` | Strong biometric auth (`CryptoObject`) | Apache-2.0 | Low (`USE_FINGERPRINT` legacy perm auto-merged). |
| `androidx.room:room-*` + `sqlite-ktx` | `2.8.5` / `2.7.0` | Local structured DB & FTS | Apache-2.0 | Low |
| `net.zetetic:sqlcipher-android` | `4.20.0` | AES-256 encrypted SQLite native lib | Modified BSD-3-Clause (OpenSSL derived) | Medium — verify attribution & OpenSSL notice in `THIRD_PARTY_LICENSES.md`. |
| `com.google.crypto.tink:tink-android` | `1.24.0` | Keyset AEAD & Streaming AEAD | Apache-2.0 | Low |
| `androidx.datastore:datastore-preferences` | `1.3.0` | Typed encrypted settings host | Apache-2.0 | Low |
| `com.lambdapioneer.argon2kt:argon2kt` | `1.6.0` | Argon2id JNI KDF | MIT (with CC0/Apache-2.0 upstream `phc-winner-argon2`) | Low |
| `androidx.camera:camera-*` | `1.7.0` | CameraX capture & frame analyzer | Apache-2.0 | Pulls `camera-camera2-pipe` + `exifinterface`. |
| **`com.google.mlkit:text-recognition`** | `16.0.1` | Bundled offline Latin OCR | Google ML Kit ToS (Proprietary binaries; bundled wrapper Apache-2.0) | **Pulls `com.google.android.datatransport:transport-*` (`3.0.0`/`3.1.8`) + `com.google.firebase:firebase-components` / `firebase-encoders*` + `play-services-base/basement`!** Also adds ~20+ MB native OCR models. |
| `com.google.zxing:core` | `3.5.4` | QR/barcode generation & decoding | Apache-2.0 | Low |
| `androidx.work:work-runtime-ktx` | `2.12.0` | Offline local reminder scheduling | Apache-2.0 | Merges `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` + `DiagnosticsReceiver` (`DUMP`). |
| **`com.android.billingclient:billing-ktx`** | `9.1.0` | Play Store Pro & Tip Jar | Google Play Billing ToS | **Pulls `datatransport:transport-*` AND `play-services-location:19.0.0` (`play-services-places-placereport`)!** Must isolate to `consumer` flavor (`enterprise` must have zero Play deps). |

> **Root cause of logcat telemetry warning confirmed:** `TransportBackendDiscovery`, `JobInfoSchedulerService`, and `AlarmManagerSchedulerBroadcastReceiver` are injected into the merged manifest by `com.google.android.datatransport` pulled transitively from **both** `mlkit:text-recognition` and `billing-ktx`. Because `INTERNET` and `ACCESS_NETWORK_STATE` are stripped, `TransportRuntime` fails safely when trying to query `ConnectivityService`, emitting logcat warnings. Exclusion/flavor isolation must be tested cleanly in Phase 1 / Phase 4 / Phase 8.

---

## 4. Permissions & Manifest Audit

### Declared in `app/src/main/AndroidManifest.xml`
- Stripped (`tools:node="remove"`): `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` *(triggers unused-remove warning currently)*, `com.google.android.gms.permission.AD_ID` *(triggers unused-remove warning currently)* — keeping all 4 stripped blocks guarantees no transitive SDK bump can silently re-introduce network or ad IDs.
- Declared explicitly: `HIDE_OVERLAY_WINDOWS`, `USE_BIOMETRIC`, `NFC`, `CAMERA`, `VIBRATE`, `POST_NOTIFICATIONS`.

### Additional Permissions Merged into Final APK (`merged_manifests/debug`)
- `android.permission.USE_FINGERPRINT` *(from `androidx.biometric:1.1.0`)*
- `android.permission.WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` *(from `androidx.work:work-runtime`)*
- `com.android.vending.BILLING` *(from `billing:9.1.0`)*
- `com.bxb.blackbox.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` *(from `androidx.core`)*

### Manifest / Navigation Gaps
- Missing `android:enableOnBackInvokedCallback="true"` (`OnBackInvokedCallback is not enabled` warning in logcat).
- `MainActivity` locks `android:screenOrientation="portrait"` (lint `DiscouragedApi` warning for Android 16+ adaptive layouts).
- Missing `BackHandler` inside Compose `BxBRoot`, so Android system back exits the app instead of navigating back from `CardEditor`, `CardDetail`, `CategoryList`, or `SecuritySettings`.

---

## 5. Assets & Drawables Inventory

| Path | Size | Usage & Audit Verdict |
|---|---|---|
| `res/drawable-nodpi/blackhole_horizon_bg.png` | **871 KB** (`891,566` B) | Auth backdrop (`ObsidianBackdrop.kt`). Large bitmap decoded on startup -> **startup jank / "Image decoding logging dropped"**. Scheduled for removal when procedural STILL mark lands (or only deleted after approval of procedural fallback). |
| `res/drawable-nodpi/blackhole_singularity.png` | **732 KB** (`749,371` B) | Continuous animated hero (`BlackholeSingularityHero.kt`). Large bitmap + continuous frame loop -> **heavy startup / battery drain**. Conflicts with STILL zero-bitmap principle. |
| `res/drawable/ic_launcher_background.xml` | 782 B | Vector adaptive icon background. |
| `res/drawable/ic_launcher_foreground.xml` | 2.7 KB | Vector `B×B` adaptive icon foreground (needs `<monochrome>` layer per lint). |
| `res/mipmap-anydpi-v26/ic_launcher*.xml` | 273 B each | `-v26` qualifier is redundant with `minSdk = 26`; move to `mipmap-anydpi/` + add `<monochrome>`. |
| `assets/bin_database.json` | 8.2 KB (`91` rows) | **Sample dataset only**; contains mock entry `{"bin": "411111", "bankName": "HDFC Test Bank", ...}` at L104. Must be clearly separated as test-only sample asset and replaced by `tools/bin-builder` O(log n) binary/SQLite pipeline in Phase 4. |

---

## 6. Dead Code, Lint & Duplication Findings

- **`./gradlew lintDebug` currently FAILS**: **1 Error, 27 Warnings**.
  - **Blocking Error (`NewApi`)**: `app/src/main/res/values/themes.xml:6` uses `<item name="android:forceDarkAllowed">false</item>`, which requires API 29 while `minSdk = 26`.
  - **Unused Resource**: `R.string.vault_subtitle` (`res/values/strings.xml:3`) is unused (contained legacy wording).
  - **Unused Code**: `CardDao.getCardById()`, `CardDao.wipeAllCards()`, `VaultViewModel.onCleared()` empty `super.onCleared()`, unused legacy prefixes `LEGACY_VX_PREFIX`/`LEGACY_CV_PREFIX`.
  - **Jank / Recomposition Warnings in Lint**:
    - `FrequentlyChangingValue` in `HomeAndListScreens.kt:218,559` (reading `pagerState.currentPageOffsetFraction` during composition).
    - `UseOfNonLambdaOffsetOverload` in `CardsHubButton.kt:101`, `CustomSecureKeypad.kt:167`, `ObsidianSurfaceComponents.kt:184`.
  - **API Deprecations**: `PasswordVisualTransformation` usage in `AuthAndOnboardingScreens.kt` & `SecurityBackupSettingsScreen.kt` (Compose 1.13 deprecates legacy `VisualTransformation` password constructors).
  - **Duplicated UI**: `HorizontalPager` + scaling transform duplicated identically in `HomeHubScreen` and `CardListScreen`; NeoPOP depressed box scaffold duplicated across 3 components.

---

## 7. Security Control Inventory (vs `BXB_RULES.md` §6 & Universal Vault Spec)

| Control | Current State | Target State (`BXB_RULES.md`) | Priority |
|---|---|---|---|
| Offline permission removal (`INTERNET`, `NET`, `WIFI`, `AD_ID`) | Present via `tools:node="remove"` | Keep + enforce via CI `tools/verify_offline.sh` + remove/document `datatransport` | **P0** |
| Local DB encryption | SQLCipher AES-256 (`MVK` hex key) | SQLCipher + FTS5 on **Tier 0 only** + HKDF field-level Tier 2 AES-GCM | **P1** |
| Key Hierarchy (`VMK`, `KEK_pw`, `KEK_hw`) | `MVK` wrapped in **OR** slots (Password OR Biometric) | **AND** dual-factor default ("Maximum" mode) + explicit recovery docs + device-calibrated Argon2id >= 64 MiB (400–800 ms) | **P1** |
| Brute-force lockout | Wall-clock `System.currentTimeMillis()` in Tink prefs | Monotonic `SystemClock.elapsedRealtime()` anchor + tamper-resistant counter | **P1** |
| Tink Metadata fallback | Silent `.getOrDefault(VaultSecurityMetadata())` | Explicit integrity-failure state / diagnostic instead of silent wipe illusion | **P1** |
| Tier 2 reveal security | `authenticateSimpleGate` (no `CryptoObject`), stays visible indefinitely, all PANs/CVVs kept in `VaultUiState` | Fresh `CryptoObject` reveal every time, 20–30s auto-hide, **Tier 2 omitted from list/state memory until revealed** | **P1** |
| Notification privacy | **`CardReminderWorker` writes plaintext bank names (`"${card.bankName}: cycle in ${days}d"`) to unencrypted `bxb_local_reminders` SharedPreferences & notifications!** | Never write bank names or card details to unencrypted prefs or notifications (`"A saved item has a renewal next month"`) | **P0** |
| Window / Screen security | `FLAG_SECURE` + `HIDE_OVERLAY_WINDOWS` on `MainActivity`; `ON_PAUSE` lock | Ensure `FLAG_SECURE` on every dialog/sheet, `filterTouchesWhenObscured`, matte App-Switcher Privacy Veil, `ON_STOP` + screen-off + configurable idle timer | **P1** |
| IME & Autofill suppression | `autoCorrectEnabled = false` only | Set `IME_FLAG_NO_PERSONALIZED_LEARNING` & `IMPORTANT_FOR_AUTOFILL_NO` on in-app secret fields | **P1** |
| Backup & Transfer format | PBKDF2 `BxB1:` card-only JSON | Argon2id `"BxB Vault Format v1"` supporting items + encrypted binary attachments + documented spec | **P2** |
| Universal Vault & Any-File Lossless Media Engine | Credit/Debit cards only (`vault_cards`) | Universal template engine (Bitcoin/crypto seeds, Aadhaar/PAN/Voter/DL/Passport/RC/Student/Employee, all-mode tickets, certificates, PDF/Word/PPT/eBooks, lossless uncompromised photos, videos) + Document Scanner + streaming chunked AES-256-GCM in `noBackupFilesDir` | **P1** |

---

## 8. Prioritised Remediation Roadmap & Phase 1 Scope

1. **Phase 1 (Immediate — Cleanup & Lint Green, Zero New Features)**: Fix `lintDebug` error (`themes.xml` -> `values-v29`), remove legacy wording, personal paths/names, realistic bank PAN fixtures, unused resources/methods (`R.string.vault_subtitle`, unused DAO methods, empty `onCleared`), add `enableOnBackInvokedCallback="true"` & `.gitignore` hardening, clean up `bxb_local_reminders` notification leak surface or flag, add `tools/verify_offline.sh` script, and swap legacy blackhole PNG for procedural `B×B` mechanical mark.
2. **Phase 2 (`:core-crypto`, `:core-vault`, `:core-cards`)**: Modularize architecture, enforce `Maximum` (`KEK_pw AND KEK_hw`) dual-factor key hierarchy, calibrated Argon2id (>= 64 MiB), HKDF Tier-2 keys, monotonic lockout, write `docs/CRYPTO_SPEC.md`.
3. **Phase 3 (Universal Item, Any-File & Lossless Scanner Foundation)**: Universal `Item` / versioned JSON `Template` / SQLCipher FTS5 Tier-0 / encrypted `Attachment` engine supporting all card/ID/wallet/ticket/certificate/document/video/uncompromised-image types + pure Kotlin validators (`Verhoeff`, `PAN`, `IFSC`, `EPIC`, `Luhn`, `BIP39`) + Document Scanner capture mode.
4. **Phase 4 (Offline Bank Detection Engine)**: 8→6 O(log n) binary/SQLite BIN index + `tools/bin-builder` + encrypted user overrides + `DATA_LICENSES.md`.
5. **Phase 5 (Pay Mode & Android AutofillService)**: STILL Pay Mode (<10s checkout, press-and-hold reveal, 15s clipboard burn) + biometric-gated system `AutofillService`.
6. **Phase 6 (STILL Design System & Performance)**: Implement full STILL Design System (`Archival Paper` light + `Matte Obsidian` dark, 3 bottom tabs `Wallet` / `Pay Mode` / `Settings`, custom 1.75px SVGs, `cubic-bezier(0.22, 1, 0.36, 1)` motion, 850ms friction delete, procedural < 800ms `B×B` opening, split `VaultViewModel`, Baseline Profiles).
7. **Phase 7–9 (Backup v1 Spec, MASVS Hardening, Commercial `consumer`/`enterprise` Flavors & Docs)**: `BxB Vault Format v1`, Security Health UI, `verify_offline.sh` gating, SBOM, `enterprise` MDM white-label AAR/SDK, and full commercial Sale Readiness Report.
| Historical Finding | Resolution Applied |
|---|---|
| Legacy machine path in `README.md` | Replaced with generic repo-relative commands and documented in `README.md`. |
| Personal placeholder in OCR test fixture | Replaced with synthetic placeholder (`ALEX MERCER`). |
| Deprecated phrasing on storage copy (6 files) | Standardized all strings/docs to *"Encrypted on your device; only you hold the keys."* |
| Hardcoded IIN-looking test PANs | Replaced with ISO/EMV synthetic test ranges cleanly separated from issuer rules. |
| Blocking `NewApi` lint error (`themes.xml`) | Moved `android:forceDarkAllowed` into `values-v29/themes.xml`; added DayNight STILL themes. |
| Plaintext notification copy in reminders | Replaced with `VaultReminderWorker` storing strict booleans only and neutral notification copy. |
| Single monolithic `VaultViewModel` (1,192 LOC) & PNG blackhole heroes | Removed legacy blackhole PNGs (`1.6 MiB`), adopted STILL visual language, and refactored into `:core-cards`, `:core-crypto`, `:core-vault`, `:feature-scan`, `:feature-nfc`, and split `:app` ViewModels. |
| OR-only biometric slot & PBKDF2 backups | Upgraded to Dual-Factor `MAXIMUM` HKDF composition + calibrated Argon2id `BxBV1` containers. |
