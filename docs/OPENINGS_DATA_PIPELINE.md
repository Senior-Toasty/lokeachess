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
```

* The table is called `openings` and keeps the original five columns first, because
  `SqliteOpeningCatalog` selects `eco, name, pgn, uci, epd FROM openings`. The audit's
  prototype used `opening`; the integration test caught that and the name was kept.
* `eco_volume` is `substr(eco, 1, 1)`, the A–E volume the ECO code belongs to (A 823, B 781,
  C 1,250, D 644, E 367 rows). Only the letter is stored: the dataset does not name the
  volumes, and inventing names would be fabricated data.
* `family` / `variation` split the upstream name at its first `:` (`variation` is NULL when
  there is none). `family: variation` always rebuilds `name` exactly.
* `plies` is the number of half-moves, and `uci` is the whole line.
* `pos_key` / `parent_key` are 16-byte SHA-256 prefixes (see §4).
* `search_key` is the folded search form (see §5). It is stored but **not indexed**: nothing
  queries it yet, and the index costs 30 KiB of compressed asset (measured). See §10.
* `user_version = 2`, `application_id = 0x4C4B4F50` ("LKOP").
* `meta` carries the source revision, the licence, the per-file hashes, the counts
  (`row_count`, `family_count`, `eco_count`, `eco_volume_counts`, `min_plies`, `max_plies`,
  `duplicate_position_key_*`), `names_sha256` (the digest of the sorted names, which the Kotlin
  test recomputes from the shipped rows to prove no name was altered) and the key algorithm,
  so the file explains itself without the repository.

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
3. Castling rights *are* kept: they change what is legal, and 367 rows have none at all, so
   dropping them would merge positions that are genuinely different.

The one collision is not hidden. `ALLOWED_POSITION_KEY_DUPLICATES` in the generator lists the
pair by name: an unexpected collision fails the build, and the allowlisted pair stopping being
a duplicate also fails the build (so the list cannot go stale). The database stores both rows
with the same `pos_key`; a lookup returns both, ordered by line length, and Phase 2B decides
which name to show. The index is therefore non-unique on purpose.

SHA-256 truncated to 128 bits was chosen over BLAKE2b so the key can be recomputed inside the
Kotlin test with `MessageDigest`; the test re-derives every `pos_key` from its own `epd` and
fails on any row that does not match.

### What the merge is allowed to hide

Excluding en passant is only safe if the shared key never joins positions with different legal
continuations. The generator now proves it instead of assuming it: for every duplicate group it
replays each line, compares the two legal-move sets, and fails the build if any difference is
not an en passant capture. On the pinned data the only difference is one move:

```
King's Gambit Accepted: Mason-Keres Gambit / Van Geet Opening: Nowokunski Gambit
    differ only by f4e3 (en passant) in Van Geet Opening: Nowokunski Gambit
