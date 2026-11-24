# Modern unit art (fork) — design

Date: 2026-11-23 · Status: draft for approval · Style board: https://claude.ai/artifact/62RaN62uEskeBpvtLS22pR

## Intent

The unit sprites on the map are pixel art and make the game look dated. This fork replaces them with a modern
look that still fits the game, and adds matching large images for the rest of the UI. It is for the owner's own
fork, not an upstream contribution, so the defaults may change and AI-generated art (Codex) is acceptable.

Two styles were chosen from five concepts on the style board:

- **Style C, bold-outline cartoon**, for the **map sprites**: thick dark outline, two-tone cel shading, slightly
  chunky proportions. It read best at real map size and sits well on the existing HexaRealm terrain.
- **Style D, tabletop miniature**, for **large unit images everywhere else**: painted board-game figurine on a
  round base.

## Goals

1. Every land and sea unit in the Gods & Kings ruleset (116 units) has a style-C map sprite, plus the two generic
   embarked sprites (`EmbarkedUnit-Military`, `EmbarkedUnit-Civilian`).
2. Map sprites keep per-civ colours: each sprite ships as base + `-1` + `-2` layers, cut automatically.
3. Every unit in the Gods & Kings ruleset (127, air units included) has a style-D portrait, so it replaces the
   round silhouette icon in the Civilopedia, the city production list and the tech tree (the places that already
   use portraits).
4. The new map set is the default; the old sets stay selectable in Options › Display.
5. Work ships in batches; the game is fully playable after every batch.

## Non-goals

- Terrain, improvements, resources, UI skin, and the round unit flag icons on the map stay as they are.
- Civ-specific, Barbarian and era variants (`Legion-Rome`, `Pikeman-Barbarians`, `Settler-Industrial era`,
  embarked era variants, …) are not drawn in this project. Every civ and era uses the unit's one new sprite.
- Air units get no map sprite (none of the existing sets has one).
- The selected-unit panel (30 px) and the battle preview (25 px) keep the small civ-coloured unit flag; they do
  not use portraits today and will not get them (owner decision).
- No change to how the game draws units or portraits (no Kotlin changes beyond the default-setting line).
- Not intended for upstream; no licence/credit work beyond a note in the fork.

## Anti-goals (a failure even if it technically works)

- Units hard to read at map size, or harder to tell apart than today.
- A portrait showing a colour that implies an owner. Portraits are per unit, not per civ, so blue team clothes
  would make every civ's Swordsman look like one particular civ's.
- Visible style drift between batches (outline weight, proportions, light direction, palette).
- Breaking or overwriting the existing FantasyHex, HexaRealm or AbsoluteUnits sets.
- A large jump in memory use on low-end phones.

## Constraints (facts from the code)

- The default unit set is `Constants.defaultUnitset = "AbsoluteUnits"` (`core/src/com/unciv/Constants.kt:124`).
  "Today's look" for players is AbsoluteUnits (95×81 px, 191 base images, 138 with tint layers).
- Any folder matching `TileSets/<Name>/Units/` inside any atlas becomes a selectable unit set
  (`ImageGetter.getAvailableUnitsets`).
- Unit sprites are scaled to the hex width (`TileLayer.setHexagonSize`), so a 128-px-wide sprite shows at the same
  size as a 64-px one, just sharper.
- Image lookup tries civ/era/style variants first, then the base name (`TileSetStrings.tryGetUnitImageLocation`).
  A unit missing from a unit set falls back to the **tileset's** fallback (`FantasyHex`, 32×28 retro sprites),
  not to the previous unit set.
- Tint layers: `ImageGetter.getLayeredImageColored(base, null, innerColor, outerColor)` draws `<name>` as is,
  `<name>-1` tinted with the civ's **inner** colour, `<name>-2` with its **outer** colour. Outer is the civ's main
  colour (Rome: purple 70,0,118), inner its accent (Rome: gold 240,199,0).
- Portraits: if `UnitPortraits/<unit name>` exists in any atlas it replaces the unit icon everywhere except the map
  (`Portrait.kt:54`, `docs/Modders/Images-and-Audio.md:196`). Portraits are never tinted.
- Atlases are packed automatically from `android/Images.<AtlasName>/` on desktop start and on Android build,
  2048×2048 pages, 8 px padding.
- The current AbsoluteUnits atlas is one 2048×2048 page; the whole Tilesets atlas is one page.
- Every atlas listed in `android/assets/Atlases.json` is loaded at startup (`ImageGetter.loadModAtlases`),
  whichever unit set is selected. One 2048² RGBA page ≈ 16 MB of video memory (≈ 21 MB with mipmaps).
  **Budget (owner decision): the new art adds at most 2 pages** — one for `ModernUnits`, one for `UnitPortraits`.

## Approaches considered

**Where the art lives**

- **1a — new unit set folder made the default (chosen).** Keeps old sets, ships gradually, no binary merge
  conflicts with upstream sprite changes. One constant changes.
