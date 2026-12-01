# Data Licences & Dataset Provenance (`DATA_LICENSES.md`)

## 1. Bundled Sample BIN/IIN Dataset (`TEST_SAMPLE_ONLY`)
- **Files**:
  - `app/src/main/assets/bin_lookup.csv` (91 normalized starter BIN rows, SHA-256 `63289b422f17b049694d3ad109a4493312bb3b78e8459515f1748d3fdc19fb8c`)
  - `core-vault/src/main/assets/sample_bin_index.bxbn` (`BXBN v1`, flags = `0x01` sample-only)
- **Build Pipeline**:
  - `python3 tools/bin-builder/clean_bins.py <licensed_source.csv> app/src/main/assets/bin_lookup.csv`
  - `python3 tools/bin-builder/build_bin_index.py --input <licensed_source.csv> --output core-vault/src/main/assets/bin_index.bxbn --commercial`
- **Status**: Bundled rows are a starter sample dataset for offline verification of the 8-to-6 waterfall BIN engine, bank jewel-tone tinting, and encrypted user-override learning. Commercial distribution requires importing a licensed or verified MIT/CC0/public-domain feed via the pipeline above.

## 2. Offline Passphrase & Transfer SAS Vocabularies
- Authored directly for BxB inside `:core-cards` (`PassphraseGenerator.kt`) and `:core-crypto` (`TransferHandshake.kt`); zero external scraped wordlists.

## 3. Card Network Prefix Rules
- Public ISO/IEC 7812 issuer identification prefix rules for Visa, Mastercard, RuPay, American Express, Diners Club, Discover, JCB, UnionPay, and Maestro.

## 4. Bundled Typography
- Local `.ttf`/`.otf` resources in `app/src/main/res/font/` (`JetBrains Mono` & `Inter`) licensed under **SIL OFL 1.1**, zero runtime network calls.
