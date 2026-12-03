# BxB (Blackbox) v5 — Living Progress Log

**Spec:** BxB (Blackbox) v5 — The Sealing Update (`com.bxb.blackbox`)  
**Started:** 2026-12-02  
**Device / SDK Environment Discovered:**
- `adb`: `/opt/homebrew/bin/adb` (0 devices attached at session start)
- Android SDK Platforms: `android-34`, `android-36.1`, `android-37.0`
- Local AVDs: `Pixel_10_Pro` (`target=android-37.0`, `arm64-v8a`, Google PlayStore image)
- Note on §4.2 / §14.2 Device Matrix: Locally installed system-image is `android-37.0` (`arm64-v8a`) only; API 26, 30, 34, 35 system images are not pre-installed locally (will verify on `Pixel_10_Pro` API 37 and list missing API 26/30/34/35 emulator images honestly if unavailable).

---

## Phase Checklist
- [x] **Constitution Amendments (A1–A24 + Stop-Loss Rules)** (`BXB_MASTER_SPEC.md`, `BXB_RULES.md`, `docs/spec/ANIMATION_BIBLE_V6.md`)
- [x] **P0 / V0**: Stabilise, Feature Audit, Airgap Sheet & De-clutter (`docs/V5_BASELINE.md`)
- [ ] **V1**: New Login — 6-digit PIN + Biometric Only (`A17`), Key Slots P/B/R + `S_hw`, `Modifier.plunk`, AN-04 Dots, Haptics (`A18–A20`) *(code + JVM 35/35 + lint + release gates PASS; on-device `BxBV1ComposeAuthTest` + `docs/proof/v1/` blocked by host `1.3 GiB` free disk / unstable `Pixel_10_Pro` API 37 preview)*
- [ ] **V2**: Logo Stamp-Forge (AN-01), Opening Seal (AN-02), Unseal (AN-03)
- [ ] **P1 / V3**: Data Foundation (`Section`/`Subsection`, Room migration, Region Engine, Canonical Fields) & Home Cabinet + `+` Sheet
- [ ] **P2–P4 / V4–V5**: Format Catalogue, Cards Wallet Fan Deck (`Pile→Deal→Pager→Focus→Detail→Flip`), Digital-Twin Replicas & Scan-to-Card
- [ ] **V6**: Media, Files, Crypto, Notes, Transfer Animation, Compact Settings & Calibration
- [ ] **V7**: Hardening, Performance Benchmarks, Play Packaging (`targetSdk >= 36`) & Final `§8.6` Report

---

## Decisions & Notes Log
- **2026-12-02**: Extracted complete 393-line v5 build specification into session plan; verified workspace Git repository inside `BxB/`. Proceeding phase-by-phase per owner standing approval (§1).
- **2026-12-02 (P0 Closure)**:
  - Migrated active workspace from iCloud-synced `~/Documents/Kumbh/BxB` to **`~/Developer/BxB`** and configured `gradle.properties` for 8 GB host RAM (`-Xmx2g`, `workers.max=2`, `parallel=false`, `caching=true`). Always build and commit from `~/Developer/BxB` with the emulator stopped (`0` QEMU processes while Gradle runs).
  - Fixed P0 root causes: `StrictMode.DiskReadViolation` on unlock/lock (`VaultSessionCoordinator.kt`, `VaultReminderWorker.kt`), Home `0 ITEMS · 0 KB` unlock hydration race (`VaultRepository.kt`), ZXing `BarcodeGenerator` main-thread `Charset` disk reads (`ItemDetailViewModel.kt`, `TransferScreens.kt`), rebuilt 5-row live `AirgapAudit` sheet (`StillComponents.kt`), and trimmed `-10,585 B` of promotional/unused code & `411111 Sample Test Issuer` rows (`docs/V5_BASELINE.md`).
  - Gate evidence: JVM tests `33/33` PASS across all 7 targets (`app` consumer `5/5`, `app` enterprise `5/5`, `core-cards` `7/7`, `core-crypto` `9/9`, `core-vault` `5/5`, `feature-nfc` `1/1`, `feature-scan` `1/1`); `lintConsumerDebug` `0` errors / `1` warning (`OldTargetApi: targetSdk = 35` deferred to **A13**); `./tools/verify_offline.sh` PASSED; Release DEX scan `CLEAN_ZERO` for `DebugSecureWindowOverride` & specimen fixtures; `BxBP0AuditInstrumentedTest` **`5/5` PASS (`32.503 s`)** on settled `Pixel_10_Pro` (`-gpu host`, pre-compiled debug APKs); pinned Monkey `20,000/20,000` PASS (`0` BxB crashes/ANRs/StrictMode; logged **`emulator unstable (Android 17 preview)`** on unpinned OS ANRs).
  - **A10 Audit Finding**: `CardsPinManager` today enforces a 4-digit PIN (`PIN_ARGON2_PARAMS`: `32 MiB`, `2` iters) and derives `K_cards = HkdfSha256.deriveCardsSectionKey(vmk, pinSecret)` using `vmk || Argon2id(PIN)` without binding a non-exportable Android Keystore secret directly. Deferred implementation to P1 per Stop-Loss Rule 7.

