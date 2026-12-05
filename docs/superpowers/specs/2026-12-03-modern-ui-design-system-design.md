# "Modern" UI design system: design

Date: 2026-12-03. Branch `feature/classic-skin` (worktree `/home/intel/Documents/unciv-classic-skin`), nothing committed.

This replaces the art direction of `2026-12-03-classic-ui-skin-design.md`. The engine parts of that design stay:
- real state images;
- frame scale;
- ink on parchment;
- skin fonts;
- the build steps.

Step 1 (engine) of its plan is built and tested. Step 2 put the Classic kit into the game.

## Intent

Applied to the real game, the Classic Dark Fantasy kit did not look good, in the owner's words. My reading of why:
- The kit was made for large RPG screens, with thick frames and ornate corners.
- The game packs many small widgets close together: 50 px buttons, thin rows, panels side by side.

The owner asked for a new design system made with Codex: buttons, dialogs, icons and so on. It should be designed to apply to the codebase with minimal changes.

**Reference.** The owner gave a screenshot of a commercial 4X game's interface, as the reference for buttons and icons, not for screen layout. The owner said "screen doesn't have to like this, just reference for buttons and etc". What it shows:
- deep navy and teal, slightly see-through panels with thin gold and bronze edges;
- round icon buttons with a metal rim and a bright symbol;
- compact type and thin rows;
- pale-gold small-caps titles on a darker band;
- brass ornament only on a few big pieces.

**Genre inspiration only.** Everything is our own art. Nothing is traced, copied or imitated piece by piece, and no prompt names that game.

**What success looks like:** the owner runs the desktop game and the buttons, panels, popups and round icons read as one polished, compact strategy-game system. They sit well over the painted map, and today's screen layouts are unchanged.

## Goals

1. **A concept round.**
   - Codex makes two or three style sheets in the reference's family.
   - Each sheet is shown as mockups of three real game screens on the design canvas: the main menu, the Options popup, and the world screen with a unit selected.
   - The owner picks one before anything is built.
2. **A built-in skin named "Modern".** It matches the Modern terrain and units.
   - It replaces the Classic art on this branch: the Classic skin folder and its config go away.
   - It becomes the default skin. Minimal stays selectable.
3. **A frame kit built by script from Codex-painted materials.** It covers:
   - buttons (default, positive, negative; normal, hover, pressed, disabled);
   - tabs;
   - check boxes;
   - select boxes and their open list;
   - sliders, the scroll knob and text fields;
   - list selection;
   - tooltip;
   - popup windows and the world menu;
   - title bands;
   - the screen panels of step 5;
   - pale tintable versions for the parts the game colours.
4. **Round icon frames.** Round icons get the rimmed-disc look, and the disc colour stays the game's own.
5. **Fonts and text windows,** as in the earlier design:
   - Alegreya Sans for text, Alegreya SC for headings;
   - text-heavy windows on parchment with dark ink, or on navy. The concept round shows both and the owner picks.
6. **About 170 everyday icons redrawn by Codex** in one consistent style, in batches the owner reviews.

| Folder | Icons |
|---|---|
| `OtherIcons` | 93 |
| `StatIcons` | 20 |
| `NotificationIcons` | 20 |
| `UnitActionIcons` | 38 |

The file names stay the same, so no code changes are needed for them.

**They replace today's icons for every skin**, Minimal included. The owner chose this: "everywhere - fine". It's the
same as the new unit portraits.
- The shared atlases simply get the new files.
- There is no per-skin icon lookup.

## Non-goals

- Changing screen layouts.
- Redrawing icons for buildings and wonders (336 construction icons), techs (84), policies (61), promotions (51), resources and improvements.
- Unit portraits and map art.
- The online screens, which are plan-only.
- Android builds. Android must still compile.

## Anti-goals

The system is a failure, even if it technically works, if any of these happens:

