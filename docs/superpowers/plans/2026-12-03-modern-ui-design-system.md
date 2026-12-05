# Modern UI Design System Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A built-in "Modern" UI skin and about 170 redrawn everyday icons. Codex paints the materials and icons, a script builds every frame at the game's exact sizes, and today's screen layouts stay.

**Architecture:**
- `tools/ui-skin` gains three stages:
  - a concept stage, which builds Codex prompts and cuts the generated sheets into pieces;
  - a frame builder, which composes nine-patches from the cut materials;
  - an icon stage.
- The engine work already on this branch (Step 1 of the Classic plan) stays. Only small code additions follow: round rims, and fonts and ink from the earlier plan.

**Tech Stack:** Python 3 with PIL and numpy (`tools/ui-skin`); the Codex CLI (`codex exec --model gpt-6.1-sol`); Kotlin and libGDX Scene2D; JUnit with `GdxTestRunner`.

**Spec:** `docs/superpowers/specs/2026-12-03-modern-ui-design-system-design.md`. It builds on `docs/superpowers/specs/2026-12-03-classic-ui-skin-design.md` and its plan `docs/superpowers/plans/2026-12-03-classic-ui-skin.md`, whose Steps 1–2 are done.

## Steps and owner checks

| Step | Result | Owner check |
|---|---|---|
| 1 | Concept round: three Codex style sheets, mockups on the canvas | owner picks a style and parchment or navy |
| 2 | Frames: the Modern skin replaces Classic | yes |
| 3 | Fonts | yes |
| 4 | Text windows (parchment or navy) | yes |
| 5 | Remaining screens, pale tintable art, round rims | yes |
| 6 | Icons in batches of 16 | yes, each batch |
| 7 | Docs, verification, the owner's run on :20 | yes |

## Global Constraints

**Reference and copying**
- Genre inspiration only. No prompt names the reference game.
- Codex never receives the owner's reference screenshot.

**Codex**
- Run Codex as `codex exec --model gpt-6.1-sol --sandbox workspace-write --skip-git-repo-check -C <dir> -i <template> -- <prompt>`, the same pattern as `tools/unit-art/unitart/generate.py`.
- The owner reviews every Codex batch before use.

**Keep old behaviour**
- Every new config key and slot is optional. Without them, behaviour is today's.
- Minimal's and mod skins' frames, panels and widgets stay unchanged. Icons change for everyone (owner: "everywhere - fine").

**Sizes**
- Art is drawn at 2× and shown at `ninePatchScale` 0.5.
- Minimum sizes equal Minimal's (`Recipe.min_size`). Content padding equals today's.

**Rims**
- Rims go only on discs of 24 px and up.
- Never on icons inside text (`FontRulesetIcons`), and never on unit portraits with `UnitPortraits/Background`.
- Portrait rims take the outer circle's colour.

**Icons**
- Icons keep their file names and colour roles. White-symbol icons stay near-greyscale; stat icons keep their hue.

**Fonts.** Alegreya Sans Medium for text, Alegreya SC Bold for headings at size 24, as in the earlier plan's Step 3.

**Repository rules**
- Never commit `docs/Modders/uniques.md`.
- Commit or push only when the owner asks; push goes to remote `fork` only.
- No APK builds.

**Testing**
- Desktop under Xvfb :77, using `scratchpad/skinplay/run.sh`.
- Engine tests: `./gradlew tests:test`.
- Tool tests: `cd tools/ui-skin && python3 -m unittest discover -s tests`.

## Review Focus

1. **A Codex sheet with a piece missing, two pieces merged, or stray text.**
   - The cutter must report it, never silently assign the wrong blob.
   - Test: `test_cut_reports_missing_and_stray` (Task 1.2).
2. **States of one widget that differ in size or stretch margins.**
   - The building pieces must line up.
   - Test: `test_states_share_size_and_margins` (Task 2.1).
3. **Rims on tiny discs or inside text.**
   - They must not appear there.
   - Tests: `ringOnlyOnLargeDiscsWithSkinImages` (Task 5.2) and `portraitRingSkipsTextIconsAndUnitFrames` (Task 5.3).
4. **A white-role icon that comes back coloured.**
   - It would ruin the code's tints.
   - Test: `test_white_role_icons_near_greyscale` (Task 6.1).
5. **An icon redrawn at a different canvas size than its original.**
   - It would draw bigger or smaller in place.
   - Test: `test_icon_keeps_original_canvas` (Task 6.1).

---

## Step 1: Concept round (owner picks)

### Task 1.1: Codex style-sheet prompts and layout template

