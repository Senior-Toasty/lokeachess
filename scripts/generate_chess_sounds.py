#!/usr/bin/env python3
"""Synthesise the app's chess sounds.

Every sound is generated here from sine partials and shaped noise, so the assets are
original works owned by the project (CC0-1.0, see NOTICE) and reproducible from this
script instead of being copied from a sound library.

Output: app/src/main/res/raw/chess_<event>.<wav|ogg>, 16000 Hz, 16-bit mono, peak ~0.45
so the sounds stay subtle next to music and speech.

Each sound is written in whichever of the two formats is smaller: a very short
transient gains nothing from Vorbis (its headers cost more than the audio) and stays
16-bit PCM, while anything longer is Vorbis at the highest quality libsndfile offers.
The script prints both sizes and the measured signal-to-noise ratio of every lossy
file, so the decision and the quality can be re-checked at any time.

Requires `soundfile` (a build-time dependency only, `pip install soundfile`).

Usage: python3 scripts/generate_chess_sounds.py [--check]
"""

from __future__ import annotations

import argparse
import io
import math
import random
import struct
import wave
from pathlib import Path

SAMPLE_RATE = 16000
PEAK = 0.45
OUT_DIR = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"
# libsndfile's compression_level runs from 0.0 (best quality) to 1.0 (smallest).
VORBIS_QUALITY = 0.0
# Below this the encoded file is not worth its own headers over plain PCM.
VORBIS_MIN_SAVING = 0.85
MIN_ACCEPTED_SNR_DB = 24.0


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


def sweep(
    start_hz: float,
    end_hz: float,
    seconds: float,
    decay: float,
    attack: float = 0.004,
    partials=(1.0,),
) -> list[float]:
    """A tone whose pitch slides from start_hz to end_hz, phase-continuous."""
    count = int(SAMPLE_RATE * seconds)
    out = []
    phase = 0.0
    for i in range(count):
        frac = i / count
        frequency = start_hz + (end_hz - start_hz) * frac
        phase += 2.0 * math.pi * frequency / SAMPLE_RATE
        sample = 0.0
        for harmonic, gain in enumerate(partials, start=1):
            sample += gain * math.sin(phase * harmonic)
        out.append(sample * envelope(i, count, attack, decay))
    return out


def explosion(base_hz: float, seconds: float, debris_seed: int, crack: float) -> list[float]:
    """One chess-scale blast: a short crack, a falling body and a debris tail.

    Deliberately small and closed: the whole sound is under a second and normalised to
    the same peak as every other asset, so an atomic capture never jumps out of the mix.
    """
    return mix(
        # The instant of the hit: bright, 15 ms, gone before the body arrives.
        (noise_click(0.015, 0.005, 1.0, seed=debris_seed), crack),
        # The body of the blast: pitch falls by a fifth as the energy spreads.
        (sweep(base_hz, base_hz * 0.55, seconds, decay=seconds * 0.22, partials=(1.0, 0.45, 0.22)), 1.0),
        # Debris: noise that starts bright and darkens as it dies away.
        (noise_click(seconds * 0.75, seconds * 0.13, 0.45, seed=debris_seed + 1), 0.55),
        (noise_click(seconds * 0.55, seconds * 0.09, 0.16, seed=debris_seed + 2), 0.45),
    )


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


def to_pcm16(samples: list[float]) -> bytes:
    frames = bytearray()
    for sample in normalise(samples):
        clipped = max(-1.0, min(1.0, sample))
        frames.extend(struct.pack("<h", int(clipped * 32767)))
    return bytes(frames)


