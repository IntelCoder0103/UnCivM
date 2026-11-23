# Modern Terrain Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A default `Modern` tileset with script-painted ground, edges, rivers and overlays plus style-C Codex features and mountains (first release = spec Phases 1+2), followed by resources, improvements/cities and wonders.

**Architecture:** A Python package `tools/terrain-art/terrainart/` renders every seamless piece (ground, edges, rivers, overlays) and assembles Codex object sheets — through the existing `tools/unit-art/unitart` keying/splitting/generation code — into `android/Images.ModernTerrain/TileSets/Modern/`, plus a generated `android/assets/jsons/TileSets/Modern.json`. One engine change draws edge images right after the base ground so beaches sit under features.

**Tech Stack:** Python 3.12 + Pillow, stdlib `unittest` (no installs); Kotlin/libGDX (JUnit in `tests/`); Codex CLI (`gpt-6.1-sol`); desktop run via `source ~/Android/unciv-env.sh && unset ANDROID_HOME && DISPLAY=:20 ./gradlew desktop:run`.

**Spec:** `docs/superpowers/specs/2026-11-23-modern-terrain-design.md`

## Global Constraints

- Tileset name **`Modern`**; images under `android/Images.ModernTerrain/TileSets/Modern/` (atlas `ModernTerrain`); config `android/assets/jsons/TileSets/Modern.json` with `"fallbackTileSet": "HexaRealm"`, `"useColorAsBaseTerrain": "false"`.
- Hexes are **flat-topped**; every hex image has height = **0.875 × width**. Ground, edges, rivers, objects: **192×168**; tall objects (Mountain, City center, natural wonders): **192×192** with the hex in the bottom 168 rows. *(Supersedes the spec's 128×112 / 96×84: the owner's units revision chose 2× sharpness with whitespace trimming, which keeps memory flat.)*
- `android/Images.ModernTerrain/TexturePacker.settings` = the same content as `android/Images.ModernUnits/TexturePacker.settings` (whitespace stripping, `ignoreBlankImages: false`); trimmed regions draw through `TrimmedRegionDrawable`.
- Ground variants are named `<Terrain>.png`, `<Terrain>2.png`, `<Terrain>3.png`, `<Terrain>4.png` (no hyphen, no config).
- Ground terrains and colours: Grassland 118,172,72 · Plains 190,178,92 · Desert 230,206,140 · Tundra 150,164,132 · Snow 232,238,242 · Coast 92,190,212 · Ocean 44,128,178 · Lakes 70,160,200; Mountain ground 128,118,104. Sand 236,216,160; foam 220,244,250.
- Painted look = the spike's `painted` branch (`tools/terrain-art/reference/mock_map.py`): base colour, noise layers (scale 30 amp 14, scale 6 amp 8), 26 marks per tile (tufts on Grassland/Plains, ripples on Desert, arcs on water, speckles on Tundra/Snow), scaled from the spike's 160-px tile to 192.
- Overlays (21) keep their FantasyHex originals' **aspect ratio** at **2×** pixels: `Arrows/*` 200×120, `Borders/*` 162×30, `Crosshair` 232×200, `CrosshatchHexagon` 546×472, `Hexagon` 554×480, `Highlight` 568×424, `Road` 120×64, `Railroad` 128×72. Arrows and borders keep the originals' colours (borders white, tinted by code). No `TopBorder`.
- Edge image names: `Beach-Land-Coast-<Dir>`, `Beach-Land-Ocean-<Dir>`, `Shore-Land-Lakes-<Dir>`, `Foam-Water-Land-<Dir>`, `Blend-Ocean-Coast-<Dir>`, Dir ∈ Top, TopRight, BottomRight, Bottom, BottomLeft, TopLeft (30 files in `Edges/`).
- Rivers: `Tiles/River-Bottom`, `Tiles/River-BottomLeft`, `Tiles/River-BottomRight` (192×168), water along that hex edge.
- Memory: `ModernTerrain` ≤ **2** atlas pages after Phase 5.
- Engine changes allowed: only the edge order (Task 1) and `Constants.defaultTileset = "Modern"` (Task 7). City-center flags neutral.
- Codex: `codex exec --model gpt-6.1-sol`; never edit `~/.codex/config.toml`.
- Git: branch `feature/modern-unit-art` (continues there), local commits only; commits use `-c user.name=intel -c user.email=<owner's account email>`.

## Review Focus

