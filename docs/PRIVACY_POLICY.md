# BxB (Blackbox) Privacy Policy (Play Store & User Notice)

**Effective Date**: 2026-11-28  
**Publisher**: BxB Labs  
**Product**: BxB (Blackbox)

## 1. Zero Data Collection
BxB (Blackbox) does **not** collect, transmit, sell, log, or share any personal data, card details, identity documents, files, location, telemetry, usage analytics, or crash reports.

## 2. Offline-Only Execution
BxB removes the Android `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, and `AD_ID` permissions at build time.
- **No Cloud Storage**: All cards, IDs, tickets, photos, PDFs, videos, and backups reside exclusively on your device's internal storage and files you explicitly export via Android Storage Access Framework (SAF).
- **Encrypted on Your Device**: All saved secrets, attachments, and metadata are encrypted on your device using AES-256-GCM, Argon2id, and SQLCipher; only you hold the keys.
- **Zero Cloud Backups**: `android:allowBackup="false"` and backup exclusion rules prevent Android Auto Backup from copying vault files off the device.

## 3. Hardware Permissions Used Locally
- **Biometrics (`USE_BIOMETRIC`)**: Hardware fingerprint/biometric verification stays inside Android's keystore hardware (`CryptoObject`); BxB never accesses biometric templates.
- **Camera (`CAMERA`)**: Used solely when you open card OCR, ID OCR, QR scanner, or document scanner—processed offline by bundled on-device ML Kit and ZXing libraries.
- **NFC (`NFC`)**: Activated strictly while you tap a contactless EMV card inside the card editor screen.
- **Notifications (`POST_NOTIFICATIONS`)**: Optional offline renewal reminders display only generic non-identifying notices ("A saved card, policy, or document has an upcoming renewal date").

## 4. Consumer In-App Purchases
In the consumer Play Store edition, optional Pro / Support packages invoke Google Play Billing locally via the Play Store app. BxB receives only an anonymous Google Play purchase state token and never accesses external servers. Enterprise builds omit Google Play Billing entirely.
