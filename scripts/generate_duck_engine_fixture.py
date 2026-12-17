#!/usr/bin/env python3
"""Record Duck Chess move lists from Fairy-Stockfish for the Rust parity test.

The fixture is committed so CI can compare our move generator with the engine
without building or running the engine. Regenerate it when the pinned engine
source under third_party/fairy-stockfish changes:

    python3 scripts/generate_duck_engine_fixture.py <path-to-fairy-stockfish-binary>

Each output line is ``<fen> ||| <move> <move> ...`` using the engine's own move
tokens (``e2e4,e4e5``).
"""

from __future__ import annotations

import random
import subprocess
import sys
from pathlib import Path

FIXTURE = Path(__file__).resolve().parent.parent / (
    "rust/lokeachess_core/tests/fixtures/duck_engine_moves.txt"
)
MAX_POSITIONS = 40
GAMES = 10
PLIES_PER_GAME = 40


class Engine:
    def __init__(self, binary: str) -> None:
        self.proc = subprocess.Popen(
            [binary],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            text=True,
            bufsize=1,
        )
        self.send("uci")
        self.read_until("uciok")
        self.send("setoption name UCI_Variant value duck")
        self.send("isready")
        self.read_until("readyok")

    def send(self, command: str) -> None:
        assert self.proc.stdin is not None
        self.proc.stdin.write(command + "\n")
        self.proc.stdin.flush()

    def read_until(self, token: str) -> list[str]:
        lines: list[str] = []
        assert self.proc.stdout is not None
        while True:
            line = self.proc.stdout.readline()
            if not line:
                raise RuntimeError(f"engine exited while waiting for {token}")
            line = line.rstrip("\n")
            lines.append(line)
            if line.strip() == token:
                return lines

    def moves_and_fen(self) -> tuple[list[str], str]:
        self.send("go perft 1")
        moves: list[str] = []
        assert self.proc.stdout is not None
        while True:
            line = self.proc.stdout.readline()
            if not line:
                raise RuntimeError("engine exited during perft")
            line = line.strip()
            if line.startswith("Nodes searched:"):
                break
            if ":" in line:
                moves.append(line.rsplit(":", 1)[0].strip())
        self.send("d")
        fen = ""
        assert self.proc.stdout is not None
        while True:
            line = self.proc.stdout.readline()
            if not line:
                raise RuntimeError("engine exited during d")
            line = line.strip()
            if line.startswith("Fen: "):
                fen = line[len("Fen: ") :]
            if line.startswith("Chased:"):
                break
        return moves, fen

    def close(self) -> None:
        self.send("quit")
        self.proc.wait(timeout=10)


CURATED = [
    # Castling rights intact on both wings.
    "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1",
    # Castling through an attacked square (Duck Chess lifts check rules here).
    "k4r2/8/8/8/8/8/8/4K2R w K - 0 1",
    # The duck blocks the king's castling path.
    "k7/8/8/8/8/8/8/R*2K2R w KQ - 0 1",
    # En passant is available.
    "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1",
    # Promotion from the seventh rank.
    "4k3/P7/8/8/8/8/8/4K3 w - - 0 1",
    # The white king can be captured right now (no check rules).
    "7k/8/8/8/8/8/4r3/4K3 b - - 0 1",
    # Black to move with the duck in the centre.
    "4k3/4p3/8/4*3/8/8/8/4K3 b - - 0 1",
    # King and queen vs king with the duck pinned against the edge.
    "4k3/8/8/8/8/8/6Q1/4K*2 w - - 0 1",
]


def main() -> int:
    binary = sys.argv[1] if len(sys.argv) > 1 else "stockfish"
    engine = Engine(binary)
    random.seed(20240501)
    records: list[tuple[str, list[str]]] = []
    try:
        seen: set[str] = set()
        for _ in range(GAMES):
            played: list[str] = []
            for ply in range(PLIES_PER_GAME):
                if len(records) >= MAX_POSITIONS:
                    break
                engine.send("position startpos" + (" moves " + " ".join(played) if played else ""))
                moves, fen = engine.moves_and_fen()
                if not moves:
                    break
                if ply >= 4 and ply % 5 == 0 and fen not in seen:
                    seen.add(fen)
                    records.append((fen, sorted(moves)))
                played.append(random.choice(moves))
        for fen in CURATED:
            engine.send(f"position fen {fen}")
            moves, reported_fen = engine.moves_and_fen()
            assert reported_fen == fen, f"engine rewrote {fen} as {reported_fen}"
            assert moves, f"curated position {fen} has no moves"
            records.append((fen, sorted(moves)))
    finally:
        engine.close()

    FIXTURE.parent.mkdir(parents=True, exist_ok=True)
    with FIXTURE.open("w", encoding="utf-8") as handle:
        handle.write("# Duck Chess move lists recorded from Fairy-Stockfish (variant duck).\n")
        handle.write("# <fen> ||| <move> <move> ...\n")
        for fen, moves in records:
            handle.write(f"{fen} ||| {' '.join(moves)}\n")
    print(f"wrote {len(records)} positions to {FIXTURE}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
