# Modern terrain (fork) — design

Date: 2026-11-23 · Status: draft for approval · Style board: https://claude.ai/artifact/62RaN62uEskeBpvtLS22pR#artboard-Terrain-Spike
Related: `docs/superpowers/specs/2026-11-23-modern-unit-art-design.md` (units, same fork, same style C).

## Intent

The map's look is mostly pixel art and reads as old and classic. The owner wants no pixel art left on the map:
ground, water, coasts, trees, hills, mountains, resources, improvements, cities, wonders, and the overlays drawn on
the map (borders, roads, fog, highlights). It must match the new style-C ("bold-outline cartoon") units.
Own fork, not upstream: defaults may change and Codex-generated art is acceptable.

The owner chose, from a three-way mock-up on the style board, the **painted** ground look: base colour with soft
painted variation, grass tufts, sand ripples, wave arcs on water, sand beaches where land meets water.

## Goals

1. A new tileset **`Modern`**, made the default, covering every image the map draws for the Gods & Kings ruleset.
2. Ground, edges, rivers and overlays are drawn by a script, so neighbouring tiles always join seamlessly.
3. Everything that stands on the ground (features, mountains, resources, improvements, cities, natural wonders) is
   made in style C by the existing Codex pipeline (`tools/unit-art/`), owner-reviewed per batch.
4. Shipped in phases; the game is fully playable after each phase.
5. The old tilesets stay selectable in Options › Display.

## Non-goals

- Units (separate project, already running) and unit flags.
- UI outside the map (skin, icons, portraits).
- Animated terrain (moving water, swaying trees).
- Mod tilesets and non-G&K rulesets beyond what falls back automatically.
- Per-terrain variants of improvements (e.g. a tundra farm); one version each, except where noted.

## Anti-goals

- Visible seams or misaligned edges between tiles.
- Terrain so busy that units, flags and borders get hard to read (ground stays calmer than the objects on it).
- Any pixel-art image left on a normal G&K map once all phases are done.
- A large jump in memory use on low-end phones.
- Breaking HexaRealm, FantasyHex or Minimal.

## Constraints (facts from the code and docs)

- A tileset is any image folder `TileSets/<Name>/…` in any atlas (`ImageGetter.getAvailableTilesets`), with an
  optional config `android/assets/jsons/TileSets/<Name>.json` (`TileSetCache`, `docs/Modders/Creating-a-custom-tileset.md`).
- Tile images are drawn at the hex width (`TileLayer.setHexagonSize`); the game's hexes are **flat-topped**,
  64×56 in HexaRealm (height = 0.875 × width). Any image size with that ratio works.
- Layering: rule variant if listed in the config → whole-name image (`Grassland+Jungle+Dyes+Trading post`) →
  `BaseTerrain+Features` image plus `Resource+Improvement` image → single images. Draw order: base terrain,
  features, **edges**, resource, improvement — and with a rule variant or whole-name image, edges go **on top of
  everything** (`TileLayerTerrain.kt:96-108`). Rule-variant entries resolve only inside the current tileset, with
  no fallback (`TileLayerTerrain.kt:97`); missing images are skipped silently. Era variants: suffix
  `-<Era name>` (e.g. `City center-Medieval era`).
- Tile images get one colour per image (white or fog); there are no `-1`/`-2` tint layers for tiles
  (`TileLayerTerrain.kt:237-262`), so a City center flag cannot carry the owner's colour without engine changes.
- Edge images live in `TileSets/<Name>/Edges/`, named `<group>-<origin filter>-<destination filter>-<direction>`,
  direction ∈ Top, TopLeft, TopRight, Bottom, BottomLeft, BottomRight; filters are terrain name, feature name, or
  Land/Water.
- Missing images fall back one level to the config's `fallbackTileSet` (default FantasyHex).
- HexaRealm has no images of its own for 22 non-tile items and borrows them from FantasyHex: `Arrows/*` (7),
  `Borders/*` (8), `Crosshair`, `CrosshatchHexagon`, `Hexagon`, `Highlight`, `Road`, `Railroad`, `TopBorder`.
- G&K content to cover: base terrains Grassland, Plains, Tundra, Desert, Snow, Mountain, Ocean, Coast, Lakes;
  features Hill, Forest, Jungle, Marsh, Fallout, Oasis, Flood plains, Ice, Atoll, River; 14 natural wonders;
  35 resources; improvements Farm, Lumber mill, Mine, Trading post, Camp, Oil well, Offshore Platform, Pasture,
  Plantation, Quarry, Fishing Boats, Fort, Academy, Landmark, Manufactory, Customs house, Holy site, Citadel, Moai,
  Terrace farm, Polder, Ancient ruins, City ruins, City center, Barbarian encampment (+ Road, Railroad).
