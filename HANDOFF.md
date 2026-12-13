# HANDOFF

Read this, PROGRESS.md and rulestofollow.md before doing anything.

## Project
Lokeachess: a private Android chess app for two people. It must be beautiful and fast.
Stack: Kotlin with Jetpack Compose (UI and Android code) + Rust (chess logic and heavy work), connected with UniFFI. Flutter is dropped. UI designs will come from Google Stitch (not added yet).

## Wanted features
- Game analysis, chess.com style
- Play against Stockfish
- Unlimited puzzles
- Over-the-board play with a friend
- Variants like Lichess
- Opening explorer
- Chess clock
- Lots of themes

## Current state
- **Phase 1 (Merged & Verified)**: Merged into `main` (`b75518c`). Android Debug CI (`49130367866`) and Android Release CI (`49134766593`) both pass on `main`. The earlier Flutter foundation remains untouched on `backup/flutter-foundation`; do not merge it.
- **Phase 2 Backend (Implemented locally in `:rust`, `:core:rust`, `:core:chess`, `:core:database`, `:app`)**: Strictly backend-only (no UI screens modified):
  - **Rust chess rules engine (`rust/lokeachess_core`)**: Powered by `shakmaty = "0.27"` and `pgn-reader = "0.26"`, exposed via `uniffi = "0.28.3"`. Covers legal move generation/validation, all piece movements, castling, en passant, promotions (Q/R/B/N), check, checkmate, stalemate, insufficient material, threefold/fivefold repetition, 50/75-move rules, FEN validation/generation, PGN parsing/export, and UCI line replay.
  - **UniFFI Kotlin bridge (`:core:rust`)**: `ChessCoreGateway` / `UniFFiChessCoreGateway` / `UnavailableChessCoreGateway` with typed `CoreError` mapping and `ChessModels.kt`.
  - **Game state & monotonic chess clock (`:core:chess`)**: `ChessGameEngine` (`LocalChessGameEngine`), `ChessClockController`, and `AndroidMonotonicTimeSource` (`SystemClock.elapsedRealtime()`). Supports two-player turns, undo/redo with full clock restoration, branching line truncation, pause/resume, lifecycle background/foreground pause/resume, timeout detection, resignation, draw agreement/claims, and restart restoration. Access via `AppContainer.chessGameEngine` (`activeGame: StateFlow<ChessGameState?>`, `clockFlow: StateFlow<ClockSnapshot>`).
  - **Room persistence (`:core:database`)**: `LokeachessDatabase` (v1, exported schema `core/database/schemas/com.lokeachess.core.database.LokeachessDatabase/1.json`, non-destructive `LokeachessMigrations`), `GameEntity`, `MoveEntity` (CASCADE delete on explicit `deleteGame`, `@Upsert` updates), `GameSettingsEntity`, `GameDao`, and `RoomGamePersistenceStore`.
- **Phase 3/4 Backend Hardening & Readiness (Implemented locally; UNVERIFIED — cannot run `cargo`/`gradle`/git in this offline container)**:
  - **Stockfish UCI engine (`:core:stockfish`)**: `StockfishEngine` / `ProcessStockfishEngine` + `UciProtocolCodec`. Hardened search cancellation (`"stop"` sent once off caller thread via `stopScope`, `stopGraceTimeoutMs` forced transport close fallback if `"stop"` is ignored so searches never hang), strict UCI `bestmove`/`multipv`/`pv` validation, and `ucinewgame` emission when switching games.
  - **Game engine & clock hardening (`:core:chess`)**: Automatic flag-fall via `startClockTicker` now persists `TIMEOUT` immediately; restored `ONGOING` games with expired clocks transition to `TIMEOUT` and persist; `isHistoryLocked` prevents undo/redo after resign, timeout, or agreed/threefold/fifty-move draws (checkmate and stalemate remain unchanged); mid-search game termination aborts computer move application.
  - **Rust PGN security (`rust/lokeachess_core`)**: `export_pgn_game` validates header keys (`[A-Za-z0-9_]+`), rejects control characters (`\r`, `\n`, `\0`, etc.), escapes `\` and `"`, and validates result tags to block PGN header injection.
  - **Corrupt Room resilience & read-only catalogs (`:core:database`, `:app`)**: `RoomGamePersistenceStore` validates enums/clock configs/ply invariants defensively and skips corrupt rows without crashing; `SqliteOpeningCatalog` and `SqlitePuzzleCatalog` (in `CatalogModels.kt`, wired in `AppContainer.openingCatalog` / `AppContainer.puzzleCatalog`) provide `Dispatchers.IO` read-only SQLite access against existing schemas (returning `FileNotFoundException` cleanly when `puzzles.db` is absent).

## Data
- `assets/themes/palettes.json`: 340 palettes (name, category, primary, accent, background, surface, text)
- `assets/data/puzzles.db`: SQLite, 50,000 puzzles (puzzles, themes, puzzle_themes) — **missing from this AI Studio container import snapshot**; exists in `Senior-Toasty/lokeachess` on GitHub (do not recreate, delete, or replace it)
- `assets/data/chess_openings.db`: SQLite, 3,690 named openings (eco, name, pgn, uci, epd). Names and moves only, no game statistics.

## Known issues and open points
- **Phase 4 changes are unverified locally**: This container lacks `cargo`/`rustc`, Android NDK, `ANDROID_HOME`, cached AGP/Gradle plugins (offline), and `.git`/GitHub auth. None of the modified Kotlin/Rust files or new unit tests have been compiled or executed here.
- 50,000 puzzles is not unlimited (the Lichess puzzle database is CC0). `assets/data/puzzles.db` is missing from this container snapshot and must remain present in the repo/APK assets for runtime puzzle queries (`SqlitePuzzleCatalog` inspects existing columns via `PRAGMA table_info` at runtime).
- Explorer statistics need the Lichess API, which requires a login token.
- shakmaty (Rust chess rules) and Stockfish are GPL-3.0. Sharing the app means sharing source under GPL.
- The data files came from a Lichess Mobile based project (GPL-3.0). Do not copy its code.
- No Firebase configuration or accounts exist yet.
- Branches `fix/ci-analyzer-info-level-lints` and `setup/android-signing-config` are from the Flutter work. Do not merge them.

## Team Structure & Who Does What

### ChatGPT — Architect and Project Coordinator
- Architecture and planning.
- Development prompts.
- Task coordination.
- Reviewing agent reports.
- Verifying completed work.
- Managing phase progression.

### OpenHands — UI/UX Engineer
- Jetpack Compose UI implementation.
- Google Stitch design implementation.
- Screens and widgets.
- Themes and visual consistency.
- Responsive layouts.
- UI animations.

### Gem — Backend and Engineering Lead
- Kotlin foundation and logic.
- Rust integration.
- Android configuration.
- Application architecture.
- Dependencies.
- Backend logic.
- Database infrastructure.
- Automated testing.
- CI/CD.
- Debug and release builds.
- Signing configuration.
- Build troubleshooting.

### Google AI Studio
- May provide research and design reviews only.
- Must not push repository changes.

## Instructions for the next agent
Start at the first unchecked item in PROGRESS.md. Work on a feature branch, open a pull request, and record honest test and build evidence.
