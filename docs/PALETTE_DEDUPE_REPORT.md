# Palette de-duplication report

## Method

- Script: `scripts/dedupe_palettes.py` (repeatable and idempotent).
- Colours are normalised to `#RRGGBB` and converted to CIE Lab.
- The board light square and dark square are derived exactly as the app derives them: the lighter/darker of `background` and `surface`, falling back to `primary` when those are too close. The accent colour is included as the third role.
- Duplicate criterion: average CIE76 colour distance across light square, dark square and accent is **<= 1.0**. This is below the usual just-noticeable difference, so visibly different palettes are not removed.
- One palette per group is kept. Curated `PREFERRED_NAMES` choices take priority; otherwise the most descriptive name wins.
- Removed palette ids are mapped to their kept replacement in `assets/themes/palette_dedup_map.json`. `ThemePreferencesRepository` applies this map when reading a saved selection.

## Result

- Before: **340** palettes.
- After: **295** palettes.
- Removed: **45** palettes.
- Migration entries: **45**.
- Category headers are preserved.

Before and after contact sheets:

- [Before](palette-contact-before.png)
- [After](palette-contact-after.png)

## Removed palettes

| Removed | Kept replacement |
| --- | --- |
| Ballast Gray | Concourse Marble |
| Bark & Moss | Terracotta |
| Boarding Call | Departure Amber |
| Boarding Horn Amber | Departure Amber |
| Bullet Express | Slate Storm |
| Burnt Sienna | Terracotta |
| Cedar Wood | Rusted Boxcar |
| Clay Pot | Terracotta |
| Compartment Walnut | Walnut |
| Concrete | Paper White |
| Conductor's Brass | Golden Age Rail |
| Coupling Steel | Overpass Concrete |
| Dusty Rose | Cherry Blossom |
| Express Lane | Steel Wheel Gray |
| Forest Floor | Terracotta |
| Freight Container Red | Southbound Crimson |
| Freight Yard Rust | Rusted Boxcar |
| Handrail Steel | Steel Wheel Gray |
| Harvest Gold | Maple Syrup |
| Highland Peat | Terra Firma |
| Homebound Amber | Golden Age Rail |
| Overhead Gantry | Denim Drift |
| Overhead Wire Gray | Steel Wheel Gray |
| Passenger Deck Blue | Steel Wheel Gray |
| Platform 9 | Steel Wheel Gray |
| Prairie Dust | Terra Firma |
| Rail Crossing Amber | Crossing Light |
| Rail Depot Sand | Waiting Room Cream |
| Rail Grease Black | Coal Tender Black |
| Rail Tie Brown | Wagon Wood |
| Raven | Obsidian |
| Route Map Ochre | Depot Copper |
| Sandstone | Desert Sand |
| Seafoam | Mint Frost |
| Sienna Trail | Brick Oven |
| Steel Rail | Overpass Concrete |
| Third Rail | Signal Red |
| Ticket Booth Brass | Departure Amber |
| Ticket Stamp Red | Signal Red |
| Tourmaline | Northern Lights |
| Track Bed Brown | Terracotta |
| Track Switch Gold | Golden Age Rail |
| Tunnel Vision | Onyx Edge |
| Whistle Bright Red | Signal Red |
| Whistle Stop | Steel Wheel Gray |

## Verification

- `python3 scripts/dedupe_palettes.py` on the full 340-palette input produced 295 palettes and 45 migrations.
- Running it again on the 295-palette output removes 0 palettes, proving idempotence.
- Every migration target exists in `palettes.json`; there are no migration chains or cycles.
- `:app:testDebugUnitTest --tests '*PaletteMigrationTest'` covers migration resolution.
