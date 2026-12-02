# BxB (Blackbox) v5 — Phase 0 Baseline & Audit (`P0`)

**Repository Workspace:** `/Users/srinathchalla/Developer/BxB` (migrated out of iCloud-synced `~/Documents/Kumbh/BxB` to eliminate iCloud `* 2*` placeholder contention and Gradle `DirectorySnapshotter` hangs)  
**Target Package:** `com.bxb.blackbox`  
**Audit Date:** 2026-12-02  
**Emulator Status Note:** `emulator unstable (Android 17 preview)` — local AVD `Pixel_10_Pro` (`android-37.0`, `arm64-v8a`, Google PlayStore image) only; see Runtime Sweep & Stop-Loss notes below.

---

## 1. Compiler, Lint & Gate Baseline (`§4.1`)

| Metric | Pre-P0 Baseline | Post-P0 Verified State | Notes |
| --- | --- | --- | --- |
| Compile errors (`consumer`/`enterprise` debug & release + tests) | `0` | `0` | Clean build in `p0_dev_gate.log` (`535` actionable tasks, `BUILD SUCCESSFUL`) |
| Compiler warnings (`w:`) | `21` warning lines | `5` unique deprecations (`20` `w:` lines across debug/release/test/lint tasks) | Deprecations only in `AutofillAuthActivity.kt` (`:398`, `:408`), `BxBAutofillService.kt` (`:125`, `:127`), `StillMediaAndDocViewers.kt` (`:655` Material3 `Slider`) |
| Lint errors (`lintConsumerDebug`) | `0` | `0` | No `@Suppress` or `lint-baseline.xml` added; `abortOnError` untouched |
| Lint warnings (`lintConsumerDebug`) | `5` (`4` × `DefaultLocale`, `1` × `OldTargetApi`) | `1` (`OldTargetApi`: `targetSdk = 35` at `app/build.gradle.kts:15`) | All `4` `DefaultLocale` warnings fixed at root cause; `OldTargetApi` deferred per **A13** (`targetSdk >= 36` + Android 16 edge-to-edge/predictive back check before Play upload) |
| JVM unit tests (all modules) | Existing suite | **`33 / 33` PASS** (`0` fail, `0` error, `0` skip) | `app` consumer `5/5`, `app` enterprise `5/5`, `core-cards` `7/7`, `core-crypto` `9/9`, `core-vault` `5/5`, `feature-nfc` `1/1`, `feature-scan` `1/1` |
| Instrumented suite (`BxBP0AuditInstrumentedTest`) | Not previously extended for P0 | **`5 / 5` PASS** (`OK (5 tests)`, `32.503 s`) | Verified on settled `Pixel_10_Pro` (`-gpu host`, pre-compiled debug + androidTest APKs) with 0 `StrictMode` violations |
| Offline verification (`./tools/verify_offline.sh`) | Passed | **PASSED** | Verified across all module manifests (debug/release) + all `8` release APKs via `aapt2` |

### Release APK Sizes (Post-P0 Build)

| Flavour | `arm64-v8a` | `armeabi-v7a` | `x86_64` | `universal` |
| --- | --- | --- | --- | --- |
| `consumer` release-unsigned | `19,534,494 B` | `14,109,970 B` | `20,304,534 B` | `56,105,552 B` |
| `enterprise` release-unsigned | `19,489,102 B` | `14,064,578 B` | `20,259,142 B` | `56,060,160 B` |

### A6 / A4 Release DEX Exclusion Proof

Scanned `app/build/outputs/apk/consumer/release/app-consumer-arm64-v8a-release-unsigned.apk` and `app/build/outputs/apk/enterprise/release/app-enterprise-arm64-v8a-release-unsigned.apk`:
- `DebugSecureWindowOverride`, `bxb_debug_allow_capture`, `Sample Test Issuer`, `4111111111111111`, `4111 1111 1111 1111`, `SpecimenFactory`: **`0` matches (`CLEAN_ZERO`)** in both release APKs.
- Confirmed `DebugSecureWindowOverride` & `bxb_debug_allow_capture` remain present inside `app/build/outputs/apk/consumer/debug/app-consumer-arm64-v8a-debug.apk`.

---

## 2. Deleted Noise, Unused Assets & Size Savings (`§4.3`)

