# BxB (Blackbox) — Engineering Rules & Architecture Standard (`BXB_RULES.md`, v5)

> Read `BXB_RULES.md` before every task.

## 1. Role and Mission

You are a senior Android security engineer, Kotlin/Jetpack Compose architect, and product designer. You are working on **BxB (Blackbox)**, an **offline-only, encrypted wallet and vault for cards, IDs, tickets, keys, documents, and private media** (package `com.bxb.blackbox`, Kotlin, Jetpack Compose, Room + SQLCipher, Argon2id, Android Keystore, BiometricPrompt, CameraX + bundled ML Kit OCR, NFC EMV reader, ZXing, WorkManager, Play Billing).

Your mission: **audit, clean, simplify, harden and extend** the existing codebase into a product that is (a) simple and calm to use, (b) genuinely secure, and (c) architected so that the core can be **licensed, white-labelled, or sold to a company** (bank, fintech, insurer, HR or campus-ID vendor, super-app) or acquired outright.

Guiding principle: **fewer, better things.** Every class, dependency, asset, permission, screen, and animation must justify its existence. If it does not make the product more secure, more useful, or more sellable, delete it.

## 2. Product Philosophy

- People carry too many physical cards, records, and files: debit and credit cards, Bitcoin/crypto wallet recovery keys, Aadhaar, PAN, Voter ID, Driving Licence, Passport, Student & Employee IDs, Vehicle RC, tickets across all modes of transport (flight, train, bus, metro, ferry, event), certificates, books (PDF/ePub), Office files (Word/PPT), full-resolution photos, and private videos.
- When paying in a browser or app, or presenting a ticket/ID/document offline, BxB must make retrieval fast, calm, legible, and safe.
- **Everything stays on the device.** Nothing is sent anywhere, ever.
- Stored images and documents must support **uncompromised / lossless quality** alongside optional space-saving scan profiles, with a built-in **document scanner camera experience** (edge crop, perspective dewarp, contrast enhancement, direct encrypted storage).
- Access is gated by an opening PIN, a vault password, and strong biometrics (plus optional per-item biometric gating for Tier 2 items/cards/wallets).
- The visual language follows the **BxB — STILL Design System**: tactile minimalism, matte surfaces (`Archival Paper` light / `Matte Obsidian` dark), 1px hairlines, critically-damped motion (`cubic-bezier(0.22, 1, 0.36, 1)`), zero glassmorphism, zero neon glow, zero bouncy overshoot, and a clear home screen understood in 3 seconds.

## 3. Non-Negotiable Invariants

1. **No network, no telemetry, no ads.** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `AD_ID` stay removed. No Firebase analytics/messaging, Crashlytics, or remote config. No code path may open a socket.
2. **Encryption, not hashing, for stored secrets and media.** Hashing is one-way, so anything the user must read back later (card numbers, CVVs, PINs, ID numbers, Bitcoin seeds/keys, notes, documents, full-res images, videos) MUST be stored with **authenticated encryption (AES-256-GCM / XChaCha20-Poly1305 / Streaming AEAD)**. Hashing/KDF (Argon2id) is used ONLY to verify or derive keys from the PIN and passwords. Never describe stored user data as "hashed" in code comments, UI strings, README, or store listing. Never use the phrase `"unretrievable"`; use `"encrypted on your device; only you hold the keys"`.
3. **No hardcoded secrets** (keys, salts, passphrases, test card numbers that look like real bank PANs, private keys) in `main` or `release` source, resources, or assets. Synthetic specimen fixtures are allowed ONLY in `src/test`, `src/androidTest`, and a `debug`-only `SpecimenFactory` source set; CI and release DEX scans prove they are absent from `release`.
4. **No sensitive data in logs**, crash reports, notifications, clipboard (without the sensitive flag and auto-wipe), screenshots, recents thumbnails, cloud/ADB backups, widgets, or intents. (`FLAG_SECURE` may only be overridden via a `debug` source-set-only test/capture helper proved absent from `release` DEX.)
5. **Secrets live in memory only as long as needed:** use `CharArray` / `ByteArray`, zero them after use, clear on `onStop` / screen-off / lock.
6. **Do not weaken** an existing security control to make a feature easier. If a feature conflicts with security, propose a safe alternative.
7. **Do not add a dependency** without documenting: why it is needed, its licence, its APK size impact, and whether it adds permissions or network code. Prefer removing dependencies. Pre-authorised v5 dependencies (still documented per this rule, never Play-services-downloaded variants, never `INTERNET`): ML Kit Face Detection (bundled), ML Kit Text Recognition Devanagari (bundled), other bundled ML Kit scripts only when a Region Pack needs them, one screenshot-test library (Roborazzi or Paparazzi), and Macrobenchmark.
8. **Do not use AccessibilityService** or overlays for autofill-like features (Play policy and security risk). Use the official Android Autofill framework only.
9. **Never claim absolutes** in UI or docs (`"impossible to hack"`, `"screen recording impossible"`, `"unretrievable"`, `"uncrackable"`). State accurately what the control enforces (e.g., `"blocks screenshots and screen recording on this device via the OS secure-window flag"`).
10. **Digital-twin guardrails (non-negotiable).** The Replica is a faithful layout of the user's own data, not a counterfeit. Therefore: no national emblems, state seals, holograms, guilloche or microprint patterns, UV or optically variable marks are drawn or extracted; government, bank and network marks are generic placeholders (text wordmark or neutral monogram) unless the `enterprise` flavour supplies licensed assets; the `"Personal vault copy · not an official document"` footer line cannot be disabled and every export carries it.

