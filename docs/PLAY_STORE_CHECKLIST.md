# Google Play Store Compliance & Pre-Submission Checklist

## 1. Policy & Security Declarations
- **App Category / Utility**: Local-only personal password/card/document wallet (similar in Play policy scope to KeePass-class offline vaults).
- **Data Safety Form**:
  - Data collected: **None** (Zero data leaves device).
  - Data shared: **None**.
  - Ephemeral processing: Camera / NFC inputs remain strictly in device RAM until encrypted locally.
- **Permissions Justification**:
  - `INTERNET` / `ACCESS_NETWORK_STATE` / `AD_ID`: **Removed** via `tools:node="remove"` and verified against merged APK (`aapt2 dump permissions`).
  - `CAMERA` / `NFC` / `USE_BIOMETRIC` / `POST_NOTIFICATIONS`: Requested contextually with clear user actions; no background mic/camera/SMS/call permissions (`READ_SMS`, `CALL_PHONE` never declared; lost-card dialer uses safe `ACTION_DIAL`).
  - `BIND_AUTOFILL_SERVICE`: Standard Android Autofill Framework (`BxBAutofillService`) — zero Accessibility Service (`BIND_ACCESSIBILITY_SERVICE`) abuse.
- **Play Billing Copy (`consumer` flavor)**:
  - Uses compliant wording ("Support BxB Labs" / "Tip Jar", never "Donate") via `com.android.billingclient:billing-ktx`.
  - Define Play Console INAPP SKUs matching `BillingUiState`: `bxb_lifetime_pro`, `bxb_tip_chai`, `bxb_tip_coffee`, `bxb_tip_superfan`.
- **Store Listing Metadata**:
  - **Store Title**: `BXB Vault: Offline Storage` (26 chars, fits strictly under 30-character Play Store / App Store cap).
  - **Launcher Icon Label**: `BXB Vault`.
  - **Package ID**: Currently `com.bxb.blackbox` (`applicationId` in `app/build.gradle.kts` — update to your final studio domain such as `com.<yourcompany>.bxbvault` prior to initial Play Console creation).
  - **Trademark Check**: Search IP India Public Search under Class 9 for `"BXB"` / `"BXB Vault"` and register the B×B logo + `"BXB Vault"` wordmark together.
  - Describe encryption accurately ("Encrypted on your device; only you hold the keys" — never describe retrievable secrets as hashed or impossible for the keyholder to decrypt).

## 2. Release Artifact Checklist
- [ ] Run `./gradlew :core-cards:test :core-crypto:testDebugUnitTest :core-vault:testDebugUnitTest :feature-scan:testDebugUnitTest testConsumerDebugUnitTest testEnterpriseDebugUnitTest`
- [ ] Run `./gradlew lintConsumerDebug` (0 errors)
- [ ] Build `assembleConsumerRelease` & `bundleConsumerRelease` (when Play signing key configured)
- [ ] Run `./tools/verify_offline.sh` -> confirm exit code `0` across merged manifests and APKs
- [ ] Test Autofill + Biometric Enrollment invalidation Recovery Code flow + Backup `.enc` export/import on a physical Android device


## v4 Play Store & Offline Compliance Verification
- Merged manifests across `consumerDebug`, `consumerRelease`, `enterpriseDebug`, and `enterpriseRelease` exclude `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `AD_ID`, `READ_SMS`, `CALL_PHONE`, and `BIND_ACCESSIBILITY_SERVICE`.
- Both `consumer` (lazy Play Billing supporter SKU) and `enterprise` (billing-free `RestrictionsManager` MDM flavor) strip cloud backup (`allowBackup=false`), enforce `FLAG_SECURE`, and pass `./tools/verify_offline.sh` + `lintConsumerDebug`.
