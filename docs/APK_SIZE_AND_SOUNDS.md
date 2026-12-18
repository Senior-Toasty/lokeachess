# APK size reduction and the chess sound system

Two changes from the same pass: the APK is smaller, and the board makes chess sounds.
Both were measured on this container (`./gradlew assembleDebug assembleRelease`).

## 1. APK size

| build | before | after | saved |
| --- | --- | --- | --- |
| release (unsigned, compressed) | 20,200,102 B | 11,809,148 B | 8,390,954 B (-41.6 %) |
| debug | 37,320,685 B | 29,602,870 B | 7,717,815 B (-20.7 %) |

The sound assets add 73,056 B, so the reduction is the net effect of the two build changes below.
Debug carries 23 dex files in this configuration and its total moves by a few hundred kilobytes
between builds, so the release number is the one to compare.

### 1.1 The bundled catalogs are compressed again

`assets/data/puzzles.db` is 13.6 MB of the old 20.2 MB release APK and was stored **uncompressed**
because `app/build.gradle.kts` had `androidResources { noCompress += listOf("db") }`. That rule
existed so the first-run copy could validate the extracted file by comparing its length with the
asset length, which is the usual way to know an interrupted copy must be redone.

The rule is gone: the APK now deflates the catalogs (`puzzles.db` 13,643,776 B -> 6,044,586 B,
`chess_openings.db` 847,872 B -> 166,344 B in the release APK). A deflated asset reports a length
that is not the length of the file it produces, so the length check is replaced by an install
stamp.

`ReadOnlyAssetDatabaseOpener` extracts to
`noBackupFilesDir/catalog/<install-stamp>-<asset name>`, where the stamp is the APK's
modification time (injectable for tests). Consequences:

* first open after install/update extracts once, atomically (temp file + rename), then reuses the
  copy;
* an app update produces a new stamp, so the new catalog is extracted and every other copy of that
  asset is deleted (the old copies would otherwise pile up in `noBackupFilesDir`);
* a zero-length leftover is treated as missing and re-extracted;
* the copy is still only read, never written, by the catalogs.

`CatalogAssetExtractionTest` drives the real extraction with a real SQLite file: extract once and
reuse (the asset is opened exactly once), update extracts again and leaves a single copy, and an
empty leftover is replaced.

### 1.2 Only the supported ABIs are packaged

`ndk.abiFilters = ["arm64-v8a", "armeabi-v7a", "x86_64"]`. The Rust core and both Stockfish builds
only exist for those three, so the `armeabi`, `mips`, `mips64` and `x86` copies of JNA's
`libjnidispatch.so` were dead weight: no device that runs `minSdk 24` can load them, and the other
native libraries were absent for those ABIs anyway. `lib/` in the release APK is 3,257,877 B
(arm64-v8a 1,137,577 B, armeabi-v7a 1,098,519 B, x86_64 1,168,142 B).

### 1.3 What is left, and what could come next

The release APK is dominated by `puzzles.db` (6.0 MB deflated) and the three ABIs of native code
(~3.3 MB). Further reduction would mean changing data or delivery rather than build settings:
shrinking the puzzle database itself, or splitting the APK per ABI (an AAB, which this project
does not publish). Neither was attempted here.

## 2. Chess sounds

### 2.1 Assets

Eight sounds in `app/src/main/res/raw` (16 kHz, 16-bit mono PCM, peak 0.45, 73,056 B total):

| event | asset | when it plays |
| --- | --- | --- |
| `MOVE` | `chess_move.wav` | a quiet move, a drop, or a duck placement |
| `CAPTURE` | `chess_capture.wav` | a capture, including en passant |
| `CASTLE` | `chess_castle.wav` | castling |
| `PROMOTION` | `chess_promotion.wav` | a promotion, including a promotion capture |
| `CHECK` | `chess_check.wav` | a move that gives check |
| `CHECKMATE` | `chess_checkmate.wav` | checkmate (also a variant win) |
| `INVALID` | `chess_invalid.wav` | a refused action: an enemy piece that cannot be taken, an illegal duck square, an illegal drop |
| `GAME_START` | `chess_game_start.wav` | a new game, rematch, or a different game loaded on the board |

They are not sampled from a sound library. `scripts/generate_chess_sounds.py` synthesises them from
sine partials and shaped noise (a noise attack over a short low body for a piece landing, two
clicks for castling, a rising minor third for check, a falling three-note figure for mate, an
arpeggio for promotion, a dull short buzz for a refusal) and the checked-in files are reproducible
byte for byte (`python3 scripts/generate_chess_sounds.py --check`). `NOTICE` records the CC0-1.0
dedication.

