# APK size and the chess sound system

Two passes. Both were measured on this container with `./gradlew assembleDebug assembleRelease`;
the numbers are unsigned local builds, and the Rust strip was confirmed against the CI artifact.

## 1. Size

| build | original | after pass 1 | after pass 2 |
| --- | --- | --- | --- |
| release (unsigned) | 20,200,102 B | 11,809,148 B | 8,600,710 B |
| debug (local) | 37,320,685 B | 29,602,870 B | ~25.9 MB |

Release is 11,599,392 B smaller than the original (-57.4 %), of which pass 2 contributes
3,208,438 B (-27.2 % against pass 1). Debug totals move by hundreds of kilobytes between builds
because it carries 24 dex files, so only the release figure is compared row to row.

### 1.1 Where pass 2 took the bytes

| part | pass 1 | pass 2 | change |
| --- | --- | --- | --- |
| both catalogs in `assets/` | 6,210,930 B | 3,174,108 B | -3,036,822 B |
| `lib/*/liblokeachess_core.so` (3 ABIs) | 1,350,932 B | 1,175,164 B | -175,768 B |
| `res/raw` (chess sounds) | 73,056 B, 8 files | 64,347 B, 11 files | -8,709 B, 3 new sounds |
| `classes*.dex` | 1,753,619 B | 1,766,067 B | +12,448 B for the decompressor |

The four changes account for 3,208,851 B; the measured APK is 413 B smaller than that prediction,
which is zip alignment and the noise of one R8 pass against another.

### 1.2 The catalogs ship as xz

The puzzle catalog is 13.6 MB of SQLite and was 6.0 MB deflated inside the APK. Deflate cannot
reach back far enough into a 13.6 MB file to exploit its redundancy; xz with a 4 MiB dictionary
reaches 3.0 MB on the same bytes:

| catalog | source | in the APK | |
| --- | --- | --- | --- |
| `puzzles.db` | 13,643,776 B | 3,042,516 B | xz, 4.6 s to compress here |
| `chess_openings.db` | 847,872 B | 131,592 B | xz |

`assets/data/*.db.xz` are stored uncompressed (`androidResources { noCompress += "xz" }`), because
deflating an xz stream again saves nothing. `ReadOnlyAssetDatabaseOpener` decompresses the stream
into the install-stamped copy it already managed:

* `core/database` depends on `org.tukaani:xz` (public domain, no transitive dependencies, ~12 KB of
  dex) and reads the asset through `XZInputStream` with a 64 MiB memory cap, well above the 4 MiB
  dictionary the encoder uses and low enough to refuse a hostile asset;
* the extraction still goes to a temp file and is renamed into place, so an interrupted or
  truncated decompression never leaves a half-written catalog under the real name;
* the XZ stream carries its own checksum, so a damaged asset fails the open instead of producing a
  database that answers wrongly. `CatalogAssetExtractionTest` covers that case;
* the cost is paid once per install: the decompression of the 13.6 MB catalog takes 0.15 s on this
  x86_64 container and will take roughly 0.5-1.5 s on a phone, on the IO dispatcher, behind the
  same first-open path that used to copy the file.

The uncompressed databases live in `catalogs/` as the source of truth (they are no longer inside
the packaged asset directory). `python3 scripts/compress_catalogs.py` rebuilds the two `.xz`
assets and `--check` verifies them byte for byte.

### 1.3 The Rust libraries are stripped

`liblokeachess_core.so` shipped with its `.symtab` and `.strtab` intact, which no Android build
needs. `scripts/build_rust_android.sh` now passes `-C strip=symbols` to the `cargo ndk` step:

| ABI | unstripped | stripped | installed |
| --- | --- | --- | --- |
| arm64-v8a | 1,899,240 B | 1,518,624 B | -380,616 B |
| armeabi-v7a | 1,608,832 B | 1,311,424 B | -297,408 B |
| x86_64 | 1,856,464 B | 1,579,952 B | -276,512 B |

954,536 B less on disk after install, 175,768 B less in the release APK (symbol names are
repetitive text, so deflate already handled most of them). The strip is applied to the Android
build only: step 1 of the same script builds a host library for `uniffi-bindgen`, which locates the
`UNIFFI_META_*` statics through the symbol table and cannot read a stripped library.

`libfairy_stockfish.so` was already stripped by its own build script and needed nothing.

### 1.4 The audio format follows the sound

The generator now writes whichever format is smaller for each asset: 16 kHz mono Vorbis for
anything long enough to pay for the Vorbis headers, PCM for the short transients.

