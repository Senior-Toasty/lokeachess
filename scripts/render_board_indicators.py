#!/usr/bin/env python3
"""Render the board indicator contact sheet from the colours the app actually paints.

The dump comes from `BoardIndicatorSheetTest`, so this script draws no colour of its own:

    ./gradlew :app:testDebugUnitTest --tests '*BoardIndicatorSheetTest'
    python3 scripts/render_board_indicators.py

Writes docs/board-indicators/palette-indicator-sheet.png.
"""

from __future__ import annotations

import csv
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "app/build/reports/board-indicators/indicators.csv"
TARGET = ROOT / "docs/board-indicators/palette-indicator-sheet.png"

CELL = 72
LABEL = 20
GAP = 14
COLUMNS = 6


def rgba(value: str) -> tuple[int, int, int, int]:
    value = value.lstrip("#")
    red, green, blue, alpha = (int(value[index:index + 2], 16) for index in (0, 2, 4, 6))
    return red, green, blue, alpha


def main() -> None:
    rows = list(csv.DictReader(SOURCE.open()))
    if not rows:
        raise SystemExit(f"no rows in {SOURCE}")

    board = CELL * 2
    cell_width = board + GAP
    cell_height = board + LABEL + GAP
    grid_rows = (len(rows) + COLUMNS - 1) // COLUMNS
    sheet = Image.new("RGB", (COLUMNS * cell_width + GAP, grid_rows * cell_height + GAP), (32, 32, 36))
    draw = ImageDraw.Draw(sheet, "RGBA")
    font = ImageFont.load_default()

    for index, row in enumerate(rows):
        origin_x = GAP + (index % COLUMNS) * cell_width
        origin_y = GAP + (index // COLUMNS) * cell_height
        draw.text((origin_x, origin_y), row["palette"][:26], fill=(232, 232, 232), font=font)
        top = origin_y + LABEL

        light, dark = rgba(row["light"]), rgba(row["dark"])
        selected_light, selected_dark = rgba(row["selectedLight"]), rgba(row["selectedDark"])
        dot_light, dot_dark = rgba(row["dotLight"]), rgba(row["dotDark"])
        ring_light, ring_dark = rgba(row["ringLight"]), rgba(row["ringDark"])
        border_light, border_dark = rgba(row["borderLight"]), rgba(row["borderDark"])

        draw.rectangle([origin_x, top, origin_x + board - 1, top + board - 1], fill=light)
        draw.rectangle([origin_x + CELL, top, origin_x + board - 1, top + CELL - 1], fill=dark)
        draw.rectangle([origin_x, top + CELL, origin_x + CELL - 1, top + board - 1], fill=dark)
        draw.rectangle([origin_x + CELL, top + CELL, origin_x + board - 1, top + board - 1], fill=selected_light)

        radius = int(CELL * 0.14)
        for centre_x, centre_y, tone in (
            (origin_x + CELL // 2, top + CELL // 2, dot_light),
            (origin_x + CELL + CELL // 2, top + CELL // 2, dot_dark),
        ):
            draw.ellipse(
                [centre_x - radius, centre_y - radius, centre_x + radius, centre_y + radius],
                fill=tone,
            )

        centre_x, centre_y = origin_x + CELL // 2, top + CELL + CELL // 2
        piece = int(CELL * 0.31)
        draw.ellipse(
            [centre_x - piece, centre_y - piece, centre_x + piece, centre_y + piece],
            fill=(30, 32, 36),
        )
        ring = int(CELL * 0.41)
        draw.ellipse(
            [centre_x - ring, centre_y - ring, centre_x + ring, centre_y + ring],
            outline=ring_light,
            width=3,
        )

        selected_x, selected_y = origin_x + CELL, top + CELL
        draw.rectangle(
            [selected_x, selected_y, selected_x + CELL - 1, selected_y + CELL - 1],
            fill=selected_dark,
        )
        draw.rectangle(
            [selected_x + 1, selected_y + 1, selected_x + CELL - 2, selected_y + CELL - 2],
            outline=border_dark,
            width=2,
        )

    TARGET.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(TARGET)
    print(f"wrote {TARGET} ({len(rows)} palettes)")


if __name__ == "__main__":
    main()
