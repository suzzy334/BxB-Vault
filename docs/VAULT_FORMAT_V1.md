# BxB Vault Format v1 Specification (`BxBV1`)

`BxB Vault Format v1` (`com.bxb.core.crypto.VaultFormatV1`) defines the portable, self-contained, password-encrypted container format used by `.bxbvault` / `.enc` archives and offline optical Multi-QR transfers (`BxBV1Q:`), optionally preceded by an X25519 QR pairing handshake (`BxBP1:`) with 3-word SAS visual verification.

## 1. Binary Header Layout (46 Bytes, Authenticated via AES-GCM AAD)

| Offset | Size | Field | Value / Encoding |
|---|---|---|---|
| `0..4` | 5 bytes | Magic | ASCII `"BxBV1"` (`0x42 0x78 0x42 0x56 0x31`) |
| `5` | 1 byte | Version / Flags | `0x01` |
| `6..9` | 4 bytes | `mCostKib` | Argon2id memory parameter (uint32 big-endian, clamped `32768..262144`) |
| `10..13` | 4 bytes | `tCost` | Argon2id iterations (uint32 big-endian, clamped `2..8`) |
| `14..17` | 4 bytes | `pCost` | Argon2id parallelism (uint32 big-endian, clamped `1..4`) |
| `18..33` | 16 bytes | `salt` | Random Argon2id salt |
| `34..45` | 12 bytes | `iv` | Random AES-GCM 96-bit nonce |
| `46..N` | variable | `ciphertext \|\| tag` | AES-256-GCM ciphertext followed by 16-byte authentication tag |

The entire `[0..45]` 46-byte header is passed as **Additional Authenticated Data (AAD)** to AES-256-GCM, preventing silent downgrades of KDF cost parameters or version/salt tampering.

## 2. Inner Plaintext Payload (`PortableBackupBundle` JSON, v2)
- `formatVersion`: `2`
- `exportedAtEpochMs`: Epoch millisecond timestamp
- `items`: Array of `PortableBackupItem` (template ID/version, category, `subsection`, `ocrText`, Tier 0/1/2 decrypted plaintext maps, and optional Base64 `PortableAttachment` bytes up to `32 MiB` per attachment)
- `customTemplates`: User-defined `ItemTemplate` definitions
- `binOverrides`: User-taught BIN bank overrides

## 3. Text Armor & Optical Multi-QR Chunk Framing
- **Text Armor**: `"BxBV1:" + Base64(binaryContainer)`
- **Multi-QR Frame Format** (up to `24` QR frames, `~900` chars/chunk, attachments excluded):
  `BxBV1Q:<1-based-index>/<total>:<crc32_hex_8>:<armored_slice>`
- Receiver (`MultiQrTransferAssembler`) validates per-frame CRC32 integrity in any scan order before reassembling the armored `BxBV1:` blob and decrypting via Argon2id passphrase.
