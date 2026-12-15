#!/usr/bin/env python3
"""Remove perceptually duplicated palettes from the bundled theme list.

The board's light and dark squares are derived from each palette exactly as the
app derives them (the lighter/darker of background/surface, falling back to the
primary colour when those are too close). Those two board colours plus the
accent colour are normalised to #RRGGBB and compared in CIE Lab. Two palettes
are duplicates when the average CIE76 distance across those three roles is at
most 1.0, which is below the usual just-noticeable difference. One palette per
group is kept: the curated ``PREFERRED_NAMES`` choice when present, otherwise
the highest-scoring descriptive name. The script is idempotent.
"""

from __future__ import annotations

import json
import math
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PALETTES = ROOT / "assets" / "themes" / "palettes.json"
MIGRATIONS = ROOT / "assets" / "themes" / "palette_dedup_map.json"
SOURCE_COLOUR_KEYS = ("primary", "accent", "background", "surface", "text")
COLOUR_KEYS = ("light", "dark", "accent")
MAX_AVERAGE_DELTA_E = 1.0

# Human choices for groups where several names describe the same board. These
# names survive; the fallback score picks a descriptive name for new groups.
PREFERRED_NAMES = {
    "Steel Wheel Gray",
    "Concourse Marble",
    "Signal Red",
    "Rusted Boxcar",
    "Southbound Crimson",
    "Wagon Wood",
    "Departure Amber",
    "Depot Copper",
    "Golden Age Rail",
    "Waiting Room Cream",
    "Coal Tender Black",
    "Terracotta",
    "Overpass Concrete",
    "Walnut",
    "Denim Drift",
    "Crossing Light",
    "Slate Storm",
    "Onyx Edge",
    "Cherry Blossom",
    "Brick Oven",
    "Maple Syrup",
    "Mint Frost",
    "Northern Lights",
    "Obsidian",
    "Desert Sand",
    "Terra Firma",
    "Paper White",
}

GENERIC_WORDS = {"palette", "theme", "color", "colour", "copy", "variant", "alt", "default"}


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


def relative_luminance(hex_value: str) -> float:
    red, green, blue = (int(hex_value[i : i + 2], 16) / 255.0 for i in (1, 3, 5))
    return 0.2126 * _linear(red) + 0.7152 * _linear(green) + 0.0722 * _linear(blue)


def board_roles(palette: dict) -> dict[str, str]:
    background = palette["background"]
    surface = palette["surface"]
    primary = palette["primary"]
    light = background if relative_luminance(background) >= relative_luminance(surface) else surface
    dark = surface if light == background else background
    if abs(relative_luminance(light) - relative_luminance(dark)) < 0.06:
        dark = primary
    if relative_luminance(light) < relative_luminance(dark):
        light, dark = dark, light
    return {"light": light, "dark": dark, "accent": palette["accent"]}


def name_score(name: str) -> int:
    words = re.findall(r"[A-Za-z]+", name)
    score = len(words) * 3 + min(len(name), 16)
    if re.search(r"\d", name):
        score -= 5
    if name.islower() or name.isupper():
        score -= 3
    if any(word.lower() in GENERIC_WORDS for word in words):
        score -= 4
    if "/" in name or "&" in name:
        score -= 2
    return score


def choose_kept(palettes: list[dict], indices: list[int]) -> int:
    for index in indices:
        if palettes[index]["name"] in PREFERRED_NAMES:
            return index
    return max(indices, key=lambda index: (name_score(palettes[index]["name"]), -index))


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
        for key in SOURCE_COLOUR_KEYS:
            palette[key] = normalise_hex(palette[key])

    points = [[to_lab(board_roles(palette)[key]) for key in COLOUR_KEYS] for palette in palettes]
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

    kept_by_group = {root: choose_kept(palettes, indices) for root, indices in groups.items()}
    kept_indices = sorted(kept_by_group.values())
    removed_indices = sorted(
        index
        for root, indices in groups.items()
        for index in indices
        if index != kept_by_group[root]
    )

    if removed_indices:
        migrations = {
            palette_id(palettes[removed]["name"]): palette_id(palettes[kept_by_group[find(removed)]]["name"])
            for removed in removed_indices
        }
    else:
        migrations = load_json(MIGRATIONS, {})
        if not isinstance(migrations, dict):
            raise SystemExit(f"{MIGRATIONS} must contain a JSON object")
        kept_ids = {palette_id(palettes[index]["name"]) for index in kept_indices}

        def resolve(value: str) -> str:
            seen: set[str] = set()
            while value in migrations and value not in seen:
                seen.add(value)
                value = migrations[value]
            return value

        migrations = {
            key: resolve(value)
            for key, value in migrations.items()
            if key not in kept_ids and resolve(value) in kept_ids
        }

    kept = [palettes[index] for index in kept_indices]
    PALETTES.write_text(json.dumps(kept, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    MIGRATIONS.write_text(json.dumps(dict(sorted(migrations.items())), indent=2) + "\n", encoding="utf-8")

    print(f"Palettes before: {len(palettes)}")
    print(f"Palettes after:  {len(kept)}")
    print(f"Removed:         {len(removed_indices)}")
    print(f"Migrations:      {len(migrations)}")
    print("Removed palettes:")
    for index in removed_indices:
        kept = kept_by_group[find(index)]
        print(f"  {palettes[index]['name']} -> {palettes[kept]['name']}")


if __name__ == "__main__":
    main()
