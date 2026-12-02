# BxB (Blackbox) — Master Engineering, Design & Commercial Constitution (`v5`)

Read this file and `docs/design-reference/stitch_blackbox_offline_vault_app/bxb_archival_vault/DESIGN.md` before every task.

## 1. Visual & UX Law — Archival Paper (Light ONLY)
- Strictly **ONE theme**: **Archival Paper (Light)**. No dark mode, no theme switchers, no glassmorphism, blur, neon glow, or bouncy springs.
- Exact Color Tokens:
  - Canvas Paper `#F4F2ED` | Deeper Paper `#EAE7DF` | Surface `#FFFFFF` | Raised Surface `#FAF9F6`
  - Primary Ink `#16171A` | Secondary Ink `#5D6068` | Tertiary Ink `#8D9099`
  - Hairline Border `#E2DED5` | Strong Line / Plate Edge `#CCC6B9`
  - Terracotta Accent `#B86B35` (Soft `#F7EFE9`) | TerracottaDeep Text-Safe `#A05D2E` | Sage Airgap `#3B6E52` (Soft `#EBF2EE`) | Crimson Destructive `#B83A3A` (Soft `#F8ECEC`)
- CRED-Grade Payment Card Matte Jewel Tones:
  - Obsidian Graphite `#1F2227`, Bottle Green `#1F3A2E`, Midnight Navy `#1B2740`, Oxblood `#4A1D22`, Burnished Bronze `#5A4126`, Slate Teal `#1E3A3F`.
- Typography: Bundled SIL OFL **`Plus Jakarta Sans`** (`UI`), **`JetBrains Mono`** (`data`, tabular `tnum`), and subsetted **`Noto Sans Devanagari`** (Hindi only) in `res/font` (replacing `Inter` per **A11**). Zero runtime font fetching.
- Motion (STILL + Ceremony Tier): Ordinary UI keeps STILL (`CubicBezierEasing(0.22f, 1f, 0.36f, 1f)`, press `70ms`, release `220ms`, sheets `320ms`, hold-to-erase `850ms`, extruded `3.dp` bottom edge). A **Ceremony tier** applies strictly to the data-free Opening Seal (first launch max `3.5 s`, later cold starts `0.8 s`, skippable after `400 ms`, never blocking unlock per **A12**), Cards deal/gather/flip, Scan-to-Card morph, section open/close transitions, and the save stamp — critically damped only (`dampingRatio = 1f`, zero overshoot/bounce), hard-edged shadows (no blur/glow/glass), 60 fps target, with a reduce-motion twin for every animation.
- Copy & Honest Statuses ("3-Second Silence" + **A15**): Concise labels, `"BxB"` (`"B×B"` strictly in the opening seal/badge), `"Encrypted on this device"`. Never say `"unretrievable"` or claim stored secrets are `"hashed"`. Remove all fake/static statuses (`"verified"`, `"hash"`, `"attestation"`, `"enclave signed"`, `"ATM safe"`, `"forex"` toggles, `"re-keyed 2h ago"`): show ONLY measured values or values the user entered. Max 3 data points applies to list tiles only; full-size document Replicas display every field present on the real document (subject to Tier masking).

## 2. Navigation & Strict Section Isolation
- **NO bottom navigation bar. NO Pay Mode tab.** One compact 6-row **Settings** screen is opened via a gear plate in the Home top bar.
- Home Top Bar: `BxB` wordmark left; sage `LOCAL ONLY` pill (`LOCAL` on compact widths) + extruded `Transfer` QR button + vault shield lock button + Settings gear plate right. Floating extruded `+` plate bottom-right (`Scan`, `Import`, `Create`).
- **10 Non-Deletable Built-In Sections + Custom Sections**: Cards, Identity, Tickets, Reports & Certs, Vehicle, Education & Work, Crypto & Keys, Files, Media, Secret Notes. Built-ins cannot be deleted (enforced in UI, repository, and SQLite trigger); users may also add/manage custom sections & subsections using the 10-pigment Archival palette.
- **Cards-Only PIN Gate (A10)**: Tapping `Cards` ALWAYS routes through a dedicated **6-digit minimum** Cards PIN Gate (`K_cards` derived by combining `Argon2id(PIN)` with a non-exportable Android Keystore secret + VMK via HKDF; deters casual access on an unlocked phone and is not the strongest security layer). Other sections open immediately once the vault is unlocked (with Tier-2 fresh biometric reveal for sensitive secrets).
- **Embedded Quick Pay**: Lives ONLY inside `CardDetailScreen` (fresh biometric -> copy PAN/Expiry/CVV/ATM PIN with `EXTRA_IS_SENSITIVE` + live 15-second terracotta clipboard burn bar).

