# BxB (Blackbox) Cryptographic Specification

All secrets inside **BxB (Blackbox)** are encrypted locally on the device; only the user holds the authentication factors required to derive or unwrap keys. Nothing leaves the device over any network interface.

## 1. Primitives & Versions
- **Symmetric AEAD**: `AES/GCM/NoPadding`, 256-bit keys, 96-bit (`12` byte) `SecureRandom` IV, 128-bit authentication tag, domain-separated AAD.
- **Password / PIN KDF**: Argon2id (`argon2kt`), default calibrated target `64 MiB` (`65536 KiB`), `3` iterations (`t=3`), `1` lane (`p=1`), auto-calibrated on setup toward 400–800 ms within clamped safe bounds `[32768..262144] KiB` and `[2..8]` passes.
- **Key Derivation**: HKDF-SHA256 (`HkdfSha256`) per RFC 5869.
- **Database Engine**: SQLCipher 4 (`net.zetetic:sqlcipher-android:4.20.0`), keyed with raw 256-bit `VMK` passed via `SupportOpenHelperFactory(vmk.copyOf())`.
- **Metadata Store**: Jetpack DataStore Preferences encrypted with Google Tink `AES256_GCM` keyset stored in Android Keystore (`bxb_tink_master_key`).
- **Biometric Hardware Key**: Android Keystore AES-256-GCM key (`bxb_hw_biometric_seal_key_v1`) enforcing `setUserAuthenticationRequired(true)`, `AUTH_BIOMETRIC_STRONG`, StrongBox when available, and `setInvalidatedByBiometricEnrollment(true)`.

## 2. Two-Gate Key Hierarchy

```
Gate 1 (6-digit Opening PIN)
  └─ Verified offline against Argon2id encoded hash -> gates Gate 2 UI & lockout state machine

Gate 2 (Maximum Security Mode - Default when BIOMETRIC_STRONG ready)
  ├── Hardware Biometric CryptoObject decrypts random 256-bit HwFactorSecret
  └── Vault Password -> Argon2id(pw, gate2Salt, params) -> KEK_pw
  └─ CompositeKEK = HKDF-SHA256(ikm = KEK_pw || HwFactorSecret, salt = compositeSalt, info = "bxb.composite.max.v2")
        └─ Decrypts random 256-bit Vault Master Key (VMK) (AAD = "bxb.max.v2")

Gate 2 (Standard Mode)
  ├── Vault Password -> KEK_pw wraps VMK (AAD = "bxb.std.v2")
  └── Biometric CryptoObject wraps VMK independently

Emergency Recovery Slot
  └─ 20-char offline Recovery Code -> Argon2id -> wraps VMK (AAD = "bxb.rec.v2")
```

## 3. Vault Master Key (VMK) & Cards Sub-Key Derivation
- **SQLCipher Main Store**: Uses raw 256-bit `VMK` (or isolated `ghostDbKey` when opening the decoy vault).
- **Cards-Only Section Sub-Key (`K_cards`)**:
  Derived & unwrapped strictly upon verifying the dedicated 4-digit Cards PIN (`CardsPinManager`, Argon2id + monotonically persisted `LockoutStateMachine`), wrapping the random 256-bit `CardsSectionKey` with `HKDF-SHA256(vmk, salt = cardsPinSalt, info = "bxb.cards.keyslot.v1")` (AAD = `"bxb.cards.v1"`). Closing the Cards Room or backgrounding zeroizes `K_cards` immediately without closing IDs, Tickets, Files, or Folios.
- **Tier 2 Critical Field Envelopes**:
  `subKey = HKDF-SHA256(vmk or cardsSectionKey, info = "bxb.tier2.field.v1|<itemId>|<fieldKey>", len = 32)`
  Ciphertext is bound with AAD `"<itemId>|<fieldKey>"`, tagged `keyScope = CARDS_PIN` for Card CVV/PIN or `VMK` for non-card critical fields.
- **X25519 QR Handshake & 3-Word SAS (`TransferHandshake`)**:
  Ephemeral `X25519` pairing QR (`BxBP1:...`) derives symmetric AEAD transfer keys via HKDF-SHA256 alongside a deterministic 3-word Short Authentication String (`SAS_VOCAB`, 256 words) verified visually across phones prior to optical Multi-QR or `.bxbvault` stream transfer.
- **Encrypted Attachment Key Wrapping**:
  `wrapKey = HKDF-SHA256(vmk, info = "bxb.attachment.wrap.v1|<uuid>", len = 32)`
  Wraps a unique random 256-bit `FileKey` stored on the Room attachment row (AAD = `<uuid>`).

## 4. Chunked Stream Encryption (`BXBS1`)
Attachments (`noBackupFilesDir/vault_blobs/<uuid>.bxba`) use `BxBStreamCipher`:
- 24-byte unencrypted container header (`"BXBS1"`, version `1`, `chunkSize = 65536`, random `attachmentId16`) used as prefix.
- Each 64 KiB chunk `index` derives a unique nonce via `HKDF-SHA256(fileKey, salt = attachmentId16, info = "bxb.chunk|<chunkIndex>", len = 12)` and encrypts with AAD = `attachmentId16 || chunkIndex(uint32 BE)` + 16-byte GCM tag.
- Supports `O(1)` random-access range reads (`readRange`) for zero-disk-leak `MediaDataSource` video playback and `ProxyFileDescriptorCallback` PDF viewing.

## 5. Lockout & Monotonic Time
`LockoutStateMachine` persists `(failedAttempts, anchorElapsedMs, lockoutDurationMs, bootCount)` in Tink-encrypted DataStore:
- Escalating cooldown thresholds: 3 failures -> 30s, 5 -> 5m, 7 -> 30m, 10 -> optional vault wipe if user enabled self-destruct.
- Uses monotonic `SystemClock.elapsedRealtime()` combined with `Settings.Global.BOOT_COUNT` to prevent wall-clock rollback bypasses.

## 6. Key & Plaintext Hygiene
- Secret inputs (PINs, passwords, CVVs, PINs, seed phrases, VMK copies) are handled as `CharArray`/`ByteArray` and zeroed in `finally` blocks via `SensitiveBuffer.wipe(...)`.
- On lock, background timeout, or `ACTION_SCREEN_OFF`, `VaultRepository.closeAndWipeMemory()` zeroes active keys, closes SQLCipher, and clears clipboard secrets.
