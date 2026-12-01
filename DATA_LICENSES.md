# Data Licences & Dataset Provenance (`DATA_LICENSES.md`)

## 1. Bundled Sample BIN/IIN Dataset (`TEST_SAMPLE_ONLY`)
- **Files**:
  - `app/src/main/assets/bin_lookup.csv` (SHA-256: `63289b422f17b049694d3ad109a4493312bb3b78e8459515f1748d3fdc19fb8c`, 91 normalized starter BIN rows)
  - `core-vault/src/main/assets/sample_bin_index.bxbn` (`BXBN v1`, flags = `0x01` sample-only)
- **Status**: **SAMPLE TEST DATA ONLY — DO NOT REPRESENT AS A COMPLETE COMMERCIAL BIN DIRECTORY IN RELEASE DISTRIBUTION WITHOUT REPLACEMENT.**
- Compiled via `tools/bin-builder/clean_bins.py` and `tools/bin-builder/build_bin_index.py` for offline smoke verification of the 8-to-6 waterfall BIN matcher, bank normalization, jewel-tone card face tinting, and ISO/IEC 7812 network rules.
- Commercial deployments or acquisitions **MUST** supply a verified MIT/CC0/public-domain CSV or commercially licensed issuer BIN feed through `tools/bin-builder/clean_bins.py` (or `--commercial` signed `.bxbn` pack).

## 2. Offline Passphrase & SAS Vocabularies
- **Source**: `PassphraseGenerator.kt` (`:core-cards`, 128 curated English words) and `TransferHandshake.kt` (`:core-crypto`, curated unambiguous Short Authentication String word list) authored directly for BxB; zero external scraped lists.

## 3. Card Network Prefix Rules
- Prefix ranges (Visa `4`, Mastercard `51–55` / `2221–2720`, Amex `34`/`37`, Diners `300–305`/`36`/`38`/`39`, Discover `6011`/`644–649`, RuPay `508`/`60`/`65`/`81`/`82`/`6521–6532`, JCB `3528–3589`, UnionPay `62`, Maestro standard prefixes) follow public payment network BIN allocation rules under ISO/IEC 7812.

## 4. Issuer Names, Color Mapping & Monograms
- Bank names use clean normalized labels (`SBI`, `HDFC Bank`, `ICICI Bank`, `IndusInd Bank`, `Kotak Mahindra`, `Axis Bank`, etc.) and deterministic matte jewel-tone colors + monochrome vector monograms. Zero copyrighted bank logos or scraped customer-service directories are bundled.

## 5. Offline Typography
- `JetBrains Mono` (`jetbrains_mono_*.ttf`) and `Inter` (`inter_sans_*.otf`) are bundled locally under `app/src/main/res/font/` under the **SIL Open Font License (OFL) 1.1**, ensuring zero Google Fonts network fetches.
