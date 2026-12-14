# Staunty chess pieces

- **Set:** Staunty
- **Author:** sadsnake1
- **Source:** https://github.com/lichess-org/lila/tree/master/public/piece/staunty
- **License:** Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International (CC BY-NC-SA 4.0)
- **License text:** [LICENSE.md](LICENSE.md)

The SVG files were retrieved from the Lichess `lila` repository on 2026-12-14.
They were converted into Kotlin path data in
`app/src/main/kotlin/com/lokeachess/app/ui/components/PieceArt.kt`. The conversion
keeps the original 50 x 50 geometry and the original layered highlight/shadow
paths. Base, highlight and shadow colours are derived at runtime from the active
`LocalBoardColors` theme instead of the SVG's fixed colours.

No chess.com artwork is used.
