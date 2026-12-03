# Third-Party Licenses & Commercial Packaging Notes

This document lists open-source and Google ecosystem dependencies declared in `gradle/libs.versions.toml` and their compatibility across consumer and commercial licensing modes.

| Dependency | Version | License | Modules Using It | Commercial / Distribution Notes |
|---|---|---|---|---|
| AndroidX Core / AppCompat / Lifecycle / Activity / Biometric / ExifInterface / ProfileInstaller | `1.16.0` / `1.8.0` / `2.10.0` / `1.12.4` / `1.1.0` / `1.4.2` / `1.4.0` | Apache-2.0 | `:core-crypto`, `:core-vault`, `:feature-scan`, `:app` | Permissive; full attribution notice in APK `META-INF`. |
| Jetpack Compose BOM (`ui`, `ui-graphics`, `material3`) | `2026.11.01` | Apache-2.0 | `:feature-scan`, `:app` | Permissive. `material-icons-extended` removed to shrink APK size. |
| AndroidX Room (`room-runtime`, `room-ktx`, `room-compiler`) | `2.8.5` | Apache-2.0 | `:core-vault` | Permissive. |
| AndroidX CameraX (`core`, `camera2`, `lifecycle`, `view`) | `1.7.0` | Apache-2.0 | `:feature-scan` | Permissive. |
| AndroidX DataStore (`datastore-preferences`) & WorkManager (`work-runtime-ktx`) | `1.3.0` / `2.12.0` | Apache-2.0 | `:core-crypto`, `:core-vault` | Permissive. |
| SQLCipher for Android (`net.zetetic:sqlcipher-android`) | `4.20.0` | BSD-style + OpenSSL terms (Zetetic) | `:core-vault` | Retain Zetetic copyright & BSD notice inside app/SDK docs and binary redistributions. |
| Google Tink (`com.google.crypto.tink:tink-android`) | `1.24.0` | Apache-2.0 | `:core-crypto` | Permissive. |
| Argon2kt (`com.lambdapioneer.argon2kt:argon2kt`) | `1.6.0` | Apache-2.0 (Kotlin wrapper) + CC0 / Apache-2.0 PHC Argon2 | `:core-crypto` | Permissive. |
| ZXing Core (`com.google.zxing:core`) | `3.5.4` | Apache-2.0 | `:feature-scan` | Permissive. |
| Kotlinx Serialization JSON (`org.jetbrains.kotlinx:kotlinx-serialization-json`) | `1.13.0` | Apache-2.0 | `:core-cards`, `:core-crypto`, `:core-vault`, `:app` | Permissive. |
| ML Kit Bundled Text Recognition (`com.google.mlkit:text-recognition`) | `16.0.1` | Google APIs Terms of Service | `:feature-scan` | Isolated inside `:feature-scan` (optional OCR module). Bundled offline Latin model; review Google APIs ToS for non-Play Store enterprise distribution or omit `:feature-scan` when licensing headless `:core-vault`. |
| Google Play Billing KTX (`com.android.billingclient:billing-ktx`) | `9.1.0` | Google Play Billing Library Terms | `:app` (`consumer` ONLY) | Excluded from `:core-*` and `enterprise` flavor entirely. Only used for Play Store distribution. |
| JUnit 4 / Kotlinx Coroutines Test (`junit`, `kotlinx-coroutines-test`) | `4.13.2` / `1.10.2` | EPL-1.0 / Apache-2.0 | Test targets only | Not shipped in release APKs. |
| AndroidX Test (`androidx.test.ext:junit`, `runner`, `core`) & Compose UI Test (`ui-test-junit4`, `ui-test-manifest`) | `1.1.5` / `1.5.2` / `1.5.0` / BOM `2026.11.01` | Apache-2.0 | Test & debug test harness only (`A21`) | Instrumentation & Compose clock tests only; zero permissions, zero network code, excluded from release APKs. |
| JetBrains Mono & Inter Typefaces | Bundled (`res/font/*.ttf`, `*.otf`) | SIL Open Font License 1.1 | `:app` | Permissive offline bundling with zero Google Fonts network calls. |
