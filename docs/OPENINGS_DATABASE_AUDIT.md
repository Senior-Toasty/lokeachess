# Chess openings database — Phase 1 audit

Date: 2026-12-17. Branch: `feature/complete-implementation` (HEAD `e63c764`).
Scope: understand what the app ships today, measure it, evaluate the upstream dataset,
and propose the foundation for the comprehensive offline openings database. No app code
was changed by this phase; this document is the deliverable.

Read before writing: `rulestofollow.md`, `HANDOFF.md`, `PROGRESS.md`.

**Status:** the schema, the key algorithm and the storage figures below were implemented in
Phase 2A — see `docs/OPENINGS_DATA_PIPELINE.md` for the generator, the pinned revision and the
measurements that replaced the estimates.

---

## 1. What exists today

### 1.1 Data

| Item | Value |
| --- | --- |
| Source of truth | `catalogs/chess_openings.db` (847,872 B) |
| Shipped asset | `assets/data/chess_openings.db.xz` (131,592 B, xz preset 9, 4 MiB dictionary) |
| Schema | one table: `openings(eco TEXT, name TEXT, pgn TEXT, uci TEXT, epd TEXT)` |
| Rows | 3,690 |
| Distinct ECO codes | 498 |
| Provenance | added as a binary blob in `eb63efb "Add assets/data/chess_openings.db"`; no generator script, no pinned upstream revision |

Every row is one *line* (a move sequence ending in a position), not one *position*:
`uci` is the whole path (`"e2e4 c7c5 g1f3"`), `epd` is the final position
(placement, side to move, castling, en passant — no move counters).

The build path that exists is `scripts/compress_catalogs.py` (`--check` verifies the `.xz`
byte for byte). There is **no** script that rebuilds `chess_openings.db` from the upstream
TSV files, so the catalog cannot currently be refreshed or audited against its source.

### 1.2 Code

```
core/chess/.../catalog/CatalogModels.kt      OpeningEntry(eco, name, pgn, uciMoves, epd)
                                             OpeningCatalog { allOpenings, searchOpenings,
                                               findByEco, findByEpd, findByUciPrefix }
core/database/.../catalog/
  ReadOnlyAssetDatabaseOpener.kt             xz decompress once into noBackupFilesDir,
                                             keyed by install stamp, read-only, IO dispatcher
  SqliteOpeningCatalog.kt                    the five queries above
app/.../AppContainer.kt:44                   openingCatalog = SqliteOpeningCatalog(context)
app/.../ui/screens/openings/                 OpeningsViewModel + OpeningsScreen
app/.../ui/screens/analysis/AnalysisViewModel.kt:258  loadOpeningExplorer()
```

### 1.3 What the UI does with it

* `OpeningsScreen` is a **line browser**: a board, the current line, and a "Next moves"
  list built from `findByUciPrefix(path)`. There is no search field, no ECO list and no
  family tree, although `searchOpenings`, `findByEco` and `findByEpd` already exist.
* `AnalysisViewModel.loadOpeningExplorer()` calls `findByUciPrefix(path, limit = 12)` and
  sets `openingName`/`openingEco` only from
  `entries.firstOrNull { it.uciMoves.size == path.size }` — an **exact** path match.
* `findByEpd` is implemented and unit-tested but **no production caller uses it**.
* `MoveClassification.BOOK` exists in `core/chess/.../analysis/MoveClassifier.kt`, but
  `MoveClassifier` has no production caller at all (only tests), so book moves are never
  labelled in analysis.
* No screen shows an opening name during a live game (`GameScreen`/`GameViewModel` have no
  opening state).
* `PuzzleEntry.openingTags` exists, but the shipped `puzzles.db` has no opening column
  (`puzzles(id, fen, moves, rating, popularity)`), so the field is always empty.

### 1.4 Strengths

* Read-only, off-main-thread access with an atomic, checksum-verified, install-stamped
  extraction; the `.xz` asset keeps the APK cost at 128.5 KiB.
