# BxB (Blackbox)

**Your Identity. Sealed. Local. Yours.**

BxB (Blackbox) is an offline-only encrypted wallet and universal document vault for Android (`minSdk 26`, `targetSdk 35`, Kotlin + Jetpack Compose). All payment cards, government IDs, transport boarding passes, crypto seed phrases, lossless photos, PDFs, books, and encrypted videos stay exclusively on the device — **encrypted on your device; only you hold the keys**.

## Key Properties
- **Zero Network & Zero Telemetry**: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, and `AD_ID` permissions are removed with `tools:node="remove"` and enforced in CI via `tools/verify_offline.sh`.
- **Two-Gate Key Hierarchy**:
  - **Gate 1**: 6-digit Opening PIN verified via Argon2id (`argon2kt`) with monotonic cooldown lockout (`SystemClock.elapsedRealtime` + `BOOT_COUNT`).
  - **Gate 2 (Maximum Security Mode, Default)**: Requires *both* a Class 3 Biometric `CryptoObject` (`HwFactorSecret`) *and* your Vault Password derived via Argon2id (`64 MiB` baseline calibration), combined with HKDF-SHA256 to unwrap a 256-bit Vault Master Key (`VMK`). Also includes an offline 20-character Emergency Recovery Key and optional Ghost Decoy Vault.
- **Tiered Confidentiality**:
  - **Tier 0** (Searchable SQLCipher FTS4): Titles, issuers, tags, masked last-4.
  - **Tier 1** (Private SQLCipher payload): Full card/ID/ticket/record values.
  - **Tier 2** (HKDF-isolated AES-256-GCM envelopes): CVV, PIN, BIP39 crypto seed phrases, 2FA codes — revealed briefly into wipeable `CharArray` buffers only on fresh biometric confirmation.
- **Cards-Only 4-Digit PIN & 10 Archival Sections**: Strictly Light Archival Paper UI (`#F4F2ED`, bundled `Inter` + `JetBrains Mono`) organizing Items into 10 dedicated sections (`Cards`, `Identity`, `Tickets`, `Reports & Certs`, `Vehicle`, `Education & Work`, `Crypto & Keys`, `Files`, `Media`, `Secret Notes`) with zero bottom tabs and zero Settings screen clutter. Only the **Cards** section gates behind a dedicated 4-digit `K_cards` room PIN (`CardsPinManager`), while Quick Pay lives inside each Card Detail view with a 15-second clipboard burn bar.
- **Offline ₹0 Forever Bank Detection & Capture**: `OfflineBinDetector` (`assets/bin_lookup.csv` + `BXBN` index + encrypted local BIN overrides) validates length/Luhn (block save on invalid numbers), detects issuers on digit 6 (Visa/Mastercard/RuPay/Amex/Diners), and applies matte jewel-tone card finishes. Paired with Contactless EMV NFC, CameraX + bundled ML Kit Card/ID/Document OCR (FTS4-indexed), 4-corner scanner, ZXing QR/Aztec/PDF417/Code128 passes with screen brightness boost, biometric + Cards PIN `BxBAutofillService`, and `TransferHandshake` X25519 QR + 3-word SAS / `.bxbvault` offline transfers.
- **Commercial Multi-Module Core & Enterprise Flavor**:
  - Modules: `:core-cards`, `:core-crypto`, `:core-vault`, `:feature-scan`, `:feature-nfc`, `:app`.
  - Flavors: `consumer` (lazy Play Billing) and `enterprise` (billing-free, `RestrictionsManager` MDM + white-label overlay).

## Build & Verify
```bash
./gradlew :core-cards:test :core-crypto:testDebugUnitTest :core-vault:testDebugUnitTest :feature-scan:testDebugUnitTest testConsumerDebugUnitTest testEnterpriseDebugUnitTest
./gradlew lintConsumerDebug assembleConsumerRelease assembleEnterpriseRelease
./tools/verify_offline.sh
```

## Documentation Index
- [Architecture](docs/ARCHITECTURE.md)
- [Cryptographic Specification](docs/CRYPTO_SPEC.md)
- [Vault Container Format (`BxBV1`)](docs/VAULT_FORMAT_V1.md)
- [Threat Model](docs/THREAT_MODEL.md)
- [OWASP MASVS Mapping](docs/MASVS_MAPPING.md)
- [Security Whitepaper](docs/SECURITY_WHITEPAPER.md)
- [Privacy Policy](docs/PRIVACY_POLICY.md)
- [Play Store Checklist](docs/PLAY_STORE_CHECKLIST.md)
- [Autofill Compatibility](docs/AUTOFILL_COMPATIBILITY.md)
- [BxB Core Integration Guide](docs/INTEGRATION_GUIDE.md)
- [Release Playbook](docs/RELEASE_PLAYBOOK.md)
- [Pentest Prep](docs/PENTEST_PREP.md)
- [Third-Party Licenses](THIRD_PARTY_LICENSES.md)
- [BIN Data Licenses](DATA_LICENSES.md)
