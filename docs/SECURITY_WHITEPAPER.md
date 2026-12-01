# BxB (Blackbox) Security Whitepaper

## Executive Summary
**BxB (Blackbox)** is an offline-first encrypted vault engineered for mobile identity, payment credentials, transit/event passes, cold crypto seeds, and full-resolution documents/media. Unlike cloud password managers or bank aggregators, BxB eliminates network attack surfaces completely: zero backend servers, zero analytics/crash SDKs, zero network permissions (`INTERNET` stripped at manifest merge time), and client-controlled hardware-backed cryptography.

## Architectural Guarantees
1. **Airgapped Merge Guarantee**: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, and `com.google.android.gms.permission.AD_ID` are stripped with `tools:node="remove"` in the application manifest and audited continuously via `tools/verify_offline.sh`.
2. **Tiered Cryptographic Envelopes**:
   - **Master Key Protection**: A random 256-bit Vault Master Key (`VMK`) secures the Room/SQLCipher database and wraps attachment file keys. In Maximum Security Mode (default), unlocking `VMK` requires *both* an Argon2id-derived passphrase key (`>= 64 MiB`) *and* an Android Keystore `BIOMETRIC_STRONG` hardware-wrapped `HwFactorSecret` combined via HKDF-SHA256.
   - **Tier 2 Isolation**: Sensitive fields (CVV, PIN, BIP39 seed phrases, passphrases, 2FA recovery codes) receive per-field subkeys (`HKDF-SHA256(VMK, "itemId|fieldKey")`) and remain ciphertext inside SQLCipher until explicit biometric reveal, decrypting strictly into zeroizable `CharArray` buffers with 25-second auto-concealment.
   - **Streamed File & Media Confidentiality**: Arbitrary documents and multi-hundred-megabyte videos use 64 KiB `BXBS1` chunked AES-256-GCM encryption inside `noBackupFilesDir/vault_blobs/` with streaming `PdfRenderer` and `MediaDataSource` playback—zero plaintext temporary files touch storage.
3. **Hardware & UI Hardening**: `FLAG_SECURE`, overlay suppression (`setHideOverlayWindows(true)` on API 31+), immediate lock on `ACTION_SCREEN_OFF`, Flip/Shake accelerometer shield, monotonic clock lockout (`elapsedRealtime` + `BOOT_COUNT`), and biometric-gated `BxBAutofillService`.
4. **Offline Emergency Recovery**: During initial vault creation, a random 20-character Recovery Code wraps `VMK` independently via Argon2id so legitimate device biometric re-enrollment (`setInvalidatedByBiometricEnrollment(true)`) never locks out the rightful owner.
5. **Enterprise & Licensable Core**: Cryptographic primitives (`:core-crypto`) and storage (`:core-vault`) build as clean AAR libraries with documented Kotlin entry points (`BxBCoreSdk`, `BxbCryptoPublicApi`), while the `enterprise` flavor removes Play Billing completely and respects `RestrictionsManager` MDM policies.