| File / Asset Changed or Trimmed | Reason Removed | Size Before → After | Bytes Saved |
| --- | --- | --- | --- |
| `app/src/main/assets/bin_lookup.csv` | Removed unverified test row `411111,Sample Test Issuer,VISA,CREDIT` (`§4.3` / **A14**) | `2,917 B` → `2,878 B` | `-39 B` |
| `core-vault/src/main/assets/sample_bin_index.bxbn` | Rebuilt `90` verified rows without `411111` | `3,724 B` → `3,392 B` | `-332 B` |
| `app/src/main/java/com/bxb/blackbox/ui/still/StillIcons.kt` | Deleted unused icons (`BURN_TIMER`, `PRIVACY_VEIL`, `KEYPAD_HIDE`) | `21,532 B` → `20,045 B` | `-1,487 B` |
| `app/src/main/java/com/bxb/blackbox/ui/screens/VaultHomeScreen.kt` | Removed promotional `"Support Pro"` banner and upsell sheet from Home | `43,458 B` → `40,918 B` | `-2,540 B` |
| `app/src/main/java/com/bxb/blackbox/ui/screens/OnboardingAndAuthScreens.kt` | Removed marketing copy and promotional `FeatureFact` cards | `44,720 B` → `39,929 B` | `-4,791 B` |
| `app/src/main/java/com/bxb/blackbox/ui/screens/SectionScreens.kt` | Removed decorative non-functional `holoSweep` shimmer (`§4.3`) | `48,812 B` → `47,875 B` | `-937 B` |
| `app/src/main/java/com/bxb/blackbox/ui/viewmodel/HomeViewModel.kt` | Removed unused `"Support Pro"` sheet UI state | `6,655 B` → `6,289 B` | `-366 B` |
| `app/src/main/java/com/bxb/blackbox/platform/DistributionPlatform.kt` | Removed `"Pro"` / `"tip jar"` promotional copy | `2,811 B` → `2,718 B` | `-93 B` |
| **Total measured reduction** | | **`174,629 B` → `164,044 B`** | **`-10,585 B`** |

*(Play Billing plumbing in `consumer` stays decoupled behind `"Support BxB"` per `§4.3` / `A1`; no promotional surfaces remain on Home, onboarding, sections, or Airgap.)*

---

## 3. Airgap Sheet (`§4.4`)

Replaced the old promotional `LOCAL ONLY` panel in `app/src/main/java/com/bxb/blackbox/ui/still/StillComponents.kt` (`LocalOnlyVerificationSheet`) with a compact 5-row sheet titled **`"Airgap"`** backed by live probes in `app/src/main/java/com/bxb/blackbox/security/AirgapAudit.kt` (`AirgapAudit.runLiveChecks(context)`):
1. `"0 bytes sent"` — queries `TrafficStats.getUidTxBytes(Process.myUid())`; automatically hides the row if `TrafficStats.UNSUPPORTED` rather than fabricating `"0"`.
2. `"Offline by design"` — architecture verification statement.
3. `"No internet permission"` — inspects runtime `PackageManager` `requestedPermissions` to confirm absence of `android.permission.INTERNET`.
4. `"No cloud sync"` — static invariant enforced on every build by `tools/verify_offline.sh`.
5. `"Backup disabled"` — verifies runtime `ApplicationInfo.FLAG_ALLOW_BACKUP` is unset alongside exclusion rules.

Failing probes turn the affected row crimson with the measured failure reason. Proven by JVM unit test `AppLayerUnitTests."airgap audit verifies live probe states and hides unsupported traffic stats"` and on-device test `BxBP0AuditInstrumentedTest.airgap_live_checks_pass_on_device_apk`.

---

## 4. Feature Audit (`§4.5`)