```

So the merged pair is the same position except that one move order leaves an en passant
capture available. A continuation list built on `pos_key` will therefore offer `f4e3` for both
lines; it is legal in one of them. That is a property of the equivalence key, and it is why
exact matching has its own path:

| Question | Use | Why |
| --- | --- | --- |
| "Which named position is this?" (recognition) | `pos_key` | Ignores how the position was reached; that is the point. |
| "Is this exactly the position stored here?" | `epd` | The stored `epd` keeps the en passant square, so the merged pair stays distinguishable. |
| "What can follow from here?" | `parent_key` + a legality check | Continuations belong to the equivalence class, so the caller (the rules engine) confirms each move is legal in its own line. |

Both behaviours are tested against the shipped asset: `findByEpd` with `… b KQkq e3` returns
the Van Geet row, `findByEpd` with `… b KQkq -` returns the King's Gambit row, and the two rows
share one `pos_key`.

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
* `eco` matches `^[A-E]\d\d$` and `eco_volume` is its first letter
* the name is non-empty, has no leading or trailing space, no double space, at most one `:`
* the PGN replays legally and the SAN is canonical (`Board().variation_san(...)` equals the
  stored PGN, the same rule upstream's `bin/gen.py` enforces)
* the derived `uci` tokens match `^[a-h][1-8][a-h][1-8][qrbn]?$` and `plies` equals their count
* `parent_key` is recomputed from the stored `uci` minus its last move (an independent
  derivation from the PGN replay that produced it), never equals `pos_key`, and every
  single-move row has the standard start position as its parent
* no two rows share an `epd` (upstream guarantees it; this proves the derivation kept it)
* duplicate `pos_key` groups must equal the allowlist in §4, and the rows in a group may
  differ in their legal moves only by an en passant capture (§4)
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
| ECO volumes | A 823, B 781, C 1,250, D 644, E 367 |
| Rows carrying an en passant square | 15 |
| `catalogs/chess_openings.db` | 1,867,776 B |
| `assets/data/chess_openings.db.xz` | 350,728 B (Phase 2A 349,644 B, original 131,592 B) |

The +218 KiB over the original asset is the metadata, the derived columns and the three
indexes. The audit's estimate of ≈282,600 B was made without the `search_key` column, which
costs 26 KiB on its own. Phase 2B added `eco_volume` for 1,084 B of compressed asset.

## 8. Compatibility

`SqliteOpeningCatalog` and `ReadOnlyAssetDatabaseOpener` were not changed by the data work; the
only Kotlin edit in Phase 2B is the catalog's KDoc, which now lists the full schema.

* the opener has no schema assumptions — it decompresses the asset once per install and opens
  it read-only;
* the five catalog queries select `eco, name, pgn, uci, epd` by name, so the extra columns are
  invisible to them;
* the original five columns are still the first five, in their original order (asserted with
  `PRAGMA table_info`);
* `allOpenings` is served by `idx_openings_eco` (covering scan, no temporary B-tree) and exact
  `eco` lookups search with it; `EXPLAIN QUERY PLAN` for the position and continuation lookups
  is asserted too. `findByEco` itself scans: its `LIKE … COLLATE NOCASE` defeats SQLite's LIKE
  optimisation (a `NOCASE` index does not change the plan, measured), and 0.28 ms on 3,865
  rows does not justify changing a working query;
* 3,661 of the 3,664 rows the old catalog shares with the new one are identical in
  `eco`/`uci`/`epd`; §9 explains every added, removed and changed row;
* `app/src/test/kotlin/com/lokeachess/app/data/OpeningsCatalogAssetTest.kt` (17 tests) drives
  the real asset through the real catalog and re-derives every derived column.

## 9. Comparison with the previous shipped catalog

`scripts/compare_openings_db.py OLD.db NEW.db [--list]` explains every difference. Rows are
identified by `(name, pgn)`: 308 names cover more than one line of the same family, so a name
alone is not an identity.

| | Count |
| --- | --- |
| Rows before / after | 3,690 / 3,865 |
| Added | 201 (183 new lines, 18 renamed) |
| Removed | 26 (18 renamed, 5 re-lined, 3 dropped) |
| Changed | 3 (ECO only) |

**Renamed (18)** — the pinned revision renamed these lines relative to the old snapshot:

```
Indian Defense: Budapest Defense                     -> … Budapest Gambit
Indian Defense: Budapest Defense, Adler Variation   -> … Budapest Gambit Accepted, Main Line, Adler Variation
Indian Defense: Budapest Defense, Alekhine Variation -> … Budapest Gambit Accepted, Main Line, Alekhine Variation
Indian Defense: Budapest Defense, Alekhine Variation, Tartakower Defense -> … Budapest Gambit Accepted, Main Line, …
Indian Defense: Budapest Defense, Fajarowicz Variation -> … Budapest Gambit Accepted, Fajarowicz Defense
Indian Defense: Budapest Defense, Fajarowicz-Steiner Variation -> … Budapest Gambit Accepted, Fajarowicz Defense, Steiner Variation
Indian Defense: Budapest Defense, Rubinstein Variation -> … Budapest Gambit Accepted, Main Line, Rubinstein Variation
Catalan Opening: Closed                              -> Catalan Opening: Open Defense
French Defense: Classical Variation                  -> French Defense: Classical, 4. Bg5
Petrov's Defense: Stafford Gambit                    -> Petrov's Defense: Stafford Gambit Accepted
Pterodactyl Defense: Eastern, Pterodactyl            -> Pterodactyl Defense: Eastern, Rhamphorhynchus
Robatsch Defense                                     -> Robatsch Defense: Rossolimo Variation
Ruy Lopez: Morphy Defense, Neo-Arkhangelsk Variation -> Ruy Lopez: Morphy Defense, Møller Variation
Scandinavian Defense: Mieses-Kotroc Variation        -> Scandinavian Defense: Mieses-Kotrč Variation
Sicilian Defense: Dragon Variation, Yugoslav Attack  -> Sicilian Defense: Dragon Variation, Yugoslav Attack, Main Line
Sicilian Defense: Najdorf Variation, Freak Attack    -> Sicilian Defense: Najdorf Variation, Petronić Attack
Nimzo-Indian Defense: St. Petersburg Variation, Romanishin–Psakhis Variation -> … Romanishin-Psakhis Variation
```

**Re-lined (5)** — same name, a different line: `Caro-Kann … Pseudo-Scandinavian`
(`3. exd5 cxd5` became `3. exd5 Qxd5`), `English Opening … Four Knights Variation`,
`Italian Game … Giuoco Pianissimo` (`5. d3 O-O 6. c3 d6`), `Pterodactyl … Rhamphorhynchus`,
`Queen's Gambit Declined … Rubinstein Variation`.