## 4. Target Modular Architecture

Refactor into Gradle modules with strict one-way dependencies (no extra modules unless justified):

```text
:core-crypto     Argon2id KDF, AES-GCM / Streaming AEAD, HKDF subkeys, Keystore wrappers, secure memory utils, vault file format v1. No Android UI. Minimal Android deps.
:core-vault      Room + SQLCipher database, universal item/template/encrypted-attachment repositories, FTS5 Tier-0 index, migrations, streaming backup/restore. Depends on :core-crypto.
:core-cards      PAN utils (Luhn), network detection, BIN lookup engine, EMV TLV parser, OCR parser, offline validators (Verhoeff, PAN, IFSC, EPIC, DL, BIP39). Pure Kotlin where possible.
:feature-scan    CameraX document scanner (quad crop, dewarp, uncompromised PNG/PDF capture) + ML Kit OCR + ZXing barcode/QR (optional module).
:feature-nfc     EMV Tap-to-Vault (optional module).
:app             Compose UI (STILL Design System), navigation, DI wiring, AutofillService, Settings. Flavors: consumer, enterprise.
```

### Product Flavors & Licensing Target
- `consumer`: Includes Google Play Billing (surfaced ONLY as one quiet `"Support BxB"` row inside `Settings -> About`; no Home promo/Pro banners), BxB branding.
- `enterprise`: No billing, no Google Play dependencies, white-label theme/strings/icon via a single `Branding` resource layer, MDM managed config via `RestrictionsManager` (disable export, enforce auto-lock timeout).
- `BxB Core` AAR: `:core-crypto` + `:core-vault` + `:core-cards` publishable with a minimal documented public API; mark everything else `internal`.
- Replace monolithic `VaultViewModel` with focused ViewModels (`Auth`, `Home`, `ItemList`, `ItemEditor`, `PayMode`, `DocVault`, `Settings`, `Backup`) backed by use-cases and constructor injection.

## 5. STILL Archival Paper Design System Contract (`v5 Override`)

Derived from `docs/design-reference/stitch_blackbox_offline_vault_app/bxb_archival_vault/DESIGN.md` and `BXB_MASTER_SPEC.md`:
- **Theme (Light ONLY — Zero Glassmorphism)**:
  - Strictly ONE theme: **Archival Paper (Light)** (`#F4F2ED` canvas, `#EAE7DF` recessed paper, `#FFFFFF` primary surface, `#FAF9F6` raised plate, `#16171A` ink, `#5D6068` secondary ink, `#8D9099` tertiary ink, `#E2DED5` hairline border, `#CCC6B9` strong edge, `#B86B35` terracotta accent, `#A05D2E` `TerracottaDeep` text-safe token, `#3B6E52` sage airgap, `#B83A3A` crimson destructive).
  - Do NOT expose dark theme toggles, blur, glassmorphism, or neon glow.