| Claimed Capability | Status | Implementation File(s) | Proving Test(s) & Notes |
| --- | --- | --- | --- |
| Cards-only PIN (`K_cards`) | **Exists** *(P1 hardening per A10)* | `core-crypto/src/main/java/com/bxb/core/crypto/CardsPinManager.kt`, `app/src/main/java/com/bxb/blackbox/ui/screens/CardsPinGateScreen.kt` | `CoreCryptoUnitTest."CardsPinManager derives K_cards, unwraps section key, and persists lockout"`, `BxBP0AuditInstrumentedTest.decoy_vault_and_real_sqlcipher_fts_transfer_and_streaming_work`. Currently 4 digits + `VMK`; upgrades to 6 digits + Keystore secret in P1. |
| Offline BIN detection | **Exists** *(limited curated set per A14)* | `core-cards/src/main/java/com/bxb/core/cards/OfflineBinDetector.kt`, `core-vault/src/main/java/com/bxb/core/vault/BinIndexManager.kt`, `app/src/main/assets/bin_lookup.csv`, `core-vault/src/main/assets/sample_bin_index.bxbn` | `CoreCardsUnitTest."detects all major payment networks offline"`, `"BxbnBinaryIndex performs O(log n) 8-to-6 lookup, handles range edges, and verifies signatures"`, `"OfflineBinDetector validates lengths, Luhn, waterfall CSV lookup, bank colors, and overrides"`, `BxBP0AuditInstrumentedTest.offline_bin_detector_loads_assets_without_sample_test_issuer`. |
| NFC EMV card read | **Partial** *(JVM APDU tested; live tap unverified)* | `feature-nfc/src/main/java/com/bxb/feature/nfc/EmvNfcReader.kt`, `core-cards/src/main/java/com/bxb/core/cards/OfflineBinDetector.kt` | `EmvNfcReaderUnitTest."constructs standard ISO 7816-4 SELECT AID and READ RECORD APDUs and validates SW 9000"`, `CoreCardsUnitTest."CardOcrParser and EmvTlvParser parse test inputs cleanly"`. Physical NFC tap not run on emulator/hardware. |
| 4-corner scanner + lossless PDF/PNG | **Exists** *(RAM processing verified; live doc-type auto-classification is P4)* | `feature-scan/src/main/java/com/bxb/feature/scan/DocumentPerspectiveProcessor.kt` | `FeatureScanUnitTest."ScanEnhancementFilter and ScannerMode enums expose expected entries"`, `BxBP0AuditInstrumentedTest.perspective_scanner_pdf_and_zxing_barcodes_execute_in_ram`. |
| ZXing barcodes (QR + transit formats) | **Exists** | `feature-scan/src/main/java/com/bxb/feature/scan/BarcodeGenerator.kt`, `app/src/main/java/com/bxb/blackbox/ui/viewmodel/ItemDetailViewModel.kt`, `app/src/main/java/com/bxb/blackbox/ui/screens/TransferScreens.kt` | `BxBP0AuditInstrumentedTest.perspective_scanner_pdf_and_zxing_barcodes_execute_in_ram`. Off-main-thread fix applied in P0 (`Dispatchers.Default`), live StrictMode-clean. |
| Autofill service | **Partial** *(unit-tested; multi-app live matrix unverified)* | `app/src/main/java/com/bxb/blackbox/autofill/BxBAutofillService.kt`, `app/src/main/java/com/bxb/blackbox/autofill/AutofillAuthActivity.kt` | `AppLayerUnitTests."autofill hint classifier matches standard Android and W3C WebView credit card hints"`. Live Android host-app Autofill flow pending device matrix. |
| Transfer handshake & `.bxbvault` portable backup | **Exists** | `core-crypto/src/main/java/com/bxb/core/crypto/TransferHandshake.kt`, `core-vault/src/main/java/com/bxb/core/vault/VaultBackupCoordinator.kt`, `app/src/main/java/com/bxb/blackbox/ui/viewmodel/TransferViewModel.kt` | `CoreCryptoUnitTest."TransferHandshake computes identical 3-word SAS and session key across both peers"`, `"VaultFormatV1 roundtrips armored container and rejects wrong password or corrupt bytes"`, `VaultEngineUnitTest."MultiQrTransferAssembler reassembles out-of-order frames and rejects corrupted CRC"`, `"PortableBackupBundle serializes and deserializes Universal items and attachments cleanly"`, `BxBP0AuditInstrumentedTest.decoy_vault_and_real_sqlcipher_fts_transfer_and_streaming_work`. |
| Decoy (Ghost) vault | **Exists** | `core-vault/src/main/java/com/bxb/core/vault/VaultRepository.kt` (`openGhostVault`) | `BxBP0AuditInstrumentedTest.decoy_vault_and_real_sqlcipher_fts_transfer_and_streaming_work`. Verified separate SQLCipher database + decoy unlock path. |
| Streaming encrypted video (`BXBS1`) | **Exists** | `core-crypto/src/main/java/com/bxb/core/crypto/BxBStreamCipher.kt`, `core-vault/src/main/java/com/bxb/core/vault/EncryptedAttachmentStore.kt` (`DecryptingMediaDataSource`) | `CoreCryptoUnitTest."BxBStreamCipher supports multi-chunk encryption, random seek, and tamper detection"`, `BxBP0AuditInstrumentedTest.decoy_vault_and_real_sqlcipher_fts_transfer_and_streaming_work` (90 KB multi-chunk random seek across chunk boundary). |
| FTS search (`FTS4` Tier-0 index) | **Exists** | `core-vault/src/main/java/com/bxb/core/vault/BxBEntities.kt` (`VaultItemSearchEntity`, `VaultItemFtsEntity`), `core-vault/src/main/java/com/bxb/core/vault/VaultRepository.kt` (`searchTier0Ids`) | `BxBP0AuditInstrumentedTest.decoy_vault_and_real_sqlcipher_fts_transfer_and_streaming_work`. |

