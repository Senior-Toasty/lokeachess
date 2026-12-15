# Variant roadmap (item 13)

## Status

Fog of War and Duck Chess are **not implemented**. The Rust core uses
`shakmaty` 0.27, whose variant set is Standard, Atomic, Antichess, King of the
Hill, Three-Check, Crazyhouse, Racing Kings and Horde. Neither Fog of War nor
Duck Chess is available there, and Fairy-Stockfish is used only as an engine
opponent, not as the rules authority. Implementing either variant requires a
custom Rust rules module and new UniFFI/Kotlin contracts; adding picker entries
before that would be a fake feature, so none were added.

The two specs below are the agreed rules to implement next. Setup Chess and
Chess with Checkers are described only as plans because the prompt requires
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
