# Variant roadmap (item 13)

## Status

Duck Chess is **implemented** in the custom Rust rules module
(`rust/lokeachess_core/src/chess/custom.rs`) and exposed through
`ChessVariant::DuckChess` in the UniFFI and Kotlin contracts. `shakmaty` still
supplies standard move generation, but the custom module owns the variant rules,
duck state and replay.

Fog of War was cancelled and has been removed from the code base, the variant
picker, saved-game replay and the documentation.

Duck Chess rules and notation are documented in `docs/VARIANT_RULES.md`.

Duck Chess notation:
- FEN uses `*` for the duck square and appends a trailing `d` token while a
  duck placement is pending.
- PGN uses `D@<square>` for duck moves (for example `1. e4 D@d5 e5 D@f4`), adds
  `[Variant "Duck Chess"]`, and exports the duck-aware FEN when it differs from
  the standard start.
- `parse_custom_pgn_game` validates the whole line and rejects unsupported or
  illegal duck records with a typed error.

Setup Chess and Chess with Checkers remain plans because the prompt requires
explicit approval before coding them.

## Duck Chess

Implemented. The exact rules copied from Fairy-Stockfish (including the
capturable king and the stalemate result) and the notation extensions are in
`docs/VARIANT_RULES.md`.

## Setup Chess (plan only, approval required)

Players spend a fixed point budget on a custom back rank before play. The exact
piece costs, budget, promotion rules, castling rights and whether pawns can be
placed off the second rank are unconfirmed. No code will be written until those
values are approved.

## Chess with Checkers (plan only, approval required)

The intended hybrid adds checker pieces and capture-by-jump to a chess board.
The interaction between checker promotion, king capture, check and the chess
move count is unconfirmed. No code will be written until the rules are approved.

## Four-player and two-board variants (future note)

- **Chaturaji**: four-player cross board with dice, individual armies and
  partnership scoring. Needs a four-army board, turn order and a multiplayer
  server; it cannot share the two-player `ChessGameState`.
- **4P Giveaway**: four-player antichess on a cross board. Needs the same
  four-army board plus antichess capture rules and multiplayer turn ordering.
- **Bughouse**: two boards, two teammates and piece passing. Needs paired game
  sessions, cross-board clocks and a real-time server; a single-device game
  cannot represent it honestly.
- **Self Partnering**: two players control two armies each on two boards. Needs
  paired boards and combined move ordering, so it is out of scope for the
  current single-board architecture.