**Files:**
- Create: `tools/ui-skin/skinart/concept.py`
- Modify: `tools/ui-skin/cli.py` (new command `concept <style>`)
- Test: `tools/ui-skin/tests/test_concept.py`

**Interfaces:**
- Produces: `CONCEPT_STYLES: dict[str, str]`, three keys:
  - `navy`: navy enamel with polished gold rim;
  - `teal`: teal glass with bronze rim;
  - `slate`: blue slate with brass rim and small rivets.
- Produces: `PIECES: dict[str, tuple[int, int, int, int]]`, mapping a piece name to its box `(x, y, w, h)` on a 1536×1024 sheet. The names are:
  - `window`, `title`, `inner`;
  - `button`, `button_hover`, `button_pressed`, `button_primary`;
  - `tab`, `tab_active`;
  - `check`, `check_on`;
  - `dropdown`, `slider`;
  - `disc`;
  - `icon_gold`, `icon_science`, `icon_food`, `icon_production`, `icon_military`, `icon_settings`.
- Produces: `def draw_template(path: Path) -> None`: flat magenta `#FF00FF` with light-grey filled boxes at `PIECES`, and no text.
- Produces: `def build_sheet_prompt(style: str, out_name: str) -> str`.
- Produces: `def run_codex(prompt: str, template: Path, work_dir: Path, out_name: str, timeout_s: int = 1500) -> Path`. Same contract as `tools/unit-art`: it raises if no landscape image is produced.

- [ ] **Step 1: Write the failing tests**

```python
def test_boxes_fit_and_do_not_overlap():          # every box inside 1536x1024 with >= 24 px gaps
def test_template_is_magenta_with_grey_boxes():   # pixel at a box centre is grey, between boxes is (255,0,255)
def test_prompt_lists_every_piece_and_rules():    # each piece described; contains "no text", "#FF00FF", "do not imitate"
def test_prompt_never_names_a_commercial_game():  # no "Civilization", "Civ ", "Firaxis" in any style's prompt
def test_unknown_style_rejected():                # build_sheet_prompt("x", ...) raises ValueError
```

- [ ] **Step 2: Run, see them fail, implement, see them pass.** Run `cd tools/ui-skin && python3 -m unittest tests.test_concept`.
- [ ] **Step 3: Run Codex once per style, in parallel, in the background.** Run `python3 cli.py concept navy`, then `teal`, then `slate`. Sheets go to `tools/ui-skin/work/concept/<style>.png`. `work/` is git-ignored: add it to `.gitignore` if it isn't.

### Task 1.2: Cutting a sheet into pieces

**Files:**
- Create: `tools/ui-skin/skinart/materials.py`
- Test: `tools/ui-skin/tests/test_materials.py`

**Interfaces:**
- Consumes: `PIECES` (Task 1.1).
- Produces: `def cut_sheet(sheet: Image, boxes: dict[str, tuple]) -> CutResult`, where `CutResult` has:
  - `pieces: dict[str, Image]` (RGBA, magenta keyed out, cropped to content);
  - `missing: list[str]`;
  - `stray: list[tuple]` (bounding boxes of blobs that belong to no box).
- How it works:
  - Key out magenta (distance below 90 from `#FF00FF`, softened at the edge).
  - Label the connected blobs.
  - Assign each blob to the box it overlaps most.
  - Blobs overlapping no box go to `stray`.
  - Several blobs in one box are merged.
  - A box with no blob goes to `missing`.

- [ ] **Step 1: Write the failing tests**

```python
def test_cut_finds_shifted_pieces():         # synthetic sheet, shapes drawn 30 px off their boxes -> all found, right names
def test_magenta_becomes_transparent():      # cut piece corner pixel alpha == 0, inner pixel alpha == 255
def test_cut_reports_missing_and_stray():    # a box left empty -> in missing; a blob in a gap -> in stray
def test_two_blobs_in_one_box_merge():       # a check mark and its box in one box -> one piece covering both
```

- [ ] **Step 2: Run, see them fail, implement, see them pass.**
- [ ] **Step 3: Cut the three real sheets.** Run `python3 cli.py cut <style>`. It writes `work/concept/<style>/<piece>.png` and prints missing and stray pieces. If a sheet misses pieces, rerun Codex for that style once.

### Task 1.3: Concept mockups (throwaway, outside the repo)

**Files:**
- Create: `~/Documents/unciv-ui-design/mockup-renderer/modern_concepts.py`
- Output: `~/Documents/unciv-ui-design/modern-concepts/<style>-{menu,options,world,text}.jpg`

