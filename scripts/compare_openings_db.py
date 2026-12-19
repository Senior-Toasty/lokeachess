#!/usr/bin/env python3
"""Compare two openings catalogs and explain every difference.

    python3 scripts/compare_openings_db.py OLD.db NEW.db

Rows are identified by (name, pgn): the dataset reuses one name for several lines of the same
family (308 names cover more than one row), so the name alone is not an identity. A row that
disappears is reported as renamed (its line is still there under another name), re-lined (its
name is still there with another line) or dropped. Rows present in both are compared on eco,
uci and epd.
"""

from __future__ import annotations

import argparse
import sqlite3
import sys
from pathlib import Path

COLUMNS = ("eco", "name", "pgn", "uci", "epd")


def read(path: Path) -> list[dict[str, str]]:
    connection = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    try:
        cursor = connection.execute(f"SELECT {', '.join(COLUMNS)} FROM openings")
        return [dict(zip(COLUMNS, row)) for row in cursor]
    finally:
        connection.close()


def index(rows: list[dict[str, str]], column: str) -> dict[str, list[dict[str, str]]]:
    grouped: dict[str, list[dict[str, str]]] = {}
    for row in rows:
        grouped.setdefault(row[column], []).append(row)
    return grouped


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("old", type=Path)
    parser.add_argument("new", type=Path)
    parser.add_argument("--list", action="store_true", help="print every row, not just counts")
    args = parser.parse_args(argv)

    old_rows = read(args.old)
    new_rows = read(args.new)
    old = {(row["name"], row["pgn"]): row for row in old_rows}
    new = {(row["name"], row["pgn"]): row for row in new_rows}

    old_by_name = index(old_rows, "name")
    new_by_name = index(new_rows, "name")
    old_by_pgn = index(old_rows, "pgn")
    new_by_pgn = index(new_rows, "pgn")

    added = sorted(set(new) - set(old))
    removed = sorted(set(old) - set(new))
    changed = sorted(key for key in set(old) & set(new) if old[key] != new[key])

    added_renamed = [key for key in added if key[1] in old_by_pgn]
    added_new = [key for key in added if key[1] not in old_by_pgn]
    removed_renamed = [key for key in removed if key[1] in new_by_pgn]
    removed_relined = [key for key in removed if key not in removed_renamed and key[0] in new_by_name]
    removed_dropped = [
        key for key in removed if key not in removed_renamed and key not in removed_relined
    ]

    print(f"old {args.old}: {len(old_rows):,} rows, {len(old):,} (name, pgn) pairs")
    print(f"new {args.new}: {len(new_rows):,} rows, {len(new):,} (name, pgn) pairs")
    print(f"added    {len(added):,}  (new lines {len(added_new):,}, renamed {len(added_renamed):,})")
    print(
        f"removed  {len(removed):,}  (renamed {len(removed_renamed):,}, "
        f"re-lined {len(removed_relined):,}, dropped {len(removed_dropped):,})"
    )
    print(f"changed  {len(changed):,}")

    fields = {
        column: [key for key in changed if old[key][column] != new[key][column]]
        for column in ("eco", "uci", "epd")
    }
    for column, keys in fields.items():
        if keys:
            print(f"  {column} changed on {len(keys):,} row(s)")

    def show(label: str, keys: list[tuple[str, str]]) -> None:
        if not keys:
            return
        print(f"\n{label}:")
        for name, pgn in keys:
            print(f"  {name} | {pgn}")

    if args.list:
        show("added", added_new)
        show("renamed", added_renamed + removed_renamed)
        show("re-lined", removed_relined)
        show("dropped", removed_dropped)
        if changed:
            print("\nchanged:")
            for name, pgn in changed:
                before, after = old[(name, pgn)], new[(name, pgn)]
                diff = ", ".join(
                    f"{column} {before[column]!r} -> {after[column]!r}"
                    for column in ("eco", "uci", "epd")
                    if before[column] != after[column]
                )
                print(f"  {name} | {pgn}: {diff}")

    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