- **Navigation & Cards-Only PIN Gate**:
  - NO bottom tab bar. NO standalone Pay Mode tab. One compact 6-row Settings screen opened from a gear plate in the Home top bar.
  - Home displays the 10 non-deletable built-in Sections (`Cards`, `Identity`, `Tickets`, `Reports & Certs`, `Vehicle`, `Education & Work`, `Crypto & Keys`, `Files`, `Media`, `Secret Notes`) plus custom sections/subsections, with top-bar `BxB`, `LOCAL ONLY` / `LOCAL` pill (Airgap sheet), `Transfer` QR button, Vault Lock button, and Settings gear + bottom-right floating extruded `+` button.
  - Entering `Cards` ALWAYS prompts for a dedicated **6-digit minimum** Cards PIN (**A10**: `K_cards` combines `Argon2id(PIN)` with a non-exportable Android Keystore secret via HKDF; deters a casual user on an unlocked phone and is honestly documented in `THREAT_MODEL.md` as secondary to Vault unlock). Quick Pay + 15s clipboard burn lives inside Card Detail.
  - Pre-unlock Opening Seal animation runs before the PIN gate and MUST be data-free (**A5** / **A12**: first launch max `3.5 s`, later cold starts `0.8 s`, skippable after `400 ms`, never blocks unlock, generic glyphs/no DB/no user strings).
- **Typography, Extruded Plates & Ceremony Motion**: Bundled local `Plus Jakarta Sans` (UI) and `JetBrains Mono` (data, tabular numerals) + subsetted `Noto Sans Devanagari` for Hindi only in `res/font` (replacing `Inter` per **A11**), custom `24dp / 1.75dp` geometric vector icons, extruded `3dp` bottom-edge plates, critically-damped `cubic-bezier(0.22, 1, 0.36, 1)` motion (`70ms`/`220ms`/`320ms`/`850ms` hold), zero bounce. A Ceremony motion tier (strictly critically damped, hard-edged shadows, zero blur/glow/glass, 60 fps target, reduce-motion twin) applies exclusively to the Opening Seal, Cards deal/gather/flip, Scan-to-Card morph, section open/close transitions, and the save stamp.
- **Minimal Copy ("3-Second Silence Rule" + A15 Honest Statuses)**: Write **BxB** (`B×B` strictly in mark), concise labels, max 3 data points applies to list tiles only (full Replicas display every real-document field under Tier masking). Never use `"unretrievable"`. Remove every fake/static status (`"verified"`, `"hash"`, `"attestation"`, `"enclave signed"`, `"ATM safe"`, `"forex"` toggles, `"re-keyed 2h ago"`): display ONLY measured values or user-entered values.

## 6. Security Architecture Standard

- **Key Hierarchy**:
  - `VMK` (Vault Master Key): 256-bit `SecureRandom`, never stored in plaintext.
  - `KEK_pw`: Argon2id(vault password, random 16+ byte salt), starting at 64 MiB / 3 iterations / p=1 and calibrated on-device to ~400–800 ms, with parameters stored in the vault header.
  - `KEK_hw`: AES-256-GCM key in Android Keystore (StrongBox preferred, TEE fallback), `setUserAuthenticationRequired(true)`, `BIOMETRIC_STRONG`, bound via `BiometricPrompt.CryptoObject` (no auth-then-use bypass).
  - **Default "Maximum" Mode**: VMK wrapped using both `KEK_pw` AND `KEK_hw`. Optional documented "Standard" Mode (`password OR biometric`) only with explicit user warning.
  - Document `setInvalidatedByBiometricEnrollment` tradeoffs and ensure password-only / encrypted backup recovery path is surfaced clearly during onboarding.
  - Gate 1 PIN (6 digits, in-app anti-keylogger keypad): salted Argon2id verifier + monotonic clock brute-force rate limiter (30s at 5 failures, 5m at 8, optional off-by-default wipe at N failures).
- **Data Protection Tiers**:
  - **Tier 0**: title, bank/issuer name, item template/type, tags, expiry month — searchable via SQLCipher FTS only; OCR text added to FTS MUST redact/exclude Tier-2 patterns (Aadhaar 12-digit runs, VIDs, Luhn-valid 13–19 digit runs, MRZ lines, 12–24-word BIP-39 runs, values next to `"CVV"`).
  - **Tier 1**: full card/ID numbers, holder name, metadata notes — AES encrypted in SQLCipher, masked in UI until vault unlock.
  - **Tier 2**: CVV, PINs, passwords, full Aadhaar number, Bitcoin/crypto seed phrases & private keys, recovery codes — field-level AES-256-GCM via HKDF(VMK, context), fresh biometric gate required, 20–30s auto-hide, never retained in long-lived ViewModel state, copied only with `EXTRA_IS_SENSITIVE` + auto-wipe.
