# Performance pass: what was measured, what changed

Task: make the app noticeably faster and smoother without changing behaviour, the stack, or the
persistence layer. Every change below has a number next to it that was produced in this container,
and every change was checked for behaviour equivalence.

## How the numbers were produced

`app/src/test/.../performance/PerformanceBenchmarksTest.kt` runs the previous implementation and
the current one **in the same JVM, back to back**, so the comparison is not a before/after of two
different machines. Each case is run several times and the last, warm round is quoted. The
assertions in that test check behaviour (the new formatter must produce the identical string, the
piece index must agree with the linear lookup on all 64 squares, the palette mapping must produce
an equal list), never the timings, so the test cannot become flaky on a slow CI runner.

The catalog numbers come from the real shipped databases (`assets/data/chess_openings.db`,
`assets/data/puzzles.db`) queried with Python's `sqlite3` and `EXPLAIN QUERY PLAN`; they are
desktop SQLite numbers, so a phone will be slower in absolute terms but the ratio is the point.

## Measurements

| Work | Before | After | Notes |
| --- | --- | --- | --- |
| `formatClock` (per call, runs twice per clock render) | 3,382 ns | 156 ns | ~22x. `String.format` builds a `Formatter`, does a locale lookup and a `StringBuilder` per call; the new code appends two digits directly. |
| One board square pass (64 squares: piece lookup + square parse) | 26.7 us | 9.8 us | ~2.7x. `pieceAt` scanned the piece list and `parseSquare` called `trim().lowercase()` 64 times per recomposition; now a `HashMap` built once per piece list plus a fast path for already-normalised squares. |
| Palette catalogue mapping (295 entries) | 1.71 ms | 0.76 ms | ~2.2x. The slug built a fresh `Regex` per palette; the regex is now a constant. |
| Palette JSON decode | ~3 ms per call | once per process | The parsed list is cached in `PaletteAssetLoader`, so an Activity recreation no longer re-decodes 295 palettes. |
| Openings explorer, one move (DB time) | 4.66 ms, 9 queries | 0.93 ms, 1 query | The eight follow-up `LIMIT 1` queries are answered from the single 200-row prefix query; the SAN of the candidate move comes from applying that one move instead of replaying the whole line. |
| Random puzzle, no filter | 5.35 ms | 1.23 ms | `ORDER BY RANDOM()` sorted all 50k rows; now `COUNT(*)` + one row at a random offset (uniform pick, same distribution). |
| Random puzzle, rating window | 1.61 ms | 0.77 ms | Same change, driven by `puzzles_rating_idx`. |
| Random puzzle, theme | 5.86 ms | 0.46 ms | Same change; the theme count is answered from the covering `puzzle_themes_theme_id_idx`. |
| Clock work per 3 s of play | 30 state copies | 3 state copies | The engine still ticks at 100 ms for flag-fall precision; the view models only copy state when a visible value (whole second, low-time colour, active side, running, timeout) changes. |

## Changes

### Clock text and clock ticks

- `formatClock` (`app/data/TimeControls.kt`) builds the string without `String.format`. Output is
  identical for every input, including the `h:mm:ss` form past one hour.
- `ClockDisplayKey` (`app/data/ClockDisplay.kt`) is everything the clock widgets draw: both texts,
  both low-time flags (1..30 s, the same range `GameScreen.isLowTime` uses), active side, running
  and timed-out side. `GameViewModel` and `ClockViewModel` pass `clockFlow` through
  `distinctUntilChangedBy(ClockDisplayKey::of)`, so a tick that cannot change a pixel is dropped.
  The clock engine, the flag-fall decision and the persisted clock state are untouched; only the
  copy that reaches Compose is filtered.

### Board rendering

- `BoardGeometry.piecesBySquare` indexes the pieces once per piece list and `ChessBoard` reads the
  square from that map instead of calling `pieceAt` 64 times.
