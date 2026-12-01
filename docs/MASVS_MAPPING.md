# OWASP MASVS v2 Compliance Mapping (L1 + L2 + Resilience)

| MASVS Control | Status | Implementation in BxB |
|---|---|---|
| **MASVS-STORAGE-1**: Sensitive data securely encrypted | Met | SQLCipher 4 database (`bxb_keep_real.db`) + Tink Keystore AEAD DataStore + `BXBS1` chunked AES-256-GCM blobs in `noBackupFilesDir`. |
| **MASVS-STORAGE-2**: No leakage via backups, logs, clipboard, keyboard cache | Met | `allowBackup="false"`, `backup_rules.xml`/`data_extraction_rules.xml` empty/exclude all, ProGuard `-assumenosideeffects` strips `Log.*`, `EXTRA_IS_SENSITIVE` + 20s wipe, `autoCorrectEnabled = false`, `importantForAutofill = NO_EXCLUDE_DESCENDANTS`. |
| **MASVS-CRYPTO-1 / 2**: Strong, standard primitives & key management | Met | Argon2id (`argon2kt`), AES-256-GCM (`NoPadding`, 96-bit `SecureRandom` IV, AAD), HKDF-SHA256, Keystore `BIOMETRIC_STRONG` + StrongBox preference, zero hardcoded secrets/salts. |
| **MASVS-AUTH-1 / 2 / 3**: Robust multi-factor local authentication & biometric binding | Met | Gate 1 Argon2id PIN + Gate 2 `MAXIMUM` Dual-Factor (`CryptoObject` biometric + Password HKDF composition), `setInvalidatedByBiometricEnrollment(true)`, per-item biometric locks, monotonic `LockoutStateMachine`. |
| **MASVS-NETWORK-1 / 2**: Secure network / zero network posture | Met | Zero network permissions (`INTERNET` removed), zero cleartext traffic, zero sockets, automated `aapt2` & merged-manifest checks in `tools/verify_offline.sh`. |
| **MASVS-PLATFORM-1 / 2 / 3**: Safe IPC, Autofill, UI/overlay & screenshot defense | Met | `FLAG_SECURE`, `setHideOverlayWindows(true)`, `StillPrivacyVeilOverlay`, biometric-gated `BxBAutofillService` (`BIND_AUTOFILL_SERVICE`), non-exported `AutofillAuthActivity`. |
| **MASVS-CODE-1 / 2 / 3 / 4**: Clean release build, stripping, tests | Met | R8 minification & resource shrinking in release, strict `tools/verify_offline.sh` hygiene gate, modular JVM unit tests across `:core-cards`, `:core-crypto`, `:core-vault`, `:feature-scan`, `:app`. |
| **MASVS-RESILIENCE-1 / 2**: Root/hook/debug posture detection | Met | `DeviceSecurityScanner` inspects `su`/`test-keys`/`Debug.isDebuggerConnected`/`/proc/self/maps` Frida strings and alerts clearly via `LOCAL ONLY` / `INTEGRITY ALERT` UI without network callout. |