- It looks copied from the reference game rather than inspired by its genre.
- Text is hard to read anywhere, or text sits over frame ornament.
- A layout moves or overflows, or widgets swell or shrink.
- The Minimal skin's or a mod skin's frames, panels and widgets look different from today. The shared icons change
  for everyone; that's the owner's choice.
- An icon loses its meaning: it can't be recognised at 20 px, or a code tint no longer shows.
- Icon batches don't look like one family.
- Button states don't match, or corners and edges don't line up when stretched.

## Constraints

**Codex**
- Codex is run as in `tools/unit-art`: `codex exec --model gpt-6.1-sol` with a reference image.
- The owner reviews every Codex batch before it is used.

**Art and licences**
- Generated art is ours.
- No paid-kit art.
- Fonts are OFL, with their licence text shipped.

**Repository rules**
- The fork is private.
- Commit only when the owner asks, and push only when told.
- Never commit `docs/Modders/uniques.md`.

**Keep old behaviour**
- Every new config key and slot is optional. Without them, behaviour is today's.

**Sizes**
- Art is drawn at 2× and shown at `ninePatchScale` 0.5.
- Minimum sizes equal Minimal's: buttons 52×50, select boxes 40×30.
- Content padding equals today's.
- Step 2 found and solved these with `Recipe.min_size` and the padding rules in `tools/ui-skin`.

**Testing**
- Desktop under Xvfb :77.
- The owner checks screenshots after each visible step, then runs the game on display :20.

## Approaches considered

- **A. Codex paints whole kit sheets; the script only cuts them.** Not chosen. Codex rarely keeps corners identical, centres flat enough to stretch, or states matching, so this means much hand-fixing.
- **B. Codex paints materials and icons; a script builds every frame at exact sizes and states.** CHOSEN by the owner. It works like the unit-art pipeline.
- **C. Script only, no Codex.** Not chosen. Earlier self-drawn skins looked flat to the owner, and it can't make icons.

## The design

### 1. Concept round

**Codex makes two or three style sheets**, each a different reading of the reference family. Examples:
- navy enamel with gold rim;
- teal glass with bronze rim;
- slate and brass.

Each sheet is one image on a fixed layout given in the prompt, with labelled regions for:
- a panel fill with subtle texture and no strong pattern;
- a straight rim strip;
- one corner ornament for big panels;
- a title band;
- a button face in normal, hover and pressed;
- a round disc with its rim and shine;
- a check mark;
- a dropdown arrow;
- a slider knob;
- six sample icons.

**Reference for Codex.** Codex is NOT given the owner's reference screenshot, because it belongs to a commercial game
and passing it in would push the result towards copying. Instead, the qualities listed under Intent go into the prompt
as words, together with a layout template we draw. This is my call.

**Mockups.** The mockup renderer, `~/Documents/unciv-ui-design/mockup-renderer`, draws the three screens with those materials. Each style gets one canvas row:
- the main menu;
- the Options popup;
- the world screen with a unit selected.

Text windows are shown both ways, parchment and navy.

**The owner's pick** sets:
- the style;
- the text-window choice;
- anything the owner wants changed. One more round is allowed if needed.

### 2. Frames (the Modern skin)

**Building the pieces**
- `tools/ui-skin` gets a material stage. It crops the chosen sheet's regions, then cleans them: flattens the fill, makes the rim strip seamless, and cuts out the background.
- A builder composes each nine-patch from fill, rim and corners at the exact size the slot needs. The same pieces give every state:
  - hover is lighter;
  - pressed is darker and set in;
  - disabled is greyed.
- Slot names, `min_size`, padding, `COLOUR_SLOTS` and the config writer are reused from step 2. The skin folder and config become `Modern` (`jsons/Skins/Modern.json`).

**Coverage.** The slots of step 2, plus those of the earlier plan's step 5.

**Title bands.**
- Titles get their look from the heading font and colour (pale-gold small caps), not from a band behind every popup
  title. A band there would need new code in the shared title helpers and could move layouts.