| sound | asset | size | SNR |
| --- | --- | --- | --- |
| `MOVE` | `chess_move.wav` | 2,444 B | lossless |
| `CAPTURE` | `chess_capture.wav` | 3,084 B | lossless |
| `CASTLE` | `chess_castle.wav` | 5,324 B | lossless |
| `INVALID` | `chess_invalid.wav` | 2,764 B | lossless |
| `CHECK` | `chess_check.ogg` | 5,219 B | 40.2 dB |
| `CHECKMATE` | `chess_checkmate.ogg` | 7,490 B | 42.4 dB |
| `PROMOTION` | `chess_promotion.ogg` | 6,275 B | 39.9 dB |
| `GAME_START` | `chess_game_start.ogg` | 5,824 B | 42.4 dB |
| `EXPLOSION` (1 of 3) | `chess_explosion_1.ogg` | 8,592 B | 37.0 dB |
| `EXPLOSION` (1 of 3) | `chess_explosion_2.ogg` | 9,446 B | 36.4 dB |
| `EXPLOSION` (1 of 3) | `chess_explosion_3.ogg` | 7,885 B | 37.0 dB |

11 assets, 64,347 B, against 73,056 B for the previous eight. `--check` re-synthesises every file,
compares it with the checked-in one and prints the measured signal-to-noise ratio of the lossy ones,
so the encoding settings are part of the reproducible output rather than a manual step.

### 1.5 Pass 1, for reference

* The catalogs stopped being stored raw: `noCompress += listOf("db")` was removed and the copy is
  keyed by an install stamp instead of by comparing lengths (a deflated asset does not report the
  length of the file it produces). Pass 2 replaced the deflated catalog with an xz one, so the
  stamp and its consequences still apply: extract once, re-extract after an update, drop the old
  copies, treat a zero-length leftover as missing.
* `ndk.abiFilters = ["arm64-v8a", "armeabi-v7a", "x86_64"]`, which dropped the dead `armeabi`,
  `mips`, `mips64` and `x86` copies of JNA's `libjnidispatch.so`.

### 1.6 What is left

The release APK is now 3.19 MB of catalogs, 3.23 MB of native code, 1.77 MB of dex and 0.37 MB of
resources. Further reduction means changing data or delivery rather than build settings: a smaller
puzzle database, an xz dictionary larger than 4 MiB (a few more hundred KB for a much bigger decode
buffer), or per-ABI splits (an AAB, which this project does not publish). None of that was
attempted.

## 2. Chess sounds

### 2.1 Assets

Eleven sounds in `app/src/main/res/raw`, all synthesised, never sampled:
`scripts/generate_chess_sounds.py` builds them from sine partials and shaped noise, and the
checked-in files are reproducible (`--check`). `NOTICE` records the CC0-1.0 dedication.

| event | when it plays |
| --- | --- |
| `MOVE` | a quiet move, a drop, or a duck placement |
| `CAPTURE` | a capture, including en passant |
| `CASTLE` | castling |
| `PROMOTION` | a promotion, including a promotion capture |
| `CHECK` | a move that gives check |
| `CHECKMATE` | checkmate (also a variant win) |
| `EXPLOSION` | an atomic capture: the destination square and its neighbours are removed |
| `INVALID` | a refused action: an enemy piece that cannot be taken, an illegal duck square, an illegal drop |
| `GAME_START` | a new game, rematch, or a different game loaded on the board |

### 2.2 The explosion

Atomic chess already draws the blast on the board (`AtomicExplosionOverlay`, 600 ms). The sound is
built the same way the board effect is: the same event, one audio layer.

* **Synthesis.** A pitched body that falls from 86-124 Hz to roughly a third of its pitch, a
  broadband crack at the onset, and a debris tail of filtered noise bursts. The three variations
  differ in body pitch, length (500, 580, 700 ms), crack weight and debris seed; measured
  correlation between them is close to zero, so a run of captures does not sound like one file on
  repeat. All three peak at 0.45, the same ceiling as every other asset, so the blast is not louder
  than the board.
* **Which move.** `ChessSoundRules.forMove(move, status, variant)` treats a capture in
  `ChessVariant.ATOMIC` as an explosion, including an en passant capture (the capturing pawn lands
  on an empty square, so the captured piece, not the destination, decides). Every other variant
  keeps `CAPTURE`. A mating explosion still returns `CHECKMATE`, because the end of the game has to
  stay audible.
* **Rotation.** `SoundVariationPicker` starts at a cursor, walks forward through the variations and
  skips the one that played last, so the order is stable in tests and never repeats back to back.
* **Overlap.** The player holds an explosion for 120 ms instead of the 30 ms every other sound
  uses; a second 600 ms blast on top of the first only muddies it. The board overlay runs 600 ms,
  so the longest variation (700 ms) is the only one that outlives its own animation, which is
  deliberate: the debris settles after the squares are gone.
* **Setting.** "Explosion sounds" (default on) sits under "Chess sounds" and is disabled while
  sounds are off. Turning it off plays the ordinary capture sound instead of silence, so the player
  still hears that something was taken.