* `epd` is stored per row, so the data needed for position lookup is already present.
* `findByEpd` already normalises a full FEN down to four fields.
* Query cost on the shipped data is small (measured, desktop SQLite, 200 iterations):

| Query | Time |
| --- | --- |
| `findByUciPrefix` (`uci = ? OR uci LIKE '? %'`, full scan) | 0.44 ms |
| `findByEpd` (full scan, no index) | 0.235 ms |
| `searchOpenings` (three `LIKE`s) | 0.93 ms |
| `allOpenings` (3,690 rows) | 5.3 ms |

### 1.5 Weaknesses, with evidence

**(a) Recognition is by move order, so every transposition fails.** Running the shipped
database with the shipped query semantics:

| Line | exact `uci` match | `uci` prefix children | deepest `epd` match |
| --- | --- | --- | --- |
| `1.Nf3 d5 2.d4 Nf6 3.c4 e6` | none | 2 | D02 Queen's Pawn Game: Symmetrical Variation (ply 4) |
| `1.Nf3 Nc6 2.e4 e5 3.Bb5` | none | 0 | C60 Ruy Lopez (ply 5) |
| `1.e4 e5 2.Nf3 Nc6 3.Bc4 Bc5 4.b4 Bxb4 5.c3 Ba5 6.d4` | none | 15 | C52 Italian Game: Evans Gambit, Main Line (ply 10) |
| `1.e4 c5 2.Nf3 d6 3.d4 cxd4 4.Nxd4 Nf6 5.Nc3 a6 6.Be3 e5 7.Nb3 Be6 8.f3 Be7 9.Qd2 O-O 10.O-O-O Nbd7 11.g4 b5 12.g5 b4 13.Ne2 Ne8 14.f4 a5 15.f5` | none | 0 | B90 Sicilian Defense: Najdorf Variation, English Attack (ply 11) |

All four are ordinary games a player will produce, and the app names **none** of them: the
exact match fails, and for two of them the "Next moves" panel is empty as well.

**(b) The name disappears when the line leaves the book.** Because the name comes from an
exact path match, a game that follows the book for 15 plies and then leaves it shows
*no* opening at all, instead of "last known: Najdorf, English Attack".

**(c) No normalisation layer.** `name` is the raw upstream string: 275 of 3,865 upstream
names contain non-ASCII characters (`Kádas Opening`, `Bücker Gambit`, `Møller`,
`Mieses-Kotrč`), so a search for `Kadas` finds nothing unless a folded key is stored.

**(d) The catalog is drifting from upstream with no way to notice.** The bundled snapshot is
an older revision: 15 names exist only locally and 33 upstream names are missing. The
differences are renames, not only additions:

```
local:    Indian Defense: Budapest Defense            upstream: Indian Defense: Budapest Gambit
local:    ... Romanishin–Psakhis Variation (en dash)  upstream: ... Romanishin-Psakhis Variation
                                                      upstream: Ruy Lopez: Morphy Defense, Møller Variation
                                                      upstream: Scandinavian Defense: Mieses-Kotrč Variation
```