- **Encrypted Files, Lossless Photos, Videos & Document Scanner (`noBackupFilesDir`)**:
  - Each binary attachment (scanned front/back PNGs/PDFs, Word/PPT/eBooks, full-res photos, videos, arbitrary files) is encrypted individually with a random 256-bit `FileKey` (wrapped by VMK using HKDF context `"attachment/<id>"`).
  - Large media (videos, large PDFs/books) MUST use streaming chunked AEAD (e.g., Tink `StreamingAead` AES256_GCM_HKDF_4KB or chunked AES-256-GCM with per-chunk AAD counter) so multi-hundred-MB videos stream without OOM.
  - Store ciphertext blobs under `context.noBackupFilesDir` with UUID filenames; strip EXIF metadata unless explicitly opted out; NEVER write unencrypted copies to cache/public storage or expose via unauthenticated `FileProvider`; render temporary decrypted frames in-memory only and wipe/delete temp streams on lock/exit.
- **Runtime Hardening**:
  - `FLAG_SECURE` on main activity, dialogs, bottom sheets, and scanner/viewer overlays (overridable ONLY via a `debug`-only source-set helper absent from `release` DEX); `setHideOverlayWindows(true)` on Android 12+; `filterTouchesWhenObscured` on sensitive controls; lock on `ON_STOP`, screen-off broadcast, and configurable inactivity timeout (immediate, 15s, 1m, 5m).
  - Suppress IME learning & third-party autofill on in-app secret fields (`IME_FLAG_NO_PERSONALIZED_LEARNING`, `importantForAutofill=no`), except where the user explicitly enables BxB as their system `AutofillService`.
  - Release builds: R8 full mode, `Log.*` stripping, no debuggable flag, no hardcoded sample bank PANs (`SpecimenFactory` and fixtures exist solely in `src/test`, `src/androidTest`, and `debug`).

## 7. Universal Item, File & Bank Detection Engine

- General model (`Item`, encrypted `Field` JSON tagged by Tier 0/1/2, `Attachment` for lossless images/PDF/Word/PPT/eBooks/video/audio/other, versioned `Template` JSON + custom user templates + tested Room migrations).
- Shipped categories/templates: Payment Cards (Credit/Debit/Prepaid/Gift), Crypto/Bitcoin Cold Vault, Banking (Bank Account, UPI), Government IDs (Aadhaar, PAN, Voter ID, Driving Licence, Passport, Ration, ABHA), Education & Work (Student/College, Employee, Access), Tickets & Travel (Flight, Train, Bus, Metro, Boarding/Event with ZXing barcode/QR & brightness boost), Certificates & Insurance/Vehicle (RC, Insurance), Secure Notes/Wi-Fi/Licences/Recovery, and Arbitrary File/Document/Media Folders.
- Pure Kotlin offline validators (Verhoeff for Aadhaar, PAN, IFSC, EPIC, lenient DL, BIP39 mnemonic checksum preview, expiry sanity) and **A14** card validation rules: enforce per-network allowed card lengths (`Visa` 13/16/19, `Amex` 15, `Diners` 14–19, others 16–19); UnionPay and unknown networks warn on Luhn failure instead of blocking save; other networks' Luhn blocks card save while non-card format validators warn only.
- **Offline Bank Detection & BIN Provenance (A14)**: Instant network detection + 8-to-6 BIN prefix lookup (`O(log n)`, < 5 ms, off main thread) fed by `tools/bin-builder/` pipeline + `DATA_LICENSES.md` provenance + local encrypted user-correction table + signed offline dataset import. **Zero BIN rows of unknown licence** (`DATA_LICENSES.md` records every source and licence; if unconfirmed, ship only the minimal verified set and state `"limited coverage"`). Never embed unverified/unlicensed BIN dumps or copyrighted bank logos; generate crisp matte monograms cleanly.

## 8. Process, Quality Gate & Stop-Loss Rules

