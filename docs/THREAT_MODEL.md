# BxB (Blackbox) Threat Model

## 1. Protected Assets
1. Payment card numbers (PAN), expiry dates, CVV/CVC, card PINs.
2. Government & institutional IDs (Aadhaar, PAN, Voter EPIC, DL, Passport, Student/Employee IDs).
3. Cryptographic cold seed phrases, BIP39 passphrases, 2FA recovery codes.
4. Transit/boarding passes, private documents, PDFs, office documents, full-resolution lossless photos, and encrypted videos.
5. Vault Master Key (VMK), KDF parameters, biometric hardware keys, Keystore `S_hw`, and failed-attempt counters.

## 2. Explicit Non-Goals & Trust Boundaries
- **Compromised OS Kernel / Active Hardware Extraction while Unlocked**: Once the user unlocks the OS and physically authenticates BxB, decrypted secrets displayed on screen or briefly held in process RAM are inherently exposed to a malicious privileged kernel (`root`/`su`) or instrumentation framework.
- **6-Digit PIN Entropy Bound (A10 / A17 Honesty Note)**: A 6-digit numerical PIN (`10^6` combinations) has lower entropy than a long passphrase. BxB compensates by mixing `Argon2id(PIN, 64 MiB+, 600–900 ms)` with `S_hw` (a non-exportable Android Keystore AES-256-GCM hardware secret) and enforcing monotonic failed-attempt lockout; without that physical phone's Android Keystore hardware, an extracted database cannot be brute-forced offline. Likewise, the separate 6-digit **Cards PIN** (`K_cards`) deters casual access on an already-unlocked device and is secondary to the primary vault lock controls.
- **OS-Owned Biometrics (A17 Honesty Note)**: Neither Android nor iOS permits third-party apps to capture, inspect, or maintain separate private fingerprint templates. BxB delegates verification exclusively to Android's OS `BIOMETRIC_STRONG` `BiometricPrompt` bound via `CryptoObject` (`setInvalidatedByBiometricEnrollment(true)`).
- **Losing Credentials & Recovery Key**: Because BxB operates strictly offline with zero servers, losing both configured login credentials and the 20-character offline Emergency Recovery Code leaves encrypted data unrecoverable.

## 3. Threats & Mitigations

| Threat Vector | Mitigation in BxB | Residual Risk & User Control |
|---|---|---|
| **Network exfiltration / telemetry / malicious SDK** | `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `AD_ID` removed with `tools:node="remove"`; DataTransport services stripped; offline CI scanner `tools/verify_offline.sh` gates every release APK | Low; Google Play Billing IPC in `consumer` only runs through Play Store binder when opened, absent in `enterprise`. |
| **Physical device theft / offline flash extraction** | SQLCipher 4 + AES-256-GCM attachments in `noBackupFilesDir` (`allowBackup=false`), `VMK` sealed by Slot P (`HKDF(Argon2id(6-digit PIN) || S_hw)` [+ `bioFactorSecret` in Strict mode]) and Slot B (`BIOMETRIC_STRONG` CryptoObject) | In Fast mode, 6-digit PIN + Keystore `S_hw` defends against offline extraction; Strict mode requires both PIN and registered biometric. |
| **Brute-force / clock-rollback lockout bypass** | Escalating `LockoutStateMachine` (30s after 5 failures, 5m after 8) timed via monotonic `elapsedRealtime` + `BOOT_COUNT`; optional 10-failure self-destruct wipe | Optional 10-failure wipe defaults off to prevent accidental family/child data loss. |
| **Shoulder-surfing, screen recording & recents thumbnail leak** | `FLAG_SECURE`, opaque matte `StillPrivacyVeilOverlay` on pause, immediate lock on `ACTION_SCREEN_OFF`, Flip/Shake sensor shield, staggered hold-to-peek digits, 25s Tier 2 & 15s clipboard burn bar | External physical cameras recording screen visually cannot be prevented in software. |
| **Tapjacking / Accessibility overlay attacks** | `setHideOverlayWindows(true)` (API 31+) + `filterTouchesWhenObscured` fallback + `HIDE_OVERLAY_WINDOWS` permission | None on Android 12+; OS-enforced. |
| **Clipboard snooping / personalized keyboard learning** | `ClipDescription.EXTRA_IS_SENSITIVE = true` (API 33+), 15s countdown auto-wipe (`SecureClipboardHelper`), in-app anti-keylogger plunk keypad (`StillSecureKeypad`) with `IMPORTANT_FOR_AUTOFILL_NO` | Third-party IMEs only apply when typing non-keypad fields inside editor/recovery modals. |
| **Coercion at checkpoints** | Optional isolated 6-digit Ghost Decoy Vault PIN opened seamlessly from the same PIN keypad (`enterprise` can disable via MDM) | Coercer checking installed metadata could infer feature presence if visibly active. |
| **New biometric enrollment attack** | `BIOMETRIC_STRONG` Keystore key enforces `setInvalidatedByBiometricEnrollment(true)`; newly enrolled OS fingerprints trigger `KeyPermanentlyInvalidatedException`, forcing Slot P PIN (Fast) or Slot R Recovery Code (Strict) plus biometric re-seal | Requires user to retain their 20-char Recovery Key offline during onboarding (especially in Strict mode). |