### §8.6 Phase 0 Summary
```text
PHASE: 0 Stabilise, Feature Audit, Airgap Sheet & De-clutter
CHANGED: app (BxBApplication, MainActivity, AutofillAuthActivity, VaultSessionCoordinator, HomeViewModel, ItemDetailViewModel, CardsPinGateScreen, CardsScreens, DetailAndEditorScreens, VaultHomeScreen, OnboardingAndAuthScreens, SectionScreens, TransferScreens, StillComponents, StillIcons, StillMediaAndDocViewers, StillTheme, DistributionPlatform, AppLayerUnitTests, build.gradle.kts, bin_lookup.csv); core-crypto (KeystoreManager); core-vault (VaultRepository, VaultReminderWorker, sample_bin_index.bxbn); feature-nfc (EmvNfcReader); feature-scan (BarcodeGenerator); gradle (gradle.properties, libs.versions.toml); docs (BXB_MASTER_SPEC.md, BXB_RULES.md, THIRD_PARTY_LICENSES.md, docs/V5_BASELINE.md, docs/V5_PROGRESS.md)
DELETED: Support Pro banners/sheets, Onboarding FeatureFacts/marketing copy, unused StillIcons (BURN_TIMER, PRIVACY_VEIL, KEYPAD_HIDE), decorative holoSweep shimmer, 411111 "Sample Test Issuer" rows (-10,585 B across trimmed code/assets)
ADDED: AirgapAudit (5-row live probe sheet), Debug/Release WindowSecurityConfigurator (A6 source-set split), BxBP0AuditInstrumentedTest (5 instrumented tests), EmvNfcReaderUnitTest, docs/V5_BASELINE.md, docs/V5_PROGRESS.md (no new third-party dependencies or permissions)
TESTS: 33/33 JVM unit tests PASS (0 fail, 0 skip); lintConsumerDebug 0 errors / 1 OldTargetApi warning; ./tools/verify_offline.sh PASS; Release A6 DEX scan CLEAN_ZERO; BxBP0AuditInstrumentedTest 5/5 PASS (32.503 s) on settled Pixel_10_Pro (-gpu host); pinned Monkey 20,000/20,000 EXIT=0; manual runtime sweep 0 StrictMode / 0 BxB crashes
SECURITY IMPACT: Better — eliminated 3 main-thread StrictMode/hydration bugs, stripped test BIN 411111 & release debug overrides, replaced static LOCAL panel with live TrafficStats/PackageManager/Backup probes, and locked A10–A16 constitution upgrades
APK SIZE / STARTUP: consumer arm64-v8a release 19,534,494 B (universal 56,105,552 B); enterprise arm64-v8a release 19,489,102 B (universal 56,060,160 B); observed cold ART un-compiled startup timeout (~17 s) on SwiftShader Android 17 preview during un-settled install broadcast
OPEN QUESTIONS / RISKS: emulator unstable (Android 17 preview) on Pixel_10_Pro; API 26/30/34/35 emulators & physical device hardware (NFC tap, Autofill matrix) not yet tested; A10 Cards PIN currently 4-digit + VMK only (scheduled for P1)
NEXT PHASE READY: yes
```

---

