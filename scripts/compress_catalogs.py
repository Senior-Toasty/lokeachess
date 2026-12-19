#!/usr/bin/env python3
"""Compress the shipped SQLite catalogs for the APK.

The puzzle catalog is 13.6 MB of SQLite. The APK's own deflate only reaches 6.0 MB because
deflate cannot see far enough back into the file; xz with a 4 MiB dictionary reaches 3.0 MB
with the same bytes, so the assets ship as `assets/data/<name>.db.xz` and
`ReadOnlyAssetDatabaseOpener` decompresses them once on first open.

The uncompressed databases stay in `catalogs/` as the source of truth; they are no longer
inside the packaged asset directory.

Usage: python3 scripts/compress_catalogs.py [--check]
"""

from __future__ import annotations

import argparse
import hashlib
import lzma
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCE_DIR = ROOT / "catalogs"
OUT_DIR = ROOT / "assets" / "data"
CATALOGS = ("puzzles.db", "chess_openings.db")
# 4 MiB keeps the decoder's allocation small while costing 6 KB against a 64 MiB dictionary.
DICT_SIZE = 4 * 1024 * 1024


def compress(source: Path) -> bytes:
    filters = [{"id": lzma.FILTER_LZMA2, "preset": 9, "dict_size": DICT_SIZE}]
    return lzma.compress(source.read_bytes(), format=lzma.FORMAT_XZ, filters=filters)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify the checked-in .xz files decompress to the sources",
    )
    args = parser.parse_args()

    problems = 0
    for name in CATALOGS:
        source = SOURCE_DIR / name
        target = OUT_DIR / f"{name}.xz"
        if not source.is_file():
            print(f"missing source {source.relative_to(ROOT)}")
            return 1
        source_bytes = source.read_bytes()
        data = compress(source)
        digest = hashlib.sha256(data).hexdigest()[:16]
        if args.check:
            existing = target.read_bytes() if target.is_file() else b""
            try:
                content = lzma.decompress(existing) if existing else b""
            except lzma.LZMAError:
                content = b""
            # Compare content, not bytes: liblzma output differs between versions while
            # still decoding to the same database.
            status = "ok" if content == source_bytes else "MISMATCH"
            if content != source_bytes:
                problems += 1
            print(
                f"{target.relative_to(ROOT)}: {status} "
                f"({len(existing)} B, {len(source_bytes)} B decompressed, sha256 {digest})"
            )
        else:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
            print(
                f"{target.relative_to(ROOT)}: {len(data)} B "
                f"from {source.stat().st_size} B, sha256 {digest}"
            )
    return 0 if problems == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