**(e) No family structure.** 3,636 of 3,865 names are `Family: Variation, Sub-variation`;
the dataset has 149 families (Sicilian Defense 400 lines, Ruy Lopez 235, French Defense 212,
Queen's Gambit Declined 211, Italian Game 187, English Opening 176). Nothing in the current
model exposes that tree, and 56 families span more than one ECO code, so a family cannot be
keyed by ECO.

---

## 2. The upstream dataset: `lichess-org/chess-openings`

* Repository: <https://github.com/lichess-org/chess-openings>. `niklasf/eco` now redirects here.
* Licence: **CC0-1.0** (`COPYING.txt`, `CITATION.cff`); the README states the data is public
  domain and the curation is dedicated under CC0. Lichess's own database page
  (<https://database.lichess.org/>) points its "Openings" entry at this repository.
* Layout: `a.tsv` … `e.tsv` (one file per ECO volume) with `eco`, `name`, `pgn`; `dist/` is
  generated by `bin/gen.py` (needs `python-chess`) and adds `uci` and `epd`, where
  `epd` is "FEN without move numbers, en passant field only if legal". `make` builds `dist/`;
  the lint workflow builds it on every push.
* Update cadence: continuous community PRs (last commit `48a8c0e`, 2026-11-20); `dist/` is not
  committed, so a rebuild is a deliberate step.

Measured on `48a8c0e` (all five TSVs, `python-chess` 1.11.2):

| Property | Value |
| --- | --- |
| Rows | 3,865 |
| Distinct names | 3,177 |
| Distinct ECO codes | 500 (A00–E99, complete) |
| Families (`text before ':'`) | 149 |
| Names with `:` / with `,` | 3,636 / 2,108 |
| Names with non-ASCII characters | 275 |
| Rows ending right after a double pawn push (`ep_square` set) | 793 |
| … of those, where a legal en-passant capture exists (so `epd()` writes the square) | 15 |
| Longest line | 36 plies |
| Rows ending with Black to move | 1,898 |
| Lines that fail to parse | 0 |

Quality checks already enforced by `bin/gen.py`: legal and canonical SAN (`variation_san`),
`eco` matches `^[A-E]\d\d$`, file ordered by ECO then name, no duplicate EPD in the whole
dataset, at most one `:` per name, unique shortest line per name, no en dashes or smart
quotes in names, no double spaces.

### 2.1 How the dataset represents transpositions

The dataset is effectively a **position→name map**: 3,865 rows contain only **one**
duplicate position key (placement + side to move + castling). 308 names carry more than one
line, and in every one of those the lines reach *different* positions — they are
distinguishing lines (`Polish Opening, with d5` exists as `1.b4 d5` and as
`1.b4 d5 2.Bb2 Nf6 3.Nf3`), not two orders of the same position. Consequence: lookup by
position returns at most one name (the one exception is a pair that differs only by the en
passant field, see §3.2), and the README's own instruction applies — *classify by walking
backwards until a named position is found*.

---

## 3. Recommended schema

### 3.1 Shape

Keep one table plus a parent pointer; do not model an edge table.

```sql
CREATE TABLE opening(
  id         INTEGER PRIMARY KEY,
  eco        TEXT NOT NULL,           -- 'B90'
  family     TEXT NOT NULL,           -- 'Sicilian Defense'            (before ':')
  variation  TEXT,                    -- 'Najdorf Variation, English Attack' (after ':')
  name       TEXT NOT NULL,           -- full upstream name
  pgn        TEXT NOT NULL,
  uci        TEXT NOT NULL,           -- whole line, as today
  epd        TEXT NOT NULL,           -- exact upstream EPD (kept for traceability)
  plies      INTEGER NOT NULL,
  pos_key    BLOB NOT NULL,           -- 16-byte key of the final position
  parent_key BLOB NOT NULL,           -- 16-byte key of the position before the last move
  search_key TEXT NOT NULL            -- lower-case, diacritics folded, punctuation collapsed
);
CREATE INDEX idx_opening_pos    ON opening(pos_key);
CREATE INDEX idx_opening_parent ON opening(parent_key);
CREATE INDEX idx_opening_eco    ON opening(eco, name);
CREATE INDEX idx_opening_search ON opening(search_key);
```

`parent_key` replaces an edge table: the dataset is a tree, so "what can be played next from
this position" is `SELECT uci, name FROM opening WHERE parent_key = ?`, and the last token of
`uci` is the move. That is 3,865 rows instead of 37,700 edges and needs no join.

### 3.2 The position key

```
pos_key = SHA-256( "placement side_to_move castling" )[0..16]   -- implemented in Phase 2A
```

* **Drop the halfmove/fullmove counters** — they are not part of the position.
* **Drop the en passant square.** 793 upstream rows end right after a double pawn push and 15
  of those admit a legal ep capture (only those 15 carry an ep field in `epd()`), so keeping
  ep would reject any transposition that arrives with a different ep state; dropping it
  merges exactly **one** pair in the dataset — `Van Geet Opening: Nowokunski Gambit`
  (`… b KQkq e3`) and `King's Gambit Accepted: Mason-Keres Gambit` (`… b KQkq -`), which are
  the same position reached by two orders. Resolve that with a deterministic tie-break
  (prefer the row whose stored `epd` matches the probe, then the shorter line, then the
  lowest ECO) and the UI shows one name with the other as an alias.
* **Keep castling rights**: they change what the position is, and 15 % of rows differ from
  `KQkq` (336 rows have no rights at all).
* The app already produces FENs in this shape: the Rust core writes
  `Fen::from_position(pos, EnPassantMode::Legal)`, the same convention `python-chess`'s
  `epd()` uses, so the build script and the app agree without translation.

### 3.3 Measured cost of the change

Prototype built from the 3,865 upstream rows on this machine (SQLite 4 KiB pages, `VACUUM`):

| Variant | Size | xz (`preset 9`, 4 MiB dict) |
| --- | --- | --- |
| Today: 5 columns, no indexes | 847,872 B | 131,592 B |
| A: table + `pos_key`, `(eco,name)` indexes | 1,495,040 B | — |
| **C: A + `parent_key` + `search_key` indexes (recommended)** | **1,658,880 B** | **282,636 B** |

Query cost on the prototype (desktop, 2,000 iterations):

| Query | Time |
| --- | --- |
| `SELECT … WHERE pos_key = ?` | 0.014 ms |
| `SELECT … WHERE parent_key = ?` (continuations) | 0.013 ms |
| Full scan (`allOpenings`, 3,865 rows) | 5.3 ms |

**Storage requirement:** APK asset 131,592 → 349,644 B (**+213 KiB**, measured after Phase 2A);
on-device decompressed copy 0.81 MiB → 1.78 MiB. The prototype figure above (≈282,600 B) did
not include the `search_key` column, which costs 26 KiB on its own; the `search_key` index was
left out of the shipped build because nothing queries it yet (32 KiB). No Room/user database
is touched, so game persistence, clocks and account isolation are unaffected.

**Memory:** an in-memory `Map` alternative was measured (5.3 ms scan + 3.0 ms map build,
≈1–2 MiB heap). Not recommended as the default: indexed SQLite costs 0.014 ms per lookup and
no heap, and the opener already caches the open handle.

---

## 4. Recognition design (Phase 3 — implemented)

Input is a list of FENs the app already has — no extra FFI calls:

* live game: `ChessGameState.initialFen` + `moves[i].fenAfter` (in memory, and persisted in
  `games.initial_fen` / `moves.fen_after`), exposed as `ChessGameState.positionFens`;
* analysis: `AppliedMoveModel.fenAfter` from `replayVariantGameLine` (already computed by
  `buildTree`), read as `currentPath.map { it.fen }`;
* opening browser: the path the user clicked.

Algorithm: walk the FEN list from the current ply backwards, probe `pos_key`, and stop at the
first hit. Report `(name, eco, plies, matchedPly)` and keep it when the game later leaves the
book ("last book position"), instead of clearing the label. Probe cost is 0.014 ms, so a
40-ply walk is ≈0.6 ms — cheaper than one Stockfish round trip.

Two honesty rules for the UI, from the measurements in §1.5: the deepest match can be *less*
specific than the true opening when the dataset has no row for the transposed position
(`1.Nf3 d5 2.d4 Nf6 3.c4 e6` resolves to D02, not a Queen's Gambit Declined), so the label
must read as "last book position", and the continuation list must come from `parent_key` so
the user can see whether the game is still in the book.

Standard chess only. `variant != STANDARD` must skip recognition — the catalog has no
Chess960, Atomic, Horde, Crazyhouse, Antichess, Three-check, King of the Hill, Racing Kings
or Duck Chess lines, and a Chess960 FEN has file-letter castling rights that can never match.

### 4.1 What was built

| File | Role |
| --- | --- |
| `core/chess/.../catalog/OpeningRecognition.kt` | `PositionKeys` (the generator's key, recomputed in Kotlin), `RecognizedOpening`, `OpeningRecognizer`, `CatalogOpeningRecognizer` |
| `core/chess/.../catalog/OpeningRecognitionController.kt` | one in-flight request per screen; a superseded request can never publish |
| `core/chess/.../game/GameModels.kt` | `ChessGameState.positionFens` |
| `core/chess/.../catalog/CatalogModels.kt` | `OpeningPositionMatch`, `OpeningCatalog.findByPositionKeys` |
| `core/database/.../catalog/SqliteOpeningCatalog.kt` | one indexed `pos_key IN (…)` query for a whole game |
| `app/.../AppContainer.kt` | one `CatalogOpeningRecognizer` for the app (it caches keys across screens) |
| `app/.../game/GameViewModel.kt` | runs on every `activeGame` emission whose game or ply changed; `GameUiState.opening` |
| `app/.../game/GameScreen.kt` | one compact line above the status area; appends "out of book" when the label is a last-book-position |
| `app/.../analysis/AnalysisViewModel.kt` | the name comes from the position instead of an exact `uci` prefix |
| `app/.../openings/OpeningsViewModel.kt` | the clicked line is named by its position too, so the browser and the board agree |

Decisions worth keeping:

* **The key is recomputed, not assumed.** `PositionKeys` hashes `placement side castling` with
  SHA-256, keeps 16 bytes and canonicalises the castling field to `KQkq`; `PositionKeysTest`
  pins two keys read out of the shipped database, so app and generator cannot drift apart.
* **En passant is a tie-break, not part of the key.** `pos_key` merges exactly one pair
  (§1.5). Among the rows for a key, the recognizer prefers the row whose `epd` carries the same
  en passant field as the game's FEN, so the Van Geet line is not labelled with the King's
  Gambit name. When no row matches the field, every row is kept and the choice is deterministic.
* **Depth tie-break.** Rows for one key can differ in `plies` (a repeated position); the row
  whose length is closest to the game's ply wins, then the longer row, then `eco`, then `name`.
  Other names for the same position go into `RecognizedOpening.alternatives`.
* **Cost.** Answers are cached per position key (LRU, 4096 entries), so a move costs one key
  lookup and a repeated classification costs nothing: measured 0.11 ms per move while playing
  and 0.23 ms warm for a 10-ply game, against 2.4 ms for the `findByUciPrefix` call it replaces
  on the analysis screen (`OpeningRecognitionBenchmarkTest`).
* **Gap, deliberately left:** the continuation lists in the analysis screen and the opening
  browser still come from `findByUciPrefix`, so a transposed line is now named but lists no
  continuations. Moving them to `parent_key` is the remaining half of §4's last paragraph.

---

## 5. Complementary sources evaluated

| Source | Content | Licence | Verdict |
| --- | --- | --- | --- |
| `lichess-org/chess-openings` | 3,865 lines, 3,177 names, 500 ECO, `dist/` adds uci+epd | CC0-1.0 | **Use as the only name/ECO source.** |
| Lichess opening explorer (`explorer.lichess.ovh/masters`, `/lichess`) | per-move win/draw/loss and game counts | service; data exports CC0 | **Not for offline v1.** Network service with rate limits, against the offline design; a bundled aggregate would have to be derived by this project and is a separate decision. |
| Lichess games database (`database.lichess.org`) | 30.9 GB per month of PGN | CC0 | Only as raw material if popularity numbers are ever wanted; too large to ship and needs a build step of its own. |
| Wikidata (`P31 Q103632`) | 312 items classed "chess opening", 40 with an image | CC0 | Optional enrichment only: 312 ≪ 3,177, and alignment is by name (`Sicilian Defence` vs `Sicilian Defense`), so it cannot be a primary source. |
| Wikipedia articles | descriptions, history | CC BY-SA 4.0 | **Do not bundle.** Share-alike text in an APK needs attribution machinery this project does not have. |
| `JeffML/eco.json` | 12k+ entries keyed by full FEN, with aliases from Scid/ChessTempo | MIT (repo) | **Not for v1.** FEN keys include move counters, `src` shows most rows come from the same ECO TSV, and the extra alias names come from tools with their own terms — provenance needs checking before bundling. |

---

## 6. Build pipeline (to be written in Phase 2)

1. Pin an upstream commit (`git rev-parse HEAD` recorded in the script and in the DB).
2. `bin/gen.py` (upstream, `python-chess`) → `eco, name, pgn, uci, epd`.
3. Derive `family`/`variation` (split on the first `:`), `plies`, `pos_key`, `parent_key`
   (replay the line once), `search_key` (lower-case, `unicodedata` NFKD fold, collapse
   punctuation).
4. Validate before writing: 0 unparsable lines, `pos_key` count == row count − 1 (the known
   ep-only pair), every `parent_key` present in the key set, ECO matches `^[A-E]\d\d$`,
   no empty names, no duplicate `(name, pgn)`.
5. Write `catalogs/chess_openings.db`, `VACUUM`, then `scripts/compress_catalogs.py`
   (extended with a `--check` that also re-runs the validation).
6. Fail the build if the row count drops by more than a small threshold against the previous
   catalog — that is how the drift in §1.5(d) would have been caught.

`python-chess` stays a *build-time* dependency; the app gains no dependency.

---

## 7. Integration points

| File | Change |
| --- | --- |
| `core/chess/.../catalog/CatalogModels.kt` | `OpeningEntry` gains `family`, `variation`, `plies`, `posKey`; `OpeningCatalog` gains `findByPosition(fen)`, `continuations(fen)`, `searchOpenings` over `search_key`, `familySummaries()` |
| `core/database/.../catalog/SqliteOpeningCatalog.kt` | new queries over the schema in §3.1; keep `findByUciPrefix`/`findByEpd` working for existing callers and tests |
| `core/chess/.../opening/` (new) | pure recognition: FEN list → deepest match, no Android, unit-testable |
| `app/.../ui/screens/openings/OpeningsViewModel.kt` | browse by family, search, continuation list from `parent_key` |
| `app/.../ui/screens/analysis/AnalysisViewModel.kt:258` | replace the exact-prefix name with the recognition result |
| `app/.../ui/screens/game/GameViewModel.kt` | expose the current opening label (uses `moves[i].fenAfter`, no new FFI) |
| `app/.../AppContainer.kt` | unchanged construction; the catalog stays a singleton |

`ReadOnlyAssetDatabaseOpener` needs no change: it does not care about the table shape, and the
schema version bump is handled by the install-stamp extraction.

---

## 8. Risks

1. **APK growth.** +151 KiB of asset and +0.77 MiB on device. Acceptable against the current
   8.6 MB release APK, but it must be re-measured after the build, not assumed.
2. **Snapshot drift.** Without the pinned commit and the row-count guard (§6), the catalog can
   silently fall behind again. This is the failure that already happened.
3. **Over-naming.** The deepest-ancestor rule names a position that may be less specific than
   the real opening (§4). Mitigation: "last book position" wording plus the continuation list;
   do not claim certainty the data does not have.
4. **Name collisions.** 308 names have several lines and 56 families span several ECO codes,
   so the UI must key rows by `(name, pgn)` and never assume one ECO per family.
5. **Ep/castling normalisation mistakes.** Dropping ep is right for transpositions but merges
   exactly one pair; keeping ep would reject the 15 positions that carry an ep square when the
   probe has none. The
   tie-break in §3.2 must be unit-tested, not left to insertion order.
6. **Non-ASCII names.** 275 names carry diacritics; without `search_key` the search is
   unusable for them, and the UI must render UTF-8 correctly (it already does).
7. **Licence.** CC0 requires no attribution but the repo's `NOTICE` already credits the
   Lichess catalog; keep that line and add the pinned commit hash when the build script lands.
8. **Provenance of the file that ships today.** `HANDOFF.md` records that the data files came
   from a Lichess Mobile based project (GPL-3.0). The rows and the five-column schema match the
   CC0 Lichess `dist/` format, but the file itself carries no recorded origin. Rebuilding from
   `lichess-org/chess-openings` at a pinned commit removes the ambiguity; until then the licence
   of the shipped catalog rests on an assumption.
9. **Variant leakage.** Recognition must be gated on `STANDARD`, otherwise Chess960 positions
   will probe keys that can never match and the UI will look broken.

---

## 9. Phased plan

* **Phase 1 (this document)** — audit, dataset evaluation, schema and storage estimate, risks.
* **Phase 2 — data pipeline.** Build script per §6, new schema, `--check`, row-count guard,
  catalog rebuilt from a pinned commit. Verify: row/key counts, all parents present, size and
  xz figures re-measured, `python3 scripts/compress_catalogs.py --check`.
  *Status: done. Phase 2A built the pipeline and replaced the catalog (3,865 rows, 349,644 B
  asset); Phase 2B added `eco_volume`, proved the en-passant merge is safe for the duplicate
  pair, evaluated indexes and FTS5 (both rejected, see `docs/OPENINGS_DATA_PIPELINE.md` §10)
  and measured the queries (§11). The asset is now 350,728 B.*
* **Phase 3 — recognition.** Pure `OpeningRecognition` in `core/chess`, wired into analysis and
  live game; unit tests for transposition, deepest-ancestor, book exit, ep-only pair,
  non-standard variant, empty book.
  *Status: done (Phase 2C). `CatalogOpeningRecognizer` walks the game backwards on `pos_key`,
  caches per key, is wired into the live game, analysis and the opening browser, and is covered
  by 12 asset tests, 2 live-game wiring tests, 9 core tests and a benchmark (§4.1). Continuations
  still come from `findByUciPrefix`; moving them to `parent_key` is Phase 4 work.*
* **Phase 4 — browse and search.** Family list (149), ECO filter, diacritic-insensitive search,
  opening detail (line, continuations, PGN import into analysis).
* **Phase 5 — verification.** Full `./gradlew test lintDebug assembleDebug assembleRelease`,
  `cargo test` if Rust changes, CI run shown, and a device pass over the four flows in the
  brief (openings browser, analysis of a transposed game, live game label, variant gating).

---

## 10. Open questions for the owner

1. Do you want opening **statistics** (popularity/win rates) in the app? They are not in the
   CC0 name dataset and would need a derived, project-built aggregate from the Lichess game
   dumps — a separate, much larger decision.
2. Should the browse screen be family-first (149 families) or search-first? The data supports
   both; family-first matches how players talk about openings.
3. Do you want non-English opening names later? They live in `lila` translations (AGPL), which
   is a licence this project does not currently ship.

---

## 11. Verification performed for this audit

* `./gradlew :core:database:testDebugUnitTest --offline` — **16 tests, 0 failures**
  (`ReadOnlyCatalogTest` 3, `CatalogAssetExtractionTest` 6, `RoomGamePersistenceStoreTest` 7).
* CI on HEAD `e63c764`: "Build, Test, and Lint Debug APK" success,
  "Build, Verify, and Sign Release APK" success.
* Dataset analysis: upstream cloned at `48a8c0e`, all 3,865 lines replayed with
  `python-chess` 1.11.2; every figure in §2 comes from that replay.
* Shipped-catalog probes in §1.5 were run against `catalogs/chess_openings.db` with the same
  SQL shapes the Kotlin catalog uses.
* Prototype database in §3.3 was built in `/tmp` from the upstream rows; it is **not** in the
  repository.

**Not verified:** no device or emulator was used in this phase, so nothing here is a claim
about on-device behaviour; the timings are desktop SQLite and will be slower on a phone
(the relative ordering is what matters); and no new catalog has been built yet, so the size
figures are from a prototype, not from the shipped asset.
