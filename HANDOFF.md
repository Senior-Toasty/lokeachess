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
Phase 1 engineering foundation files have been authored and statically audited for CI/lint defects (Flutter Android project structure, `flutter_rust_bridge` Rust crate & config, Android Gradle/signing setup, modular core infrastructure for database/logging/errors/palettes/DI, automated unit/widget/Rust tests, and GitHub Actions debug & release workflows).

**Verification status (honest assessment):**
- **Actual GitHub Actions failed run logs could not be inspected from this environment**: `Senior-Toasty/lokeachess` is a private repository (unauthenticated GitHub API returned HTTP 404), and this container has no `.git` history, `gh` CLI, or GitHub token.
- **Static defects identified & fixed by inspection**:
  - `lib/app/bootstrap.dart`: removed unused `dart:async` import and fixed `prefer_const_declarations` lint (`flutter analyze --fatal-infos` compliance).
  - `test/core/palette_catalog_test.dart`, `test/core/database_manager_test.dart`, `test/app/lokeachess_app_test.dart`: added missing trailing commas (`require_trailing_commas` compliance).
  - `rust/src/lib.rs`: added `#[allow(warnings, clippy::all)]` on `mod frb_generated;` so `cargo clippy -- -D warnings` does not fail on generated code.
  - `.github/workflows/android-debug.yml` & `.github/workflows/android-release.yml`: added `gradle/actions/setup-gradle@v4` (`8.10.2`) and `android/gradlew` bootstrap before `flutter build apk`, switched `flutter_rust_bridge_codegen@2.9.0` to `cargo-binstall` with `cargo install` fallback, and quoted the `#` release title in `android-debug.yml`.
  - `scripts/generate_bridge.sh`: added `mkdir -p "$ROOT_DIR/lib/src/rust"` before `flutter_rust_bridge_codegen generate` because `flutter_rust_bridge_codegen` canonicalizes `dart_output` (`lib/src/rust`) prior to generating files and fails on fresh checkouts if the directory does not exist.
  - `scripts/build_rust_android.sh`: added explicit `ANDROID_NDK_HOME` / `NDK_HOME` validation.
  - Flutter 3.50 compatibility (`flutter analyze --fatal-infos` fixes): added `material_ui: ^1.13.0` to `pubspec.yaml`, migrated `lib/app/lokeachess_app.dart` to `package:material_ui/material_ui.dart`, switched `lib/app/bootstrap.dart` to `package:flutter/widgets.dart`, removed redundant `dart:ui` import in `lib/core/assets/palette_catalog_loader.dart`, and imported `package:flutter/foundation.dart` for `FlutterError` in `test/app/lokeachess_app_test.dart` and `test/core/database_manager_test.dart`.
- `flutter_rust_bridge_codegen generate`, `flutter analyze`, `flutter test`, `cargo test`, `cargo ndk` Android builds, `flutter build apk --debug`, `flutter build apk --release`, and GitHub Actions workflow runs have **not yet been executed** here because Flutter SDK, Dart SDK, Rust/Cargo, Java, and Android SDK/NDK are not installed in this container.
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