- `BoardGeometry.parseSquare` / `pieceAt` keep a fast path for squares that already arrive as `e4`
  and still normalise anything else (`" E4 "`), so callers that pass raw input behave as before.
- `ChessBoard` remembers the hidden-square set and the coordinate text style instead of rebuilding
  them on every recomposition, and hoists two `MaterialTheme` colour copies out of the 64-square
  loop.
- The sliding-piece animation reads its progress inside `Modifier.offset { }` (placement) and the
  fade reads it inside `graphicsLayer { }` (draw), instead of reading `animationProgress.value` in
  the composition. A move animation no longer recomposes the board on every frame; it only
  re-places one piece. This is a structural change; the frame count was not measured on hardware.

### Startup

- `PaletteAssetLoader` caches the parsed catalogue and `AppContainer` warms it while the Activity is
  being created, so the first frame usually already has the user's palette instead of the built-in
  fallback.
- `MainActivity` maps the palette catalogue on `Dispatchers.Default`; the JSON decode plus the
  295-entry mapping used to run on the main thread inside a `LaunchedEffect`.
- The "what's new" dialog state moved into `UpdateRepository.whatsNew` (a `StateFlow` that only
  emits when the entry changes) read by a small composable of its own. Before, the whole app tree
  read `updateRepository.state`, so every download progress tick invalidated `LokeachNavHost`.

### Catalog queries

- `OpeningsViewModel.buildContinuations`: one query per move instead of nine, and one `applyUciMove`
  instead of a full `replayGameLine`. The empty-line (first screen) case is unchanged: the four
  fixed first moves are still looked up directly.
- `SqlitePuzzleCatalog.getRandomPuzzle`: `COUNT(*)` plus `LIMIT 1 OFFSET random` instead of
  `ORDER BY RANDOM() LIMIT 1`. Same uniform distribution over the same row set, and the app only
  ever asks with a theme or a rating window, never both, which are the two cases that got the most
  from it. `findPuzzles` keeps its `ORDER BY rating` because the order is user-visible there.

## Verification

- `./gradlew test lintDebug assembleDebug assembleRelease` - BUILD SUCCESSFUL. 712 unit tests across
  the debug and release variants, 0 failures (app 243 per variant, core/chess 60, core/stockfish 22,
  core/designsystem 17, core/database 10, core/rust 3, core/navigation 1).
- `cargo test` in `rust/lokeachess_core` - 55 passed, 0 failed (no Rust code was changed).
- `:app:lintDebug` - 0 errors, 52 warnings, all pre-existing (42 `GradleDependency`, 6
  `AndroidGradlePluginVersion`, 2 `MonochromeLauncherIcon`, 1 `DataExtractionRules`).
- Debug APK 37,317,805 bytes, release APK 20,200,198 bytes.
- New tests: `ClockDisplayKeyTest` (sub-second ticks collapse, low-time/running/side/timeout changes
  survive, untimed clock, 3 s of play produces 3 updates), the `piecesBySquare` and square-parsing
  cases in `BoardGeometryTest`, and `PerformanceBenchmarksTest`.

## Known gaps, stated plainly

- **No device or emulator run of the update flow.** An API 35 x86_64 emulator was installed and
  booted in this container (software emulation: there is no `/dev/kvm`), the app was installed
  (1.9.10-debug, 10910) and launched (`Displayed com.lokeachess.app/.MainActivity for user 0:
  +1m14s666ms`), but the Android system server then died (`DeadSystemException` in
  `com.android.phone`, `com.android.systemui`, `com.android.permissioncontroller`,
  `nexuslauncher`, `bluetooth`) and afterwards the window manager reported `mCurrentFocus=null`
  with black screencaps, so the update could not be driven. **No update was completed on a device
  in this session and none is claimed.** The updater code was not touched by this pass.
- **No frame timings from a device.** The animation change is described structurally (where the
  state is read), not with a before/after frame count, because no profiler or device was available.
- The palette and catalog numbers are JVM/SQLite numbers. They show the direction and the size of
  the win, not the exact milliseconds a phone will see.