**Dropped (3)** — no longer in the pinned revision: the Budapest Abonyi and Bonsdorf lines and
`Sicilian Defense: Yates Variation`. This pipeline drops nothing silently: the generator aborts
on a row it cannot parse, so a missing row is always a missing source row.

**Changed (3)** — `French Defense: Classical Variation, Burn Variation` and its Main Line and
Morozevich Line moved from ECO C11 to C13.

**Added (183 lines)** — upstream additions since the old snapshot, concentrated in the Benoni
Four Pawns Attack, the Italian Giuoco Pianissimo, the Neo-Grünfeld Ultra-Delayed Exchange and
the English Symmetrical Four Knights.

## 10. Indexes, name search and FTS5

Only indexes a query reads are shipped:

| Index | Columns | Serves |
| --- | --- | --- |
| `idx_openings_pos` | `pos_key` | Position lookup (recognition, Phase 2C) |
| `idx_openings_parent` | `parent_key` | Continuations: the lines that start from a position |
| `idx_openings_eco` | `(eco, name)` | `allOpenings` (covering scan, no temporary B-tree) and exact `eco` lookups |

Two candidates were measured and **not** shipped, because nothing reads them yet:

| Candidate | Compressed cost | Why not |
| --- | --- | --- |
| `openings(name)` | 28,232 B | `searchOpenings` uses `LIKE '%term%'`, which no B-tree can serve. |
| `openings(search_key)` | 30,216 B | Nothing queries it until the search screen is folded-aware. |

### FTS5

FTS5 works in desktop SQLite 3.46 and would cost 32,944 B of compressed asset for a
`content='openings'` table over `name` + `search_key`. On the same 3,865 rows:

| Query | `LIKE '%…%'` (today) | FTS5 `…*` |
| --- | --- | --- |
| `sicil` | 0.130 ms, 424 rows | 0.082 ms, 424 rows |
| `icil` | 424 rows | 0 rows |
| `ilian` | 424 rows | 0 rows |
| `pen` | 615 rows | 1 row |

FTS5 matches whole tokens, so the mid-word searches that work today would stop working;
keeping them needs the trigram tokenizer (SQLite 3.34+, i.e. Android 12+) or a rewrite of
`searchOpenings`. It also cannot be verified here: this container has no device or emulator
(no `/dev/kvm`) and `minSdk` is 24, where Android's FTS5 support cannot be confirmed.
Decision: **keep the `LIKE` scan**, which costs under a millisecond on 3,865 rows.

## 11. Measurements

Desktop SQLite 3.46.1 in this container (4 vCPU) — **not** an Android device:

| Query | Time |
| --- | --- |
| `pos_key` lookup (index) | 0.014 ms |
| `parent_key` lookup (index) | 0.014 ms |
| `findByEpd` (scan) | 0.306 ms |
| `findByEco('B90')` (scan; see §10) | 0.282 ms |
| `searchOpenings('sicil')` | 0.952 ms |
| `searchOpenings('')` (first page) | 0.052 ms |
| `allOpenings()` (3,865 rows) | 3.6 ms |

Host JVM with XZ for Java 1.9, the library the app uses: decompressing the 1.87 MB asset takes
≈34 ms; a cold `SqliteOpeningCatalog.allOpenings()` under Robolectric (extract, open, read all
rows) takes ≈311 ms and a warm one ≈30 ms. Robolectric's SQLite is not Android's, so these are
not device numbers. No device or emulator was available in this environment; nothing here
should be quoted as an on-device improvement.

APK against Phase 2A: debug 25,950,639 B (+1,180 B), release 8,819,934 B (+1,084 B) — the
asset delta and nothing else.

## 12. Not in this phase

Recognition (`findByPosition`, walking back to the deepest known position), continuation
queries over `parent_key`, the `search_key` index and any UI change. The data is ready for
them; the code that uses it is a separate task. `eco_volume` is stored but no screen shows it
yet, and no device or emulator was available to measure the on-device load time.
