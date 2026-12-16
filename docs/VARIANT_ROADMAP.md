# Variant roadmap (item 13)

## Status

Fog of War and Duck Chess are **implemented** in the custom Rust rules module
(`rust/lokeachess_core/src/chess/custom.rs`) and exposed through
`ChessVariant::DuckChess` / `ChessVariant::FogOfWar` in the UniFFI and Kotlin
contracts. `shakmaty` still supplies standard move generation, but the custom
module owns the variant rules, visibility, duck state and replay.

Both variants are over-the-board only. Computer play and engine analysis are
hidden and rejected with `UnsupportedCapability`, because Stockfish and
Fairy-Stockfish are not constrained to these rules.

Duck Chess notation:
- FEN uses `*` for the duck square and appends a trailing `d` token while a
  duck placement is pending.
- PGN uses `D@<square>` for duck moves (for example `1. e4 D@d5 e5 D@f4`), adds
  `[Variant "Duck Chess"]`, and exports the duck-aware FEN when it differs from
  the standard start.
- `parse_custom_pgn_game` validates the whole line and rejects unsupported or
  illegal duck records with a typed error.

Fog of War has no extra notation: PGN carries `[Variant "Fog of War"]`, and
visibility is rebuilt from the current position on every move.

Setup Chess and Chess with Checkers remain plans because the prompt requires
explicit approval before coding them.

## Fog of War

- Two players on a standard 8x8 board and standard starting position.
- All normal movement, castling, en passant and promotion rules apply.
- A player sees only squares occupied by their own pieces and squares their
  pieces can legally move to. The rest of the board is hidden.
- There is no check or checkmate. A king may move into attack and may be
  captured.
- The game ends when a king is captured. The capturing side wins.
- Draw rules that do not depend on checkmate still apply: stalemate is not a
  draw in this variant, but fifty-move, seventy-five-move and repetition draws
  remain. Insufficient material is a draw only when neither side can force a
  king capture.
- Computer play must be hidden until the Rust rules module exists and the
  engine can be constrained to the variant. Over-the-board and analysis must
  use the same Rust implementation.

## Duck Chess

- Two players on a standard 8x8 board and standard starting position.
- All normal chess movement, castling, en passant, promotion, check and
  checkmate rules apply.
- A neutral duck starts off the board. After every player move, the same player
  must place the duck on any empty square. The duck cannot be captured, does not
  attack, does not block sliding attacks, and cannot share a square with a
  piece.
- A move is incomplete until the duck is placed. The turn passes only after
  both the piece move and the duck placement.
- Checkmate wins. Stalemate, fifty-move, seventy-five-move and repetition draws
  use the standard rules.
- The duck position is part of the game state and must be persisted, replayed
  and exported in a documented notation extension. Standard PGN cannot represent
  the duck, so export must add a comment or a custom tag and import must reject
  unsupported duck records with a clear message.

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