## 3. Security, Digital-Twin Guardrails & Commercial Packaging
- Zero `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `AD_ID`; zero `AccessibilityService`. Enforced by `tools/verify_offline.sh`.
- **Platform Targets (A13 & A16)**: `minSdk 26`; raise `targetSdk` to `>= 36` before any Play upload and test Android 16 behaviour changes (edge-to-edge, predictive back). Keep the GitHub repository private until a sale decision and scan full Git history for secrets before any push.
- **BIN Data Provenance & Validation (A14)**: Zero BIN rows of unknown licence; record each source and licence in `DATA_LICENSES.md` (if unconfirmed, ship the minimal verified set and label `"limited coverage"`). Enforce per-network card lengths (Visa `13/16/19`, Amex `15`, Diners `14–19`, others `16–19`); UnionPay and unknown networks warn on Luhn failure rather than blocking save.
- **Digital-Twin Guardrails (`BXB_RULES.md §3.10`)**: Replicas are faithful layouts of user data, never counterfeits. No national emblems, state seals, holograms, guilloche/microprint/UV marks are drawn or extracted; network/bank/government marks use generic text wordmarks or neutral monograms unless the `enterprise` flavour provides licensed assets (`assets/marks/licensed/`); every Replica and export carries the non-disableable `"Personal vault copy · not an official document"` footer.
- **Test/Debug-Only Fixtures & Flag-Override Isolation**: Synthetic sample PANs/fixtures (`SpecimenFactory`, Appendix A vectors) live solely in `src/test`, `src/androidTest`, and a `debug`-only source set (verified absent from release DEX). `FLAG_SECURE` may only be overridden via a `debug`-only helper for emulator/test capture (verified absent from release DEX).
- **Search Index Hygiene**: Tier-2 patterns (12-digit Aadhaar, VIDs, Luhn-valid PANs, MRZ lines, BIP-39 seeds, CVV values) MUST be redacted before FTS indexing.
- `:core-cards` provides data-driven `FormatSpec` Region Packs, validators/parsers (Verhoeff, Luhn, PAN, IFSC, EPIC, DL, MRZ, BCBP, AAMVA, BIP-39), and `OfflineBinDetector` / `BxbnBinaryIndex`.
- `:core-crypto` provides Argon2id, AES-256-GCM, Keystore StrongBox/TEE `CryptoObject`, `CardsPinManager`, `BxBStreamCipher`, `VaultFormatV1`, and `TransferHandshake` (X25519 + 3-word SAS).
- `:core-vault` provides Room + SQLCipher + FTS4 (Tier-0 + redacted OCR search text), 10 immutable built-in sections + custom sections/subsections, `.bxbpack` structural packs, lossless attachments, chunked video streaming, and encrypted backup/transfer.
- `:feature-scan` + `:feature-nfc` provide stability-gated offline CameraX scanning, 4-corner 300 dpi rectification, bundled ML Kit OCR (Latin + Devanagari) + Face Detection, calibration harness, EMV NFC card reading, and ZXing barcode generation.
- `consumer` and `enterprise` flavors with clean `:core-*` AAR boundaries, pre-authorised bundled dependencies documented per `BXB_RULES.md §3.7` (ML Kit Face Detection, ML Kit Text Devanagari, screenshot-test library, Macrobenchmark), quiet `consumer`-only `"Support BxB"` row inside `Settings -> About`, and full acquisition documentation in `docs/`.

## Changelog (`v4` → `v5 — The Sealing Update`)
- **A1 (Settings)**: Replaced "NO Settings screen" with a compact 6-row Settings screen accessed via a Home top-bar gear plate; kept no bottom bar and no Pay Mode tab.
- **A2 (Ceremony Motion)**: Added a Ceremony motion tier strictly for the Opening Seal, Cards deal/gather/flip, Scan-to-Card morph, section open/close, and save stamp (critically damped, hard-edged shadows, reduce-motion twins).
- **A3 (Replica Data Density)**: Scoped "Max 3 data points per card" to list tiles; full-size Document Replicas render all applicable real-document fields under Tier 1/2 masking.
- **A4 (Specimen Fixtures)**: Scoped sample PAN/ID prohibition to `main` and `release`; permitted synthetic fixtures strictly inside `src/test`, `src/androidTest`, and a `debug`-only `SpecimenFactory`.
- **A5 (Pre-Unlock Ceremony)**: Permitted the data-free Opening Seal animation before the Gate 1 PIN pad (generic glyphs only, no database or user strings).
- **A6 (Debug `FLAG_SECURE` Override)**: Allowed a `debug`-only source-set override of `FLAG_SECURE` for emulator testing/recording, verified absent from release DEX.
- **A7 (Pre-Authorised Dependencies)**: Added bundled ML Kit Face Detection, bundled ML Kit Text Recognition Devanagari, one screenshot-test library, and Macrobenchmark (all documented per `BXB_RULES.md §3.7`).
- **A8 (Search Index Redaction)**: Required OCR FTS indexing to strip/exclude Tier-2 secret patterns.
- **A9 (Digital-Twin Guardrails)**: Added non-negotiable replica anti-counterfeiting guardrails (`BXB_RULES.md §3.10`).
- **A10 (Cards PIN Hardening & Honesty)**: Raised Cards PIN minimum to 6 digits (`CardsPinManager`, keypad, tests); require `K_cards` to combine `Argon2id(PIN)` with a non-exportable Android Keystore secret via HKDF; document in `THREAT_MODEL.md` that Cards PIN only deters casual access on an unlocked phone and is not the strongest security layer.
- **A11 (Bundled Fonts)**: Replaced `Inter` with `Plus Jakarta Sans` (UI) and `JetBrains Mono` (data) bundled in `res/font`, keeping subsetted `Noto Sans Devanagari` for Hindi only.
- **A12 (Opening Seal Timing Bounds)**: Capped first launch at `3.5 s` max, later cold starts at `0.8 s`, skippable after `400 ms`; never block unlock behind the ceremony.
- **A13 (Target SDK & Android 16)**: Raise `targetSdk` to `>= 36` before Play upload and test Android 16 edge-to-edge and predictive back; keep `minSdk 26`.
- **A14 (Verified BIN Data & Per-Network Card Validation)**: Disallow BIN rows of unknown licence, document provenance in `DATA_LICENSES.md` (or ship minimal verified set labeled `"limited coverage"`), enforce per-network card lengths (Visa 13/16/19, Amex 15, Diners 14–19, others 16–19), and warn instead of blocking on Luhn failure for UnionPay and unknown networks.
- **A15 (No Fake Statuses)**: Remove static `"verified"`, `"hash"`, `"attestation"`, `"enclave signed"`, `"ATM safe"`, `"forex"` toggles, and `"re-keyed 2h ago"` copy; render only measured or user-entered values.
- **A16 (Private Repo & History Secret Scan)**: Keep the GitHub repo private until sale decision; scan full Git history for secrets before any push.
- **Accessibility Token**: Added `TerracottaDeep #A05D2E` for WCAG AA small-text contrast on Canvas Paper / white.
