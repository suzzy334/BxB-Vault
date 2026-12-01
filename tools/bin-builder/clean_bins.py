#!/usr/bin/env python3
"""Clean and shrink verified MIT/CC0/public-domain BIN CSV dumps into bin_lookup.csv."""

import csv
import hashlib
import sys
from pathlib import Path

BANK_MAP = [
    ("STATE BANK OF INDIA", "SBI"),
    ("SBI CARD", "SBI"),
    ("SBI", "SBI"),
    ("HDFC", "HDFC Bank"),
    ("ICICI", "ICICI Bank"),
    ("INDUSIND", "IndusInd Bank"),
    ("KOTAK", "Kotak Mahindra"),
    ("AXIS", "Axis Bank"),
    ("IDFC", "IDFC First Bank"),
    ("YES BANK", "Yes Bank"),
    ("FEDERAL", "Federal Bank"),
    ("RBL", "RBL Bank"),
    ("AU SMALL", "AU Small Finance"),
    ("BANK OF BARODA", "Bank of Baroda"),
    ("PUNJAB NATIONAL", "PNB"),
    ("CANARA", "Canara Bank"),
    ("UNION BANK", "Union Bank"),
    ("AMERICAN EXPRESS", "American Express"),
    ("STANDARD CHARTERED", "Standard Chartered"),
    ("HSBC", "HSBC"),
    ("CITI", "Citibank"),
    ("SLICE", "Slice"),
    ("ONE CARD", "OneCard"),
    ("ONECARD", "OneCard"),
    ("CHASE", "Chase"),
    ("BANK OF AMERICA", "Bank of America"),
    ("WELLS FARGO", "Wells Fargo"),
    ("CAPITAL ONE", "Capital One"),
    ("DBS", "DBS Bank"),
    ("BARCLAYS", "Barclays"),
    ("REVOLUT", "Revolut"),
    ("MONZO", "Monzo"),
]


def normalize_bank(raw: str) -> str:
    upper = raw.strip().upper()
    for needle, clean in BANK_MAP:
        if needle in upper:
            return clean
    return " ".join(word.capitalize() for word in raw.strip().split())


def build(src_path: str, dst_path: str) -> None:
    seen: dict[str, tuple[str, str, str]] = {}
    with open(src_path, newline="", encoding="utf-8", errors="ignore") as f:
        for row in csv.DictReader(f):
            raw_bin = row.get("bin") or row.get("iin") or ""
            bin_code = "".join(ch for ch in raw_bin if ch.isdigit())
            if len(bin_code) not in (6, 8):
                continue
            raw_bank = row.get("issuer") or row.get("bank_name") or row.get("bankName") or ""
            bank = normalize_bank(raw_bank)
            if not bank:
                continue
            net = (row.get("scheme") or row.get("network") or "").strip().upper()
            ctype = (row.get("type") or row.get("card_type") or row.get("cardType") or "").strip().upper()
            seen[bin_code] = (bank, net, ctype)

    out = Path(dst_path)
    out.parent.mkdir(parents=True, exist_ok=True)
    with out.open("w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        writer.writerow(["bin", "bank_name", "network", "card_type"])
        for bin_code in sorted(seen.keys()):
            writer.writerow([bin_code, *seen[bin_code]])

    sha = hashlib.sha256(out.read_bytes()).hexdigest()
    print(f"Wrote {len(seen)} clean BINs -> {out} ({out.stat().st_size / 1024:.1f} KB) | SHA-256: {sha}")


if __name__ == "__main__":
    if len(sys.argv) < 3:
        print("Usage: python3 clean_bins.py <source.csv> <output_bin_lookup.csv>")
        sys.exit(1)
    build(sys.argv[1], sys.argv[2])
