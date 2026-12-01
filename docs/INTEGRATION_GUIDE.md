# BxB Core SDK Integration Guide (`:core-crypto` & `:core-vault`)

Commercial licensees (banks, insurers, campus/enterprise ID vendors) can embed **BxB Core** (`:core-crypto` + `:core-vault` + `:core-cards`) as standard Maven/AAR artifacts without taking any dependency on `:app` UI screens or Google Play Billing.

## 1. Publishing Local Maven / AAR Artifacts
Run from repo root:
```bash
./gradlew :core-cards:publishToMavenLocal :core-crypto:publishToMavenLocal :core-vault:publishToMavenLocal
```
Coordinates published (`group = com.bxb.core`, `version = 1.0.0`):
- `com.bxb.core:core-cards:1.0.0` (JVM JAR: `OfflineBinDetector`, Card utils, Verhoeff/PAN/BIP39 validators, EMV TLV, OCR parser, `BXBN` BIN lookup)
- `com.bxb.core:core-crypto:1.0.0` (AAR: `VaultSecurityRepository`, `CardsPinManager`, `TransferHandshake`, `KeystoreManager`, `VaultFormatV1`, `BxBStreamCipher`, `BxbCryptoPublicApi`)
- `com.bxb.core:core-vault:1.0.0` (AAR: `BxBCoreSdk`, `VaultRepository`, `VaultSection`, `EncryptedAttachmentStore`, `VaultBackupCoordinator`, `BinIndexManager`)

## 2. Quick Kotlin Usage
```kotlin
BxBCoreSdk.loadNativeSqlCipher()
val sdk = BxBCoreSdk(applicationContext)

// 1. Setup dual-factor or standard local vault
val vmk = sdk.securityRepository.setupVault(
    gate1Pin = pinChars,
    gate2Password = passwordChars,
    securityMode = AuthSecurityMode.MAXIMUM,
    biometricEncryptCipher = encryptCipher,
    recoveryCode = recoveryChars
)

// 2. Open encrypted Room + SQLCipher session
sdk.vaultRepository.openRealVault(vmk)
SensitiveBuffer.wipe(vmk)

// 3. Seal lossless document or media stream under noBackupFilesDir
sdk.vaultRepository.attachUriToItem(itemId = savedId, uri = docUri, preserveExactOriginalBytes = true)

// 4. Seal session & wipe RAM keys
sdk.vaultRepository.closeAndWipeMemory()
```

## 3. Enterprise / White-Label Customization (`enterprise` Flavor)
1. **Branding Overlay**: Replace resource strings in your white-label source set:
   - `app_name` / `enterprise_brand_label` (display brand title)
   - `enterprise_accent_hex` (hex accent color applied directly to `BxBStillTheme`)
2. **MDM Managed Policies**: Deployed via Android `RestrictionsManager` (`res/xml/enterprise_restrictions.xml`):
   - `disable_export` (bool): Blocks `.enc` & Multi-QR exports
   - `disable_ghost_vault` (bool): Disables decoy vault configuration
   - `force_auto_lock_seconds` (int): Upper bound on background lock timeout
   - `brand_name_override` (string): Dynamic MDM header label
