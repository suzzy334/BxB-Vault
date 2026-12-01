# BxB Offline BIN/IIN Index Builder (`tools/bin-builder`)

Converts a commercially licensed BIN/IIN CSV or JSON table into a compact, checksummed **BXBN v1** binary range index (`app/src/main/assets/bin_index.bxbn` or signed external import pack).

## Usage

```bash
python3 tools/bin-builder/build_bin_index.py \
  --input path/to/licensed_bins.csv \
  --output core-vault/src/main/assets/bin_index.bxbn \
  --version 20261201 \
  --commercial
```

Expected CSV columns: `bin,rangeEnd,bankName,network,cardType,tier,country,helpline` (`rangeEnd`, `tier`, `country`, `helpline` optional).

See [../../DATA_LICENSES.md](../../DATA_LICENSES.md) for dataset provenance and licensing rules before commercial distribution.
