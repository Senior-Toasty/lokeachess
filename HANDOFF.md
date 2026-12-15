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
- **Device-test fix list (Implemented and locally verified; device QA partial)**: All nine items in `openhands_fix_prompt.pdf` are implemented on `feature/complete-implementation`, with one commit per numbered item. The opening explorer is offline-only (bundled `chess_openings.db`; no Masters/Lichess tabs, token field, network code or `INTERNET` permission). Interactive controls use a 56 dp minimum height (time-control chips and sliders, explorer controls, in-game bar, dialogs). The analysis Back/Forward/Reset/Flip row uses a compact tonal-button variant so its labels stay on one line inside four equal 56 dp targets. Play setup pins Start match above the navigation bar and keeps only the settings scrollable. Computer games always place the resolved player side at the bottom while flip still works. Board effects are capture-only. The variant dialog uses the reference Lichess names, descriptions and GPL-3.0 icon font. Puzzles use the Lichess-style menu backed by `puzzles.db`. Analysis opens a playable variant-aware board with a move tree, variations and engine lines. Palettes are de-duplicated by CIELAB board colours, with saved selections migrated and before/after sheets in `docs/`. Verification: `cargo test` (26 Rust tests, including Atomic kingless replay), `:app:testDebugUnitTest`, `:app:lintDebug` and `:app:assembleDebug` pass; the APK contains all three ABIs of Stockfish, Fairy-Stockfish and the Rust core. On emulator `loke_test` (Pixel 5, API 35, x86_64), Home and computer setup render, a level-4 quick match accepts `e2e4`, and both `libstockfish.so` (Stockfish 17.1) and `libfairy_stockfish.so` (Fairy-Stockfish 141226) answer `uci`/`uciok` directly from the installed APK. Screenshots are in `docs/device-screenshots/` for Home, Play setup, the variant dialog, a quick match, Puzzles, Analysis, Theme picker and Openings. Remaining device QA: landscape, small-screen, dark-theme and TalkBack passes.
- **UI redesign (Implemented, build-verified, runtime QA pending)**: The complete native Compose UI now follows the supplied Google Stitch reference. Screens: Home (hero, quick match, mode tiles, daily puzzle, utilities), Play vs Computer, Over-the-Board game, Chess Clock, Puzzles, Openings, Game Analysis, Theme Picker, and More. Shared design system: `core/designsystem` (palettes, type, spacing, shapes, tinted surfaces, pill navigation, components). State wiring includes app-wide `LocalAppPreferences`, cancellable async jobs in Home/Analysis/Openings view models, puzzle solver-side/hint state, and per-side piece outlines for readable pieces on any board palette. Responsive layouts cover compact phones and wider tablets; edge-to-edge system bars are enabled.
- **Move analysis, classification, arrows & openings explorer (Implemented; emulator-verified)**: Game Analysis now runs a cancellable Stockfish review, classifies each move (Book/Brilliant/Great/Best/Good/Inaccuracy/Mistake/Blunder), shows per-side counts and average win-probability drop, and renders the evaluation bar, engine arrows and user annotations. The board supports Draw/Clear/Flip/Eval toggles; Eval hides the bar and engine arrows. `AnalysisViewModel.load()` is idempotent so a configuration change (for example light/dark mode) no longer restarts a completed review. Openings Explorer replays the bundled offline catalog and shows local continuations, with no online tabs, token field or network dependency. Both screens were checked on the emulator in light and dark mode; selected chips, depth/ECO text, move-list selection and the evaluation pill use theme-neutral `onSurface`/`onSurfaceVariant` colours for dark-mode contrast. Verification: `:app:testDebugUnitTest` and `:app:lintDebug` pass; `:app:assembleDebug` and emulator install succeed.
- **Phase 1 (Merged & Verified)**: Merged into `main` (`b75518c`). Android Debug CI (`49130367866`) and Android Release CI (`49134766593`) both pass on `main`. The earlier Flutter foundation remains untouched on `backup/flutter-foundation`; do not merge it.
- **Phase 2 Backend (Implemented locally in `:rust`, `:core:rust`, `:core:chess`, `:core:database`, `:app`)**: Strictly backend-only (no UI screens modified):
  - **Rust chess rules engine (`rust/lokeachess_core`)**: Powered by `shakmaty = "0.27"` and `pgn-reader = "0.26"`, exposed via `uniffi = "0.28.3"`. Covers legal move generation/validation, all piece movements, castling, en passant, promotions (Q/R/B/N), check, checkmate, stalemate, insufficient material, threefold/fivefold repetition, 50/75-move rules, FEN validation/generation, PGN parsing/export, and UCI line replay.
  - **UniFFI Kotlin bridge (`:core:rust`)**: `ChessCoreGateway` / `UniFFiChessCoreGateway` / `UnavailableChessCoreGateway` with typed `CoreError` mapping and `ChessModels.kt`.
  - **Game state & monotonic chess clock (`:core:chess`)**: `ChessGameEngine` (`LocalChessGameEngine`), `ChessClockController`, and `AndroidMonotonicTimeSource` (`SystemClock.elapsedRealtime()`). Supports two-player turns, undo/redo with full clock restoration, branching line truncation, pause/resume, lifecycle background/foreground pause/resume, timeout detection, resignation, draw agreement/claims, and restart restoration. Access via `AppContainer.chessGameEngine` (`activeGame: StateFlow<ChessGameState?>`, `clockFlow: StateFlow<ClockSnapshot>`).
  - **Room persistence (`:core:database`)**: `LokeachessDatabase` (v1, exported schema `core/database/schemas/com.lokeachess.core.database.LokeachessDatabase/1.json`, non-destructive `LokeachessMigrations`), `GameEntity`, `MoveEntity` (CASCADE delete on explicit `deleteGame`, `@Upsert` updates), `GameSettingsEntity`, `GameDao`, and `RoomGamePersistenceStore`.