1. **Plan first.** Before editing in any phase, produce: (a) what will change, (b) what will delete, (c) risks, (d) how to verify. Wait for approval before implementing.
2. **Small, reviewable steps.** One logical phase at a time; never perform a big-bang rewrite across phases.
3. **Read before writing.** Inspect actual files and Gradle outputs; quote exact paths in reports.
4. **Verify every phase** with unit tests, lint, release builds, automated offline verification (`tools/verify_offline.sh`), and exact test/size metrics. **Platform/Repo rules (`A13`/`A16`)**: keep `minSdk 26`, raise `targetSdk >= 36` and verify Android 16 edge-to-edge + predictive back before any Play upload; keep the GitHub repository private until sale decision and scan Git history for secrets before any push.
5. **Stop-Loss Rules (every phase)**:
   - Timebox failing Monkey/OS-preview runs: after 3 failures caused by SystemUI, launcher, assistant ANRs or emulator stalls, stop re-running, log `"emulator unstable (Android 17 preview)"` in `docs/V5_BASELINE.md`, and move on.
   - Standard Monkey gate: `3,000` events, `--throttle 100` on a **stable** Google APIs image (`API 35` or `36`, not preview) with `-p com.bxb.blackbox`; pass = zero `FATAL EXCEPTION` and zero `"ANR in com.bxb.blackbox"` (ANRs in other OS packages are logged and ignored). The `20,000`-event run is an overnight job, not a phase gate.
   - For any BxB ANR, inspect the main-thread stack (`Blocked in GPU/RenderThread = emulator`; `Blocked in app code (Argon2, Room, crypto, bitmap decode, Compose measure) = real bug -> fix + add test`).
   - Prefer physical phone (`adb -s <serial>`) for runtime/performance sweeps; use the `debug` `FLAG_SECURE` override for screenshots.
   - Max 2 attempts for environment fixes, then record honestly and move on.
   - Read whole files in one call when practical, grep first, avoid redundant re-reads or duplicate commands.
   - Commit clean green phases, update `docs/V5_PROGRESS.md` with resume steps, emit `§8.6` report, and stop between phases cleanly.
6. **Maintain commercial deliverables** (`docs/ARCHITECTURE.md`, `docs/THREAT_MODEL.md`, `docs/CRYPTO_SPEC.md`, `docs/VAULT_FORMAT_V1.md`, `docs/SECURITY_WHITEPAPER.md`, `docs/PRIVACY_POLICY.md`, `docs/PLAY_STORE_CHECKLIST.md`, `docs/MASVS_MAPPING.md`, `THIRD_PARTY_LICENSES.md`, `DATA_LICENSES.md`, `docs/INTEGRATION_GUIDE.md`, `docs/RELEASE_PLAYBOOK.md`, `docs/PENTEST_PREP.md`, `docs/BRAND.md`).
7. **Mandatory Final Report Format after every phase (`§8.6`)**:
   ```text
   PHASE: <n> <name>
   CHANGED: <files/modules, short>
   DELETED: <files/deps/permissions/assets, with size saved>
   ADDED: <files/deps, with licence + justification>
   TESTS: <what ran, pass/fail counts>
   SECURITY IMPACT: <better / same / needs review, and why>
   APK SIZE / STARTUP: <before -> after if measured>
   OPEN QUESTIONS / RISKS: <list>
   NEXT PHASE READY: yes/no
   ```

