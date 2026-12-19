# Chess openings data pipeline

The openings catalog that ships in the APK is generated from the Lichess openings dataset.
Nothing is hand-edited, and nothing is downloaded during a build: the source files are
vendored at a pinned revision and checked against their hashes before they are read.

Read `docs/OPENINGS_DATABASE_AUDIT.md` first for why the catalog looks the way it does.

## 1. Pieces

| Path | Role |
| --- | --- |
| `catalogs/lichess-openings/<revision>/a.tsv` … `e.tsv` | the five upstream ECO volumes, verbatim |
| `catalogs/lichess-openings/<revision>/SOURCE.json` | repository, revision, licence, per-file SHA-256 and byte count |
| `catalogs/lichess-openings/<revision>/LICENSE-CC0-1.0.txt` | the upstream licence text |
| `scripts/fetch_openings_dataset.py` | downloads a revision and writes the manifest; `--verify` re-checks the vendored files |
| `scripts/build_openings_db.py` | validates, derives and writes `catalogs/chess_openings.db`; `--check` verifies the committed result |
| `scripts/compress_catalogs.py` | writes `assets/data/chess_openings.db.xz`; `--check` verifies it byte for byte |
| `scripts/requirements-openings.txt` | build-only dependency: `chess==1.11.2` |

The generator refuses to run on a different python-chess version, because the SAN → UCI
derivation must be the one the pin describes. python-chess is the same library upstream's
`bin/gen.py` uses, so the derived `uci` and `epd` match what upstream would produce; it is a
build tool and is not shipped in the APK.

## 2. Pinned revision

```
repository  https://github.com/lichess-org/chess-openings
revision    48a8c0e733facfdc9a3723fe882e51ec28014074   (2026-11-20)
licence     CC0-1.0
```

The revision is recorded in three places, all written from the same manifest: `SOURCE.json`,
the `meta` table of the database (`source_revision`, plus the SHA-256 of every source file),
and the test `OpeningsCatalogAssetTest.theCatalogRecordsThePinnedSourceRevision`.

### Refreshing the dataset

```
python3 scripts/fetch_openings_dataset.py --revision <full 40-char sha>
python3 scripts/build_openings_db.py
python3 scripts/compress_catalogs.py
./gradlew :app:testDebugUnitTest --tests '*OpeningsCatalogAssetTest'
```

`fetch_openings_dataset.py` writes a new directory per revision and refuses a short SHA, so
two revisions can be vendored side by side while a change is reviewed. The generator expects
exactly one revision directory; remove the old one when the new one is accepted, or pass
`--source-dir`.

A refresh is not complete until the expectations in
`app/src/test/kotlin/com/lokeachess/app/data/OpeningsCatalogAssetTest.kt` (`ROW_COUNT`,
`REVISION`) are updated in the same commit — the test exists to make a silent dataset change
impossible.

## 3. Schema

```sql
CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
CREATE TABLE openings (
    id         INTEGER PRIMARY KEY,
    eco        TEXT NOT NULL,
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
```

* The table is called `openings` and keeps the original five columns first, because
  `SqliteOpeningCatalog` selects `eco, name, pgn, uci, epd FROM openings`. The audit's
  prototype used `opening`; the integration test caught that and the name was kept.
* `family` / `variation` split the upstream name at its first `:` (`variation` is NULL when
  there is none). `family: variation` always rebuilds `name` exactly.
* `plies` is the number of half-moves, and `uci` is the whole line.
* `pos_key` / `parent_key` are 16-byte SHA-256 prefixes (see §4).
* `search_key` is the folded search form (see §5). It is stored but **not indexed**: nothing
  queries it yet, and the index costs 32 KiB of compressed asset (349,644 → 381,108 B
  measured). It is added in the commit that introduces the query.
* `user_version = 2`, `application_id = 0x4C4B4F50` ("LKOP").
* `meta` carries the source revision, the licence, the per-file hashes, the counts and the
  key algorithm, so the file explains itself without the repository.

## 4. Position key: en passant investigation

```
pos_key = SHA-256("placement side_to_move castling")[0..16]
```

The move counters are never part of a position. The question was the en passant square, so it
was measured on the pinned data rather than assumed:

| Measurement | Value |
| --- | --- |
| Rows that end right after a double pawn push (`ep_square` set) | 793 |
| … of those where a legal en passant capture exists (so `epd()` writes the square) | 15 |
| Distinct keys with the ep field **included** | 3,865 (0 duplicates) |
| Distinct keys with the ep field **excluded** | 3,864 (1 duplicate) |
| Distinct keys with ep **and** castling excluded | 3,864 (the same single duplicate) |

The single collision is real, not a bug:

```
A00 Van Geet Opening: Nowokunski Gambit   1. Nc3 e5 2. f4 exf4 3. e4   … b KQkq e3
C33 King's Gambit Accepted: Mason-Keres   1. e4 e5 2. f4 exf4 3. Nc3   … b KQkq -
```

Both lines reach the same placement with the same side to move and the same castling rights;
they differ only in the en passant square that one of them creates. They are the same opening
position reached by two move orders, which is exactly what a position key is for.

Decision: **exclude en passant**. Reasons, in order of weight:

