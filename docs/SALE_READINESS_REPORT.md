# BXB Vault (Blackbox) Sale, Acquisition & Release Readiness Report

## 1. Executive Summary
**BXB Vault: Offline Storage** (`app_name`: `BXB Vault`, package `com.bxb.blackbox`, v4 Minimal Luxury Ivory & CRED-Physics Edition) is a zero-network, hardware-backed offline wallet and universal document vault for Android (`minSdk 26`, `targetSdk 35`). All cryptographic secrets, payment cards, government IDs, boarding passes, medical/academic folios, vehicle papers, cold crypto seeds, files, and lossless media are sealed locally on the device — encrypted on your device; only you hold the keys.

Both consumer (`consumer`) and commercial MDM/white-label (`enterprise`) flavors pass clean builds, Android Lint, modular Maven/AAR publishing, unit tests across all modules, and offline airgap verification (`./tools/verify_offline.sh`).

---

## 2. Minimal Luxury UI, 3D Motion & Store Naming Alignment
- **Store & Brand Positioning**:
  - **Play Store / App Store Title**: `BXB Vault: Offline Storage` (26 characters — fits strictly under the 30-character cap on both stores).
  - **Home Screen Icon Label**: `BXB Vault`.
  - **Package Identifier**: Currently `com.bxb.blackbox` (`applicationId` in `app/build.gradle.kts`, documented for final studio domain selection such as `com.<studio>.bxbvault` prior to initial Play Store listing).
  - **IP Guidance**: Search IP India Public Search under Class 9 for `"BXB"` / `"BXB Vault"` and register the `B×B` mark + `"BXB Vault"` wordmark together.
- **Minimal Luxury Ivory Theme (`StillTheme.kt`)**: Gallery Ivory canvas (`#F8F6F1`), pure crisp White paper (`#FFFFFF`), Deep Charcoal ink (`#141518`), Cognac/Terracotta accent (`#B86B35`), dark NeoPOP jewel card surfaces, balanced light/semibold bundled `Inter` + tabular `JetBrains Mono` typography, and generous spacing with zero dark-mode clutter or glassmorphism.
- **CRED-Style 3D Card & Per-Category Spring Motion**:
  - **Cards (`CardsSectionScreen` & `StillPhysicalCard`)**: Stacked-to-Spread 3D perspective deck fanning, vertical drag-swipe card cycling with spring momentum, `StillMotion.cardFlipSpring()` 3D Y-axis card flip with Z-depth lift, animated bank jewel-tone crossfades on digit 6, and diagonal NeoPOP specular sheen ribbons.
  - **Cinematic Opening (`OpeningSealScreen`)**: Multi-phase concentric chronograph iris alignment + 3D spring-tilting obsidian `B×B` monolith sheen + smooth tracked wordmark reveal (skippable anytime).
  - **Remaining 9 Categories**: Staggered cascading spring entrances (`StillStaggeredEntrance`), damped pendulum lanyard swing (`EducationWorkSectionScreen`), sequential tumbler seed slot unmask (`UniversalItemDetailScreen`), Identity portrait sheen, notched ticket press rebound, folio fan tilt, embossed metal vehicle plate detent, and darkroom media contact-sheet scale snap.
  - **Overflow & Vertical-Text Prevention**: Refactored `StillSecondaryButton` (`IntrinsicSize.Max`), `StillPrimaryButton` (`expandWidth`), `StillLocalOnlyPill`, `SpecLine`, and two-row quick-action bars so sibling `Text` columns never wrap vertically on 360dp devices.

---

## 3. Clean Verification Results (Post-Final Code Edit)

### Automated Test Suites (`30 / 30` Passed, `0` Failed, `0` Skipped)
| Module & Variant | Suite | Passed | Failed / Skipped |
|---|---|---|---|
| `:core-cards` | `CoreCardsUnitTest` | 7 | 0 / 0 |
| `:core-crypto` | `CoreCryptoUnitTest` | 9 | 0 / 0 |
| `:core-vault` | `VaultEngineUnitTest` | 5 | 0 / 0 |
| `:feature-scan` | `FeatureScanUnitTest` | 1 | 0 / 0 |
| `:app` (`consumer`) | `AppLayerUnitTests` | 4 | 0 / 0 |
| `:app` (`enterprise`) | `AppLayerUnitTests` | 4 | 0 / 0 |

### Static Analysis & Airgap Compliance
- **Android Lint (`lintConsumerDebug`)**: **0** issues recorded in `app/build/reports/lint-results-consumerDebug.xml`.
- **Offline & Hygiene Audit (`./tools/verify_offline.sh`)**: **PASSED** (`exit 0`). Verified across all consumer/enterprise debug & release merged manifests and built APKs (`aapt2 dump permissions`) with zero `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `AD_ID`, `READ_SMS`, `CALL_PHONE`, or `BIND_ACCESSIBILITY_SERVICE` permissions, zero Firebase/Ad SDKs, zero billing in `enterprise` APKs, zero prohibited accuracy wording, and zero personal machine paths.

### Release APKs & Commercial SDK Artifacts
| Artifact | Variant / Format | Measured Size | Output Location |
|---|---|---|---|
| Consumer APK (`arm64-v8a`) | R8 Release Unsigned | 19 MB | `app/build/outputs/apk/consumer/release/app-consumer-arm64-v8a-release-unsigned.apk` |
| Consumer APK (`armeabi-v7a`) | R8 Release Unsigned | 13 MB | `app/build/outputs/apk/consumer/release/app-consumer-armeabi-v7a-release-unsigned.apk` |
| Consumer APK (`universal`) | R8 Release Unsigned | 53 MB | `app/build/outputs/apk/consumer/release/app-consumer-universal-release-unsigned.apk` |
| Enterprise APK (`arm64-v8a`) | R8 Release Unsigned | 19 MB | `app/build/outputs/apk/enterprise/release/app-enterprise-arm64-v8a-release-unsigned.apk` |
| Enterprise APK (`universal`) | R8 Release Unsigned | 53 MB | `app/build/outputs/apk/enterprise/release/app-enterprise-universal-release-unsigned.apk` |
| `:core-cards` SDK | JVM JAR (`1.0.0`) | 91 KB | `core-cards/build/libs/core-cards.jar` (published to Maven Local) |
| `:core-crypto` SDK | Android AAR (`1.0.0`) | 211 KB | `core-crypto/build/outputs/aar/core-crypto-release.aar` (published to Maven Local) |
| `:core-vault` SDK | Android AAR (`1.0.0`) | 341 KB | `core-vault/build/outputs/aar/core-vault-release.aar` (published to Maven Local) |

---

## 4. Distribution & Sideloading Notes
- **Installing on Additional Phones**: Android Studio debug deployments extract split APKs specific to the connected USB device, which appear as invalid packages if shared directly via messaging apps. To distribute to additional devices or submit to Google Play, generate a **signed** APK/AAB in Android Studio (`Build -> Generate Signed App Bundle / APK`) using `app-consumer-universal` (universal compatibility) or `arm64-v8a` (modern devices).
- **White-Label / M&A Readiness**: All cryptographic primitives (`:core-crypto`), BIN/validator engines (`:core-cards`), and Room + SQLCipher + `BXBS1` storage (`:core-vault`) compile cleanly as standalone libraries decoupled from Play Billing (`enterprise` flavor uses `RestrictionsManager` MDM policy overlays).