**Interfaces:**
- Consumes: the cut pieces at `tools/ui-skin/work/concept/<style>/`.
- Consumes the mockup renderer's helpers: `render.nine(img, margins, w, h, scale)` and `render.font`.

**What to draw.** Each screen follows today's game layout as in the step-2 screenshots (`scratchpad/skinplay/s2b-*.png`). Render at 1280×800 with Alegreya fonts.
- **Menu:** the main menu with two columns of menu buttons, each with an icon disc.
- **Options:** the Options popup with:
  - the tab row (Display active);
  - section headings;
  - check boxes;
  - dropdowns;
  - a slider;
  - a close button.
- **World:** the world screen with:
  - the top bar with stats in small discs;
  - the round menu button;
  - the Next unit button;
  - unit actions down the left;
  - the unit panel bottom-left;
  - the minimap frame bottom-right;
  - round notifications on the right.
- **Text:** one tutorial-style popup drawn twice, side by side: left on a lighter navy pane with light text, right on parchment with ink `#26170C`.

The map background is `~/Documents/unciv-ui-design/terrain-looks/ingame-9-shapes-forests-hills.jpg`, cropped and scaled.

No tests: these are throwaway mockups, not shipped.

- [ ] **Step 1: Write the renderer and render all four screens for each style.**
- [ ] **Step 2: Look at every image.** Fix clipped text, pieces stretched badly, or text over ornament.

### Task 1.4: Canvas row and the owner's pick

- [ ] **Step 1: Read the canvas first.** Read `project/canvas.json` from https://claude.ai/artifact/62RaN62uEskeBpvtLS22pR to avoid conflicts.
- [ ] **Step 2: Upload the 12 JPGs and the three raw sheets as assets.**
- [ ] **Step 3: Add a row per style plus a note.** Each row has 4 boards and the raw sheet. The note explains the choices: the style, and parchment or navy for text windows.
- [ ] **Step 4: Publish, then stop.** Ask the owner to pick. Record the pick in the ledger and in memory.

---

## Step 2: Frames, the Modern skin (owner check)

### Task 2.1: Frame builder

**Files:**
- Create: `tools/ui-skin/skinart/frames.py`
- Test: `tools/ui-skin/tests/test_frames.py`

**Interfaces:**
- Consumes: `cut_sheet` pieces of the chosen style (Task 1.2).
- Produces:
  - `def flat_fill(piece: Image) -> Image`: a seamless, low-variance fill tile;
  - `def rim_strip(piece: Image) -> Image`: a seamless horizontal rim;
  - `def compose(kind: str, size: tuple[int, int], state: str) -> Image`:
    - `kind` is one of `panel`, `button`, `tab`, `field`, `check`, `disc`, `ring`;
    - `state` is one of `normal`, `hover`, `pressed`, `disabled`, `selected`, `pale`;
  - `def frame_margins(kind: str) -> tuple[int, int, int, int]`.
- The states:
  - `hover` = normal with value +12%;
  - `pressed` = value −15%, with a 2-px inner shadow at the top;
  - `disabled` = `recolour.dim`;
  - `pale` = greyscale fill at 85% value with a light rim.

- [ ] **Step 1: Write the failing tests**

```python
def test_states_share_size_and_margins():      # every state of button/tab/field: same size, same frame_margins
def test_corners_identical_across_states_except_tone():  # normal vs hover corners differ only in value, not shape (alpha equal)
def test_fill_centre_is_calm():                # std of centre luminance < 6 for panel/button normal
def test_pale_is_greyscale():                  # mean HSV saturation of opaque pixels < 0.08
```

- [ ] **Step 2: Run, see them fail, implement, see them pass.**

### Task 2.2: The Modern skin replaces Classic

**Files:**
- Modify: `tools/ui-skin/skinart/slots.py`. `Recipe` gains `kind` and `state`, used instead of `source` and `treatment`. The kit treatment path is removed.
- Modify: `skinart/build.py`, `cli.py`. Output goes to `Skins/Modern`, and the config to `jsons/Skins/Modern.json`.
- Delete: `android/Images.Skin/Skins/Classic/`, `android/assets/jsons/Skins/Classic.json`, `tools/ui-skin/kit/`.
- Modify: `core/src/com/unciv/Constants.kt` (`defaultSkin = "Modern"`).
- Rename: `tests/src/com/unciv/models/skins/ClassicSkinConfigTest.kt` → `ModernSkinConfigTest.kt`.

The slots are the 35 of Step 2 of the Classic plan, with the same names, `min_size`, padding and `COLOUR_SLOTS`. `SKIN_KEYS` colours come from the chosen style.

