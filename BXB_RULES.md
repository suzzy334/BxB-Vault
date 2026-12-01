# BxB (Blackbox) — Engineering Rules & Architecture Standard (`BXB_RULES.md`)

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
3. **No hardcoded secrets** (keys, salts, passphrases, test card numbers that look like real bank PANs, private keys) in source, resources, or assets.
4. **No sensitive data in logs**, crash reports, notifications, clipboard (without the sensitive flag and auto-wipe), screenshots, recents thumbnails, cloud/ADB backups, widgets, or intents.
5. **Secrets live in memory only as long as needed:** use `CharArray` / `ByteArray`, zero them after use, clear on `onStop` / screen-off / lock.
6. **Do not weaken** an existing security control to make a feature easier. If a feature conflicts with security, propose a safe alternative.
7. **Do not add a dependency** without documenting: why it is needed, its licence, its APK size impact, and whether it adds permissions or network code. Prefer removing dependencies.
8. **Do not use AccessibilityService** or overlays for autofill-like features (Play policy and security risk). Use the official Android Autofill framework only.
9. **Never claim absolutes** in UI or docs (`"impossible to hack"`, `"screen recording impossible"`, `"unretrievable"`, `"uncrackable"`). State accurately what the control enforces (e.g., `"blocks screenshots and screen recording on this device via the OS secure-window flag"`).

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
- `consumer`: Includes Google Play Billing (Pro unlock + Support Tip Jar), BxB branding.
- `enterprise`: No billing, no Google Play dependencies, white-label theme/strings/icon via a single `Branding` resource layer, MDM managed config via `RestrictionsManager` (disable export, enforce auto-lock timeout).
- `BxB Core` AAR: `:core-crypto` + `:core-vault` + `:core-cards` publishable with a minimal documented public API; mark everything else `internal`.
- Replace monolithic `VaultViewModel` with focused ViewModels (`Auth`, `Home`, `ItemList`, `ItemEditor`, `PayMode`, `DocVault`, `Settings`, `Backup`) backed by use-cases and constructor injection.

## 5. STILL Archival Paper Design System Contract (`v4 Override`)

Derived from `docs/design-reference/stitch_blackbox_offline_vault_app/bxb_archival_vault/DESIGN.md` and `BXB_MASTER_SPEC.md`:
- **Theme (Light ONLY — Zero Glassmorphism)**:
  - Strictly ONE theme: **Archival Paper (Light)** (`#F4F2ED` canvas, `#EAE7DF` recessed paper, `#FFFFFF` primary surface, `#FAF9F6` raised plate, `#16171A` ink, `#5D6068` secondary ink, `#8D9099` tertiary ink, `#E2DED5` hairline border, `#CCC6B9` strong edge, `#B86B35` terracotta accent, `#3B6E52` sage airgap, `#B83A3A` crimson destructive).
  - Do NOT expose dark theme toggles, blur, glassmorphism, or neon glow.
- **Navigation & Cards-Only PIN Gate**:
  - NO bottom tab bar. NO Settings screen. NO standalone Pay Mode tab.
  - Home displays 10 Sections (`Cards`, `Identity`, `Tickets`, `Reports & Certs`, `Vehicle`, `Education & Work`, `Crypto & Keys`, `Files`, `Media`, `Secret Notes`) with top-bar `BxB`, `LOCAL ONLY` pill (airgap proof), and `Transfer` QR button (Send/Receive ONLY) + bottom-right floating extruded `+` button.
  - Entering `Cards` ALWAYS prompts for a dedicated 4-digit Cards PIN (`K_cards` subkey via Argon2id + HKDF). Quick Pay + 15s clipboard burn lives inside Card Detail.
- **Typography & Extruded Plates**: Bundled local `JetBrains Mono` (tabular numerals) + `Inter` geometric sans, custom `24dp / 1.75dp` geometric vector icons, extruded `3dp` bottom-edge plates, critically-damped `cubic-bezier(0.22, 1, 0.36, 1)` motion (`70ms`/`220ms`/`320ms`/`850ms` hold), zero bounce.
- **Minimal Copy ("3-Second Silence Rule")**: Write **BxB** (`B×B` strictly in mark), concise labels, max 3 data points per card. Never use `"unretrievable"`.

## 6. Security Architecture Standard

- **Key Hierarchy**:
  - `VMK` (Vault Master Key): 256-bit `SecureRandom`, never stored in plaintext.
  - `KEK_pw`: Argon2id(vault password, random 16+ byte salt), starting at 64 MiB / 3 iterations / p=1 and calibrated on-device to ~400–800 ms, with parameters stored in the vault header.
  - `KEK_hw`: AES-256-GCM key in Android Keystore (StrongBox preferred, TEE fallback), `setUserAuthenticationRequired(true)`, `BIOMETRIC_STRONG`, bound via `BiometricPrompt.CryptoObject` (no auth-then-use bypass).
  - **Default "Maximum" Mode**: VMK wrapped using both `KEK_pw` AND `KEK_hw`. Optional documented "Standard" Mode (`password OR biometric`) only with explicit user warning.
  - Document `setInvalidatedByBiometricEnrollment` tradeoffs and ensure password-only / encrypted backup recovery path is surfaced clearly during onboarding.
  - Gate 1 PIN (6 digits, in-app anti-keylogger keypad): salted Argon2id verifier + monotonic clock brute-force rate limiter (30s at 5 failures, 5m at 8, optional off-by-default wipe at N failures).