1. It is a property of the last move, not of the position. Keeping it would reject a probe
   that reaches the same position without the double push — the transposition case the whole
   pipeline exists to support.
2. Only 15 rows carry an ep square at all, so keeping it protects almost nothing.
3. Castling rights *are* kept: they change what is legal, and 336 rows have none at all, so
   dropping them would merge positions that are genuinely different.

The one collision is not hidden. `ALLOWED_POSITION_KEY_DUPLICATES` in the generator lists the
pair by name: an unexpected collision fails the build, and the allowlisted pair stopping being
a duplicate also fails the build (so the list cannot go stale). The database stores both rows
with the same `pos_key`; a lookup returns both, ordered by line length, and Phase 2B decides
which name to show. The index is therefore non-unique on purpose.

SHA-256 truncated to 128 bits was chosen over BLAKE2b so the key can be recomputed inside the
Kotlin test with `MessageDigest`; the test re-derives every `pos_key` from its own `epd` and
fails on any row that does not match.

## 5. Search key

```
search_key = ASCII, lower-case, diacritics folded, punctuation collapsed to single spaces
```

Applied in order: NFD decomposition, drop combining marks, fold the letters that do not
decompose (`ø→o, æ→ae, œ→oe, ß→ss, đ→d, ð→d, þ→th, ł→l, ı→i, ħ→h, ŋ→n, ŧ→t`), lower-case,
replace every non-alphanumeric character with a space, collapse runs of spaces.

```
Kádas Opening                               -> kadas opening
Ruy Lopez: Morphy Defense, Møller Variation -> ruy lopez morphy defense moller variation
```

275 of 3,865 names contain diacritics, and SQLite on Android has no ICU, so this has to be
precomputed. The Kotlin test implements the same rule independently and compares all 3,865
rows, so the two implementations cannot drift apart unnoticed.

## 6. What the generator validates

Nothing is dropped silently: a failing row aborts the build and every failure is printed.

* every source file matches its manifest SHA-256
* the header is exactly `eco`, `name`, `pgn`
* `eco` matches `^[A-E]\d\d$`
* the name is non-empty, has no leading or trailing space, no double space, at most one `:`
* the PGN replays legally and the SAN is canonical (`Board().variation_san(...)` equals the
  stored PGN, the same rule upstream's `bin/gen.py` enforces)
* the derived `uci` tokens match `^[a-h][1-8][a-h][1-8][qrbn]?$` and `plies` equals their count
* `parent_key` is recomputed from the stored `uci` minus its last move (an independent
  derivation from the PGN replay that produced it), never equals `pos_key`, and every
  single-move row has the standard start position as its parent
* no two rows share an `epd` (upstream guarantees it; this proves the derivation kept it)
* duplicate `pos_key` groups must equal the allowlist in §4
* `search_key` is non-empty and ASCII

`--check` additionally builds twice and compares the bytes, compares the committed database's
content with a fresh build, and decompresses `assets/data/chess_openings.db.xz` to prove it is
the build.

### Determinism

Same inputs, same interpreter and same SQLite build → byte-identical file (verified on every
`--check`). Across different SQLite versions the *bytes* may differ while the *content* is
identical, which is what `--check` compares against the committed file. Do not expect the
checked-in `.db` to be reproducible on another machine byte for byte; expect it to be
reproducible in content, and re-run `scripts/compress_catalogs.py` after regenerating.

## 7. Current figures (pinned revision)

| Metric | Value |
| --- | --- |
| Rows | 3,865 |
| Distinct names | 3,177 |
| ECO codes | 500 (A00–E99) |
| Families | 149 |
| Plies | 1–36 |
| Distinct position keys | 3,864 |
| Duplicate key groups | 1 (allowlisted) |
| `catalogs/chess_openings.db` | 1,863,680 B |
| `assets/data/chess_openings.db.xz` | 349,644 B (was 131,592 B) |

The +218 KiB of asset is the metadata and the two new indexes. The audit's estimate of
≈282,600 B was made without the `search_key` column, which costs 26 KiB on its own.

## 8. Compatibility

`SqliteOpeningCatalog` and `ReadOnlyAssetDatabaseOpener` were not modified. Verified:

* the opener has no schema assumptions — it decompresses the asset once per install and opens
  it read-only;
* `allOpenings`, `searchOpenings`, `findByEco`, `findByEpd` and `findByUciPrefix` all run
  against the new file (they still scan for `epd` and `uci` prefixes: 0.35 ms and 0.63 ms on
  desktop SQLite, unchanged behaviour);
* `findByEco` uses `idx_openings_eco`;
* 3,661 of the 3,664 rows the old catalog shares with the new one are identical in
  `eco`/`uci`/`epd`; the three differences are ECO corrections upstream made since the old
  snapshot (the Burn Variation moved from C11 to C13);
* `app/src/test/kotlin/com/lokeachess/app/data/OpeningsCatalogAssetTest.kt` drives the real
  asset through the real catalog and re-derives every derived column.

## 9. Not in this phase

Recognition (`findByPosition`, walking back to the deepest known position), continuation
queries over `parent_key`, the `search_key` index and any UI change. The data is ready for
them; the code that uses it is a separate task.