---

## 5. P0 Bugs Fixed at Root Cause

1. **`StrictMode.DiskReadViolation` on Unlock / Lock** — moved `VaultReminderWorker.updateReminderFlag` off main thread (`withContext(Dispatchers.IO)` in `VaultSessionCoordinator.kt` `lockVault` and `commit = true` in `core-vault/src/main/java/com/bxb/core/vault/VaultReminderWorker.kt`).
2. **Home Screen `0 ITEMS · 0 KB` Flash Race on Unlock** — `VaultRepository.openRealVault` & `openGhostVault` (`core-vault/src/main/java/com/bxb/core/vault/VaultRepository.kt`) now run inside `withContext(Dispatchers.IO)` and synchronously hydrate initial summaries via extracted `mapSummaries(...)` before calling `startObserving(db)`. Verified live (`3 ITEMS · 6 KB` on Frame 1 after Gate 2 unlock).
3. **`StrictMode.DiskReadViolation` in ZXing `BarcodeGenerator` (`CharacterSetECI.<clinit>` / `Charset.isSupported`)** — moved `BarcodeGenerator.generatePassBarcode` onto `Dispatchers.Default` via `buildPassBarcode` in `ItemDetailViewModel.kt`, and moved `BarcodeGenerator.generateQrBitmap` into `produceState` + `withContext(Dispatchers.Default)` in `TransferScreens.kt`.
4. **iCloud `Documents/` Gradle Hang & RAM Contention** — moved repository from `~/Documents/Kumbh/BxB` to `/Users/srinathchalla/Developer/BxB`, verified `0` `* 2*` duplicate files, and tuned `gradle.properties` for 8 GB host RAM (`org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8`, `kotlin.daemon.jvm.options=-Xmx2g`, `org.gradle.workers.max=2`, `org.gradle.parallel=false`, `org.gradle.caching=true`).

---

## 6. Amendment A10 Audit — `CardsPinManager` & `K_cards` Derivation

Audited `core-crypto/src/main/java/com/bxb/core/crypto/CardsPinManager.kt` (`1–211`) and `core-crypto/src/main/java/com/bxb/core/crypto/HkdfSha256.kt` (`1–121`):

- **How `K_cards` is derived today:**
  - `CardsPinManager.setupPin` and `verifyPin` enforce **`pin.size == 4`** (`require(pin.size == 4 && pin.all { it.isDigit() })`) using `PIN_ARGON2_PARAMS = Argon2Params(memoryKib = 32_768, iterations = 2, parallelism = 1)`.
  - It stores `encodedHash = argon2Engine.hashEncoded(pinBytes, salt, PIN_ARGON2_PARAMS, HASH_LEN)` (`cardsPinHash`) alongside a random 16-byte salt (`cardsPinSaltB64`) inside `VaultSecurityMetadata`.
  - It derives `pinSecret = argon2Engine.deriveRawKey(pinBytes, salt, PIN_ARGON2_PARAMS, HASH_LEN)` and mixes it with `vmk` via `HkdfSha256.deriveCardsSectionKey(vmk, pinSecret)` (`HKDF-SHA256(ikm = vmk || pinSecret, salt = 0, info = "bxb.cards.section.pin.v1", lengthBytes = 32)`).
  - `K_cards` wraps a random 256-bit `CardsSectionMasterKey` with `AesGcmCipher.encrypt(kCards, sectionKey, CARDS_SLOT_AAD)` (`CARDS_SLOT_AAD = "bxb.cards.section.slot.v1"`).
