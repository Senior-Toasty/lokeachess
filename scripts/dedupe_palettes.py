#!/usr/bin/env python3
"""Remove exact and perceptually duplicated palettes from the bundled theme list.

Colour roles are normalised to uppercase #RRGGBB and compared in CIE Lab. Two
palettes are treated as duplicates when the average CIE76 distance across the
five roles is at most 2.0. The first palette in file order is kept.
"""

from __future__ import annotations

import json
import math
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PALETTES = ROOT / "assets" / "themes" / "palettes.json"
MIGRATIONS = ROOT / "assets" / "themes" / "palette_dedup_map.json"
COLOUR_KEYS = ("primary", "accent", "background", "surface", "text")
MAX_AVERAGE_DELTA_E = 2.0


def normalise_hex(value: str) -> str:
    cleaned = value.strip().lstrip("#").upper()
    if len(cleaned) == 3:
        cleaned = "".join(ch * 2 for ch in cleaned)
    if len(cleaned) == 8:
        cleaned = cleaned[2:]
    if len(cleaned) != 6 or re.fullmatch(r"[0-9A-F]{6}", cleaned) is None:
        raise ValueError(f"Unsupported colour value: {value!r}")
    return f"#{cleaned}"


def slug(name: str) -> str:
    value = re.sub(r"[^a-z0-9]+", "_", name.lower()).strip("_")
    return value or "palette"


def palette_id(name: str) -> str:
    return f"palette_{slug(name)}"


def _linear(channel: float) -> float:
    return channel / 12.92 if channel <= 0.04045 else ((channel + 0.055) / 1.055) ** 2.4


def to_lab(hex_value: str) -> tuple[float, float, float]:
    red, green, blue = (int(hex_value[i : i + 2], 16) / 255.0 for i in (1, 3, 5))
    r, g, b = _linear(red), _linear(green), _linear(blue)
    x = r * 0.4124 + g * 0.3576 + b * 0.1805
    y = r * 0.2126 + g * 0.7152 + b * 0.0722
    z = r * 0.0193 + g * 0.1192 + b * 0.9505

    def pivot(value: float) -> float:
        return value ** (1 / 3) if value > 0.008856 else 7.787 * value + 16 / 116

    fx, fy, fz = pivot(x / 0.95047), pivot(y), pivot(z / 1.08883)
    return 116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)


def distance(left: list[tuple[float, float, float]], right: list[tuple[float, float, float]]) -> float:
    total = sum(
        sum((a - b) ** 2 for a, b in zip(left_point, right_point))
        for left_point, right_point in zip(left, right)
    )
    return math.sqrt(total) / len(left)


def load_json(path: Path, default):
    if not path.exists():
        return default
    return json.loads(path.read_text(encoding="utf-8"))


def main() -> None:
    palettes = load_json(PALETTES, [])
    if not isinstance(palettes, list):
        raise SystemExit(f"{PALETTES} must contain a JSON list")

    for palette in palettes:
        for key in COLOUR_KEYS:
            palette[key] = normalise_hex(palette[key])

    points = [[to_lab(palette[key]) for key in COLOUR_KEYS] for palette in palettes]
    parent = list(range(len(palettes)))

    def find(index: int) -> int:
        while parent[index] != index:
            parent[index] = parent[parent[index]]
            index = parent[index]
        return index

    def union(left: int, right: int) -> None:
        left_root, right_root = find(left), find(right)
        if left_root != right_root:
            parent[right_root] = left_root

    for left in range(len(palettes)):
        for right in range(left + 1, len(palettes)):
            if distance(points[left], points[right]) <= MAX_AVERAGE_DELTA_E:
                union(left, right)

    groups: dict[int, list[int]] = {}
    for index in range(len(palettes)):
        groups.setdefault(find(index), []).append(index)

    kept_indices = sorted(indices[0] for indices in groups.values())
    removed_indices = sorted(
        index
        for indices in groups.values()
        for index in indices[1:]
    )

    migrations = load_json(MIGRATIONS, {})
    if not isinstance(migrations, dict):
        raise SystemExit(f"{MIGRATIONS} must contain a JSON object")
    for removed in removed_indices:
        kept = groups[find(removed)][0]
        migrations[palette_id(palettes[removed]["name"])] = palette_id(palettes[kept]["name"])

    def resolve(value: str) -> str:
        seen: set[str] = set()
        while value in migrations and value not in seen:
            seen.add(value)
            value = migrations[value]
        return value

    migrations = {key: resolve(value) for key, value in migrations.items() if resolve(value) != key}

    kept = [palettes[index] for index in kept_indices]
    PALETTES.write_text(json.dumps(kept, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    MIGRATIONS.write_text(json.dumps(dict(sorted(migrations.items())), indent=2) + "\n", encoding="utf-8")

    print(f"Palettes before: {len(palettes)}")
    print(f"Palettes after:  {len(kept)}")
    print(f"Removed:         {len(removed_indices)}")
    print(f"Migrations:      {len(migrations)}")


if __name__ == "__main__":
    main()