- **2026-12-03 (V1 Implementation & Gate)**:
  - Saved `docs/spec/ANIMATION_BIBLE_V6.md`, amended `BXB_MASTER_SPEC.md` and `BXB_RULES.md` with **A17–A24**, and updated `docs/THREAT_MODEL.md` & `docs/CRYPTO_SPEC.md` for `A10`/`A17` (`S_hw` Keystore device secret + 6-digit PIN slots `P`/`B`/`R` + `setInvalidatedByBiometricEnrollment(true)` + OS biometric ownership + separate 6-digit Cards PIN).
  - Upgraded `:core-crypto` & `:core-vault`: `Argon2Calibrator` (`600..900 ms`, `>= 64 MiB`), `KeystoreManager` (`bxb_hw_device_secret_v1`, StrongBox/TEE fallback, `setUnlockedDeviceRequired(true)` API 28+), `HkdfSha256` domain keys (`bxb.slot.pin.v3`, `bxb.slot.pin.strict.v3`, `bxb.cards.section.pin.v2`), `TinkPreferencesStore` (`schemaVersion = 3`), `CardsPinManager` (6-digit Cards PIN != Login PIN + `S_hw` + legacy 4-digit upgrade), and `VaultSecurityRepository` (password-free `setupVaultWithPin`, Fast/Strict `unlockWithPin`, 6-digit Ghost PIN, `30s@5` / `300s@8` lockout, biometric slot unwrap/invalidation/re-enable, recovery slot `R`, legacy password migration).
  - Upgraded `:app`: `StillHaptics.kt` (`AN-18` `VibrationEffect.Composition` primitives + API 26–29 fallbacks), `StillTheme.kt` (`EaseStill`, `stiffSpring`, `LocalReduceMotion`), `Modifier.plunk` & `StillPinDotsRow` (`AN-04` fill/shake/crimson/sage) in `StillComponents.kt`, unified `PinLoginScreen` + 3-step password-free `OnboardingScreen` + `LegacyVaultMigrationScreen` + `AuthViewModel` + `VaultSessionCoordinator`, 6-digit `CardsPinGateScreen`/`CardsPinViewModel`, and `AutofillAuthActivity` (`A17` alignment).
  - Added BOM-managed `androidx-compose-ui-test-junit4` / `manifest` (`gradle/libs.versions.toml`, `app/build.gradle.kts`, `THIRD_PARTY_LICENSES.md`) and `BxBV1ComposeAuthTest.kt` (4 manual-clock `mainClock.autoAdvance = false` + `320 dp / 1.3x` font-scale layout tests).
  - **Device / Emulator Blocker (Stop-Loss Rule 5)**: `adb devices` reported `0` physical phones attached; host `/` has `1.3 GiB` free (`228 GiB` total, `195 GiB` used) and `8192 MiB` RAM vs `16384 MiB` recommended for `Pixel_10_Pro` (`android-37.0` preview, only local AVD). Earlier runs stalled/faulted (`Performing Streamed Install` / `adb protocol fault` behind host proxy / swap freeze); latest proxy-free attempt exited immediately with `FATAL | Your device does not have enough disk space to run avd: Pixel_10_Pro`. Therefore `BxBV1ComposeAuthTest`, on-device Keystore `S_hw` / `BIOMETRIC_STRONG` runtime validation, and `docs/proof/v1/` screen/video proof remain **unverified on device**.

### §8.6 V1 Summary
```text
PHASE: V1 New Login (6-digit PIN + Biometric A17, Key Slots P/B/R + S_hw, Plunk & AN-04/AN-18)
CHANGED: BXB_MASTER_SPEC.md, BXB_RULES.md, THIRD_PARTY_LICENSES.md, gradle/libs.versions.toml, app/build.gradle.kts, app/src/main/baseline-prof.txt, app/src/androidTest/java/com/bxb/blackbox/BxBP0AuditInstrumentedTest.kt, app (MainActivity, AutofillAuthActivity, VaultSessionCoordinator, AuthViewModel, CardsPinViewModel, ItemDetailViewModel, OnboardingAndAuthScreens, CardsPinGateScreen, VaultHomeScreen, StillComponents, StillTheme), core-crypto (Argon2Kdf, CardsPinManager, HkdfSha256, KeystoreManager, TinkPreferencesStore, VaultSecurityRepository, CoreCryptoUnitTest), core-vault (BxBCoreSdk), docs (CRYPTO_SPEC.md, THREAT_MODEL.md, V5_BASELINE.md, V5_PROGRESS.md)
DELETED: Vault password login/creation flow from Onboarding & AutofillAuthActivity; legacy 4-digit Cards PIN default; hardcoded 150-350 ms Argon2 calibration ceiling
ADDED: docs/spec/ANIMATION_BIBLE_V6.md, app/src/main/java/com/bxb/blackbox/ui/still/StillHaptics.kt, app/src/androidTest/java/com/bxb/blackbox/BxBV1ComposeAuthTest.kt, Keystore bxb_hw_device_secret_v1 (S_hw), Key Slots P/B/R (schemaVersion = 3), Modifier.plunk + AN-04 dot animations + AN-18 haptics, BOM-managed androidx-compose-ui-test-{junit4,manifest} (zero new network libs or permissions)
TESTS: 35/35 JVM unit tests PASS (app consumer 5/5, app enterprise 5/5, core-cards 7/7, core-crypto 11/11, core-vault 5/5, feature-nfc 1/1, feature-scan 1/1); lintConsumerDebug 0 errors / 1 OldTargetApi warning; ./tools/verify_offline.sh PASS; Release A6 DEX scan CLEAN_ZERO; BxBP0AuditInstrumentedTest + BxBV1ComposeAuthTest compiled into app-consumer-debug-androidTest.apk — NOT EXECUTED ON DEVICE (Pixel_10_Pro API 37 emulator FATAL insufficient disk space on host 1.3 GiB free + prior adb protocol fault; 0 physical devices attached)
SECURITY IMPACT: Better on JVM design/tests — removes password friction while binding PIN + Cards PIN to S_hw + Argon2id (600-900 ms) + OS BIOMETRIC_STRONG invalidation and enforcing Cards PIN != Login PIN; on-device Android Keystore StrongBox/TEE + BiometricPrompt behavior remains unverified on hardware/emulator
APK SIZE / STARTUP: consumer arm64-v8a release 19,567,262 B (universal 56,138,320 B); enterprise arm64-v8a release 19,521,870 B (universal 56,092,928 B); startup/jank benchmark UNVERIFIED (no running device/emulator)
OPEN QUESTIONS / RISKS: (1) On-device Compose clock tests (BxBV1ComposeAuthTest) & docs/proof/v1/ (v1_login.mp4, sampled frames, gfxinfo.txt, PNG goldens) NOT captured due to 1.3 GiB host free disk & API 37 preview emulator instability; (2) Android API 26/30/34/35 matrix, Keystore StrongBox vs TEE fallback, BiometricPrompt enrollment invalidation, and real device frame timing remain unverified; (3) user IDE workspace still needs switching from iCloud ~/Documents/Kumbh/BxB to ~/Developer/BxB
NEXT PHASE READY: partial — close V1 on-device proof first before advancing to V2
```