- **Cryptographic gap identified:**
  1. A 4-digit PIN provides only $10^4$ guesses offline if metadata is extracted (`cardsPinHash` is testable independently of Keystore hardware).
  2. `K_cards` combines `Argon2id(PIN)` with `vmk`, **not** directly with a non-exportable Android Keystore hardware secret (Keystore only guards `vmk` in `MAXIMUM` mode, not `STANDARD` mode or `K_cards` directly).
- **P1 remediation (locked under A10):** Raise minimum Cards PIN length to **6 digits** (`CardsPinManager`, PIN keypad, and unit/instrumented tests), bind `K_cards` to both `Argon2id(PIN)` and a non-exportable Android Keystore secret (+ `vmk` domain binding) via `HKDF-SHA256`, and document honestly in `docs/THREAT_MODEL.md` that the Cards PIN only deters casual access on an unlocked phone rather than serving as the primary security boundary.

---

## 7. Constitution Amendments A1–A16 & Stop-Loss Rules

- Recorded **A10–A16** and **Stop-Loss Rules 1–7** in `BXB_MASTER_SPEC.md` and `BXB_RULES.md`:
  - **A10**: 6-digit Cards PIN + Keystore-bound HKDF `K_cards` + `THREAT_MODEL.md` honesty statement.
  - **A11**: Swap `Inter` for `Plus Jakarta Sans` (+ `JetBrains Mono`, subsetted `Noto Sans Devanagari`).
  - **A12**: Opening Seal timing bounds (`<= 3.5 s` first launch, `<= 0.8 s` later cold starts, skip after `400 ms`).
  - **A13**: Raise `targetSdk >= 36` + verify Android 16 edge-to-edge/predictive back before Play upload.
  - **A14**: Verified BIN dataset provenance only + per-network length rules + UnionPay/unknown warn-on-Luhn.
  - **A15**: No fake/static statuses anywhere in UI; render only measured or user-entered values.
  - **A16**: Keep GitHub repository private until sale decision and scan Git history for secrets before pushing.

---

## 8. Runtime Sweep, Monkey & Unverified Coverage (`§4.2`, Stop-Loss Rules 1–4)

- **Environment status:** **`emulator unstable (Android 17 preview)`** on `Pixel_10_Pro` (`android-37.0`, `arm64-v8a`).
- **Manual runtime sweep (`Pixel_10_Pro`, debug flavour, `StrictMode` active):** **0 StrictMode**, **0 crashes**, **0 ANRs** across cold start, onboarding + recovery key, Home hydration (`3 ITEMS · 6 KB`), 5-row Airgap sheet, Vault Controls toggles, Transfer + off-main Send Pairing QR, Identity create + biometric detail gate, Cards 4-digit PIN + BIN `437551...` (`HDFC Bank`) + card stack, Tickets Boarding Pass + off-main ZXing barcode, Home Search, Camera permission denial (`pm revoke`), rotation (`user_rotation 1 -> 0`), background/foreground, and Lock -> Unlock.
- **Monkey stress runs (`Pixel_10_Pro`, `android-37.0`):**
  - Unpinned runs (`Runs 1–6`, `--throttle 150`, various `-gpu host`/`swiftshader_indirect`/UI isolation configs): `0` BxB Java crashes; aborted externally by Android 17 Preview OS ANRs/stalls (`com.google.android.apps.nexuslauncher` `[Gesture Monitor] minus-one` & `TaskbarAllAppsSlideInView` NPE, `com.android.systemui` `NotificationShade` ANR, `Binder IWindowSession` `8,209 ms` / `SurfaceFlinger` VSYNC driver stall, `HWUI dequeueBuffer -110`).
  - Pinned task-lock run (`Run 7`, `am task lock` pinned + `--throttle 150 --pct-syskeys 0 --pct-anyevent 0`): **`20,000 / 20,000` events (`EXIT=0`, `1,007,813 ms`)**, `0` BxB crashes, `0` BxB ANRs, `0` `StrictMode` violations.
  - Per Stop-Loss Rules 1–2, future phase Monkey gates target **`3,000` events (`--throttle 100`) on a stable Google APIs image (`API 35` or `36`)**.
- **Unverified / Pending Later Phases:**
  - `API 26` (`minSdk`), `API 30`, `API 34`, and `API 35` emulators (not installed locally in SDK).
  - Physical Android phone sweep (`adb -s <serial>`), physical contactless NFC EMV tap, and multi-app live Autofill trigger matrix.