- **Data Protection Tiers**:
  - **Tier 0**: title, bank/issuer name, item template/type, tags, expiry month — searchable via SQLCipher FTS5 only.
  - **Tier 1**: full card/ID numbers, holder name, metadata notes — AES encrypted in SQLCipher, masked in UI until vault unlock.
  - **Tier 2**: CVV, PINs, passwords, full Aadhaar number, Bitcoin/crypto seed phrases & private keys, recovery codes — field-level AES-256-GCM via HKDF(VMK, context), fresh biometric gate required, 20–30s auto-hide, never retained in long-lived ViewModel state, copied only with `EXTRA_IS_SENSITIVE` + auto-wipe.
- **Encrypted Files, Lossless Photos, Videos & Document Scanner (`noBackupFilesDir`)**:
  - Each binary attachment (scanned front/back PNGs/PDFs, Word/PPT/eBooks, full-res photos, videos, arbitrary files) is encrypted individually with a random 256-bit `FileKey` (wrapped by VMK using HKDF context `"attachment/<id>"`).
  - Large media (videos, large PDFs/books) MUST use streaming chunked AEAD (e.g., Tink `StreamingAead` AES256_GCM_HKDF_4KB or chunked AES-256-GCM with per-chunk AAD counter) so multi-hundred-MB videos stream without OOM.
  - Store ciphertext blobs under `context.noBackupFilesDir` with UUID filenames; strip EXIF metadata unless explicitly opted out; NEVER write unencrypted copies to cache/public storage or expose via unauthenticated `FileProvider`; render temporary decrypted frames in-memory only and wipe/delete temp streams on lock/exit.
- **Runtime Hardening**:
  - `FLAG_SECURE` on main activity, dialogs, bottom sheets, and scanner/viewer overlays; `setHideOverlayWindows(true)` on Android 12+; `filterTouchesWhenObscured` on sensitive controls; lock on `ON_STOP`, screen-off broadcast, and configurable inactivity timeout (immediate, 15s, 1m, 5m).
  - Suppress IME learning & third-party autofill on in-app secret fields (`IME_FLAG_NO_PERSONALIZED_LEARNING`, `importantForAutofill=no`), except where the user explicitly enables BxB as their system `AutofillService`.
  - Release builds: R8 full mode, `Log.*` stripping, no debuggable flag, no hardcoded sample bank PANs.

## 7. Universal Item, File & Bank Detection Engine

- General model (`Item`, encrypted `Field` JSON tagged by Tier 0/1/2, `Attachment` for lossless images/PDF/Word/PPT/eBooks/video/audio/other, versioned `Template` JSON + custom user templates + tested Room migrations).
- Shipped categories/templates: Payment Cards (Credit/Debit/Prepaid/Gift), Crypto/Bitcoin Cold Vault, Banking (Bank Account, UPI), Government IDs (Aadhaar, PAN, Voter ID, Driving Licence, Passport, Ration, ABHA), Education & Work (Student/College, Employee, Access), Tickets & Travel (Flight, Train, Bus, Metro, Boarding/Event with ZXing barcode/QR & brightness boost), Certificates & Insurance/Vehicle (RC, Insurance), Secure Notes/Wi-Fi/Licences/Recovery, and Arbitrary File/Document/Media Folders.
- Pure Kotlin offline validators (Luhn, Verhoeff for Aadhaar, PAN, IFSC, EPIC, lenient DL, BIP39 mnemonic checksum preview, expiry sanity — warn, never block real-world exceptions).
- **Offline Bank Detection**: Instant network detection + 8-to-6 BIN prefix lookup (`O(log n)`, < 5 ms, off main thread) fed by `tools/bin-builder/` pipeline + `DATA_LICENSES.md` provenance + local encrypted user-correction table + signed offline dataset import. Never embed unverified/unlicensed BIN dumps or copyrighted bank logos; generate crisp matte monograms cleanly.

## 8. Process & Quality Gate Rules

1. **Plan first.** Before editing in any phase, produce: (a) what will change, (b) what will delete, (c) risks, (d) how to verify. Wait for approval before implementing.
2. **Small, reviewable steps.** One logical phase at a time; never perform a big-bang rewrite across phases.
3. **Read before writing.** Inspect actual files and Gradle outputs; quote exact paths in reports.
4. **Verify every phase** with `./gradlew clean testDebugUnitTest lintDebug assembleDebug assembleRelease`, automated offline verification (`tools/verify_offline.sh`), and exact test/size metrics.
5. **Maintain commercial deliverables** (`docs/ARCHITECTURE.md`, `docs/THREAT_MODEL.md`, `docs/CRYPTO_SPEC.md`, `docs/VAULT_FORMAT_V1.md`, `docs/SECURITY_WHITEPAPER.md`, `docs/PRIVACY_POLICY.md`, `docs/PLAY_STORE_CHECKLIST.md`, `docs/MASVS_MAPPING.md`, `THIRD_PARTY_LICENSES.md`, `DATA_LICENSES.md`, `docs/INTEGRATION_GUIDE.md`, `docs/RELEASE_PLAYBOOK.md`, `docs/PENTEST_PREP.md`, `docs/BRAND.md`).
6. **Mandatory Final Report Format after every phase**:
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
