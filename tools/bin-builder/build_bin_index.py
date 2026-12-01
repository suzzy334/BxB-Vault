#!/usr/bin/env python3
"""
Builds a compact, checksummed BXBN v1 binary BIN/IIN range index from a licensed CSV or JSON dataset.

Format matches com.bxb.core.cards.BxbnBinaryIndex:
  Header (24 bytes):
    "BXBN" | version(1) | flags(1: 1=sample, 2=commercial) | reserved(2) |
    datasetVersion(int32 BE) | entryCount(int32 BE) | stringPoolOffset(int32 BE) | crc32(int32 BE)
  Entries (24 bytes each, 8-digit entries sorted ascending followed by 6-digit entries sorted ascending)
  String pool: UTF-8 lines "bankName\tcountry\ttier\thelpline\n"
"""
import argparse
import csv
import json
import struct
import zlib
from pathlib import Path

NETWORK_ORDINALS = {
    "VISA": 0,
    "MASTERCARD": 1,
    "RUPAY": 2,
    "AMEX": 3,
    "DINERS": 4,
    "DISCOVER": 5,
    "UNIONPAY": 6,
    "JCB": 7,
    "MAESTRO": 8,
    "UNKNOWN": 9,
}

CATEGORY_ORDINALS = {
    "CREDIT": 0,
    "DEBIT": 1,
    "PREPAID": 2,
    "FOREX": 2,
}


def load_rows(path: Path):
    if path.suffix.lower() == ".json":
        return json.loads(path.read_text(encoding="utf-8"))
    with path.open("r", encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def build_bxbn(rows, dataset_version: int, sample_only: bool) -> bytes:
    records_8 = []
    records_6 = []

    for row in rows:
        start_digits = "".join(ch for ch in str(row.get("bin", "")) if ch.isdigit())
        end_raw = str(row.get("rangeEnd") or start_digits)
        end_digits = "".join(ch for ch in end_raw if ch.isdigit())
        if len(start_digits) < 6:
            continue

        pref_len = 8 if len(start_digits) >= 8 else 6
        start_norm = int(start_digits[:pref_len].ljust(8, "0"))
        end_norm = int((end_digits or start_digits)[:pref_len].ljust(8, "9"))

        net_ord = NETWORK_ORDINALS.get(str(row.get("network", "")).upper(), 9)
        cat_ord = CATEGORY_ORDINALS.get(str(row.get("cardType", "")).upper(), 255)
        bank = str(row.get("bankName", "")).replace("\t", " ").replace("\n", " ")
        country = str(row.get("country", "")).replace("\t", " ").replace("\n", " ")
        tier = str(row.get("tier", "")).replace("\t", " ").replace("\n", " ")
        helpline = str(row.get("helpline", "")).replace("\t", " ").replace("\n", " ")

        rec = (min(start_norm, end_norm), max(start_norm, end_norm), pref_len, net_ord, cat_ord, bank, country, tier, helpline)
        if pref_len == 8:
            records_8.append(rec)
        else:
            records_6.append(rec)

    records_8.sort(key=lambda r: r[0])
    records_6.sort(key=lambda r: r[0])
    all_records = records_8 + records_6

    pool = bytearray()
    offsets = []
    for rec in all_records:
        offsets.append(len(pool))
        line = f"{rec[5]}\t{rec[6]}\t{rec[7]}\t{rec[8]}\n".encode("utf-8")
        pool.extend(line)

    header_len = 24
    entry_size = 24
    entry_count = len(all_records)
    string_pool_offset = header_len + entry_count * entry_size

    body = bytearray()
    for idx, rec in enumerate(all_records):
        body.extend(struct.pack(">qqIBBBx", rec[0], rec[1], offsets[idx], rec[2], rec[3], rec[4]))
    body.extend(pool)

    crc = zlib.crc32(body) & 0xFFFFFFFF
    flags = 0x01 if sample_only else 0x02
    header = struct.pack(">4sBBHIIII", b"BXBN", 1, flags, 0, dataset_version, entry_count, string_pool_offset, crc)
    return header + body


def main():
    parser = argparse.ArgumentParser(description="Compile licensed CSV/JSON BIN dataset to BXBN v1 binary index.")
    parser.add_argument("--input", required=True, type=Path, help="Input CSV or JSON dataset")
    parser.add_argument("--output", required=True, type=Path, help="Output .bxbn file")
    parser.add_argument("--version", type=int, default=20261128, help="Integer datasetVersion")
    parser.add_argument("--commercial", action="store_true", help="Mark header flag as commercial licensed")
    args = parser.parse_args()

    rows = load_rows(args.input)
    blob = build_bxbn(rows, args.version, sample_only=not args.commercial)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(blob)
    print(f"Wrote {args.output} ({len(blob)} bytes, {len(rows)} input rows, sample_only={not args.commercial})")


if __name__ == "__main__":
    main()
