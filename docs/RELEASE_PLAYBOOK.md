# BxB (Blackbox) Release & Verification Playbook

## 1. Pre-Release Automated Verification
Run all module tests, lint checks, both product flavors (`consumer` and `enterprise`), AAR publications, and the airgap audit script:

```bash
./gradlew clean \
  :core-cards:test \
  :core-crypto:testDebugUnitTest \
  :core-vault:testDebugUnitTest \
  :feature-scan:testDebugUnitTest \
  testConsumerDebugUnitTest \
  testEnterpriseDebugUnitTest \
  lintConsumerDebug \
  assembleConsumerDebug \
  assembleEnterpriseDebug \
  assembleConsumerRelease \
  assembleEnterpriseRelease \
  :core-cards:publishToMavenLocal \
  :core-crypto:publishToMavenLocal \
  :core-vault:publishToMavenLocal && ./tools/verify_offline.sh
```

## 2. ABI Splits & Output Artifacts
- **Per-ABI Release APKs** (compact installables in `app/build/outputs/apk/<flavor>/release/`):
  - `arm64-v8a` (modern Android phones)
  - `armeabi-v7a` (32-bit legacy phones)
  - `x86_64` (Android Studio x86_64 emulator)
  - `universal` (multi-ABI single APK)
- **Baseline Profile**: Shipped in `app/src/main/baseline-prof.txt` alongside `androidx.profileinstaller` for improved cold-start frame times across Gate 1 PIN and Keystore/Room init paths.

## 3. Commercial BIN Dataset Build & ECDSA Signing
See [tools/bin-builder/README.md](../tools/bin-builder/README.md) for generating an `O(log n)` signed `.bxbn` pack from a licensed commercial CSV and signing it with an ECDSA P-256 key verified by `SignedBinDatasetVerifier`.