- **Release APK filename**: Release CI stages `lokeachess-release.apk` and uploads the workflow artifact as `Lokeachess-Release-APK`, so GitHub Releases expose an installable `.apk` asset instead of an extensionless `Release` file. Verified by Android Release CI run `49271551040`; release `manual-22` contains `lokeachess-release.apk`.
- **Release CI manual APK attachment**: `android-release.yml` now attaches the signed release APK on manual `workflow_dispatch` runs. Optional `release_tag` input selects an existing/new release; otherwise it creates `manual-<run number>` at the dispatched commit. Tag pushes still attach to their `v*` tag. The temporary screenshot-capture change was reverted. Verified by Android Release CI run `49268090470`, which published release `manual-21` with the signed `Release` asset.
- **Twelve Stockfish levels & Fairy-Stockfish (Implemented locally; compile/test verified, CI pending)**: `DifficultyLevel` now exposes levels 1–12 with the calibrated Skill Level, MultiPV, move-time and thread values from the directive (default level 4). Fairy-Stockfish is vendored at commit `4779441312a5ddfbee5e340ce46a6b95d23cd421`; `scripts/build_fairy_stockfish_android.sh` packages `libfairy_stockfish.so` for arm64-v8a/armeabi-v7a/x86_64. `AndroidStockfishBinaryLocator` chooses Fairy for negative Skill Levels or non-standard variants and official Stockfish otherwise, and the engine restarts when the required binary changes. Both Android workflows build and verify both binaries. Bot names/ratings and `BotCatalog` were removed. Play setup now uses a 1–12 slider, White/Black/Random, time control, all variants, From Position FEN, practice mode and casual mode; all choices persist in `PlaySessionRepository`, and legacy `bot_id` values migrate to the nearest level. Casual games enable takebacks/redo and hints; practice mode reports the engine's preferred move. Verified locally with `cargo test` (25 passed), `:app:testDebugUnitTest`, `:app:lintDebug`, and `:app:compileDebugKotlin`; Android CI has not yet built the new native Fairy binary.
- **Staunty pieces (Implemented locally; compile/test verified)**: `PieceArt.kt` now renders the 12 Staunty vectors from Lichess (`public/piece/staunty`) as layered Compose paths. Colours come from `LocalBoardColors.whitePieceFill`, `blackPieceFill`, `pieceOutline` and `blackPieceOutline`; highlights/shadows are derived from those fills. Attribution and the full CC BY-NC-SA 4.0 text are in `third_party/staunty/` (author: sadsnake1). The old six piece-style options and their SharedPreferences keys were removed; legacy keys are cleared on startup. `:app:compileDebugKotlin` and `:app:testDebugUnitTest` pass locally; visual device QA is pending.
- **Variant & foundation expansion (Implemented locally; build/test/lint verified; Fairy now bundled)**: Added typed `ChessVariant` support across the Rust/UniFFI gateway (`variant_start_fen`, `inspect_variant_position`, `apply_variant_*`, `replay_variant_game_line`) using `shakmaty`'s variant feature. `LocalChessGameEngine` now persists variant/difficulty/draw-offer state, uses variant-aware move/replay calls, detects `VARIANT_WIN`/`VARIANT_DRAW`, supports draw offers/declines and rematch, and passes `UCI_Variant`/`UCI_Chess960` to Stockfish. Added 12 `DifficultyLevel`s and Fairy-Stockfish capability validation; Fairy-Stockfish is now bundled for variants and negative skill levels. Room schema is now v2 with a tested 1→2 migration for variant, difficulty, drop, draw-offer, orientation and symmetric-piece settings. Added `LokeTheme` (complete Material colour scheme + tints + board colours) and added board orientation and symmetric-piece settings. Play setup exposes variant/difficulty; Home/quick-match and game rematch preserve them. Verified locally with Rust tests, debug/release unit tests, lint, and debug/release APK builds; Android Debug CI run `49196257629` passed on `d374401`.
- **Phase 3/4 Backend Hardening & Readiness (Implemented locally; UNVERIFIED — cannot run `cargo`/`gradle`/git in this offline container)**:
  - **Stockfish UCI engine (`:core:stockfish`)**: `StockfishEngine` / `ProcessStockfishEngine` + `UciProtocolCodec`. Hardened search cancellation (`"stop"` sent once off caller thread via `stopScope`, `stopGraceTimeoutMs` forced transport close fallback if `"stop"` is ignored so searches never hang), strict UCI `bestmove`/`multipv`/`pv` validation, and `ucinewgame` emission when switching games.
  - **Game engine & clock hardening (`:core:chess`)**: Automatic flag-fall via `startClockTicker` now persists `TIMEOUT` immediately; restored `ONGOING` games with expired clocks transition to `TIMEOUT` and persist; `isHistoryLocked` prevents undo/redo after resign, timeout, or agreed/threefold/fifty-move draws (checkmate and stalemate remain unchanged); mid-search game termination aborts computer move application.
  - **Rust PGN security (`rust/lokeachess_core`)**: `export_pgn_game` validates header keys (`[A-Za-z0-9_]+`), rejects control characters (`\r`, `\n`, `\0`, etc.), escapes `\` and `"`, and validates result tags to block PGN header injection.
  - **Corrupt Room resilience & read-only catalogs (`:core:database`, `:app`)**: `RoomGamePersistenceStore` validates enums/clock configs/ply invariants defensively and skips corrupt rows without crashing; `SqliteOpeningCatalog` and `SqlitePuzzleCatalog` (in `CatalogModels.kt`, wired in `AppContainer.openingCatalog` / `AppContainer.puzzleCatalog`) provide `Dispatchers.IO` read-only SQLite access against existing schemas (returning `FileNotFoundException` cleanly when `puzzles.db` is absent).