---

## V1 Proof Completion & V2 Resume Steps (Start Here Next Session)
1. **Work ONLY in `~/Developer/BxB`** with `0` QEMU processes running during Gradle builds (`Stop-Loss Rule 4`). Ensure Android Studio opens `~/Developer/BxB` instead of `~/Documents/Kumbh/BxB`.
2. **Close V1 Device Proof First (before starting V2)**:
   - Connect a physical Android device via USB (`adb devices`) OR free `>= 10 GiB` host disk space and install a stable Google APIs API 35/36 system image.
   - Install `app-consumer-arm64-v8a-debug.apk` and `app-consumer-debug-androidTest.apk`, run `BxBP0AuditInstrumentedTest,BxBV1ComposeAuthTest`, capture `docs/proof/v1/` (`v1_login.mp4`, `frames_%03d.png`, `gfxinfo.txt`, screenshots), inspect visually, and mark `[x] **V1**` in `docs/V5_PROGRESS.md`.
3. **V2 Scope (after V1 device proof passes)**:
   - Implement **AN-01 Stamp-Forge** logo (~1.6 s) in shared composable canvas, **AN-02 Opening Seal** ceremony (`<= 3.5 s` cold start / `0.8 s` warm, skippable after `400 ms`), and **AN-03 Unseal** (`1.1 s` full / `450 ms` re-unlock) with `LocalReduceMotion` fallbacks, manual-clock Compose tests (`0/25/50/75/100%`), cold-start-to-PIN macrobenchmark (`< 1.2 s`, `<= 16.6 ms` p95, `<= 3%` jank), and `docs/proof/v2/` artifacts.
4. **Later — P1 / V3 Data Foundation (`:core-vault` & `:core-cards`)**:
   - Define Room entities `SectionEntity` and `SubsectionEntity`, add `sectionId` / `subsectionId` / `formatKey` / `countryCode` to items (`§5.1`), write `MIGRATION_3_4` preserving pre-v5 items without data loss, and seed the 10 built-in sections idempotently by `key`.
   - Enforce built-in non-deletability at all 3 layers (`§5.2`): no UI delete affordance, `BuiltInProtectedException` in `VaultRepository`, and SQLite `BEFORE DELETE` trigger `WHEN OLD.kind = 'BUILT_IN'` aborting raw deletes, each unit-tested.
   - Implement `RegionPack` loader/schema validator + canonical field mapper (`§7`) cleanly with zero placeholder/fake statuses (**A15**) and curated/licensed data sources (**A14**).
   - Run full Gradle build/test/lint/offline gate with emulator OFF; then boot **stable API 35/36** (or physical phone via `adb -s <serial>`), run `3,000`-event `--throttle 100` Monkey gate + Room migration test, commit cleanly, and stop cleanly.
