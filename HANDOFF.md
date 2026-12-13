# HANDOFF

Read this, PROGRESS.md and rulestofollow.md before doing anything.

## Project
Lokeachess: a private Android chess app for two people. It must be beautiful and fast.
Stack: Flutter (UI) + Rust (heavy work). UI designs will come from Google Stitch (not added yet).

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
No app code and no CI. The repo holds documents and data only.

## Data
- assets/themes/palettes.json: 340 palettes (name, category, primary, accent, background, surface, text)
- assets/data/puzzles.db: SQLite, 50,000 puzzles (puzzles, themes, puzzle_themes)
- assets/data/chess_openings.db: SQLite, 3,690 named openings (eco, name, pgn, uci, epd). Names and moves only, no game statistics.

## Known issues and open points
- 50,000 puzzles is not unlimited. Decide how to get more (the Lichess puzzle database is CC0).
- Explorer statistics need the Lichess API, which requires a login token.
- chessground, dartchess and multistockfish are GPL-3.0. Sharing the app means sharing source under GPL.
- The data files came from an old Lichess Mobile based project (GPL-3.0). Do not copy its code; the owner wants a fresh start.
- No Firebase configuration or accounts exist yet.

## Who does what
- OpenHands: the only agent that changes the repo. Flutter, Rust, tests, CI, signing setup, docs.
- Google AI Studio: advisor only. UI and design review, research, code review. No pushes. (Its Build mode targets web and Kotlin, not Flutter.)

## Instructions for the next agent
Start at the first unchecked item in PROGRESS.md. Work on a branch, open a pull request, and update HANDOFF.md and PROGRESS.md when done.