- **Board & variant UI (Implemented locally; compile/test/lint verified)**: `ChessBoard` supports hint origin/target highlighting; game screens show Crazyhouse pockets and Three-check remaining checks alongside captures, legal destinations, last move, check and promotion. Orientation modes, coordinates, puzzle hints and analysis highlighting remain intact. `PocketRow` renders pocket counts with the active Staunty artwork. Device/emulator visual QA remains pending.
- **Engine crash repair (Implemented locally; unit tests, lint and emulator play verified)**: Cold-start engine races and missing-official-binary crashes are fixed. `AppContainer` warms the UCI engine at application start; `ProcessStockfishEngine.initialize` reuses a live process when the resolved binary path is unchanged and serialises session transitions with `sessionMutex`; `AndroidStockfishBinaryLocator` falls back to Fairy-Stockfish when `libstockfish.so` is absent; handshake/read timeouts tolerate slow emulator starts. `CrashLogger` persists uncaught exception traces and the theme screen can share the latest report. On the emulator, a level-4 quick match starts, `e2e4` is accepted, and Fairy-Stockfish replies `d5`. Visual QA for the remaining screens is still pending.
- **Tests & docs (Verified locally)**: Added 12-level calibration tests, Fairy binary-selection tests, official↔Fairy process-restart coverage, forced `UCI_Variant` reset coverage, legacy bot-to-level migration tests, play-session tests, Staunty vector completeness and obsolete-preference tests. Rust suite covers FEN validation, promotions, drops and variant rules (25 passing). Updated `PROGRESS.md`, `HANDOFF.md`, `README.md` and `docs/NATIVE_BUILD.md`; both native engine scripts were exercised locally and the debug APK contains all three ABI variants of `libstockfish.so` and `libfairy_stockfish.so`.