1. **A coastal tile with a forest, hill or ice** → the beach/foam must be drawn under the feature, never over it. (Task 1 test `edgesGoAfterBaseInRuleVariant`, Task 5 mock render.)
2. **Tiles combining hill + feature + resource + improvement** (e.g. `Tundra+Hill+Forest+Furs+Camp`) → still layered as tundra ground, tundra hill, conifers, then resource/improvement; ruleVariants cover every terrain-only combination. (Task 5 test `test_rule_variants_cover_all_hill_feature_combos`.)
3. **Two different ground variants side by side** → no visible seam at the shared edge. (Task 2 test `test_variants_share_edge_ring_colour`.)
4. **A land tile next to a lake** → one soft shore, not a beach drawn twice. (Task 3 test `test_edge_names_never_use_generic_water_destination`.)
5. **Tall objects next to the tile above them** (Mountain, City center) → they rise above their own hex with the hex itself still in the bottom 168 rows, so the ground lines up with neighbours. (Task 6 test `test_tall_canvas_keeps_hex_in_bottom_rows`.)

---

## File Structure

```
tools/terrain-art/
  cli.py                      python3 cli.py <ground|edges|overlays|objects-generate|objects-process|build|mock> ...
  reference/mock_map.py       the spike renderer (painted look source), copied from the scratchpad
  terrainart/__init__.py
  terrainart/geometry.py      canvas sizes, flat-top hex corners/mask, edge corner pairs, directions
  terrainart/ground.py        painted ground tiles + variants
  terrainart/edges.py         beach/shore/foam/blend edges, rivers
  terrainart/overlays.py      the 21 overlay images
  terrainart/objects.py       object sheets: prompts, placement per kind, mountain composition
  terrainart/tileset.py       ruleVariants, Modern.json, writing files into the atlas folder
  terrainart/mockmap.py       review map rendered from the real output files
  objects.json                object manifest (label, phase, kind, look, status)
  tests/test_*.py
  work/                       gitignored
core/src/com/unciv/ui/components/tilegroups/layers/TileLayerTerrain.kt   edge order
tests/src/com/unciv/ui/components/tilegroups/TileImageOrderTest.kt
android/Images.ModernTerrain/...                                         generated art (+ TexturePacker.settings)
android/assets/jsons/TileSets/Modern.json                                generated config
```

Python tests: `cd tools/terrain-art && python3 -m unittest discover -s tests -v`. `terrainart` imports `unitart` by inserting `tools/unit-art` into `sys.path` in `terrainart/__init__.py`.

---

### Task 1: Engine — edges under features

**Files:**
- Modify: `core/src/com/unciv/ui/components/tilegroups/layers/TileLayerTerrain.kt:95-109`
- Test: `tests/src/com/unciv/ui/components/tilegroups/TileImageOrderTest.kt`

