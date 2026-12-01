# BxB (Blackbox) — Master Engineering, Design & Commercial Constitution (`v4`)

Read this file and `docs/design-reference/stitch_blackbox_offline_vault_app/bxb_archival_vault/DESIGN.md` before every task.

## 1. Visual & UX Law — Archival Paper (Light ONLY)
- Strictly **ONE theme**: **Archival Paper (Light)**. No dark mode, no theme switchers, no glassmorphism, blur, neon glow, or bouncy springs.
- Exact Color Tokens:
  - Canvas Paper `#F4F2ED` | Deeper Paper `#EAE7DF` | Surface `#FFFFFF` | Raised Surface `#FAF9F6`
  - Primary Ink `#16171A` | Secondary Ink `#5D6068` | Tertiary Ink `#8D9099`
  - Hairline Border `#E2DED5` | Strong Line / Plate Edge `#CCC6B9`
  - Terracotta Accent `#B86B35` (Soft `#F7EFE9`) | Sage Airgap `#3B6E52` (Soft `#EBF2EE`) | Crimson Destructive `#B83A3A` (Soft `#F8ECEC`)
- CRED-Grade Payment Card Matte Jewel Tones:
  - Obsidian Graphite `#1F2227`, Bottle Green `#1F3A2E`, Midnight Navy `#1B2740`, Oxblood `#4A1D22`, Burnished Bronze `#5A4126`, Slate Teal `#1E3A3F`.
- Typography: Bundled SIL OFL geometric sans (`inter_sans_*`) + tabular monospace (`jetbrains_mono_*` with `tnum`). Zero runtime font fetching.
- Motion (STILL): `CubicBezierEasing(0.22f, 1f, 0.36f, 1f)`, press `70ms`, release `220ms`, sheets `320ms`, hold-to-erase `850ms`. Extruded tactile plates (`3.dp` bottom edge).
- Copy: "3-Second Silence" rule — concise labels, max 3 data points per card, always `"BxB"` (`"B×B"` strictly in the opening seal/badge), `"Encrypted on this device"`. Never say `"unretrievable"` or claim stored secrets are `"hashed"`.

## 2. Navigation & Strict Section Isolation
- **NO bottom navigation bar. NO Settings screen. NO Pay Mode tab.**
- Home Top Bar: `BxB` wordmark left; sage `LOCAL ONLY` pill + extruded `Transfer` QR button + vault shield lock button right. Floating extruded `+` plate bottom-right.
- **10 Sections**: Cards, Identity, Tickets, Reports & Certs, Vehicle, Education & Work, Crypto & Keys, Files, Media, Secret Notes.
- **Cards-Only PIN Gate**: Tapping `Cards` ALWAYS routes through a dedicated 4-digit Cards PIN Gate (`K_cards` subkey via Argon2id + HKDF). Other sections open immediately once the vault is unlocked (with Tier-2 fresh biometric reveal for sensitive secrets).
- **Embedded Quick Pay**: Lives ONLY inside `CardDetailScreen` (fresh biometric -> copy PAN/Expiry/CVV/ATM PIN with `EXTRA_IS_SENSITIVE` + live 15-second terracotta clipboard burn bar).

## 3. Security, Offline BIN Detection & Commercial Packaging
- Zero `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `AD_ID`; zero `AccessibilityService`. Enforced by `tools/verify_offline.sh`.
- `:core-cards` provides `OfflineBinDetector` (3-layer Luhn + length + 8-to-6 waterfall BIN lookup + bank jewel-tone tinting + encrypted local overrides) alongside `BxbnBinaryIndex`.
- `:core-crypto` provides Argon2id, AES-256-GCM, Keystore StrongBox/TEE `CryptoObject`, `CardsPinManager`, `BxBStreamCipher`, `VaultFormatV1`, and `TransferHandshake` (X25519 + 3-word SAS).
- `:core-vault` provides Room + SQLCipher + FTS4 (including local OCR search text), 10 sections + subsections, lossless attachments, chunked video streaming, and encrypted backup/transfer.
- `:feature-scan` + `:feature-nfc` provide offline edge-detection document scanning, lossless PDF/PNG/JPEG review studio with on-device OCR indexing, EMV NFC card reading, and ZXing barcode generation.
- `consumer` and `enterprise` flavors with clean `:core-*` AAR boundaries and full acquisition documentation in `docs/`.