## Data
- `assets/themes/palettes.json`: 295 palettes (name, category, primary, accent, background, surface, text); 45 near-duplicates removed by `scripts/dedupe_palettes.py`, with before/after contact sheets and the full removed list in `docs/PALETTE_DEDUPE_REPORT.md`.
- `assets/data/puzzles.db`: SQLite, 50,000 puzzles (puzzles, themes, puzzle_themes) — **missing from this AI Studio container import snapshot**; exists in `Senior-Toasty/lokeachess` on GitHub (do not recreate, delete, or replace it)
- `assets/data/chess_openings.db`: SQLite, 3,690 named openings (eco, name, pgn, uci, epd). Names and moves only, no game statistics.

## Known issues and open points
- **UI runtime QA partially complete**: `compileDebugKotlin`, `testDebugUnitTest`, `lintDebug`, and `assembleDebug` pass locally. Portrait light-mode QA covers Home, Play setup, Theme picker, Game Analysis and Openings Explorer on a Pixel 5 API 35 emulator, including review completion, Eval/Flip toggles, local catalog navigation, theme search and the single-category full-row grid. The nine-item fix list adds capture-only effects, variant-aware analysis, the puzzle menu, offline-only explorer, pinned Start match, player-bottom orientation and the Lichess variant dialog; those paths are covered by unit tests and were exercised on the emulator where noted in PROGRESS.md. Landscape, small-screen, dark-theme recheck, and TalkBack QA remain. Emulator TCG can raise transient system ANRs while the engine works; wait and the UI recovers.
- **Phase 4 verification is current**: The workspace now has Rust, the Android SDK/NDK, Gradle caches and git. `cargo test`, `:app:testDebugUnitTest`, `:app:lintDebug` and `:app:assembleDebug` run locally; the debug APK is 223 MB because it bundles all three ABIs of Stockfish and Fairy-Stockfish.
- 50,000 puzzles is not unlimited (the Lichess puzzle database is CC0). `assets/data/puzzles.db` is missing from this container snapshot and must remain present in the repo/APK assets for runtime puzzle queries (`SqlitePuzzleCatalog` inspects existing columns via `PRAGMA table_info` at runtime).
- The opening explorer is intentionally offline-only and has no online statistics.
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
Read `rulestofollow.md` first. The current UI task is build-verified but not runtime-verified; run the app on an emulator/device and check Home, Play, Game, Clock, Puzzles, Openings, Analysis, and Theme screens in portrait, landscape, and dark theme before declaring the redesign complete. Do not recreate the Stitch UI or replace the design system. Preserve the existing backend, persistence, navigation, and preference wiring. Record honest test/build/device evidence in `PROGRESS.md`. Work directly on the checked-out branch; do not create branches or PRs unless the owner asks.
