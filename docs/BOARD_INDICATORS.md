# Board move indicators

Legal-move dots, capture rings and the selected-square border are drawn by
`ChessBoard` from `BoardColors.indicators`. The tones are chosen per square, so an accent
that matches a board colour can no longer hide a legal move.

## What was wrong

The dot was the palette accent at 48% alpha (`legalDestination`), the capture ring the same
accent at 90%, and the selection border the primary at full alpha. Nothing looked at the
square underneath, so a palette whose accent is close to its board colour drew an invisible
indicator. Measured over the 295 shipped palettes (590 square/dot pairs):

| Check (old formula) | Result |
| --- | --- |
| Below 1.5:1 (effectively invisible) | 153 pairs |
| Below 3:1 | 541 pairs |
| Worst | 1.00:1 (Burgundy light, Near Black light, Navy light, Citrus Grove dark, …) |

## The rule

`BoardIndicatorContrast.on(background, base, alpha)` keeps the palette's hue and saturation
and moves only the lightness, using a binary search for the smallest change that makes the
*rendered* colour (base painted at its alpha over the square) reach WCAG 2.1 non-text
contrast of 3:1. A green accent stays green on a dark board; it does not turn grey. When the
accent already clears 3.05:1 (a small margin for 8-bit colour rounding) it is used unchanged.

Alphas: dot 0.70, capture ring 0.92, selection border 1.00. The tone is computed against the
square *as painted*, so the highlight under a dot (last move, hint, selection wash) is part
of the calculation.

`BoardColors.indicators` is derived from `legalDestination` and `selection`, so every
`BoardColors.copy()` — the palette picker, the theme preview card, `lokeThemeFromTokens` —
restyles the indicators with the rest of the board.

## Coverage

`BoardIndicatorContrastTest` builds the real `BoardColors` for the four built-in palettes and
all 295 palettes in `assets/themes/palettes.json` (through `toBoardColors` and, for both
light and dark app themes, `toLokeTheme`), then asserts the dot, the capture ring, the
selection border and the dot over the last-move highlight reach 3:1 on both squares.

An independent check of the dumped colours (`app/build/reports/board-indicators/indicators.csv`,
1,794 painted colours) reports a minimum of **3.03:1** and nothing below 3:1.

## Contact sheet

`docs/board-indicators/palette-indicator-sheet.png` shows every palette as a 2×2 board: dot
on the light square, dot on the dark square, capture ring, and the selected square (wash plus
border). Regenerate it after a palette or indicator change:

```bash
./gradlew :app:testDebugUnitTest --tests '*BoardIndicatorSheetTest'
python3 scripts/render_board_indicators.py
```

The dump test writes the colours the app paints; the script only draws them, so the sheet
cannot drift from the implementation.

## Not verified

No device or emulator is attached to this container, so the sheet and the unit tests are the
evidence. A hardware pass over a few light and dark palettes is still worth doing.