def encode_wav(samples: list[float]) -> bytes:
    buffer = io.BytesIO()
    with wave.open(buffer, "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(SAMPLE_RATE)
        handle.writeframes(to_pcm16(samples))
    return buffer.getvalue()


def encode_vorbis(samples: list[float]) -> bytes:
    import numpy
    import soundfile

    buffer = io.BytesIO()
    soundfile.write(
        buffer,
        numpy.frombuffer(to_pcm16(samples), dtype="<i2"),
        SAMPLE_RATE,
        format="OGG",
        subtype="VORBIS",
        compression_level=VORBIS_QUALITY,
    )
    return buffer.getvalue()


def encode_smallest(samples: list[float]) -> tuple[str, bytes]:
    """Vorbis when it is worth its headers, plain PCM otherwise."""
    wav = encode_wav(samples)
    ogg = encode_vorbis(samples)
    if len(ogg) <= len(wav) * VORBIS_MIN_SAVING:
        return "ogg", ogg
    return "wav", wav


def decoded_pcm(path: Path) -> list[int]:
    import numpy
    import soundfile

    data, rate = soundfile.read(str(path), dtype="int16")
    if rate != SAMPLE_RATE:
        raise SystemExit(f"{path.name}: {rate} Hz, expected {SAMPLE_RATE} Hz")
    return numpy.asarray(data, dtype="float64").tolist()


def snr_db(reference: list[float], actual: list[float]) -> float:
    length = min(len(reference), len(actual))
    signal = sum(value * value for value in reference[:length])
    error = sum((reference[i] - actual[i]) ** 2 for i in range(length))
    if error <= 0.0:
        return math.inf
    return 10.0 * math.log10(max(signal, 1e-12) / error)


def existing_asset(name: str) -> Path | None:
    for suffix in (".ogg", ".wav"):
        candidate = OUT_DIR / f"{name}{suffix}"
        if candidate.is_file():
            return candidate
    return None


def check(sounds: dict[str, list[float]]) -> int:
    problems: list[str] = []
    for name, samples in sounds.items():
        asset = existing_asset(name)
        if asset is None:
            problems.append(f"{name}: missing")
            continue
        expected = to_pcm16(samples)
        reference = list(struct.unpack(f"<{len(expected) // 2}h", expected))
        actual = decoded_pcm(asset)
        duration_delta_ms = abs(len(actual) - len(reference)) * 1000.0 / SAMPLE_RATE
        snr = snr_db(reference, actual)
        print(
            f"{asset.name:28s} {asset.stat().st_size:>6} B "
            f"{len(reference) / SAMPLE_RATE * 1000:>5.0f} ms  SNR {snr:5.1f} dB"
        )
        if duration_delta_ms > 50.0:
            problems.append(f"{name}: duration differs by {duration_delta_ms:.0f} ms")
        if snr < MIN_ACCEPTED_SNR_DB:
            problems.append(f"{name}: SNR {snr:.1f} dB below {MIN_ACCEPTED_SNR_DB:.0f} dB")
    stale = sorted(
        path.name
        for path in OUT_DIR.iterdir()
        if path.suffix in {".ogg", ".wav"} and path.stem not in sounds
    )
    if stale:
        problems.append(f"unexpected assets: {', '.join(stale)}")
    for problem in problems:
        print(f"problem: {problem}")
    print("problems:", "none" if not problems else len(problems))
    return 0 if not problems else 1


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify the checked-in assets decode to the synthesised signal",
    )
    args = parser.parse_args()

    sounds = build_sounds()
    if args.check:
        return check(sounds)

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    written: set[Path] = set()
    total = 0
    for name, samples in sounds.items():
        suffix, data = encode_smallest(samples)
        path = OUT_DIR / f"{name}.{suffix}"
        path.write_bytes(data)
        written.add(path)
        total += len(data)
        print(
            f"{path.name}: {len(data)} bytes, {len(samples) / SAMPLE_RATE * 1000:.0f} ms "
            f"(wav {len(encode_wav(samples))} B)"
        )
    for stale in OUT_DIR.iterdir():
        if stale.suffix in {".ogg", ".wav"} and stale not in written:
            stale.unlink()
            print(f"removed {stale.name}")
    print(f"total {total} bytes")
    return 0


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
        # Atomic captures. Three variations of the same blast so a series of captures
        # does not repeat one sample: a deeper one, a longer rumbling one, and a shorter
        # snappier one. Each matches the 600 ms explosion animation on the board.
        "chess_explosion_1": explosion(base_hz=105.0, seconds=0.58, debris_seed=31, crack=0.9),
        "chess_explosion_2": explosion(base_hz=86.0, seconds=0.70, debris_seed=47, crack=0.6),
        "chess_explosion_3": explosion(base_hz=124.0, seconds=0.50, debris_seed=59, crack=1.0),
    }


if __name__ == "__main__":
    raise SystemExit(main())
