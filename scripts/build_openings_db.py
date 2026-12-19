#!/usr/bin/env python3
"""Build `catalogs/chess_openings.db` from the vendored Lichess openings dataset.

Inputs are the five pinned TSV files under `catalogs/lichess-openings/<revision>/`
(see `scripts/fetch_openings_dataset.py`) and their `SOURCE.json` manifest. Nothing here
touches the network, so the same inputs produce the same database anywhere.

What is stored per line:

    eco, family, variation, name, pgn, uci, epd, plies, pos_key, parent_key, search_key

`uci` and `epd` are derived with python-chess exactly as upstream's `bin/gen.py` does, so a
row can be traced back to the dataset. `pos_key`/`parent_key` are SHA-256 truncated to 128
bits over `placement side_to_move castling` — the en passant square is deliberately excluded
(see `docs/OPENINGS_DATA_PIPELINE.md`); `search_key` is a folded, ASCII-only search form.

Every row is validated before it is written. A row that does not parse, whose SAN is not
canonical, whose ECO is malformed, or whose name breaks the dataset's conventions aborts the
build with the offending lines listed; nothing is dropped silently.

Usage:
    python3 scripts/build_openings_db.py                 # build catalogs/chess_openings.db
    python3 scripts/build_openings_db.py --check         # verify the committed files
    python3 scripts/build_openings_db.py --report        # validate and print, write nothing
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import re
import sqlite3
import sys
import tempfile
import unicodedata
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VENDOR_DIR = ROOT / "catalogs" / "lichess-openings"
DEFAULT_OUTPUT = ROOT / "catalogs" / "chess_openings.db"
DEFAULT_ASSET = ROOT / "assets" / "data" / "chess_openings.db.xz"

GENERATOR_VERSION = "1"
SCHEMA_VERSION = 2
PINNED_PYTHON_CHESS = "1.11.2"
POSITION_KEY_ALGORITHM = "sha256-128"
POSITION_KEY_FIELDS = "placement side_to_move castling"
EN_PASSANT_POLICY = "excluded"
APPLICATION_ID = 0x4C4B4F50  # "LKOP", written to the SQLite header

FILES = ("a.tsv", "b.tsv", "c.tsv", "d.tsv", "e.tsv")
HEADER = ["eco", "name", "pgn"]
ECO_PATTERN = re.compile(r"^[A-E]\d\d$")
UCI_PATTERN = re.compile(r"^[a-h][1-8][a-h][1-8][qrbn]?$")

# Letters that do not decompose under NFD, folded explicitly so the key is ASCII.
FOLD = {
    "ø": "o",
    "æ": "ae",
    "œ": "oe",
    "ß": "ss",
    "đ": "d",
    "ð": "d",
    "þ": "th",
    "ł": "l",
    "ı": "i",
    "ħ": "h",
    "ŋ": "n",
    "ŧ": "t",
}

# The dataset is a tree of distinct positions with exactly one exception: these two lines
# reach the same placement with the same castling rights and side to move, and differ only by
# the en passant square that one of them creates. Dropping en passant from the key merges
# them, so the pair is allowlisted here instead of being hidden.
ALLOWED_POSITION_KEY_DUPLICATES = [
    frozenset(
        {
            "Van Geet Opening: Nowokunski Gambit",
            "King's Gambit Accepted: Mason-Keres Gambit",
        }
    ),
]

SCHEMA_SQL = """
CREATE TABLE meta (
    key   TEXT PRIMARY KEY NOT NULL,
    value TEXT NOT NULL
);
CREATE TABLE openings (
    id         INTEGER PRIMARY KEY,
    eco        TEXT NOT NULL,
    eco_volume TEXT NOT NULL,
    family     TEXT NOT NULL,
    variation  TEXT,
    name       TEXT NOT NULL,
    pgn        TEXT NOT NULL,
    uci        TEXT NOT NULL,
    epd        TEXT NOT NULL,
    plies      INTEGER NOT NULL,
    pos_key    BLOB NOT NULL,
    parent_key BLOB NOT NULL,
    search_key TEXT NOT NULL
);
CREATE INDEX idx_openings_pos    ON openings (pos_key);
CREATE INDEX idx_openings_parent ON openings (parent_key);
CREATE INDEX idx_openings_eco    ON openings (eco, name);
"""
# Only indexes something reads are created. Measured costs in compressed asset: `name` 28 KiB,
# `search_key` 30 KiB. Names are searched with a leading-wildcard LIKE, which no index can
# serve, and 3,865 rows scan in 0.4 ms, so both are left for the commit that adds a query they
# would actually speed up.


@dataclass(frozen=True)
class Record:
    eco: str
    eco_volume: str
    family: str
    variation: str | None
    name: str
    pgn: str
    uci: str
    epd: str
    plies: int
    pos_key: bytes
    parent_key: bytes
    search_key: str


class Problems:
    """Collects validation failures so one build reports all of them at once."""

    def __init__(self) -> None:
        self.items: list[str] = []

    def add(self, where: str, message: str) -> None:
        self.items.append(f"{where}: {message}")

    def __bool__(self) -> bool:
        return bool(self.items)


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def position_key(epd: str) -> bytes:
    """128-bit key over placement, side to move and castling rights.

    The en passant field and the move counters are dropped: they describe how a position was
    reached, not which position it is.
    """
    fields = epd.split()
    if len(fields) < 3:
        raise ValueError(f"not a position description: {epd!r}")
    return hashlib.sha256(" ".join(fields[:3]).encode("ascii")).digest()[:16]


def fold_search(name: str) -> str:
    """Lower-case, diacritics folded, punctuation collapsed to single spaces, ASCII only."""
    decomposed = unicodedata.normalize("NFD", name)
    stripped = "".join(ch for ch in decomposed if not unicodedata.combining(ch))
    folded = "".join(FOLD.get(ch, ch) for ch in stripped)
    collapsed = "".join(ch if ch.isalnum() else " " for ch in folded.lower())
    return " ".join(collapsed.split())


def split_name(name: str) -> tuple[str, str | None]:
    if ":" not in name:
        return name, None
    family, variation = name.split(":", 1)
    return family.strip(), variation.strip() or None


def load_manifest(source_dir: Path) -> dict:
    path = source_dir / "SOURCE.json"
    if not path.is_file():
        raise SystemExit(f"missing {path}; run scripts/fetch_openings_dataset.py first")
    return json.loads(path.read_text(encoding="utf-8"))


def verify_sources(source_dir: Path, manifest: dict, problems: Problems) -> None:
    for name in FILES:
        path = source_dir / name
        if not path.is_file():
            problems.add(name, "file is missing")
            continue
        expected = manifest.get("files", {}).get(name, {}).get("sha256")
        actual = sha256(path.read_bytes())
        if expected != actual:
            problems.add(name, f"sha256 {actual} does not match the manifest ({expected})")


def replay(pgn: str) -> tuple[list[str], str, str]:
    """Replay a PGN line and return (uci moves, final EPD, EPD of the position before the last move)."""
    import chess
    import chess.pgn

    game = chess.pgn.read_game(io.StringIO(pgn))
    if game is None:
        raise ValueError("empty pgn")
    board = game.board()
    moves: list[str] = []
    parent_epd = board.epd()
    for move in game.mainline_moves():
        if move is None:
            raise ValueError("null move in pgn")
        parent_epd = board.epd()
        board.push(move)
        moves.append(move.uci())
    if not moves:
        raise ValueError("pgn has no moves")
    canonical = chess.Board().variation_san(game.mainline_moves())
    if canonical != pgn:
        raise ValueError(f"pgn is not canonical SAN: expected {canonical!r}")
    return moves, board.epd(), parent_epd


def read_records(source_dir: Path, problems: Problems) -> list[Record]:
    records: list[Record] = []
    for file_name in FILES:
        path = source_dir / file_name
        if not path.is_file():
            continue
        with path.open(newline="", encoding="utf-8") as handle:
            reader = csv.reader(handle, delimiter="\t")
            try:
                header = next(reader)
            except StopIteration:
                problems.add(file_name, "file is empty")
                continue
            if header != HEADER:
                problems.add(file_name, f"header {header} is not {HEADER}")
                continue
            for line_number, row in enumerate(reader, start=2):
                where = f"{file_name}:{line_number}"
                if len(row) != 3:
                    problems.add(where, f"expected 3 columns, got {len(row)}")
                    continue
                eco, name, pgn = (column.strip() for column in row)
                if not ECO_PATTERN.match(eco):
                    problems.add(where, f"invalid eco {eco!r}")
                    continue
                if not name:
                    problems.add(where, "empty name")
                    continue
                if "  " in name:
                    problems.add(where, f"irregular whitespace in name {name!r}")
                    continue
                if name.count(":") > 1:
                    problems.add(where, f"more than one ':' in name {name!r}")
                    continue
                try:
                    uci_moves, epd, parent_epd = replay(pgn)
                except Exception as error:  # noqa: BLE001 - the message is the report
                    problems.add(where, f"{name!r} does not replay: {error}")
                    continue
                bad_uci = [move for move in uci_moves if not UCI_PATTERN.match(move)]
                if bad_uci:
                    problems.add(where, f"{name!r} produced non-UCI moves {bad_uci}")
                    continue
                family, variation = split_name(name)
                search_key = fold_search(name)
                if not search_key or not search_key.isascii():
                    problems.add(where, f"{name!r} produced an unusable search key {search_key!r}")
                    continue
                records.append(
                    Record(
                        eco=eco,
                        eco_volume=eco[0],
                        family=family,
                        variation=variation,
                        name=name,
                        pgn=pgn,
                        uci=" ".join(uci_moves),
                        epd=epd,
                        plies=len(uci_moves),
                        pos_key=position_key(epd),
                        parent_key=position_key(parent_epd),
                        search_key=search_key,
                    )
                )
    return records


def check_duplicates(records: list[Record], problems: Problems) -> list[list[str]]:
    """Report position-key collisions and fail on any group that is not allowlisted."""
    by_key: dict[bytes, list[str]] = {}
    for record in records:
        by_key.setdefault(record.pos_key, []).append(record.name)
    groups = [names for names in by_key.values() if len(names) > 1]
    allowed = {tuple(sorted(group)) for group in ALLOWED_POSITION_KEY_DUPLICATES}
    for names in groups:
        if tuple(sorted(names)) not in allowed:
            problems.add("duplicate position key", ", ".join(sorted(names)))
    for group in ALLOWED_POSITION_KEY_DUPLICATES:
        if not any(set(names) == set(group) for names in groups):
            problems.add(
                "allowlisted duplicate",
                f"{sorted(group)} is no longer a duplicate; drop it from the allowlist",
            )
    return [sorted(names) for names in groups]


def check_ep_inclusive_uniqueness(records: list[Record], problems: Problems) -> None:
    """The dataset promises unique EPDs; the derived EPD must not have collapsed two rows."""
    seen: dict[str, str] = {}
    for record in records:
        previous = seen.get(record.epd)
        if previous is not None:
            problems.add("duplicate epd", f"{previous!r} and {record.name!r}")
        seen[record.epd] = record.name


def check_collision_legal_moves(
    records: list[Record],
    duplicate_groups: list[list[str]],
    problems: Problems,
) -> list[str]:
    """Prove that sharing a key only ever hides an en passant capture.

    The key drops the en passant square, so two rows can share a key while one of them also has
    an en passant capture available. That is the only difference the merge is allowed to hide;
    anything else would attach continuations to a position they are not legal from.
    """
    import chess

    by_name = {record.name: record for record in records}
    notes: list[str] = []
    for group in duplicate_groups:
        legal: dict[str, dict[str, bool]] = {}
        for name in group:
            board = chess.Board()
            for move in by_name[name].uci.split():
                board.push_uci(move)
            legal[name] = {move.uci(): board.is_en_passant(move) for move in board.legal_moves}
        names = sorted(legal)
        base = names[0]
        for name in names[1:]:
            extra = sorted(set(legal[name]) - set(legal[base]))
            missing = sorted(set(legal[base]) - set(legal[name]))
            for owner, moves in ((name, extra), (base, missing)):
                for uci in moves:
                    if not legal[owner][uci]:
                        problems.add(
                            "duplicate position key",
                            f"{owner!r} has {uci} and the other line does not, so the shared key "
                            "would merge positions with different continuations",
                        )
            if extra or missing:
                detail = ", ".join(
                    f"{uci}{' (en passant)' if legal[owner][uci] else ''} in {owner}"
                    for owner, moves in ((name, extra), (base, missing))
                    for uci in moves
                )
                notes.append(f"{base} / {name} differ only by {detail}")
            else:
                notes.append(f"{base} / {name} have identical legal moves")
    return notes


def check_parent_consistency(records: list[Record], problems: Problems) -> None:
    """`parent_key` must be the position reached by the line minus its last move.

    Recomputed from the stored `uci` line, independently of the PGN replay that produced it.
    """
    import chess

    start = chess.Board()
    for record in records:
        moves = record.uci.split()
        board = start.copy()
        try:
            for move in moves[:-1]:
                board.push_uci(move)
        except ValueError as error:
            problems.add(record.name, f"uci prefix does not replay: {error}")
            continue
        expected = position_key(board.epd())
        if expected != record.parent_key:
            problems.add(record.name, "parent_key is not the position before the last move")
        if record.parent_key == record.pos_key:
            problems.add(record.name, "parent_key equals pos_key")
        if len(moves) == 1 and record.parent_key != position_key(start.epd()):
            problems.add(record.name, "single-move line does not start from the standard position")


def meta_rows(records: list[Record], manifest: dict, duplicate_groups: list[list[str]]) -> list[tuple[str, str]]:
    plies = [record.plies for record in records]
    return [
        ("schema_version", str(SCHEMA_VERSION)),
        ("generator_version", GENERATOR_VERSION),
        ("source_repository", str(manifest.get("repository", ""))),
        ("source_revision", str(manifest.get("revision", ""))),
        ("source_licence", str(manifest.get("licence", ""))),
        ("source_licence_file", str(manifest.get("licence_file", ""))),
        ("source_python_chess", PINNED_PYTHON_CHESS),
        ("position_key_algorithm", POSITION_KEY_ALGORITHM),
        ("position_key_fields", POSITION_KEY_FIELDS),
        ("en_passant_policy", EN_PASSANT_POLICY),
        ("row_count", str(len(records))),
        ("family_count", str(len({record.family for record in records}))),
        ("eco_count", str(len({record.eco for record in records}))),
        ("eco_volume_counts", ",".join(
            f"{volume}={sum(1 for record in records if record.eco_volume == volume)}"
            for volume in sorted({record.eco_volume for record in records})
        )),
        # Lets the Kotlin test prove the shipped names are the source names, byte for byte.
        ("names_sha256", sha256("\n".join(sorted(record.name for record in records)).encode("utf-8"))),
        ("min_plies", str(min(plies))),
        ("max_plies", str(max(plies))),
        ("duplicate_position_key_groups", str(len(duplicate_groups))),
        ("duplicate_position_key_rows", str(sum(len(group) for group in duplicate_groups))),
        *(
            (f"source_file_{name}_sha256", str(manifest.get("files", {}).get(name, {}).get("sha256", "")))
            for name in FILES
        ),
    ]


def build_database(path: Path, records: list[Record], manifest: dict, duplicate_groups: list[list[str]]) -> None:
    if path.exists():
        path.unlink()
    connection = sqlite3.connect(path, isolation_level=None)
    try:
        connection.execute("PRAGMA page_size = 4096")
        connection.execute("PRAGMA encoding = 'UTF-8'")
        connection.execute(f"PRAGMA application_id = {APPLICATION_ID}")
        connection.execute(f"PRAGMA user_version = {SCHEMA_VERSION}")
        connection.executescript(SCHEMA_SQL)
        connection.execute("BEGIN")
        connection.executemany(
            "INSERT INTO meta (key, value) VALUES (?, ?)",
            meta_rows(records, manifest, duplicate_groups),
        )
        connection.executemany(
            "INSERT INTO openings (id, eco, eco_volume, family, variation, name, pgn, uci, epd, "
            "plies, pos_key, parent_key, search_key) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            (
                (
                    index,
                    record.eco,
                    record.eco_volume,
                    record.family,
                    record.variation,
                    record.name,
                    record.pgn,
                    record.uci,
                    record.epd,
                    record.plies,
                    record.pos_key,
                    record.parent_key,
                    record.search_key,
                )
                for index, record in enumerate(records, start=1)
            ),
        )
        connection.execute("COMMIT")
        connection.execute("VACUUM")
    finally:
        connection.close()


def read_content(path: Path) -> dict:
    """A comparable snapshot of a catalog: pragmas, schema and every row."""
    connection = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    try:
        content = {
            "user_version": connection.execute("PRAGMA user_version").fetchone()[0],
            "application_id": connection.execute("PRAGMA application_id").fetchone()[0],
            "schema": sorted(
                row[0] or ""
                for row in connection.execute(
                    "SELECT sql FROM sqlite_master WHERE sql IS NOT NULL ORDER BY type, name"
                )
            ),
            "meta": list(connection.execute("SELECT key, value FROM meta ORDER BY key")),
            "rows": list(
                connection.execute(
                    "SELECT id, eco, eco_volume, family, variation, name, pgn, uci, epd, plies, "
                    "pos_key, parent_key, search_key FROM openings ORDER BY id"
                )
            ),
        }
    finally:
        connection.close()
    return content


def describe(records: list[Record], duplicate_groups: list[list[str]]) -> None:
    plies = [record.plies for record in records]
    print(f"  rows                {len(records)}")
    print(f"  families            {len({record.family for record in records})}")
    print(f"  eco codes           {len({record.eco for record in records})} "
          f"({min(record.eco for record in records)}..{max(record.eco for record in records)})")
    volumes = " ".join(
        f"{volume}:{sum(1 for record in records if record.eco_volume == volume)}"
        for volume in sorted({record.eco_volume for record in records})
    )
    print(f"  eco volumes         {volumes}")
    print(f"  plies               {min(plies)}..{max(plies)}")
    print(f"  positions           {len({record.pos_key for record in records})} keys")
    print(f"  duplicate keys      {len(duplicate_groups)} group(s): "
          f"{[' / '.join(group) for group in duplicate_groups]}")



def check_asset(asset: Path, built: Path, problems: Problems) -> None:
    if not asset.is_file():
        problems.add(asset.name, "asset is missing")
        return
    import lzma

    if lzma.decompress(asset.read_bytes()) != built.read_bytes():
        problems.add(asset.name, "does not decompress to the database this build produces")
    else:
        print(f"  asset               {asset.stat().st_size:,} B, matches the build")


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source-dir", type=Path, help="directory holding the pinned TSVs")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT, help="database to write")
    parser.add_argument("--asset", type=Path, default=DEFAULT_ASSET, help="compressed asset to check")
    parser.add_argument("--check", action="store_true", help="verify the committed database and asset")
    parser.add_argument("--report", action="store_true", help="validate and print, write nothing")
    args = parser.parse_args(argv)

    import chess

    if chess.__version__ != PINNED_PYTHON_CHESS:
        raise SystemExit(
            f"python-chess {chess.__version__} is installed but the pipeline is pinned to "
            f"{PINNED_PYTHON_CHESS}; install scripts/requirements-openings.txt"
        )

    source_dir = args.source_dir
    if source_dir is None:
        revisions = sorted(path for path in VENDOR_DIR.iterdir() if path.is_dir()) if VENDOR_DIR.is_dir() else []
        if len(revisions) != 1:
            raise SystemExit(f"expected exactly one vendored revision under {VENDOR_DIR}, found {revisions}")
        source_dir = revisions[0]

    manifest = load_manifest(source_dir)
    problems = Problems()
    verify_sources(source_dir, manifest, problems)
    records = read_records(source_dir, problems)
    duplicate_groups: list[list[str]] = []
    collision_notes: list[str] = []
    if records:
        duplicate_groups = check_duplicates(records, problems)
        check_ep_inclusive_uniqueness(records, problems)
        check_parent_consistency(records, problems)
        collision_notes = check_collision_legal_moves(records, duplicate_groups, problems)
    if problems:
        print(f"{len(problems.items)} validation problem(s):", file=sys.stderr)
        for item in problems.items:
            print(f"  {item}", file=sys.stderr)
        return 1

    print(f"source {manifest.get('repository')} @ {manifest.get('revision')}")
    describe(records, duplicate_groups)
    for note in collision_notes:
        print(f"  collision moves     {note}")

    if args.report:
        return 0

    if args.check:
        with tempfile.TemporaryDirectory() as directory:
            first = Path(directory) / "first.db"
            second = Path(directory) / "second.db"
            build_database(first, records, manifest, duplicate_groups)
            build_database(second, records, manifest, duplicate_groups)
            if first.read_bytes() != second.read_bytes():
                problems.add("determinism", "two builds of the same inputs differ")
            else:
                print(f"  determinism         two builds are byte identical ({sha256(first.read_bytes())[:16]}…)")
            if not args.output.is_file():
                problems.add(args.output.name, "committed database is missing")
            elif read_content(first) != read_content(args.output):
                problems.add(args.output.name, "content differs from a fresh build")
            else:
                print(f"  committed db        content matches a fresh build ({args.output.stat().st_size:,} B)")
            check_asset(args.asset, first, problems)
        if problems:
            for item in problems.items:
                print(f"  {item}", file=sys.stderr)
            return 1
        print("check passed")
        return 0

    build_database(args.output, records, manifest, duplicate_groups)
    print(f"wrote {args.output} ({args.output.stat().st_size:,} B)")
    print("next: python3 scripts/compress_catalogs.py")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
