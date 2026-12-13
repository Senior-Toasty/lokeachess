# HANDOFF

Read this, PROGRESS.md and rulestofollow.md before doing anything.

## Project
Lokeachess: a private Android chess app for two people. It must be beautiful and fast.
Stack: Flutter (UI) + Rust (heavy work via `flutter_rust_bridge`). Native C++ Stockfish integration is planned for Phase 3. UI designs will come from Google Stitch (not added yet).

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
Phase 1 engineering foundation files have been authored (Flutter Android project structure, `flutter_rust_bridge` Rust crate & config, Android Gradle/signing setup, modular core infrastructure for database/logging/errors/palettes/DI, automated unit/widget/Rust tests, and GitHub Actions debug & release workflows).

**Verification status (honest assessment):**
- The Phase 1 codebase was authored in an environment without Flutter SDK, Dart SDK, Rust/Cargo, Android SDK/NDK, or GitHub repository credentials.
- `flutter_rust_bridge_codegen generate`, `flutter analyze`, `flutter test`, `cargo test`, `cargo ndk` Android builds, `flutter build apk --debug`, `flutter build apk --release`, and GitHub Actions workflow runs have **not yet been executed**.
- `assets/data/puzzles.db` (50,000 puzzles) was not present in the imported workspace snapshot (only `assets/data/chess_openings.db` and `assets/themes/palettes.json` were present); ensure `assets/data/puzzles.db` remains intact in the `Senior-Toasty/lokeachess` repository before building.

## Data
- `assets/themes/palettes.json`: 340 palettes (name, category, primary, accent, background, surface, text)
- `assets/data/puzzles.db`: SQLite, 50,000 puzzles (puzzles, themes, puzzle_themes) *(not present in the AI Studio import snapshot; verify on the repo branch)*
- `assets/data/chess_openings.db`: SQLite, 3,690 named openings (eco, name, pgn, uci, epd). Names and moves only, no game statistics.

## Known issues and open points
- `flutter_rust_bridge_codegen generate` must be run in a Flutter + Rust environment to generate the version-matched `rust/src/frb_generated.rs` and `lib/src/rust/frb_generated*.dart` bindings (see `docs/RUST_BRIDGE.md`).
- Release signing requires configuring GitHub Secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) in `Senior-Toasty/lokeachess`.
- 50,000 puzzles is not unlimited. Decide how to get more (the Lichess puzzle database is CC0).
- Explorer statistics need the Lichess API, which requires a login token.
- `chessground`, `dartchess` and `multistockfish` are GPL-3.0. Sharing the app means sharing source under GPL.
- The data files came from an old Lichess Mobile based project (GPL-3.0). Do not copy its code; the owner wants a fresh start.
- No Firebase configuration or accounts exist yet.

## Team Structure & Who Does What

### ChatGPT — Architect and Project Coordinator
- Architecture and planning.
- Development prompts.
- Task coordination.
- Reviewing agent reports.
- Verifying completed work.
- Managing phase progression.

### OpenHands — UI/UX Engineer
- Flutter UI implementation.
- Google Stitch design implementation.
- Screens and widgets.
- Themes and visual consistency.
- Responsive layouts.
- UI animations.

### Gem — Backend and Engineering Lead
- Flutter foundation.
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
Start at the first unchecked item in `PROGRESS.md`. Work on a dedicated feature branch, never push directly to `main`, open a pull request when done, and update `HANDOFF.md` and `PROGRESS.md` with honest test and build evidence.

Before starting Phase 2 UI work, verify Phase 1 completely:
1. Run `scripts/generate_bridge.sh` (`flutter_rust_bridge_codegen generate`).
2. Run `scripts/build_rust_android.sh` to compile Android `.so` libraries via `cargo-ndk`.
3. Run `flutter analyze`, `flutter test`, `cargo test --manifest-path rust/Cargo.toml`, and `flutter build apk --debug`.
4. Configure release keystore GitHub Secrets and verify both debug and release GitHub Actions workflows pass.
