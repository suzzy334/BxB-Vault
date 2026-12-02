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
- [x] **Constitution Amendments (A1–A16 + Stop-Loss Rules)** (`BXB_MASTER_SPEC.md`, `BXB_RULES.md`)
- [x] **P0**: Stabilise, Feature Audit, Airgap Sheet & De-clutter (`docs/V5_BASELINE.md`)
- [ ] **P1**: Data Foundation — Sections, Subsections, Room Migration, Region Engine & Canonical Fields
- [ ] **P2**: Format Catalogue — India Full §7.6, Universal Parsers, US/UK/UAE, Validators & Fixtures
- [ ] **P3**: Replica Renderer & Cards Wallet Fan Deck
- [ ] **P4**: Scan-to-Card Pipeline & Proof Screen
- [ ] **P5**: `+` Flow, Section Manager & `.bxbpack`
- [ ] **P6**: The Sealing Ceremony, Home Cabinet & Pigment Motion UX
- [ ] **P7**: Settings Screen & Calibration Harness + Wizard
- [ ] **P8**: Hardening, Security Sweep, Docs & Final §8.6 Report

---

## Decisions & Notes Log
- **2026-12-02**: Extracted complete 393-line v5 build specification into session plan; verified workspace Git repository inside `BxB/`. Proceeding phase-by-phase per owner standing approval (§1).
- **2026-12-02 (P0 Closure)**:
  - Migrated active workspace from iCloud-synced `~/Documents/Kumbh/BxB` to **`/Users/srinathchalla/Developer/BxB`** and configured `gradle.properties` for 8 GB host RAM (`-Xmx2g`, `workers.max=2`, `parallel=false`, `caching=true`). Always build and commit from `/Users/srinathchalla/Developer/BxB` with the emulator stopped (`0` QEMU processes while Gradle runs).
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

## P1 Resume Steps (Start Here Next Session)
1. **Work ONLY in `/Users/srinathchalla/Developer/BxB`** (never inside `~/Documents/Kumbh/BxB`). Ensure **no emulator is running** before invoking any Gradle build (`Stop-Loss Rule 4`). Read `docs/V5_PROGRESS.md`, `BXB_MASTER_SPEC.md`, and `BXB_RULES.md` first.
2. **A10 Cryptographic Upgrade First (`:core-crypto` & `:app`)**:
   - Upgrade `CardsPinManager` (`core-crypto`) + keypad UI (`CardsPinGateScreen.kt` / settings change-PIN flow) to require **>= 6 digits** (`pin.size >= 6` or fixed 6-digit gate per A10).
   - Bind `K_cards` to **both** `Argon2id(PIN)` and a non-exportable Android Keystore hardware secret (alongside `vmk` domain binding via `HkdfSha256`) and verify Keystore-unavailable JVM unit test injection + on-device roundtrip.
   - Update `docs/THREAT_MODEL.md` to state honestly that the Cards PIN deters casual access on an unlocked phone and is not the primary cryptographic layer.
3. **P1 Data Foundation (`:core-vault` & `:core-cards`)**:
   - Define Room entities `SectionEntity` and `SubsectionEntity`, add `sectionId` / `subsectionId` / `formatKey` / `countryCode` to items (`§5.1`), write `MIGRATION_3_4` preserving pre-v5 items without data loss, and seed the 10 built-in sections idempotently by `key`.
   - Enforce built-in non-deletability at all 3 layers (`§5.2`): no UI delete affordance, `BuiltInProtectedException` in `VaultRepository`, and SQLite `BEFORE DELETE` trigger `WHEN OLD.kind = 'BUILT_IN'` aborting raw deletes, each unit-tested.
   - Implement `RegionPack` loader/schema validator + canonical field mapper (`§7`) cleanly with zero placeholder/fake statuses (**A15**) and curated/licensed data sources (**A14**).
4. **Verify P1 Gate**:
   - Run full Gradle build/test/lint/offline gate with emulator OFF; then boot **stable API 35/36** (or pre-warmed physical phone via `adb -s <serial>`, falling back cleanly per Stop-Loss Rules 1–2 if using `Pixel_10_Pro`), run `3,000`-event `--throttle 100` Monkey gate + Room migration test, commit P1, and stop cleanly.