### 2.3 Playback

`ChessSoundPlayer` (`app/.../audio/ChessSoundPlayer.kt`) wraps a `SoundPool`:

* every sample is loaded once at construction (`maxStreams = 3`,
  `USAGE_GAME`/`CONTENT_TYPE_SONIFICATION`) so a move never waits for a file read; a sample that has
  not finished decoding is skipped instead of queued late;
* the same sound cannot start twice inside its own repeat window (30 ms, 120 ms for explosions),
  which absorbs duplicate state emissions without affecting real play;
* `configure(enabled, volume, explosions)` is fed from the saved preferences, volume is clamped to
  `0..1`, and a volume at or below 0.01 is silent;
* `pause()`/`resume()` follow the app lifecycle (`GameViewModel.onAppBackgrounded/Foregrounded`), so
  nothing plays while the app is in the background and the current sample stops;
* `release()` runs from `ViewModel.onCleared()`, and the player is created per screen from
  `LocalContext`, so the audio resources do not outlive the screen.

### 2.4 What decides the sound

`ChessSoundRules` is free of Android types and tested directly:

* `forMove(move, status, variant)` returns the most significant event of one move:
  checkmate > check > promotion > castling > explosion > capture > move.
* `forTransition(before, after, firstEmission)` compares two `ChessGameState` values and returns
  `null` for anything that is not an event: the state the screen starts with (a restored game),
  clock ticks, undo/redo, and a null game. A different game id is a new game; more moves than before
  is a played move. Because it is driven by the game state itself, a human move, a premove, a
  computer move, a drop and a duck placement all sound exactly once.

`INVALID` is the only sound not derived from the game state: it comes from the taps the view model
refuses.

### 2.5 Settings

`AppPreferences` carries `moveSounds`, `soundVolume` (default 0.7) and `explosionSounds` (default
true). "Board and app settings" shows "Chess sounds", "Sound volume" and "Explosion sounds"; the
volume slider and the explosion switch are disabled while sounds are off. The clock screen's sound
toggle writes the same preference, so both screens agree.

## 3. Tests

| suite | covers |
| --- | --- |
| `ChessSoundRulesTest` (19) | every event, precedence between them, atomic captures (including en passant) against the other variants, and the transition rules |
| `ChessSoundPlayerTest` (14) | volume reaching the backend, mute switch, zero volume, clamping, pause/resume, duplicate suppression, explosion switch and fallback, variation rotation |
| `SoundVariationPickerTest` (6) | rotation order, no back-to-back repeat, single variation, cursor wrap, empty list |
| `GameSoundTest` (12) | the wiring through `GameViewModel`, including an atomic capture exploding and the switch falling back to the capture click |
| `AppPreferencesTest` (+2) | explosion default, persistence, independence from the sound switch (plus the earlier volume cases) |
| `CatalogAssetExtractionTest` (6) | extract once from the xz asset and reuse, update re-extracts and drops the old copy, empty leftover replaced, uncompressed asset still accepted, truncated asset fails cleanly, missing asset fails |

`FakeChessGameEngine` (with `fakeGame`) lives in its own file so the premove and sound tests share
one fake instead of two copies.

## 4. Verification

```
./gradlew test lintDebug assembleDebug assembleRelease   # BUILD SUCCESSFUL
```

* 858 unit tests across debug and release (429 per variant: app 309, core/chess 61, core/database
  16, core/designsystem 17, core/rust 3, core/stockfish 22, core/navigation 1), 0 failures, 0
  skipped. That is 26 more per variant than before this pass, all listed above.
* `:app:lintDebug`: 0 errors, 52 pre-existing warnings, none from the new code.
* Release APK contains all eleven audio assets, both `.xz` catalogs (stored, not deflated again)
  and no `.db` file.
* `python3 scripts/generate_chess_sounds.py --check` and `python3 scripts/compress_catalogs.py
  --check` report no problems.
* Android Debug CI `50410597771` on `0ecdd72`: success, including `cargo test`, the Rust Android
  build with the strip, the Stockfish builds, the UniFFI verification, the unit tests, lint and the
  debug APK. The artifact's `liblokeachess_core.so` sizes match the stripped figures above.
* No Rust source changed, so `cargo test` was not re-run locally; CI ran it.

## 5. Not verified

No device or emulator is attached to this container, so:

* nothing about the sounds was heard. Whether the explosion sits right against the 600 ms board
  overlay, how it sounds on a phone speaker, and how it behaves when another app holds the audio
  focus are open;
* the new APK was not installed. The first-open decompression of the 13.6 MB catalog has a measured
  cost of 0.15 s here and an estimated 0.5-1.5 s on a phone, but that estimate is not a measurement;
* the size figures are local unsigned builds, plus the CI debug artifact for the strip. A signed
  release built by CI will differ by a few kilobytes.
