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
Phase 1 native Kotlin (Jetpack Compose, Material 3, Navigation Compose, Gradle Kotlin DSL) and Rust (`lokeachess_core` + `uniffi-bindgen` 0.28.3) modular foundation and GitHub Actions CI workflows (`.github/workflows/android-debug.yml`, `.github/workflows/android-release.yml`) are in place. Android Debug CI passes on `e47afa3`. Local Release unit tests, lint, and a signed Release APK build pass with a temporary test keystore. Android Release CI is blocked at keystore validation because `ANDROID_KEYSTORE_BASE64` decodes to a truncated PKCS12 file; see Known issues. The earlier Flutter foundation remains untouched on branch `backup/flutter-foundation`; do not merge it.

## Data
- `assets/themes/palettes.json`: 340 palettes (name, category, primary, accent, background, surface, text)
- `assets/data/puzzles.db`: SQLite, 50,000 puzzles (puzzles, themes, puzzle_themes) — exists in `Senior-Toasty/lokeachess` on GitHub (omitted from the AI Studio container import snapshot; do not recreate, delete, or replace it)
- `assets/data/chess_openings.db`: SQLite, 3,690 named openings (eco, name, pgn, uci, epd). Names and moves only, no game statistics.

## Known issues and open points
- 50,000 puzzles is not unlimited (the Lichess puzzle database is CC0).
- The AI Studio container snapshot did not include `.git` or `assets/data/puzzles.db` (and unauthenticated GitHub API access to the private `Senior-Toasty/lokeachess` repo returns HTTP 404), though the owner confirmed `assets/data/puzzles.db` already exists in the GitHub repository's `assets/data/`.
- Explorer statistics need the Lichess API, which requires a login token.
- shakmaty (Rust chess rules) and Stockfish are GPL-3.0. Sharing the app means sharing source under GPL.
- The data files came from a Lichess Mobile based project (GPL-3.0). Do not copy its code.
- No Firebase configuration or accounts exist yet.
- Release signing GitHub Secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) are configured, but `ANDROID_KEYSTORE_BASE64` currently decodes to a truncated PKCS12 keystore (4455 bytes; the DER header declares 4464 bytes). Re-upload the complete base64 output of the release keystore before `android-release.yml` can sign a release APK.
- `gradle-wrapper.jar` binary is not included; CI uses `gradle/actions/setup-gradle@v4` (`gradle-version: 8.11.1`) and local developers can run `gradle wrapper --gradle-version 8.11.1` if needed.
- Branches fix/ci-analyzer-info-level-lints and setup/android-signing-config are from the Flutter work. Do not merge them.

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
