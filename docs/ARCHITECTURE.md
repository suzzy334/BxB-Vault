# BxB (Blackbox) Architecture

**BxB (Blackbox)** is a multi-module, 100% offline Android vault application built with Kotlin, Jetpack Compose, SQLCipher, Argon2id, Android Keystore, and Google Tink.

## 1. Module Topology

```
:app (UI - STILL Design System, Split ViewModels, AutofillService, Flavors)
 ├── :core-vault (Room + SQLCipher, FTS4 Tier 0 Index, Attachment Store, Backup, SDK)
 │    ├── :core-crypto (Argon2id, AES-256-GCM, HKDF-SHA256, Keystore, Lockout, BxBV1/BXBS1)
 │    └── :core-cards (ISO/IEC 7812, Luhn, Verhoeff/PAN/IFSC/BIP39, EMV TLV, BXBN v1 BIN Engine)
 ├── :feature-scan (CameraX + Bundled ML Kit OCR + ZXing + 4-Corner Perspective Scanner)
 └── :feature-nfc (ISO-DEP EMV Contactless Reader delegating TLV parsing to :core-cards)
```

### Dependency & Isolation Rules
- `:core-cards` is a pure Kotlin JVM module (`kotlin-jvm`) with zero Android framework dependencies, enabling fast JVM verification of card formatting, validators, EMV TLV parsing, OCR text extraction, and `O(log n)` `BXBN` BIN range lookup.
- `:core-crypto` contains zero UI code and zero Room dependencies and publishes as an independent Maven-compatible AAR (`com.bxb.core:core-crypto`).
- `:core-vault` integrates Room (`2.8.5`) with SQLCipher (`4.20.0`), manages chunked `BXBS1` encrypted attachments under `noBackupFilesDir/vault_blobs/`, exposes `BxBCoreSdk`, and publishes as an AAR (`com.bxb.core:core-vault`).
- `:app` defines two product flavors across dimension `distribution`:
  - `consumer`: Includes lazy-initialized `play-billing-ktx` (connected only when opening the Support/Pro sheet).
  - `enterprise`: Sets `.enterprise` applicationId suffix, omits Google Play Billing completely, and integrates Android `RestrictionsManager` MDM policies and overlay branding strings.

## 2. Sensitivity Data Classification Tiers

| Tier | Description | Storage & Indexing | Access Gate |
|---|---|---|---|
| **Tier 0** | Non-secret metadata (title, issuer/bank, tags, masked last-4, category, expiry MM/YY) | SQLCipher `vault_items` + mirrored in `vault_items_search` (`@Fts4` `tier0_search_docs`) | Vault Session Unlocked |
| **Tier 1** | Private personal data (full card number, account number, ID document numbers, notes) | Stored in SQLCipher JSON payload inside `vault_items` (excluded from FTS4) | Vault Session Unlocked (+ per-item biometric if flagged) |
| **Tier 2** | Critical secrets (CVV, PIN, crypto seed phrases, passphrases, 2FA recovery codes) | Sealed inside `vault_items` using per-field `HKDF-SHA256(VMK, "itemId|fieldKey")` AES-256-GCM envelopes | Fresh Class 3 Biometric `CryptoObject` reveal (25s auto-hide, wiped `CharArray`) |

## 3. Binary Media & Document Streaming
Arbitrary files (`PDF`, `Word`, `PPT`, `ePub`, lossless full-resolution photos, video, audio) are encrypted in 64 KiB chunks (`BXBS1` format) using a random 256-bit `FileKey` per attachment wrapped via `HKDF(VMK, "bxb.attachment.wrap.v1|<uuid>")`. PDF rendering streams decrypted pages through `StorageManager.openProxyFileDescriptor` + `PdfRenderer`, and encrypted video streams through `MediaDataSource` directly into `MediaPlayer`—never writing unencrypted temporary files to flash storage.

## 4. Presentation & System Integration
- **Design System**: `BxBStillTheme` (STILL Design System) — Archival Paper light surface, Matte Obsidian dark surface, zero glassmorphism, 1 px borders, `CubicBezierEasing(0.22f, 1f, 0.36f, 1f)` critically damped motion, bespoke vector `StillIcons`, maximum 3 tabs (`Wallet`, `Pay Mode`, `Settings`).
- **Autofill**: `BxBAutofillService` + `AutofillAuthActivity` implement Android's official Autofill Framework and gate every dataset fill behind hardware biometric or Gate 2 verification.
- **UI Protection**: `FLAG_SECURE`, `setHideOverlayWindows(true)` (API 31+), `importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS` on main vault windows, immediate lock on `ACTION_SCREEN_OFF`, Flip/Shake sensor shield, and `StillPrivacyVeilOverlay` on activity pause.


## v4 Archival Paper & Cards-PIN Architecture (Current)
- **Navigation Topology**: Zero bottom navigation bar, zero Settings screen, and zero standalone Pay Mode tab. Home (`VaultHomeScreen`) displays the top bar (`BxB` + `LOCAL ONLY` + `Transfer` QR + Vault Seal Controls sheet), dismissible 30-day backup banner, Tier-0/OCR instant search bar, all **10 Archival Sections** (`Cards`, `Identity`, `Tickets`, `Reports & Certs`, `Vehicle`, `Education & Work`, `Crypto & Keys`, `Files`, `Media`, `Secret Notes`), and a floating extruded `+` creator FAB.
- **Dedicated Cards-Only Room PIN (`K_cards`)**: Only `VaultSection.CARDS` gates entry via `CardsPinGateScreen` (4-digit Argon2id + monotonic persisted `LockoutStateMachine`), unwrapping the 256-bit `CardsSectionKey` (`K_cards`) for Card Tier-2 secrets and `AutofillAuthActivity`. Quick Pay lives directly inside `CardDetailScreen` with fresh biometric confirmation and a 15-second clipboard burn timer.
- **Offline Bank Detection Engine (`OfflineBinDetector`)**: Runs locally with bundled `app/src/main/assets/bin_lookup.csv`, `BXBN` index fallback, and encrypted SQLCipher local overrides — enforcing strict 3-state Luhn/length validation (`INVALID_NUMBER` blocks save, `VALID_KNOWN_BANK` applies bank name + matte jewel tone on digit 6, `VALID_UNKNOWN_BANK` offers inline bank override selection).
- **Transfer-Only Optical QR & Encrypted File Sync (`TransferHandshake`)**: Ephemeral `X25519` pairing QR (`BxBP1:...`) derives symmetric keys and a 3-word Short Authentication String (`SAS_VOCAB`), followed by optical Multi-QR (`BxBV1Q:`) or `.bxbvault` container sync with `TransferProgressDoneScreen`.
