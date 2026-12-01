# BxB (Blackbox) Threat Model

## 1. Protected Assets
1. Payment card numbers (PAN), expiry dates, CVV/CVC, card PINs.
2. Government & institutional IDs (Aadhaar, PAN, Voter EPIC, DL, Passport, Student/Employee IDs).
3. Cryptographic cold seed phrases, BIP39 passphrases, 2FA recovery codes.
4. Transit/boarding passes, private documents, PDFs, office documents, full-resolution lossless photos, and encrypted videos.
5. Vault Master Key (VMK), KDF parameters, biometric hardware keys, and failed-attempt counters.

## 2. Explicit Non-Goals & Trust Boundaries
- **Compromised OS Kernel / Active Hardware Extraction while Unlocked**: Once the user unlocks the OS and physically authenticates both Gate 1 and Gate 2, decrypted secrets displayed on screen or briefly held in process RAM are inherently exposed to a malicious privileged kernel (`root`/`su`) or Frida memory dump.
- **User Negligence with Emergency Recovery Key / Export Passphrase**: Because BxB operates strictly offline with zero servers, losing both Gate 2 credentials and the offline Recovery Key cannot be reset remotely.

## 3. Threats & Mitigations

| Threat Vector | Mitigation in BxB | Residual Risk & User Control |
|---|---|---|
| **Network exfiltration / telemetry / malicious SDK** | `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `AD_ID` removed with `tools:node="remove"`; DataTransport services stripped; offline CI scanner `tools/verify_offline.sh` gates every release APK | Low; Google Play Billing IPC in `consumer` only runs through Play Store binder when opened, absent in `enterprise`. |
| **Physical device theft / offline flash extraction** | SQLCipher 4 + AES-256-GCM attachments in `noBackupFilesDir` (`allowBackup=false`), VMK wrapped by Argon2id (`>= 64 MiB`) composite HKDF (`MAXIMUM` mode), Keystore `BIOMETRIC_STRONG` | If device uses weak PIN/password in Standard mode without biometrics, strength depends on user passphrase entropy. |
| **Brute-force / clock-rollback lockout bypass** | Escalating `LockoutStateMachine` timed via monotonic `elapsedRealtime` + `BOOT_COUNT`; optional 10-failure self-destruct wipe | Optional 10-failure wipe defaults off to prevent accidental family/child data loss. |
| **Shoulder-surfing, screen recording & recents thumbnail leak** | `FLAG_SECURE`, opaque matte `StillPrivacyVeilOverlay` on pause, immediate lock on `ACTION_SCREEN_OFF`, Flip/Shake sensor shield, staggered hold-to-peek digits, 25s Tier 2 & Pay Mode auto-hide | External physical cameras recording screen visually cannot be prevented in software. |
| **Tapjacking / Accessibility overlay attacks** | `setHideOverlayWindows(true)` (API 31+) + `filterTouchesWhenObscured` fallback + `HIDE_OVERLAY_WINDOWS` permission | None on Android 12+; OS-enforced. |
| **Clipboard snooping / personalized keyboard learning** | `ClipDescription.EXTRA_IS_SENSITIVE = true` (API 33+), 15–20s countdown auto-wipe (`SecureClipboardHelper`), `autoCorrectEnabled = false`, `IMPORTANT_FOR_AUTOFILL_NO` on BxB password screens | Third-party IMEs bypassing standard Android hints remain a user-selected OS trust boundary. |
| **Coercion at checkpoints** | Optional isolated Ghost Decoy Vault opened transparently under a separate Gate 2 password (`enterprise` can disable via MDM) | Coercer checking installed metadata could infer feature presence if visibly active. |
| **New biometric enrollment attack** | Keystore key enforces `setInvalidatedByBiometricEnrollment(true)`; recovery path requires Vault Password (`STANDARD` recovery/factor update) or 20-char Recovery Key | Requires user to store Recovery Key offline during onboarding. |