- 1b — overwrite the PNGs of an existing set. Rejected: loses the originals and turns every upstream sprite change
  into a binary conflict.
- 1c — in-game mod. Rejected: pointless for an own fork; players would have to enable it.

**How the art is made**

- **2a — Codex image generation + scripted post-processing + owner review (chosen).** Days instead of months;
  consistency through a fixed style reference and fixed prompt template; masks cut automatically.
- 2b — Codex concepts redrawn by a human artist. Rejected for now: months of artist time.

## Design

### Map sprites (style C)

- Source folder: `android/Images.ModernUnits/TileSets/Modern/Units/` → its own atlas `ModernUnits`, unit set name
  **`Modern`**. *(My call: a separate atlas keeps the shared Tilesets atlas at one page.)*
- Canvas **96×84 px** per image (1.5× HexaRealm's 64×56, same 8:7 ratio; about the size of AbsoluteUnits'
  95×81). Owner decision, to fit the memory budget: 118 units × 3 layers at 96×84 fill about 80 % of one page.
- Placement inside the canvas matches today's sprites. A military and a civilian unit can share a tile (escort),
  so **military units stand in the right half** (right edge at x ≈ 94) and **civilian units in the left half**
  (left edge at x ≈ 2), as in AbsoluteUnits and HexaRealm (Worker, Settler, Great People, Missionary, Work Boats,
  SS parts, `EmbarkedUnit-Civilian`). Feet at y ≈ 63 (75 % of the height) for both. Size limits as fractions of the canvas, from today's HexaRealm
  sprites: people ≈ 62 % of the height and ≤ 41 % of the width; ships ≤ 57 % high and ≤ 52 % wide; vehicles ≤ 52 %
  high and ≤ 61 % wide. Mounted and large units (elephants, siege towers, carriers) use the vehicle limits.
- Files per unit: `<Unit>.png` (base, team areas removed), `<Unit>-1.png` (inner/accent mask),
  `<Unit>-2.png` (outer/main mask). Masks are greyscale with alpha, brightness kept so shading survives tinting.
  The game only looks for `-2` after finding `-1`, so a unit with team blue but no gold still ships an empty
  `-1` file.
- Mask rule: generated art uses team blue `#2F5DD8` and team gold `#F2C14E` only for team areas. Pixels with hue
  205–250°, saturation > 0.35, value > 0.2 go to `-2`; hue 38–56°, saturation > 0.5, value > 0.7 go to `-1`.
  This was tested on Warrior and Tank (style board, "Plan" panel) with skin, wood and bronze left untouched.
- Default: `Constants.defaultUnitset = "Modern"`. Existing installs keep whatever they saved; the new set is
  also selectable in Options › Display.

**Placeholders (my call):** because missing units fall back to the retro FantasyHex sprites, the `Modern` folder
starts as a copy of the 116 plain AbsoluteUnits sprites plus `EmbarkedUnit-Military` and `EmbarkedUnit-Civilian`
(each with its `-1`/`-2` layers where present). Variant files (anything with a civ, era or "Barbarians" suffix) are
**not** copied, because a stale variant would win over the new base sprite. Each new sprite overwrites its
placeholder. Until a unit is redrawn, players see today's default look for it.

### Portraits (style D)

- Source folder: `android/Images.UnitPortraits/UnitPortraits/` → atlas `UnitPortraits`.
- One `<Unit name>.png` per unit, 127 files (all Gods & Kings units including the 11 air units, which appear in
  the production list and Civilopedia).
- Square **160×160 px**, transparent margin, figure centred on its base. Owner decision, to fit the memory budget
  (127 portraits fill about 85 % of one page); the style board showed 256 px.
- **Neutral colours:** the team blue and gold areas are generated and then recoloured to slate (96,104,116) and
  bronze (196,160,92), using the same colour rule as the masks, so no portrait implies an owner. The base rim is
  dark slate, not blue.
- No `UnitPortraits/Background.png`: the default construction circle stays behind the portraits.

### Production pipeline

Tooling lives in the repo under `tools/unit-art/` *(my call: Python 3 + Pillow, already present on the dev
machine; not part of the Gradle build)*:

- `units.json` — manifest of every unit to make: name, kind (person / mounted / ship / vehicle / air), era,
  a one-line visual description (weapon, armour, period), and status per style (`placeholder`, `generated`,
  `approved`).
- `reference/` — the approved style sheets (`cel-cartoon.png`, `tabletop-mini.png`) used as image references for
  every generation, plus the prompt templates.
- `cutout.py` — key out the magenta background, split a 4-unit sheet into four units, crop.
- `place.py` — scale and place a unit on the 96×84 canvas by its kind's limits and side (military right, civilian
  left); write base + `-1` + `-2`.