- All atlases load at startup. Budget (same as the unit project): the new terrain art adds **at most 2** atlas
  pages of 2048².

## Approaches considered

- **B — script-made ground, edges and overlays + Codex-made objects (chosen).** Seamless by construction,
  reuses the proven unit pipeline, matches the units.
- A — every tile and edge painted by Codex. Rejected: generated images do not line up at hex edges; ~500 images
  of retries and hand repair.
- C — keep today's ground, replace only objects. Rejected: leaves the pixel ground, which is the owner's complaint.

Ground look (owner choice from the mock-up): **painted** over flat and raised.

## Design

### Tileset and atlas

- Images: `android/Images.ModernTerrain/TileSets/Modern/{Tiles,Edges,Borders,Arrows}/` and the overlay images at
  `TileSets/Modern/` root → own atlas `ModernTerrain`. *(My call: separate atlas, same reason as the units.)*
  The name `Modern` matches the unit set, so Options › Display keeps tileset and unit set together.
- Config `android/assets/jsons/TileSets/Modern.json`: `"fallbackTileSet": "HexaRealm"` *(my call: during the
  phases, missing objects show HexaRealm's art, which is closer than FantasyHex)*, `useColorAsBaseTerrain` false,
  plus the `ruleVariants` the layering needs (below).
- Because fallback is one level only and HexaRealm itself lacks the 22 overlay images, **Phase 1 must ship all 22**.
- Default: `Constants.defaultTileset = "Modern"` (`core/src/com/unciv/Constants.kt:121`), when Phases 1+2 land.
- Image size: **128×112** for ground tiles (texture detail), **96×84** for edges and objects, matching the unit
  canvas; **96×96** for objects that rise above the hex — Mountain, City center, natural wonders — like
  HexaRealm's 64×64 Mountain and City center on a 64×56 hex (the engine fixes the width and anchors the bottom,
  `TileLayer.kt:71-79`). Overlays keep their originals' sizes (Phase 1). *(My calls, for the memory budget and to
  keep tall objects tall.)*
- Existing installs keep their saved tileset (`GameSettings.kt:46` uses the constant only as the initial value);
  the owner picks `Modern` once in Options › Display. No settings migration. *(My call.)*

### Phase 1 — ground, edges, rivers, overlays (script)

A new script `tools/terrain-art/ground.py` *(my call: next to the unit pipeline, Python + Pillow)* renders:

- **Ground** for Grassland, Plains, Desert, Tundra, Snow, Coast, Ocean, Lakes: 4 variants each with different
  random seeds, named `<Terrain>.png`, `<Terrain>2.png`, `<Terrain>3.png`, `<Terrain>4.png`. The engine already
  picks one per tile, seeded by tile position (`TileLayerTerrain.kt:205-215`, as HexaRealm's `Grassland2.png`);
  no config entries. Mountain is a base terrain drawn as **one** `Tiles/Mountain` image (ground + peak together),
  so it belongs to Phase 2; until then the HexaRealm mountain shows through the fallback.
  Painted look as in the mock-up: base colour, two noise layers (large soft patches, fine grain), and per terrain
  marks — grass tufts (Grassland, Plains), sand ripples (Desert), speckles (Tundra, Snow), wave arcs (water).
  Palette as in the mock-up (Grassland 118,172,72 · Plains 190,178,92 · Desert 230,206,140 · Tundra 150,164,132 ·
  Coast 92,190,212 · Ocean 44,128,178), Snow and Lakes chosen to match.
- **Edges**: sand beach on the land side and a foam line on the water side for every land↔water pair in all 6
  directions; a softer shore line for Lakes; a gentle colour blend between Coast and Ocean.
- **Rivers**: `River-Bottom`, `River-BottomLeft`, `River-BottomRight` as painted blue lines along the hex edge,
  matching the water palette.
- **Overlays** (21): `Hexagon`, `CrosshatchHexagon` (soft painted hatching), `Highlight`, `Crosshair`,
  `Road`, `Railroad`, the 8 `Borders/*` pieces (tinted by civ colour in game, so drawn white/grey) and the 7
  `Arrows/*`. Each keeps the **size, aspect ratio and anchoring of the FantasyHex original** it replaces, because
  the code resizes them itself: Road/Railroad are stretched to 10×6 and rotated (`TileLayerFeatures.kt:68-71`),
  arrows are drawn `distance × 60` (`TileLayerMisc.kt:304`, originals 100×60), borders are stretched to hex width at
  their own aspect (`TileLayerBorders.kt:117-133`, originals 81×15), Highlight is 284×212. (`TopBorder` is not
  used by any code and is not made.)
- Owner reviews a mock map rendered from the real files before the default switches.

### Engine change — edges under features (owner-approved)

`TileLayerTerrain.getTileBaseImageLocations` (`TileLayerTerrain.kt:96-108`) changes so edge images are drawn
**right after the base terrain image(s), before features, resources and improvements**, in every branch:

- plain layering: base terrain → edges → features → resource → improvement;
- rule-variant and whole-name tiles: edges go after the first listed image (the base) instead of after all of them.

Covered by unit tests on the returned image-location order. This also stops HexaRealm beaches painting over its
coastal forests. It is the only engine change besides the default tileset constant; the City center flag stays
**neutral** (no per-civ tint for tile images). *(My call.)*

### Phases 2–5 — objects (Codex, style C)

Same pipeline as units: 4 objects per sheet on `#FF00FF`, cut out, placed on the tile canvas, contact sheet,
owner approval. Objects get no team colour except where noted. Placement per object kind is a fraction of the
tile (as in the mock-up: features ≈ 0.8 of the width, centred, bottom at ≈ 0.85 of the height; small resources
≈ 0.45 of the width, offset so a resource and an improvement can share a tile).

- **Phase 2 — features and mountains:** Forest (deciduous for Grassland/Plains, conifers for Tundra, snowy
  conifers for Snow), Jungle, Marsh, Hill (one per base terrain colour), Mountain, Oasis, Flood plains, Ice, Atoll,
  Fallout, wired by `ruleVariants` (`Tundra+Forest` → tundra forest, `Desert+Hill` → desert hill, …).
- **Phase 3 — resources:** the 35 G&K resources as small objects.
- **Phase 4 — improvements and cities:** the improvements above, pillaged versions where the game shows them,
  and `City center` in 4 era variants (Ancient, Medieval, Industrial, Modern) with a team-colour flag
  (tinting rules as for units where supported; otherwise a neutral flag — builder checks).
- **Phase 5 — natural wonders:** the 14 wonders.

### Rollout

**Phases 1 and 2 ship together (owner decision):** HexaRealm's forests, jungles and hills are wired through its own
rule variants, which a Modern map cannot borrow (rule-variant entries have no fallback), so ground without
features would show bare tiles. The owner reviews Phase 1 on a rendered mock map from the real files first; the
first playable release is ground + overlays + features + mountains, and **`Constants.defaultTileset` switches to
`Modern` only then**. Phases 3, 4, 5 follow one at a time; until each lands, resources, improvements, cities and
wonders come from the HexaRealm fallback (plain single images, which do fall back).

## Verification (per phase)

- Desktop run with tileset `Modern`: start a game on a medium map, look at several regions; no seams between
  tiles, no FantasyHex/HexaRealm art for anything the phase covers, borders and roads in civ colours, fog and
  unexplored tiles correct.
- Atlas pages: `ModernTerrain` ≤ 2 pages after Phase 5.
- `./gradlew tests:test` passes.

## Left to the builder

- Exact noise parameters and mark density (keep ground calmer than objects; match the mock-up).
- Prompt wording per object, batch grouping, retries.
- Which `ruleVariants` are needed beyond the ones listed.
- Script structure inside `tools/terrain-art/`.

## Calls I made (for the owner to check)

1. Separate atlas `ModernTerrain`; tileset named `Modern` to pair with the unit set.
2. Fallback to HexaRealm during the phases.
3. Ground at 128×112, everything else at 96×84.
4. Forest variants per base terrain; hills coloured per base terrain; city centres in 4 eras.
5. Tooling in `tools/terrain-art/`, reusing `tools/unit-art/` modules.

## Revision (2026-11-23, owner decision): objects in style D

From a three-way comparison (bold-outline C, softened C, style D) the owner chose **style D** for all terrain objects:
painted tabletop terrain pieces, soft 3D shading, no black outlines, no bases (reference
`tools/unit-art/reference/tabletop-mini.png`). Snow and desert hills get stronger shading and darker rocks for
contrast against their ground. Applies to Phases 2–5.