- [ ] **Step 1: Update the tests first.** In `test_slots.py`, `config()["fallbackSkin"] == "Minimal"` stays and the output folder is `Modern`. In `ModernSkinConfigTest`, `defaultSkin == "Modern"`. Run them and see them fail.
- [ ] **Step 2: Implement and rebuild.** Run `python3 cli.py build`. Then run both suites: they pass.
- [ ] **Step 3: Owner check.** Screenshots on :77, the same set as the Classic Step 2:
  - the main menu;
  - Options, with a dropdown open;
  - new game;
  - the world screen;
  - the world menu;
  - German;
  - Minimal for comparison.

  Put them on a canvas row and wait for the owner.

### Step 2 as built (2026-12-03)

The owner chose `sandmetal` and asked for button kinds, so this step grew. The ledger has every ruling.
- **Frames.** `skinart/frames.py` fits the Codex pieces in `tools/ui-skin/materials/` (tracked copies) to each slot's size.
  - `compose(material, size, state)` takes a material name, not an abstract kind. A widget's sibling pieces (the selected tab, the ticked box) are resized to the plain piece's size.
  - Fills: one colour per row for buttons, fields and tabs; flat for windows. Edge fringes are cleaned.
  - Steel and emerald are darkened so light labels reach 4.5:1.
- **Slots.** 49 slots:
  - six button kinds × four states, including the new `General/ButtonGold*`, `ButtonSilver*` and `ButtonSteel*`, and Disabled for every kind;
  - check box, select box, slider, scroll knob, text field, list, tabs;
  - `General/Popup/InnerTable` and `General/AnimatedMenu` (sand, with `inkColor`), the menu button and the key button.
- **Ink**, moved here from Step 4:
  - `PaperInk` and `PaperInkAction` (`core/.../ui/components/`).
  - Call sites keep `getUiBackground(...)`, which the docs writer needs, and add `setInkFor(path)`.
  - Check boxes on sand are inked too. A see-through background doesn't count as a panel.
- **Button styles.** TextButton styles `gold`, `silver` and `steel` (Skin.json and `SkinWidgetStyles`). No button uses them yet; that's the owner's call.
- **Tabs.** Label colours come from `General/Tab` and `General/TabSelected` `foregroundColor`.
- **Left for Step 5:** the top bar, close button, round rims, world-menu buttons (`SmallButtonStyle`) and the tooltip.

---

## Step 3: Fonts (owner check)

Tasks 3.1 and 3.2 of `docs/superpowers/plans/2026-12-03-classic-ui-skin.md`, unchanged, with the font keys set in `SKIN_KEYS` of the Modern config. The tests and interfaces are as written there.

---

## Step 4: Text windows (owner check)

- **If the owner picked parchment:** Tasks 4.1 to 4.3 of the Classic plan, unchanged (ink rule, `ParchmentInkAction`, `setUiBackground`, parchment slots). The parchment art comes from `compose("panel", size, "parchment")`, which adds a parchment state to Task 2.1 with its own test, `test_parchment_is_light`.
- **If the owner picked navy:** the same slot list gets a lighter navy pane, `compose("panel", size, "light")`. There's no ink mechanism. The tooltip and notifications keep light text. The code changes are the new slots `CivilopediaScreen/EntryPane`, `General/Popup/TextBackground` and `PickerScreen/Description`, as in the Classic plan's Task 4.3, using `background = getUiBackground(...)`.

Then screenshots: Civilopedia, a tutorial popup, the tech picker description, notifications and a tooltip. Owner check.

---

## Step 5: Remaining screens, pale art and round rims (owner check)

### Task 5.1: Remaining slots

This is the Classic plan's Task 5.1 slot lists: wood-or-well becomes `panel`/`field` normal, and neutral becomes `pale`. It also includes the three title-band slots: `CityScreen/CityConstructionTable/Header`, `NewGameScreen/NationTable/Title` and `PolicyScreen/PolicyBranchHeader`, made with `compose("panel", size, "title")`.

The tests are `test_every_slot_built` (extended) and `test_neutral_slots_are_greyscale`.

### Task 5.2: Rims on `IconCircleGroup`

**Files:**
- Modify: `core/src/com/unciv/ui/components/widgets/IconCircleGroup.kt`
- Test: `tests/src/com/unciv/ui/components/widgets/IconCircleRingTest.kt`