**Interfaces:**
- Produces: `TileLayerTerrain.Companion.insertEdgesAfterBase(layers: List<String>, edges: List<String>): List<String>` = `layers.take(1) + edges + layers.drop(1)`; used in the rule-variant branch (on the variant's list) and the plain branch (on `getTerrainImageLocations(terrainImages)`, before resources/improvements). Whole-name and natural-wonder branches unchanged. `baseHexagon` stays first.

- [ ] **Step 1: Write failing tests** (plain JUnit, no runner):
  - `edgesGoAfterBaseInRuleVariant`: `insertEdgesAfterBase(listOf("Tundra","HillT","ForestT"), listOf("E1","E2"))` == `listOf("Tundra","E1","E2","HillT","ForestT")`.
  - `singleLayerGetsEdgesAfterIt`: `(listOf("Grassland"), listOf("E"))` → `listOf("Grassland","E")`.
  - `noEdgesKeepsLayers`: `(listOf("A","B"), emptyList())` → `listOf("A","B")`.
  - `emptyLayersGetEdgesOnly`: `(emptyList(), listOf("E"))` → `listOf("E")`.
- [ ] **Step 2: Run** `./gradlew tests:test --tests 'com.unciv.ui.components.tilegroups.TileImageOrderTest'` — expect compile FAIL (unresolved reference).
- [ ] **Step 3: Implement** the companion function and use it in both branches.
- [ ] **Step 4: Run** the same command — expect PASS (check `tests/build/test-results/test/TEST-…TileImageOrderTest.xml`: 4 tests, 0 failures); then `./gradlew tests:test` — BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(tiles): draw edge images under terrain features`.

---

### Task 2: Geometry and painted ground

**Files:**
- Create: `tools/terrain-art/terrainart/{__init__,geometry,ground}.py`, `tools/terrain-art/cli.py`, `tools/terrain-art/.gitignore` (`work/`, `__pycache__/`), `tools/terrain-art/reference/mock_map.py`
- Test: `tools/terrain-art/tests/test_geometry.py`, `tests/test_ground.py`

**Interfaces:**
- Produces (`geometry.py`): `TILE = (192, 168)`, `TALL = (192, 192)`, `DIRECTIONS = ["Top","TopRight","BottomRight","Bottom","BottomLeft","TopLeft"]`, `hex_points(w: int, h: int, inset: float = 0) -> list[tuple[float,float]]` (corners right, bottom-right, bottom-left, left, top-left, top-right), `hex_mask(size=TILE, inset=0.0) -> Image` (L, supersampled ×4), `edge_corners(direction: str, size=TILE) -> tuple[pt, pt]` (Top→(top-left, top-right), TopRight→(top-right, right), BottomRight→(right, bottom-right), Bottom→(bottom-right, bottom-left), BottomLeft→(bottom-left, left), TopLeft→(left, top-left)).
- Produces (`ground.py`): `COLORS: dict[str, tuple]` (Global Constraints), `WATER = {"Coast","Ocean","Lakes"}`, `paint_ground(terrain: str, seed: int, size=TILE) -> Image` (RGBA, masked to the hex), `ground_files(terrain: str) -> dict[str, Image]` → `{"Grassland": …, "Grassland2": …, "Grassland3": …, "Grassland4": …}`.

- [ ] **Step 1: Copy** `/tmp/claude-1000/-home-intel-Documents-unciv/63ec24cb-166d-463d-b644-e2256732bd23/scratchpad/terrain-spike/mock_map.py` to `tools/terrain-art/reference/mock_map.py` (scratchpad may be cleared).
- [ ] **Step 2: Write failing tests:**
  - `test_hex_points_flat_top`: for (192,168) corners are (192,84), (144,168), (48,168), (0,84), (48,0), (144,0).
  - `test_hex_mask_coverage`: `hex_mask()` mean alpha / 255 within 0.75 ± 0.02 (a flat-top hex fills 3/4 of its box).
  - `test_edge_corners_top`: `edge_corners("Top")` == ((48,0),(144,0)).
  - `test_ground_files_names`: `ground_files("Grassland")` keys == `["Grassland","Grassland2","Grassland3","Grassland4"]`, each 192×168.
  - `test_ground_outside_hex_transparent`: pixel (2,2) alpha 0; centre alpha 255.
  - `test_variants_differ`: `Grassland` and `Grassland2` are not pixel-identical.
  - `test_variants_share_edge_ring_colour`: for every terrain, mean RGB of the outer 3-px ring inside the hex differs by ≤ 3 per channel between variants 1 and 2.
- [ ] **Step 3: Run** `cd tools/terrain-art && python3 -m unittest tests.test_geometry tests.test_ground -v` — expect FAIL (import).
- [ ] **Step 4: Implement** `geometry.py`, `ground.py` (port the spike's painted branch; keep marks ≥ 10 px from the hex edge so the ring stays uniform), `cli.py ground --out DIR`.
- [ ] **Step 5: Run tests** — expect PASS.
- [ ] **Step 6: Commit** `feat(terrain-art): hex geometry and painted ground tiles`.

---

### Task 3: Edges and rivers

**Files:**
- Create: `tools/terrain-art/terrainart/edges.py`
- Test: `tools/terrain-art/tests/test_edges.py`

**Interfaces:**
- Consumes: `geometry.*`, `ground.COLORS`.
- Produces: `edge_files() -> dict[str, Image]` (30 names from Global Constraints, each 192×168, transparent except a band along that direction's edge: beach/shore band 18 px wide on the land side (Shore lighter, 10 px), foam 8 px on the water side, Ocean→Coast blend 24 px gradient of Coast colour fading inward); `river_files() -> dict[str, Image]` (`River-Bottom`, `River-BottomLeft`, `River-BottomRight`, painted water band 12 px along that edge, colour Lakes with a lighter centre line).

- [ ] **Step 1: Write failing tests:**
  - `test_edge_file_names`: the 30 expected names exactly.
  - `test_edge_names_never_use_generic_water_destination`: no name matches `-Land-Water-`.
  - `test_beach_band_on_its_edge`: in `Beach-Land-Coast-Top`, the midpoint 4 px below the top edge is opaque sand-coloured (each channel within 30 of 236,216,160); the hex centre is transparent.
  - `test_river_bottom_on_bottom_edge`: `River-Bottom` alpha bbox lies within y ≥ 140 and 40 ≤ x ≤ 152.
- [ ] **Step 2: Run** `python3 -m unittest tests.test_edges -v` — FAIL.
- [ ] **Step 3: Implement** `edges.py` (draw the band as a thick line between `edge_corners`, clip with `hex_mask()`, soften with a 1.5 px blur), `cli.py edges --out DIR`.
- [ ] **Step 4: Run** — PASS.
- [ ] **Step 5: Commit** `feat(terrain-art): beaches, shores, foam, ocean blend and rivers`.

---

### Task 4: Overlays

**Files:**
- Create: `tools/terrain-art/terrainart/overlays.py`
- Test: `tools/terrain-art/tests/test_overlays.py`

**Interfaces:**
- Produces: `OVERLAY_SIZES: dict[str, tuple[int,int]]` (21 entries, Global Constraints), `overlay_files(fantasyhex_dir: Path) -> dict[str, Image]` keyed by path relative to the tileset root (`Hexagon`, `Arrows/UnitMoved`, `Borders/ConvexInner`, …).

Approach: `Hexagon` = soft white flat-top hex; `CrosshatchHexagon` = painted diagonal strokes (grey 208, 45°, 10 px apart, 3 px wide, alpha 140) clipped to the hex; `Highlight` = white hex ring with a soft 24 px inner glow; `Crosshair` = red (247,0,0) ring with four ticks; `Road` = painted dirt path (157,130,87) with soft edges; `Railroad` = two steel rails (105,99,93) on wooden sleepers; `Arrows/*` and `Borders/*` = the FantasyHex original's alpha shape upscaled ×2 with LANCZOS, smoothed (blur 1.2, then alpha curve), in the original's average colour.

- [ ] **Step 1: Write failing tests:**
  - `test_overlay_names_and_sizes`: 21 keys; each image size == `OVERLAY_SIZES[key]`; aspect within 2 % of the FantasyHex original's.
  - `test_borders_are_white`: every opaque pixel of each `Borders/*` has min channel ≥ 240.
  - `test_arrow_colours_kept`: mean colour of `Arrows/UnitAttacked` within 30 of (255,31,0).
  - `test_no_top_border`: `"TopBorder"` not in the keys.
- [ ] **Step 2: Run** `python3 -m unittest tests.test_overlays -v` — FAIL.
- [ ] **Step 3: Implement** `overlays.py`, `cli.py overlays --out DIR`.
- [ ] **Step 4: Run** — PASS.
- [ ] **Step 5: Commit** `feat(terrain-art): modern map overlays`.

---

### Task 5: Tileset assembly, config, mock review (Phase 1)

**Files:**
- Create: `tools/terrain-art/terrainart/tileset.py`, `tools/terrain-art/terrainart/mockmap.py`, `android/Images.ModernTerrain/TexturePacker.settings`
- Generated: `android/Images.ModernTerrain/TileSets/Modern/**`, `android/assets/jsons/TileSets/Modern.json`
- Test: `tools/terrain-art/tests/test_tileset.py`

**Interfaces:**
- Consumes: Tasks 2–4 producers.
- Produces:
  - `HILL = {"Grassland":"HillG","Plains":"HillP","Desert":"HillD","Tundra":"HillT","Snow":"HillS"}`, `FOREST = {"Grassland":"ForestG","Plains":"ForestG","Tundra":"ForestT"}`, `JUNGLE = {"Grassland":"Jungle","Plains":"Jungle"}`.
  - `rule_variants() -> dict[str, list[str]]`: for each base in HILL: `"<B>+Hill"`→`[B, HILL[B]]`; for each base in FOREST: `"<B>+Forest"`→`[B, FOREST[B]]`, `"<B>+Hill+Forest"`→`[B, HILL[B], FOREST[B]]`; same for JUNGLE; `"Grassland+Marsh"`→`["Grassland","Marsh"]`.
  - `write_config(path: Path) -> None` → JSON `{"useColorAsBaseTerrain":"false","fallbackTileSet":"HexaRealm","ruleVariants": rule_variants()}`.
  - `install(files: dict[str, Image], subdir: str, root: Path) -> list[Path]` writes `root/TileSets/Modern/<subdir>/<name>.png` (`subdir` "" for overlays at the root).
  - `render_mock(tileset_root: Path, hexarealm_root: Path) -> Image`: a fixed 37-hex map (radius 3: ocean/coast/lake, all 5 land terrains, rivers on 3 edges, a road between 2 tiles, one border segment), choosing ground variants by `(q*31+r*17) % 4`, edges by the Edges naming rules, rule-variant features when present else HexaRealm images.
  - CLI: `python3 cli.py build --phase 1` (renders Tasks 2–4 output into the atlas folder and writes `Modern.json`), `python3 cli.py mock --out work/mock.png`.

- [ ] **Step 1: Write failing tests:**
  - `test_rule_variants_examples`: `rule_variants()["Tundra+Hill+Forest"] == ["Tundra","HillT","ForestT"]`, `["Desert+Hill"] == ["Desert","HillD"]`.
  - `test_rule_variants_cover_all_hill_feature_combos`: for B in FOREST: `"B+Forest"`, `"B+Hill+Forest"` present; for B in JUNGLE: `"B+Jungle"`, `"B+Hill+Jungle"` present; every list starts with B.
  - `test_write_config`: written JSON has `fallbackTileSet == "HexaRealm"` and the rule variants.
  - `test_install_paths` (temp dir): `install({"Hexagon": img}, "", root)` → `root/TileSets/Modern/Hexagon.png`; `install({"Grassland2": img}, "Tiles", root)` → `…/Tiles/Grassland2.png`.
- [ ] **Step 2: Run** `python3 -m unittest tests.test_tileset -v` — FAIL.
- [ ] **Step 3: Implement** `tileset.py`, `mockmap.py`, CLI; copy `android/Images.ModernUnits/TexturePacker.settings` to `android/Images.ModernTerrain/TexturePacker.settings`.
- [ ] **Step 4: Run all Python tests** — PASS.
- [ ] **Step 5: Build Phase 1:** `python3 cli.py build --phase 1` and `python3 cli.py mock --out work/mock-phase1.png`. Expected: `find android/Images.ModernTerrain -name '*.png' | wc -l` = 32 ground + 30 edges + 3 rivers + 21 overlays = **86**; mock shows seamless ground, beaches under nothing, rivers and road.
- [ ] **Step 6: Owner review of Phase 1** — show `work/mock-phase1.png`; adjust colours/marks on feedback (rerun Steps 5). Do not switch the default.
- [ ] **Step 7: Commit** tools + generated Phase 1 files + `Modern.json` (`feat(terrain): Modern tileset phase 1 — ground, edges, rivers, overlays`).

---

### Task 6: Features and mountains (Phase 2)

**Files:**
- Create: `tools/terrain-art/terrainart/objects.py`, `tools/terrain-art/objects.json`
- Test: `tools/terrain-art/tests/test_objects.py`

**Interfaces:**
- Consumes: `unitart.imageops.key_magenta`, `split_units`, `unitart.generate.run_codex`, `STYLE_C_TEXT`; `geometry.*`; `ground.paint_ground`.
- Produces:
  - `objects.json` entries `{label, image, phase, kind, look, status}`; Phase 2 `image` names: `ForestG` (deciduous), `ForestT` (conifers), `Jungle`, `Marsh`, `HillG`, `HillP`, `HillD`, `HillT`, `HillS`, `Mountain` (peak 1), `Mountain2` (peak 2), `Oasis`, `Flood plains`, `Ice`, `Atoll`, `Fallout` — 16, four sheets of four in that order.
  - `PLACE: dict[kind, (width_frac, bottom_frac, centre_x_frac)]` = forest/jungle/marsh (0.80, 0.86, 0.5), hill (0.86, 0.84, 0.5), small (0.60, 0.80, 0.5) for oasis/flood plains/atoll, ice (0.75, 0.82, 0.5), fallout (0.80, 0.84, 0.5), mountain (0.86, 0.90, 0.5) on the TALL canvas.
  - `build_object_prompt(items: list[tuple[str,str]], out_name: str) -> str` — 4 items, magenta background, no team colour, `STYLE_C_TEXT`, "match the attached reference image's style", no ground plane except the object's own.
  - `place_object(img: Image, kind: str) -> Image` (192×168, or 192×192 for kind "mountain").
  - `compose_mountain(peak: Image, seed: int) -> Image` — 192×192: Mountain-ground `paint_ground` hex in rows 24–191, peak placed by `PLACE["mountain"]`.
  - CLI: `objects-generate --phase 2`, `objects-process --phase 2` (writes `work/objects/<image>.png` and `work/objects/review.png`), `build --phase 2` (installs approved objects into `Tiles/`).

- [ ] **Step 1: Write failing tests:**
  - `test_objects_manifest_phase2`: 16 phase-2 entries, image names as listed, all `status == "placeholder"`.
  - `test_build_object_prompt`: 4 labels in order, contains "#FF00FF", contains "match the attached reference image's style", does not contain "#2F5DD8"; 3 items → `ValueError`.
  - `test_place_object_forest`: a 300×300 opaque square, kind forest → 192×168, bbox width ≈ 0.80×192 (±2), bottom ≈ 0.86×168 (±2), centred (±2).
  - `test_tall_canvas_keeps_hex_in_bottom_rows`: `compose_mountain(square, 1)` is 192×192; rows 0–23 at the left/right extremes are transparent; pixel (96, 180) opaque ground.
- [ ] **Step 2: Run** `python3 -m unittest tests.test_objects -v` — FAIL.
- [ ] **Step 3: Implement** `objects.py`, `objects.json` (write each `look`, e.g. `ForestT`: "a cluster of 5 dark-green conifer trees of different heights, snow-free"), CLI.
- [ ] **Step 4: Run all Python tests** — PASS.
- [ ] **Step 5: Generate and review:** `objects-generate --phase 2` (4 Codex sheets, reference `tools/unit-art/reference/cel-cartoon.png`), `objects-process --phase 2`; show `review.png` (each object on its ground tile) to the owner; regenerate rejects with notes; set approved to `"approved"` in `objects.json`.
- [ ] **Step 6: Build Phase 2:** `python3 cli.py build --phase 2`, `python3 cli.py mock --out work/mock-phase2.png`; mock shows forests/hills/mountains with beaches under them on coastal tiles.
- [ ] **Step 7: Commit** (`feat(terrain): Modern tileset phase 2 — features and mountains`).

---

### Task 7: First release — Phases 1+2 in game

**Files:**
- Modify: `core/src/com/unciv/Constants.kt:121` → `const val defaultTileset = "Modern"`
- Generated: `android/assets/ModernTerrain.atlas`, `ModernTerrain*.png`, `Atlases.json`

- [ ] **Step 1: Pack and run:** stop any running game (`pkill -f '[D]esktopLauncher'`), `DISPLAY=:20 ./gradlew desktop:run`. Expected: `Atlases.json` lists `ModernTerrain`; `ls android/assets/ModernTerrain*.png` lists ≤ 2 files.
- [ ] **Step 2: Owner play-test** (owner selects Options › Display › Tileset = Modern): medium map, look at coasts, rivers, forests on coasts, hills, mountains, borders in civ colours, roads, fog; nothing pixel-art among Phase 1+2 content.
- [ ] **Step 3: Switch the default** in `Constants.kt:121`.
- [ ] **Step 4: Run** `./gradlew tests:test` — BUILD SUCCESSFUL; Python suites in both tools — OK.
- [ ] **Step 5: Commit** (`feat(terrain): Modern is the default tileset`).

---

### Task 8: Phases 3–5 (resources, improvements and cities, wonders)

- [ ] **Step 1: Phase 3 — resources:** add the 35 G&K resources to `objects.json` (`phase 3`, kind `small`, image name = resource name), placement `small` offset to centre x 0.38 so an improvement fits beside it; generate, review, build, mock, commit.
- [ ] **Step 2: Phase 4 — improvements and cities:** the improvements listed in the spec (kind `small`, centre x 0.62) plus `<Name>-Pillaged` where `android/Images.Tilesets/TileSets/HexaRealm/Tiles/` has one, and `City center`, `City center-Medieval era`, `City center-Industrial era`, `City center-Modern era` (kind `tall`, neutral flag); same loop.
- [ ] **Step 3: Phase 5 — natural wonders:** the 14 wonders (kind `tall`); same loop.
- [ ] **Step 4: After each phase:** desktop run, owner play-test, `ModernTerrain` pages ≤ 2, `./gradlew tests:test` passes, commit.