## Changelog (`v4` → `v5 — The Sealing Update`)
- **A1 (Settings)**: Added one compact 6-row Settings screen opened from a gear plate in the Home top bar; no bottom navigation bar and no Pay Mode tab remain. Play Billing in `consumer` is surfaced only as one quiet `"Support BxB"` row in `Settings -> About`.
- **A2 (Ceremony Motion)**: Added a critically-damped Ceremony motion tier (`60 fps`, hard-edged shadows, no blur/glow/glass, reduce-motion twin) scoped exclusively to Opening Seal, Cards deal/gather/flip, Scan-to-Card morph, section open/close transitions, and the save stamp.
- **A3 (Replica Data Density)**: Scoped "max 3 data points" strictly to list tiles; full-size document Replicas display every field present on the real document subject to Tier 1/2 masking.
- **A4 (Specimen Fixtures)**: Permitted synthetic specimen fixtures (`SpecimenFactory`, Appendix A vectors) solely inside `src/test`, `src/androidTest`, and a `debug`-only source set (verified absent from release DEX).
- **A5 (Pre-Unlock Opening Seal)**: Permitted the data-free Opening Seal ceremony before the PIN gate (generic glyphs, zero database/user strings).
- **A6 (Debug `FLAG_SECURE` Override)**: Allowed a `debug`-only source-set override of `FLAG_SECURE` for emulator testing/recording, verified absent from release DEX.
- **A7 (Pre-Authorised Dependencies)**: Added bundled ML Kit Face Detection, bundled ML Kit Text Recognition Devanagari, one screenshot-test library, and Macrobenchmark (each documented per `§3.7`).
- **A8 (Search Index Redaction)**: Required OCR FTS indexing to strip Tier-2 patterns (`§8.9`).
- **A9 (Digital-Twin Guardrails, `§3.10`)**: Prohibited national emblems, state seals, holograms, guilloche/microprint/UV marks; enforced generic/wordmark placeholders (with optional `enterprise` licensed Marks slot) and the non-disableable `"Personal vault copy · not an official document"` footer on Replicas and exports.
- **A10 (Cards PIN Hardening & Honesty)**: Raised Cards PIN minimum to 6 digits (`CardsPinManager`, keypad, tests); require `K_cards` to combine `Argon2id(PIN)` with a non-exportable Android Keystore secret via HKDF; document honestly in `THREAT_MODEL.md` that Cards PIN only deters casual access on an unlocked phone and is not the strongest security layer.
- **A11 (Bundled Fonts)**: Replaced `Inter` with `Plus Jakarta Sans` (UI) and `JetBrains Mono` (data) in `res/font`, keeping subsetted `Noto Sans Devanagari` for Hindi only.
- **A12 (Opening Seal Timing Bounds)**: Capped first launch at `3.5 s` max, later cold starts at `0.8 s`, skippable after `400 ms`; never block unlock behind it.
- **A13 (Target SDK & Android 16)**: Raise `targetSdk >= 36` before any Play upload and test Android 16 edge-to-edge + predictive back; keep `minSdk 26`.
- **A14 (Verified BIN Data & Per-Network Lengths)**: Zero BIN rows of unknown licence (`DATA_LICENSES.md` provenance or minimal verified set marked `"limited coverage"`); per-network card lengths (Visa 13/16/19, Amex 15, Diners 14–19, others 16–19); UnionPay and unknown networks warn instead of blocking on Luhn failure.
- **A15 (Honest UI Statuses)**: Remove every fake/static status (`"verified"`, `"hash"`, `"attestation"`, `"enclave signed"`, `"ATM safe"`, `"forex"` toggles, `"re-keyed 2h ago"`); render only measured or user-entered values.
- **A16 (Private Repo & History Secret Scan)**: Keep the GitHub repo private until sale decision and scan Git history for secrets before any push.
- **A17 (6-Digit PIN & Biometric Only Login)**: Login is 6-digit PIN or biometric only (`Fast`: PIN OR biometric; `Strict`: PIN AND biometric). Remove Vault Password from login and onboarding (keep one-time legacy migration/reset). Key Slots `P/B/R` per `docs/spec/ANIMATION_BIBLE_V6.md` §5; `BIOMETRIC_STRONG` key enforces `setInvalidatedByBiometricEnrollment(true)`; on invalidation require PIN and re-enrol. Separate **6-digit** Cards PIN must differ from login PIN and derives `K_cards` with `S_hw`. Never claim BxB stores fingerprints.
- **A18 (Animation Bible Motion)**: Follow `docs/spec/ANIMATION_BIBLE_V6.md` §2 (`dampingRatio = 1f`, no overshoot, interruptible, reduce-motion fallback, zero blur/glow).
- **A19 (`Modifier.plunk`)**: Buttons/keycaps use `Modifier.plunk` (`70 ms` in, `220 ms` out, `3.dp -> 1.dp` edge, zero ripple).
- **A20 (Haptic Choreography)**: Use `VibrationEffect` primitives with fallbacks; `VIBRATE` is allowed in `verify_offline.sh`.
- **A21 (V6 Pre-Authorised Libraries)**: `graphics-shapes`, `media3`, `tink-android`, `ui-test-junit4`, `benchmark`, `roborazzi`/`paparazzi`, `core-splashscreen`. Not authorised: Lottie, Rive, any network library.
- **A22 (Frame & Startup Gates)**: Cold start to PIN `<= 1.2 s`, `p95` frame time `<= 16.6 ms`, `<= 3%` jank.
- **A23 (Proof Artifacts)**: Every phase stores screen recording, sampled frames, and goldens/stats in `docs/proof/`.
- **A24 (Native Stack & Theme)**: Stack stays Kotlin + Jetpack Compose; theme stays Archival Paper; no network features; no Flutter.
