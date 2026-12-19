#!/usr/bin/env python3
"""Fetch the pinned Lichess openings dataset into `catalogs/lichess-openings/`.

The generator (`scripts/build_openings_db.py`) never touches the network: it reads the
vendored TSV files and checks them against the manifest this script writes, so a build is
reproducible offline and any change to the inputs is detectable.

Usage:
    python3 scripts/fetch_openings_dataset.py                # vendor the pinned revision
    python3 scripts/fetch_openings_dataset.py --verify       # check the vendored files only
    python3 scripts/fetch_openings_dataset.py --revision SHA # vendor a different revision

The manifest (`SOURCE.json`) records the repository, the full revision, the licence and the
SHA-256 of every file. It is the only place a revision is allowed to change: the generator
reads the revision from it and stamps that revision into the database.
"""

from __future__ import annotations

import argparse
import datetime
import hashlib
import json
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VENDOR_DIR = ROOT / "catalogs" / "lichess-openings"
SOURCE_JSON = "SOURCE.json"

REPOSITORY = "lichess-org/chess-openings"
PINNED_REVISION = "48a8c0e733facfdc9a3723fe882e51ec28014074"
FILES = ("a.tsv", "b.tsv", "c.tsv", "d.tsv", "e.tsv")
LICENCE = "CC0-1.0"
LICENCE_URL = "https://raw.githubusercontent.com/lichess-org/chess-openings/{revision}/COPYING.txt"
RAW_URL = "https://raw.githubusercontent.com/{repository}/{revision}/{name}"
USER_AGENT = "lokeachess-openings-pipeline/1"


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def download(url: str) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def manifest_path(revision: str) -> Path:
    return VENDOR_DIR / revision / SOURCE_JSON


def read_manifest(revision: str) -> dict:
    path = manifest_path(revision)
    if not path.is_file():
        raise SystemExit(f"No manifest at {path}. Run this script without --verify first.")
    return json.loads(path.read_text(encoding="utf-8"))


def verify(revision: str) -> int:
    manifest = read_manifest(revision)
    directory = VENDOR_DIR / revision
    problems = 0
    if manifest.get("revision") != revision:
        print(f"manifest revision {manifest.get('revision')!r} != {revision!r}")
        problems += 1
    for name in FILES:
        path = directory / name
        if not path.is_file():
            print(f"missing {path}")
            problems += 1
            continue
        actual = sha256(path.read_bytes())
        expected = manifest.get("files", {}).get(name, {}).get("sha256")
        if actual != expected:
            print(f"{name}: sha256 {actual} does not match manifest {expected}")
            problems += 1
    licence = directory / "LICENSE-CC0-1.0.txt"
    if not licence.is_file():
        print(f"missing {licence}")
        problems += 1
    if problems:
        print(f"{problems} problem(s) in {directory}")
        return 1
    print(f"{directory}: {len(FILES)} files verified against {SOURCE_JSON}")
    return 0


def vendor(revision: str) -> int:
    if len(revision) != 40 or any(c not in "0123456789abcdef" for c in revision):
        raise SystemExit(f"--revision must be a full 40-character commit SHA, got {revision!r}")
    directory = VENDOR_DIR / revision
    directory.mkdir(parents=True, exist_ok=True)

    files: dict[str, dict[str, object]] = {}
    for name in FILES:
        url = RAW_URL.format(repository=REPOSITORY, revision=revision, name=name)
        data = download(url)
        (directory / name).write_bytes(data)
        files[name] = {"sha256": sha256(data), "bytes": len(data), "url": url}
        print(f"{name}: {len(data)} B {files[name]['sha256']}")

    licence = download(LICENCE_URL.format(revision=revision))
    (directory / "LICENSE-CC0-1.0.txt").write_bytes(licence)

    manifest = {
        "repository": f"https://github.com/{REPOSITORY}",
        "revision": revision,
        "licence": LICENCE,
        "licence_file": "LICENSE-CC0-1.0.txt",
        "retrieved": datetime.date.today().isoformat(),
        "files": files,
        "notes": (
            "Vendored verbatim from the pinned revision. The five TSVs are the "
            "eco/name/pgn sources; uci and epd are derived by scripts/build_openings_db.py "
            "with python-chess, exactly as upstream's bin/gen.py does."
        ),
    }
    manifest_path(revision).write_text(
        json.dumps(manifest, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(f"wrote {manifest_path(revision)}")
    return verify(revision)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--revision", default=PINNED_REVISION, help="full 40-character commit SHA")
    parser.add_argument("--verify", action="store_true", help="verify the vendored files, no download")
    args = parser.parse_args(argv)
    return verify(args.revision) if args.verify else vendor(args.revision)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