- `portrait.py` — recolour team areas to neutral, fit into 160×160.
- `review.py` — for a batch, write a contact sheet: each new sprite large, on real HexaRealm tiles at map size next
  to its flag (with a military and a civilian sharing one tile where the batch has both), re-tinted in 3 civ
  colours, and its portrait at 160 / 88 / 44 px.

Per batch of 4 units:

1. The builder runs Codex (owner decision: unattended, on the owner's account; about 60 generations in total
   including retries) to generate one sheet in style C and one in style D, same layout as the concept sheets
   (4 units in a row, flat `#FF00FF` background, 3/4 top-down view, team blue/gold, readable at 64 px), with the
   matching reference image attached. The Codex config's default model `gpt-6.2-sol` is not available on this
   account; pass `gpt-6.1-sol` explicitly (the config file is not edited).
2. `cutout.py`, then `place.py` and `portrait.py`.
3. `review.py` builds the contact sheet; the owner approves or rejects per unit, with a note.
4. Rejected units are regenerated (alone or in a new batch of 4) with the note added to the prompt.
5. Approved files are copied into the two source folders; the manifest is updated.

### Rollout

- **Batch 1 (≈ 20 core units):** Warrior, Scout, Settler, Worker, Work Boats, Archer, Spearman, Swordsman,
  Horseman, Chariot Archer, Catapult, Trireme, Pikeman, Knight, Crossbowman, Musketman, Cannon, Rifleman,
  Infantry, Tank. Then the owner play-tests on desktop (`./gradlew desktop:run`) before continuing.
- **Batches 2+:** the remaining units by era, embarked sprites, and the 11 air-unit portraits.
- Every batch leaves the game playable (placeholders cover the rest).

## Verification (per batch)

- Desktop run with the `Modern` set selected: units appear, at the right spot in the hex, in the right civ colours
  for at least two civs, and no unit shows a FantasyHex fallback.
- Civilopedia › Units and a city's production list show the new portraits.
- An escorted Settler (civilian + military on one tile) shows both sprites side by side without overlap.
- Atlas page counts: `ModernUnits` 1 page, `UnitPortraits` 1 page after all batches.
- `./gradlew tests:test` still passes.

## Left to the builder

- Exact prompt wording within the template, and how many retries before flagging a unit to the owner.
- Script internals, file layout inside `tools/unit-art/`, and how the contact sheet is shown (chat, or a page on
  the style board).
- Whether atlas registration needs any manual step (check `android/assets/Atlases.json` after the first pack).
- Order of units inside batches 2+.

## Calls I made (for the owner to check)

1. Separate atlases `ModernUnits` and `UnitPortraits` instead of adding to existing ones.
2. Placeholders copied from AbsoluteUnits (plain units only, no variants) so undrawn units keep today's look.
3. Portraits recoloured to slate and bronze, dark slate base rim.
4. Tooling in Python under `tools/unit-art/`, outside the Gradle build.
5. Batch 1 unit list (above).

## Revision (2026-11-23, owner decision after play-test)

Units looked soft when zoomed in: a 96x84 canvas left the Warrior only 39x51 real pixels, stretched ~2.2x on a
zoomed-in hex. Changes:

- Map-sprite canvas is now **192x168** (feet y = 126, military right edge x = 188, civilian left edge x = 4).
- `android/Images.ModernUnits/TexturePacker.settings` turns on `stripWhitespaceX/Y` (and keeps blank mask files with
  `ignoreBlankImages: false`), so the atlas stores only visible pixels; still one 2048 page.
- Engine change: `TrimmedRegionDrawable` (core/src/com/unciv/ui/images/) draws trimmed atlas regions at their
  original size and offset; `ImageGetter` uses it for any trimmed region. Untrimmed atlases are unaffected.
- Portraits stay 160x160.

## Revision 2 (2026-11-23, owner decision): map units in style D without bases

After seeing style-D terrain, the owner chose style D for the map units too, **without figurine bases**
(board "Units on style-D terrain"). Map sprites come from a new sheet style `N` (D look, no base, team blue/gold kept
for civ tinting), reference `reference/tabletop-mini.png`; `process_batch` uses `N.png` when present. Placement,
canvas (192x168), masks and trimming are unchanged. Portraits stay style D with their round bases. All map units,
including the 24 already approved in style C, are regenerated in N and reviewed again.

## Revision 3 (2026-11-24, owner decision): portraits without bases, in a cream frame

In the Civilopedia the portraits looked too small: the game draws a portrait at 75 % of a plain white circle, and the
dark figurine base took more room. Portraits now show the **base-less map figure** (the `N` cutout that reproduces the
installed map sprite, recoloured neutral), and `UnitPortraits/Background.png` (a cream disc with a gold and dark rim)
makes the game draw each portrait at full icon size over that frame (`Portrait.getMainBackground`). No engine change.
`process_batch` makes portraits from `N.png` when present; `cli.py portraits` rebuilds the installed ones. The 11
portrait-only air units have no base-less art and keep their display stand.