- The band art is used only where the game already has a header slot:
  - `CityScreen/CityConstructionTable/Header`;
  - `NewGameScreen/NationTable/Title`;
  - `PolicyScreen/PolicyBranchHeader`.
- This is my call.

**Pale versions.** The tintable versions, for the earlier design's section 4b, are greyscale fill with a light rim. They're for tech buttons, policy and promotion states, nation colours, `SmallButtonStyle` and the music track list.

**Tests**
- Every slot is built.
- Nine-patches are valid.
- Minimum sizes and paddings match Minimal.
- All states of a slot share the same size and stretch margins.
- Pale versions are greyscale.

### 3. Round icon frames

**How round icons are drawn today.** `IconCircleGroup` draws `OtherIcons/Circle`, tinted by code (nation colours, white), with the icon on top.

**New optional skin images**
- `General/IconDisc` replaces the plain circle. It's a pale fill that keeps the code tint.
- `General/IconRing` is drawn above the disc, untinted. It's the metal rim and shine.

**Where they apply**
- `IconCircleGroup` uses them when the skin has them and the disc is at least 24 px (the builder may tune this). Smaller discs, such as map markers, stay as today.
- Without the images, everything is as today.

**`Portrait` gets the rim too** (my call). Portrait draws the big round icons:
- tech-tree icons;
- city construction list entries;
- Civilopedia entries;
- nation icons in the new-game picker;
- promotions.

The rules for Portrait:
- **Rim colour.** Portrait's outer circle carries meaning: the nation's outer colour, the tech colour, red for an
  unavailable wonder. So the rim there is drawn tinted with that outer colour: coloured metal, not plain gold. The
  meaning stays visible.
- **Excluded:**
  - icons inside text (`FontRulesetIcons`);
  - discs under 24 px;
  - unit portraits that use their own cream frame (`UnitPortraits/Background`).

This is a small code change, with tests for both cases.

### 4. Fonts and text windows

- **Fonts.** Alegreya Sans Medium and Alegreya SC Bold, bundled. Headings at the heading size (24) use SC. This is the earlier plan's step 3, unchanged.
- **Text windows.** The concept round decides between them:
  - **Parchment:** the earlier plan's step 4 (ink mechanism, `inkColor`, `paperColor`, the same surface list).
  - **Navy:** a lighter navy pane with light text, and no ink mechanism needed.

### 5. Icons

**Generation**
- Codex makes sheets of 16 icons (a 4×4 grid) from one fixed style prompt plus a reference sheet cut from the chosen concept.
- The script cuts, trims, centres and sizes each icon like the file it replaces, keeping the name.

**Colour roles stay as today**
- Icons drawn white so code can tint them (most of `OtherIcons`, `UnitActionIcons`, `NotificationIcons`) stay light and neutral, with only soft shading.
- Coloured icons (`StatIcons`) stay coloured, in the same hue.

**Order.** Stat icons first, then unit actions, then notifications, then other icons. There are about 11 batches.

**Review**
- Each batch goes on the canvas beside today's icons, and the owner approves or asks for redraws.
- Approved icons are checked in game: the top bar, unit actions, notifications.

**Tests**
- Every replaced file exists, with the same name and size class.
- White-role icons are near-greyscale.
- The stat icons' hue stays within a set range of today's.

### 6. Steps

The owner checks screenshots after each step except the last before moving on.

| Step | Work |
|---|---|
| 1 | Concept round |
| 2 | Frames: Modern skin; Classic art removed |
| 3 | Fonts |
| 4 | Text windows |
| 5 | Remaining screens, pale tintable art, round icon frames |
| 6 | Icons, in batches |
| 7 | Modder docs, full verification, the owner's run on :20; commit when asked |

## Left to the builder

- Prompt wording and the sheet layouts.
- Clean-up details.
- How states are derived.
- The ring size threshold.
- Exact slot-to-piece choices.
- Batch grouping of icons.