**Interfaces:**
- Consumes: `SkinStrings.getUiStateImage` (Classic plan, Task 1.2).
- Produces, on the companion: `fun ringFor(size: Float, image: (String) -> Drawable?): Pair<Drawable, Drawable>?`. It returns the disc and the ring only when both `General/IconDisc` and `General/IconRing` exist and `size >= 24f`.
- When non-null, the disc replaces the circle image, keeping the code tint, and the ring is added above it, untinted, below the icon.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun ringOnlyOnLargeDiscsWithSkinImages()  // both images + 30f -> pair; 20f -> null; missing ring -> null
```

- [ ] **Step 2: Run, see it fail, implement, see it pass.**

### Task 5.3: Rims on `Portrait`

**Files:**
- Modify: `core/src/com/unciv/ui/images/Portrait.kt`
- Test: `tests/src/com/unciv/ui/images/PortraitRingTest.kt`

**Interfaces:**
- Produces: `fun Portrait.Companion.wantsRing(size: Float, isTextIcon: Boolean, hasUnitFrame: Boolean): Boolean`. It is true only when `size >= 24f`, `!isTextIcon` and `!hasUnitFrame`.
- The ring is drawn above the outer circle, tinted with the outer circle's colour.
- `FontRulesetIcons` passes `isTextIcon = true`.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun portraitRingSkipsTextIconsAndUnitFrames()  // (30,false,false) true; (30,true,false) false; (30,false,true) false; (20,false,false) false
```

- [ ] **Step 2: Run, see it fail, implement, see it pass.**
- [ ] **Step 3: Screenshots and owner check.** Capture the city screen, tech tree, policies, promotions, nation picker, diplomacy, overview, load game, mod manager, victory screen and a war city banner. Then wait for the owner.

---

## Step 6: Icons (owner check per batch)

### Task 6.1: Icon sheets

**Files:**
- Create: `tools/ui-skin/skinart/icons.py`, `tools/ui-skin/icons.json`
  - `icons.json` holds the batch lists: 11 batches of up to 16 names, with folder and colour role.
  - The order is StatIcons, then UnitActionIcons, then NotificationIcons, then OtherIcons.
  - These primitives are excluded: `Circle`, `Hexagon`, `whiteDot`, `Discord`, `Github`.
- Test: `tools/ui-skin/tests/test_icons.py`

**Interfaces:**
- Produces:
  - `def build_icon_prompt(batch: list[IconSpec], style_ref: Path) -> str`. The prompt uses a 4×4 grid on magenta. Its reference image is the chosen concept's six sample icons, which is our own art.
  - `def cut_icons(sheet: Image, batch) -> dict[str, Image]`.
  - `def fit_like(original: Image, new: Image) -> Image`: same canvas size as the original, the content trimmed and centred to the original's content box.
  - `def role_ok(img: Image, role: str, original: Image) -> bool`:
    - for `white`, the mean saturation of opaque pixels is below 0.12;
    - for `colour`, the mean hue is within 25° of the original's.
- `cli.py icons <batch>` runs Codex and cuts. `cli.py icons-install <batch>` writes the approved icons over the originals under `android/Images.Icons/...` and `android/Images.ConstructionIcons/UnitActionIcons/`.

- [ ] **Step 1: Write the failing tests**

```python
def test_icon_keeps_original_canvas():          # fit_like(original 100x100, new 300x260) -> 100x100, content centred
def test_white_role_icons_near_greyscale():     # role_ok(coloured, "white", ...) False; greyish True
def test_stat_icon_hue_kept():                  # role_ok(green food icon, "colour", original green) True; red -> False
def test_batches_cover_all_listed_icons_once():  # icons.json names == files in the four folders minus exclusions, no duplicates
```

- [ ] **Step 2: Run, see them fail, implement, see them pass.**

### Task 6.2: Batches with owner review

For each batch:
1. Generate the sheet.
2. Cut the icons.
3. Put them on a canvas board beside today's icons.
4. The owner approves or asks for redraws.
5. Install the approved icons.
6. Check them in game: the top bar, unit actions, notifications and menus.

---

## Step 7: Docs, verification and the owner's run

- [ ] **Step 1: Update the modder docs.** Add the new keys and slots from both plans, including `General/IconDisc` and `General/IconRing`, to `docs/Modders/Creating-a-UI-skin.md`, and regenerate the slot table. Keep `docs/Modders/uniques.md` unstaged.
- [ ] **Step 2: Run both suites.** Expect all to pass, and report the counts.
- [ ] **Step 3: Check Minimal.** Its frames must match the Step 1 baseline shots; icons differ by design.
- [ ] **Step 4: Report atlas sizes.**
- [ ] **Step 5: The owner's run.** Start the game on :20 for the owner. Commit and push only when asked.
