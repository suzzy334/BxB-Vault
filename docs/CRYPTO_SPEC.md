# BxB (Blackbox) Cryptographic Specification

All secrets inside **BxB (Blackbox)** are encrypted locally on the device; only the user holds the authentication factors required to derive or unwrap keys. Nothing leaves the device over any network interface.

## 1. Primitives & Versions
- **Symmetric AEAD**: `AES/GCM/NoPadding`, 256-bit keys, 96-bit (`12` byte) `SecureRandom` IV, 128-bit authentication tag, domain-separated AAD.
- **PIN / Recovery KDF**: Argon2id (`argon2kt`), default calibrated target `64 MiB` (`65536 KiB`), `3` iterations (`t=3`), `1` lane (`p=1`), auto-calibrated on setup toward `600–900 ms` within clamped safe bounds `[32768..262144] KiB` and `[2..8]` passes (`A17`).
- **Key Derivation**: HKDF-SHA256 (`HkdfSha256`) per RFC 5869.
- **Database Engine**: SQLCipher 4 (`net.zetetic:sqlcipher-android:4.20.0`), keyed with raw 256-bit `VMK` passed via `SupportOpenHelperFactory(vmk.copyOf())`.
- **Metadata Store**: Jetpack DataStore Preferences encrypted with Google Tink `AES256_GCM` keyset stored in Android Keystore (`bxb_tink_master_key_v1`).
- **Device Hardware Secret Key (`DEVICE_HW_KEY_ALIAS`)**: Non-exportable Android Keystore AES-256-GCM key (`bxb_hw_device_secret_v1`, StrongBox when available, TEE fallback, `setUnlockedDeviceRequired(true)` on API 28+) wrapping random 256-bit `S_hw`. Does **not** invalidate on biometric enrollment changes.
- **Biometric Hardware Key (`BIOMETRIC_KEY_ALIAS`)**: Android Keystore AES-256-GCM key (`bxb_sigil_biometric_slot_v1`) enforcing `setUserAuthenticationRequired(true)`, `AUTH_BIOMETRIC_STRONG`, StrongBox when available, and `setInvalidatedByBiometricEnrollment(true)`.

## 2. A17 Key Slots Hierarchy (6-Digit PIN & Biometric Only)

```text
Fast Mode (Default — PIN OR Class 3 Biometric)
  ├── Slot P (PIN):
  │     pinSecret = Argon2id(6-digit PIN, pinSalt, 64 MiB+ calibrated)
  │     K_pin = HKDF-SHA256(ikm = pinSecret || S_hw, salt = compSalt, info = "bxb.slot.pin.v3")
  │     └─ Encrypts VMK (AAD = "bxb.slot.pin.v3")
  └── Slot B (Biometric):
        BIOMETRIC_STRONG CryptoObject encrypts VMK directly

Strict Mode (Optional — PIN AND Class 3 Biometric)
  ├── Slot B (Biometric):
  │     BIOMETRIC_STRONG CryptoObject encrypts random 256-bit bioFactorSecret
  └── Slot P (PIN):
        K_pin_strict = HKDF-SHA256(ikm = pinSecret || S_hw || bioFactorSecret, salt = compSalt, info = "bxb.slot.pin.strict.v3")
        └─ Encrypts VMK (AAD = "bxb.slot.pin.strict.v3")

Slot R (Emergency Recovery)
  └─ 20-char offline Recovery Code -> Argon2id(recCode, recSalt, params) -> wraps VMK (AAD = "bxb.slot.rec.v3")
```
Legacy `schemaVersion <= 2` password vaults migrate cleanly once by unwrapping `VMK` with the legacy password and re-sealing into `schemaVersion = 3` Slots P/B/R while wiping legacy password slot metadata.

## 3. Vault Master Key (VMK) & Cards Sub-Key Derivation (`A10` + `A17`)
- **SQLCipher Main Store**: Uses raw 256-bit `VMK` (or hardware-bound 6-digit `ghostDbKey` when opening the decoy vault).
- **Cards-Only Section Sub-Key (`K_cards`)**:
  Derived strictly upon verifying the separate **6-digit** Cards PIN (enforced distinct from the login PIN; `CardsPinManager`, Argon2id + monotonic `LockoutStateMachine`):
  `K_cards = HKDF-SHA256(ikm = VMK || Argon2id(CardsPIN, cardsPinSalt) || S_hw, info = "bxb.cards.section.pin.v2")`
  Wraps a random 256-bit `CardsSectionMasterKey` (AAD = `"bxb.cards.section.slot.v2"`). Closing Cards or backgrounding zeroizes `CardsSectionMasterKey` immediately without sealing non-Card sections.
- **Tier 2 Critical Field Envelopes**:
  `subKey = HKDF-SHA256(vmk or cardsSectionKey, info = "bxb.tier2.field.v1|<itemId>|<fieldKey>", len = 32)`
  Ciphertext is bound with AAD `"<itemId>|<fieldKey>"`, tagged `keyScope = CARDS_PIN` for Card CVV/PIN or `VMK` for non-card critical fields.
- **X25519 QR Handshake & 3-Word SAS (`TransferHandshake`)**:
  Ephemeral `X25519` pairing QR (`BxBP1:...`) derives symmetric AEAD transfer keys via HKDF-SHA256 alongside a deterministic 3-word Short Authentication String verified visually prior to Multi-QR or `.bxbvault` stream transfer.
- **Encrypted Attachment Key Wrapping**:
  `wrapKey = HKDF-SHA256(vmk, info = "bxb.attachment.wrap.v1|<uuid>", len = 32)` wraps a unique random 256-bit `FileKey` stored on the attachment row.

## 4. Chunked Stream Encryption (`BXBS1`)
Attachments (`noBackupFilesDir/vault_blobs/<uuid>.bxba`) use `BxBStreamCipher`:
- 24-byte unencrypted container header (`"BXBS1"`, version `1`, `chunkSize = 65536`, random `attachmentId16`).
- Each 64 KiB chunk `index` derives a unique nonce via `HKDF-SHA256(fileKey, salt = attachmentId16, info = "bxb.chunk|<chunkIndex>", len = 12)` and encrypts with AAD = `attachmentId16 || chunkIndex(uint32 BE)` + 16-byte GCM tag.

## 5. Lockout & Monotonic Time
`LockoutStateMachine` persists `(failedAttempts, anchorElapsedMs, lockoutDurationMs, bootCount)` in Tink-encrypted DataStore:
- Login escalating cooldowns (`A17`): **30s after 5 failures**, **5m (300s) after 8 failures**, optional wipe after 10 failures (off by default).
- Uses monotonic `SystemClock.elapsedRealtime()` combined with `Settings.Global.BOOT_COUNT` to block wall-clock rollback bypasses.

## 6. Key & Plaintext Hygiene
- Secret inputs (PINs, CVVs, seed phrases, recovery codes, VMK copies) stay inside `CharArray`/`ByteArray` and are zeroed in `finally` blocks via `SensitiveBuffer.wipe(...)`.
- On lock, background timeout, or `ACTION_SCREEN_OFF`, `VaultRepository.closeAndWipeMemory()` zeroes active keys, closes SQLCipher, and clears clipboard secrets.
