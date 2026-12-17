# Duck Chess rules and notation

Duck Chess is implemented in the app's own Rust rules module
(`rust/lokeachess_core/src/chess/custom.rs`) and must agree move for move with
Fairy-Stockfish's `duck` variant (`setoption name UCI_Variant value duck`).

## Rules

The rules below are the inventor's rules (duckchess.com) and are what both the
Rust module and Fairy-Stockfish implement.

- Standard chess pieces and the standard starting position on an 8x8 board.
- Every turn has two steps: a normal chess move, then placing the duck on any
  empty square. The duck must move; it cannot stay on its square, and it cannot
  land on a square a piece occupies.
- The duck is a blocker. Nothing may move onto or through its square; knights
  jump over it. The duck cannot be captured and it does not attack anything.
- There is no check and no checkmate. A king may move to an attacked square, a
  king may stay attacked, and any piece may ignore an attack on its own king.
- You win by capturing the opponent's king. That move is a normal capture; no
  duck step follows it because the game is already over.
- Fowling replaces stalemate: if the player to move has no move at all (not even
  a king move onto an attacked square), that player wins immediately. In
  practice this needs a composed position, but the engine scores it that way and
  so does the app.
- Castling keeps only its movement rules: king and rook must be on their home
  squares with their rights, and every square between them must be empty (the
  duck can block a wing). Because there is no check, castling out of, through or
  into an attacked square is allowed.
- En passant and promotion are unchanged. Promotion offers queen, rook, bishop
  and knight.
- Draws: fifty-move, seventy-five-move and threefold/fivefold repetition. There
  is no insufficient-material draw, because a lone king can still be captured.

Two details follow the engine rather than a casual reading of the rules:

- A piece move that leaves no duck square available is not offered. Our turn
  model has two steps, so such a move could never be completed.
- The fowling win above is reported as a variant win for the side to move.

## Notation

We keep the two steps of a turn explicit so the board can show the duck step.

- FEN: the duck is written as `*` in the rank where it stands, for example
  `rnbqkbnr/pppppppp/8/4*3/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1`. While a duck
  placement is pending the FEN gets a seventh field, a single `d`.
- PGN: the piece move is written as usual and the duck placement is a separate
  `D@<square>` token, for example `1. e4 D@d5 e5 D@f4`. The header
  `[Variant "Duck Chess"]` is required, and the duck-aware FEN is exported as
  `FEN`/`SetUp` when it differs from the standard start.
- The inventor's written notation combines both steps in one token
  (`Qxh7@g5`). Our PGN uses two tokens because the app plays and stores the
  steps separately; nothing else depends on the combined form.

## Engine move format

Fairy-Stockfish reports a whole turn as one token: the piece move, a comma, then
the square the piece landed on followed by the square the duck went to.

| App steps | Engine token |
| --- | --- |
| `e2e4` then `D@e5` | `e2e4,e4e5` |
| `e7e8q` then `D@b1` | `e7e8q,e8b1` |
| `e1g1` then `D@c1` | `e1g1,g1c1` |

The translation lives in one place,
`rust/lokeachess_core/src/chess/duck_engine.rs`. The Rust core accepts either
shape from `applyVariantUciMove`, so the computer opponent's best move can be
applied directly, while the UI keeps submitting its two steps.

## Verification

- `rust/lokeachess_core/tests/fixtures/duck_engine_moves.txt` holds move lists
  recorded from Fairy-Stockfish for 40 positions from random games plus eight
  curated positions (castling rights, castling through an attack, a duck
  blocking castling, en passant, promotion, a capturable king, black to move,
  queen against a boxed king).
- `duck_move_lists_match_fairy_stockfish` compares every engine move list with
  ours, and `duck_perft_matches_fairy_stockfish` checks perft counts recorded
  with `go perft 2` (start position 379440, castling position 1940435, en passant
  position 143316).
- Regenerate the fixture after a Fairy-Stockfish update:

  ```
  python3 scripts/generate_duck_engine_fixture.py path/to/fairy-stockfish
  ```

## Computer play

Duck Chess now plays against Fairy-Stockfish with the `duck` variant. The engine
searches only when no duck placement is pending; its best move is applied through
the shared translation, so a turn always ends with the duck placed. Difficulty
levels map to the same search limits as the standard variants.