### 2.2 Playback

`ChessSoundPlayer` (`app/.../audio/ChessSoundPlayer.kt`) wraps a `SoundPool`:

* all eight samples are loaded once at construction (`maxStreams = 3`,
  `USAGE_GAME`/`CONTENT_TYPE_SONIFICATION`) so a move never waits for a file read; a sample that has
  not finished decoding is skipped instead of queued late;
* the same sound cannot start twice within 30 ms, which absorbs duplicate state emissions without
  affecting real play;
* `configure(enabled, volume)` is fed from the saved preferences, volume is clamped to `0..1`, and a
  volume at or below 0.01 is silent;
* `pause()`/`resume()` follow the app lifecycle (`GameViewModel.onAppBackgrounded/Foregrounded`), so
  nothing plays while the app is in the background and the current sample stops;
* `release()` runs from `ViewModel.onCleared()`, and the player is created per screen from
  `LocalContext`, so the audio resources do not outlive the screen.

### 2.3 What decides the sound

`ChessSoundRules` is free of Android types and tested directly:

* `forMove(move, status)` returns the most significant event of one move: checkmate > check >
  promotion > castling > capture > move.
* `forTransition(before, after, firstEmission)` compares two `ChessGameState` values and returns
  `null` for anything that is not an event: the state the screen starts with (a restored game),
  clock ticks, undo/redo, and a null game. A different game id is a new game; more moves than before
  is a played move. Because it is driven by the game state itself, a human move, a premove, a
  computer move, a drop and a duck placement all sound exactly once.

`INVALID` is the only sound not derived from the game state: it comes from the taps the view model
refuses (an enemy piece that is not a legal destination, an illegal duck square, an illegal drop).

### 2.4 Settings

`AppPreferences.soundVolume` (`sound_volume`, default 0.7) sits next to the existing `moveSounds`
switch (`move_sounds`). "Board and app settings" shows "Chess sounds" and a "Sound volume" slider
with a percentage; the slider is disabled while sounds are off. The clock screen's sound toggle
writes the same preference, so both screens agree.

## 3. Tests

| suite | covers |
| --- | --- |
| `ChessSoundRulesTest` (12) | every event, precedence between them, and the transition rules (first emission, new game, played move, clock tick, undo, null game) |
| `ChessSoundPlayerTest` (9) | volume reaching the backend, default volume, mute switch, zero volume, clamping, pause/resume, duplicate suppression, independence of different sounds, release |
| `GameSoundTest` (9) | the wiring through `GameViewModel`: first state silent, a played move sounds once, capture/check selection, new game, invalid attempt, silent deselect, sounds off, saved volume, background pause and foreground resume |
| `AppPreferencesTest` (+3) | volume default, persistence across a restart, clamping |
| `CatalogAssetExtractionTest` (3) | extract once and reuse, update re-extracts and drops the old copy, empty leftover replaced |

`FakeChessGameEngine` (with `fakeGame`) moved out of `GamePremoveTest` into its own file so the
premove and sound tests share one fake instead of two copies.

## 4. Verification

```
./gradlew test lintDebug assembleDebug assembleRelease   # BUILD SUCCESSFUL
```

* 806 unit tests across debug and release (403 per variant: app 286, core/chess 61, core/stockfish
  22, core/database 13, core/designsystem 17, core/rust 3, core/navigation 1), 0 failures, 0
  skipped. That is 36 more per variant than before this pass, all of them listed above.
* `:app:lintDebug`: 0 errors, 52 pre-existing warnings (42 `GradleDependency`, 6
  `AndroidGradlePluginVersion`, 2 `MonochromeLauncherIcon`, 1 `DataExtractionRules`, 1
  `AutoboxingStateCreation`, 1 `UseOfNonLambdaOffsetOverload`). No warning comes from the new code.
* Release APK contains all eight `.wav` files, so `shrinkResources` kept them.
* No Rust was changed, so `cargo test` was not re-run for this pass.

## 5. Not verified

No device or emulator is attached to this container, so nothing about the sounds was heard and the
new APK was not installed. Specifically not verified: how the sounds sit against music and speech on
a real speaker, latency from tap to sound on hardware, behaviour when another app holds the audio
focus, and whether the size figures match a signed release built by CI. The measurements above come
from local unsigned builds of this working tree.
