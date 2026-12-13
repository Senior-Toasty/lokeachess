# Stitch designs

**Status: README only. The export files are not uploaded yet.**

## Screens
| File | Screen |
| --- | --- |
| home.html | Home |
| play_vs_computer.html | Play vs Computer |
| over_the_board.html | Over the Board |
| chess_clock.html | Chess Clock |
| puzzle_hub.html | Puzzle Hub |
| game_analysis.html | Game Analysis |
| opening_explorer.html | Opening Explorer |
| theme_picker.html | Theme Picker |

## Assets
- lokeachess_design_system.md: colours (light and dark), typography and component guidance.
- The export contains no screenshots, image files or separate stylesheets.
- The HTML loads Tailwind (cdn.tailwindcss.com) and Google Fonts, so previewing needs internet.

## Structure
Flat: the nine files sit directly in design/stitch/.

## For OpenHands (Phase 2)
- These are visual references only. Rebuild them in Jetpack Compose; do not ship the HTML or use a WebView.
- Take tokens from lokeachess_design_system.md and layout from each HTML file.
- Names, ratings and positions shown in the designs are sample content. Do not copy them into the app as data.
- Bundle any fonts the app needs, after checking their licences.