## My calls for the owner to check

1. The skin is named "Modern" and replaces Classic. The Classic art and config are removed from this branch, where nothing was committed.
2. Round rims appear only on discs of 24 px and up. Map markers and icons inside text stay plain. The big Portrait
   icons (tech tree, city list, Civilopedia, nation picker) get a rim tinted with their own outer colour.
6. Codex never sees your reference screenshot, only a written description of its qualities.
7. No band behind every popup title. Headings get their look from the gold small-caps font; band art only appears
   in the three places that already have a header slot.
3. Icons keep their colour roles: white symbols stay tintable, stat icons keep their colours.
4. Text windows: parchment or navy is decided by you in the concept round.
5. Fonts stay Alegreya Sans and Alegreya SC.

## Concept round outcome (2026-12-03)

The owner reviewed 15 concept styles on the design canvas and chose **"sharp & metal, sand and dark brown"**
(style `sandmetal`). Its pieces are in `tools/ui-skin/work/concept/sandmetal/`. The owner's words along the way:
- "single color can't make UI looks modern";
- "use this sand and dark brown color";
- "remove header here (on dialogs)";
- "since this is mobile game, all should be clearly visible";
- "looks like web page, rather than game";
- "sharp and metal";
- "looks good, let's use this".

**Look**

| Element | Treatment |
|---|---|
| Panels and popups | sand |
| Buttons, fields, check boxes, frames | dark bronze-brown metal |
| Main action | dark bronze-brown metal with a gold-bronze edge |
| Top bar | light sand in a metal frame |
| Tabs | light sand; the selected tab dark bronze |
| Icons | each in its own colour |

**Shape and material**
- Cut (chamfered) corners.
- Bronze metal frames with crisp bevels and rivets.
- Raised buttons with a 3D lip, and outlined labels.
- Angled tabs.
- Bronze rings on round buttons.
- A faceted slider knob and an octagonal close button.

**Changes to the design above**
1. **No header bands on dialogs.** The "title band behind popup titles" question is closed. The title piece is used only in the three existing header slots.
2. **Clarity rule.** Nothing busy behind text; every bar contrasts with the buttons on it.
3. **Dark text on sand everywhere** (my call). Almost every panel is now sand, so default white labels would be unreadable on most screens.
   - The ink mechanism (earlier plan, Task 4.1–4.2) applies to **every sand slot**, not only to text windows.
   - Labels on buttons and on dark fields keep light text, because the ink walker skips Buttons and tables with their own background.
   - The mechanism moves from Step 4 into Step 2, so the first in-game screenshots are readable.
4. **Text-heavy windows use the plain sand pane** (my call). The owner left this open. Parchment looked almost the same as sand, so there is no separate parchment surface.

**Button kinds** (owner: "add some more button kinds.. like gold, silver, bronze, steel, etc")

Six finishes in the same shape, each with normal, hover, pressed and disabled states. Pieces are in
`tools/ui-skin/work/concept/buttons/pieces/`, backed up to `~/Documents/unciv-ui-design/modern-concepts/button-pieces/`.

| Finish | Use | Unciv style |
|---|---|---|
| Gold | main and premium actions | new style `gold` |
| Silver | secondary actions | new style `silver` |
| Bronze | everyday buttons | `default` |
| Steel | neutral and system buttons | new style `steel` |
| Crimson | risky actions | `negative` |
| Emerald | confirm actions | `positive` |

- **New code.** The three new styles need small code: new TextButton styles in `Skin.json`, filled by `SkinWidgetStyles` from slots `General/ButtonGold*`, `General/ButtonSilver*` and `General/ButtonSteel*`.
- **Not yet decided.** Which buttons use them, for example Next turn in gold. That's a later decision with the owner.
- **Labels.** Plain text, never outlined (owner: "do not outline the text, it's more harder to read").
