#!/usr/bin/env python3
"""Synthesise the app's chess sounds.

Every sound is generated here from sine partials and shaped noise, so the assets are
original works owned by the project (CC0-1.0, see NOTICE) and reproducible from this
script instead of being copied from a sound library.

Output: app/src/main/res/raw/chess_<event>.wav, 16000 Hz, 16-bit mono PCM, peak ~0.45
so the sounds stay subtle next to music and speech.

Usage: python3 scripts/generate_chess_sounds.py [--check]
"""

from __future__ import annotations

import argparse
import math
import random
import struct
import wave
from pathlib import Path

SAMPLE_RATE = 16000
PEAK = 0.45
OUT_DIR = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"


def envelope(index: int, count: int, attack: float, decay: float) -> float:
    """Linear attack, exponential decay, short fade out to avoid clicks."""
    t = index / SAMPLE_RATE
    attack_gain = 1.0 if attack <= 0 else min(1.0, t / attack)
    decay_gain = math.exp(-t / decay) if decay > 0 else 1.0
    fade = min(1.0, (count - index) / (0.004 * SAMPLE_RATE))
    return attack_gain * decay_gain * fade


def tone(freq: float, seconds: float, decay: float, attack: float = 0.002, partials=(1.0,)) -> list[float]:
    count = int(SAMPLE_RATE * seconds)
    out = []
    for i in range(count):
        t = i / SAMPLE_RATE
        sample = 0.0
        for harmonic, gain in enumerate(partials, start=1):
            sample += gain * math.sin(2.0 * math.pi * freq * harmonic * t)
        out.append(sample * envelope(i, count, attack, decay))
    return out


def noise_click(seconds: float, decay: float, lowpass: float, seed: int) -> list[float]:
    """Shaped noise for the wooden attack of a piece landing on the board."""
    rng = random.Random(seed)
    count = int(SAMPLE_RATE * seconds)
    out = []
    previous = 0.0
    alpha = lowpass
    for i in range(count):
        white = rng.uniform(-1.0, 1.0)
        previous = previous + alpha * (white - previous)
        out.append(previous * envelope(i, count, 0.001, decay))
    return out


def mix(*layers: tuple[list[float], float]) -> list[float]:
    length = max(len(layer) for layer, _ in layers)
    out = [0.0] * length
    for layer, gain in layers:
        for i, value in enumerate(layer):
            out[i] += value * gain
    return out


def sequence(*parts: tuple[list[float], float]) -> list[float]:
    out: list[float] = []
    for layer, gap in parts:
        out.extend(layer)
        out.extend([0.0] * int(SAMPLE_RATE * gap))
    return out


def normalise(samples: list[float]) -> list[float]:
    peak = max((abs(sample) for sample in samples), default=0.0)
    if peak <= 0.0:
        return samples
    scale = PEAK / peak
    return [sample * scale for sample in samples]


def write_wav(path: Path, samples: list[float]) -> None:
    with wave.open(str(path), "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for sample in normalise(samples):
            clipped = max(-1.0, min(1.0, sample))
            frames.extend(struct.pack("<h", int(clipped * 32767)))
        handle.writeframes(bytes(frames))


def build_sounds() -> dict[str, list[float]]:
    click = noise_click(0.055, 0.012, 0.35, seed=7)
    soft_click = noise_click(0.045, 0.009, 0.28, seed=11)
    thump = tone(196.0, 0.075, 0.020, partials=(1.0, 0.35))
    low_thump = tone(147.0, 0.095, 0.026, partials=(1.0, 0.45, 0.2))

    return {
        # A piece placed on wood: noise attack over a short low body.
        "chess_move": mix((click, 1.0), (thump, 0.55)),
        # Same body, heavier and longer, for a piece leaving the board.
        "chess_capture": mix((noise_click(0.07, 0.016, 0.40, seed=13), 1.0), (low_thump, 0.8)),
        # Two clicks, one per rook.
        "chess_castle": sequence((soft_click, 0.045), (mix((click, 0.9), (thump, 0.5)), 0.0)),
        # Rising minor third: attention without alarm.
        "chess_check": sequence(
            (tone(740.0, 0.11, 0.05, partials=(1.0, 0.15)), 0.02),
            (tone(988.0, 0.16, 0.07, partials=(1.0, 0.2)), 0.0),
        ),
        # Falling three-note figure: final and calm.
        "chess_checkmate": sequence(
            (tone(659.0, 0.16, 0.07, partials=(1.0, 0.2)), 0.03),
            (tone(523.0, 0.16, 0.07, partials=(1.0, 0.2)), 0.03),
            (tone(392.0, 0.30, 0.10, partials=(1.0, 0.3)), 0.0),
        ),
        # Four-note arpeggio for a new queen, rook, bishop or knight.
        "chess_promotion": sequence(
            (tone(523.0, 0.09, 0.05, partials=(1.0, 0.15)), 0.015),
            (tone(659.0, 0.09, 0.05, partials=(1.0, 0.15)), 0.015),
            (tone(784.0, 0.09, 0.05, partials=(1.0, 0.15)), 0.015),
            (tone(1047.0, 0.16, 0.07, partials=(1.0, 0.2)), 0.0),
        ),
        # A quiet, dull refusal: short and never harsh.
        "chess_invalid": mix(
            (tone(174.0, 0.085, 0.030, partials=(1.0, 0.5, 0.25)), 1.0),
            (noise_click(0.085, 0.020, 0.12, seed=23), 0.25),
        ),
        # Two soft notes when a game begins.
        "chess_game_start": sequence(
            (tone(392.0, 0.14, 0.06, attack=0.006, partials=(1.0, 0.25)), 0.03),
            (tone(523.0, 0.24, 0.09, attack=0.006, partials=(1.0, 0.3)), 0.0),
        ),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="write to a temp dir and report whether the checked-in files match",
    )
    args = parser.parse_args()

    sounds = build_sounds()
    if args.check:
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            mismatched = []
            for name, samples in sounds.items():
                target = Path(tmp) / f"{name}.wav"
                write_wav(target, samples)
                existing = OUT_DIR / f"{name}.wav"
                if not existing.is_file() or existing.read_bytes() != target.read_bytes():
                    mismatched.append(name)
            print("mismatched:", mismatched or "none")
            return 0 if not mismatched else 1

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    for name, samples in sounds.items():
        path = OUT_DIR / f"{name}.wav"
        write_wav(path, samples)
        print(f"{path.name}: {path.stat().st_size} bytes, {len(samples) / SAMPLE_RATE * 1000:.0f} ms")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
