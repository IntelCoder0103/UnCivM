# Classic UI skin in the real game: design

Date: 2026-12-03. Branch `feature/classic-skin`, from `feature/painted-terrain`. Worktree `/home/intel/Documents/unciv-classic-skin`.

## Intent

The owner wants the game's own screens to look like the approved Classic mockups: wood and brass frames,
crimson main buttons, parchment centres on windows with a lot of text, and the mockup fonts. Today the game
uses the Minimal skin: flat dark-blue rounded rectangles and the system font. That clashes with the painted
map art.

**Why now:** the painted terrain is done. The UI is the most visible part that still looks like the old game.

**What success looks like:** the owner runs the desktop game and every screen reads as the mockups. Screens
keep today's layout, nothing has moved, and all text is easy to read.

## Goals

1. **A new built-in skin, "Classic":**
   - The game's default skin.
   - Minimal stays selectable in Options → Display → UI Skin.
2. **Art from the Classic Dark Fantasy RPG UI Kit:**
   - The kit is by Amompharetus, CC0.
   - The art is treated as on the Online boards of the design canvas, which are the look the owner approved last:
     - the kit's grey iron is recoloured to wood brown;
     - the brass, gold and crimson stay;
     - windows have a dark frame.
   - Window centres:

     | Window kind | Centre | Text |
     |---|---|---|
     | A lot of text | parchment (`panel_parchment_clean`) | dark ink |
     | Simple forms | dark | light |
3. **Real button states:**
   - Buttons get drawn images for normal, hover, pressed and disabled, instead of one shape tinted by code.
   - The same applies to checkboxes, select boxes, sliders, scrollbars and text fields.
4. **Dark ink on parchment:**
   - Text on a parchment surface turns dark automatically, including text added later.
5. **The mockup fonts:**
   - Alegreya Sans Medium for all text, and Alegreya SC Bold for headings.
   - Both are bundled with the game.
   - Alegreya covers Latin, Cyrillic, Greek and Vietnamese. Other scripts fall back to the system font, as they
     do today.
6. **Frames at a sensible size:**
   - Kit corners are 14 to 48 px.
   - A skin can draw its nine-patches at a smaller scale, so frames and minimum sizes shrink while the art stays
     sharp.

## Non-goals

- New layouts, which was option C:
  - title ribbons on popups;
  - the mockup's main menu arrangement;
  - Civilopedia rows with portraits.

  These can come later, one screen at a time.
- New icons, round icon frames, unit portraits or cursors.
- The online screens. They don't exist in code; online work stays plan-only.
- Android builds. Desktop only, as the owner's rules require. Android must still compile.

## Anti-goals

The skin is a failure, even if it technically works, if any of these happens:

- Text is hard to read anywhere, such as white on parchment, dark on dark, or text over frame ornaments.
- You can't tell whether a button is pressed, hovered or disabled.
- A layout moves or overflows. Examples: small buttons swell, popups grow off-screen, or rows no longer fit.
- The Minimal skin or a mod's skin looks different from today.
- The UI gets noticeably slower, or a parchment window allocates on every frame.

## Constraints

**Licences**
- Kit art is CC0, so no credit is needed. Keep the kit's README with the copied source images anyway.
- The fonts are SIL OFL 1.1. Their licence text ships next to them.

**Repository rules**
- The fork is private (remote `fork`).
- Commit only when the owner asks, and push only when told.
- Never commit `docs/Modders/uniques.md`.

**Keep old behaviour**
- Every new skin-config key and skin slot is optional.
- With the key or slot absent, the game behaves exactly as today. This keeps Minimal and mod skins unchanged.
- A font the player chose in Options → Advanced still wins over the skin's fonts.

**Test before the owner sees it**
- Test on desktop under Xvfb (:77).
- The owner reviews screenshots, then runs it on their display (:20) before anything is committed.

## Approaches considered

- **A. Images and config only.** Not chosen. This can't give parchment, because text colours are fixed white in
  code. It also can't give the fonts, and button states stay as code tints that turn coloured art muddy.
- **B. Images plus a small code change.** CHOSEN by the owner. The layouts stay as today.
- **C. B plus new layouts.** Not chosen for now. It touches dozens of screens and makes later merges from
  upstream Unciv harder.

## How it works today (engine facts)

**Skin images and config**
- Skins are folders `android/Images.Skin/Skins/<Name>/` of `.9.png` images, packed into `Skin.atlas` at desktop
  start.
- Each skin has a config `android/assets/jsons/Skins/<Name>.json` (`SkinConfig`). The keys are:
  - `baseColor`, `clearColor`, `defaultVariantTint` and `fallbackSkin`;
  - `skinVariants[path]` with `image`, `tint`, `alpha`, `foregroundColor` and `iconColor`.
  - `foregroundColor` and `iconColor` are parsed but no code reads them.
- `SkinStrings.getUiBackground(path, default, tint)` looks for a background in this order:
  1. the variant image;
  2. the image at `path`;
  3. the base shape;
  4. the fallback skin;
  5. a solid colour.

  The slots are listed in `docs/Modders/Creating-a-UI-skin.md`. About 68 of the 97 image slots default to a
  solid colour, so a skin only reaches them with its own image at that path.
- Code passes tints. A coloured image gets multiplied by them unless the skin sets `defaultVariantTint` to white,
  which drops the state colours.

**Widget styles**
- `BaseScreen.setSkin()` builds the Scene2D `Skin` and loads `android/assets/Skin.json`.
- The widget styles there (TextButton default, positive, negative and disabled; CheckBox; SelectBox; Slider;
  ScrollPane; TextField; List) all use the shared shapes, tinted by state colours.
- Button hover text is `dark-gray`.

**Labels**
- `String.toLabel()` with the default colour shares the skin's single white `LabelStyle`. A non-default colour
  gets a cloned style.
- Labels made directly with `Label(...)` exist too.

**Fonts**
- There is one `BitmapFont` (`Fonts.font`), rendered by the platform's `FontImplementation` at size 100 and scaled
  per label.
- Custom fonts load only from local files (mod `fonts/` folders), through `FontFamilyData.filePath`. Nothing
  loads from the game's internal assets.

## The design

### 1. Art and its tool

- **The tool.** `tools/ui-skin/` is a Python tool, like `tools/terrain-art`:
  - It reads the kit PNGs it needs, copied into `tools/ui-skin/kit/` with the kit's README and licence.
  - It applies the Online-board treatment.
  - It writes the `Classic` skin's `.9.png` files.
- **The Online-board treatment.** The reference is `~/Documents/unciv-ui-design/mockup-renderer`:
  - the wood recolour is `render.warm()`;
  - the parchment centre is `panel_parchment_clean`;
  - the light input and row wells come from `online.py` (`_parchment_field` and the light-row helper).

  Match colours against those renderer files, not against screenshots.
- **Each output image:**
  - has exactly one stretch run per axis, as libGDX requires;
  - has content-padding markers.
- **Content padding equals today's.** For each slot, the padding equals today's Minimal padding for that slot,
  so layouts don't move. Where a frame is thicker than that padding at the chosen scale, the builder makes the
  frame thinner in the art, rather than pushing content inwards.
- **Coverage:**
  - the base shapes;
  - every slot in the slot table that today falls back to a solid colour and is a panel, a window, a row or a
    button;
  - the new state slots below.

  The builder picks the kit piece for each slot. The rule:

  | Kind of slot | Kit piece |
  |---|---|
  | Frames and windows | wood frame |
  | Inner panels | dark well, or parchment where listed below |
  | Rows and selectable entries | button art, with a gold rim for selected |
  | Tooltips | `panel_tooltip` |
- **Colour-only slots** (TechPickerScreen colours, PolicyScreen colours, notification colours) get values that
  fit the palette. The builder picks them and shows them to the owner.
- **Tests.** The tool's tests check that every slot has a file, every nine-patch is valid, and the padding
  markers match today's padding.

### 2. Skin config: `jsons/Skins/Classic.json`

The config sets:
- `fallbackSkin` Minimal;
- `clearColor` and `baseColor` from the palette;
- `tint` white on each slot with wood or parchment art. `defaultVariantTint` stays unset, so the tintable slots
  in section 4b keep their code colours.
- `inkColor` on the parchment slots (section 4);
- `foregroundColor` for text colours of button states (section 3) and the tooltip (section 4);
- the new keys below.

### 3. Real state images for widgets

**New optional slots**
- They are read in `setSkin()`. When a skin has the image, it replaces the tinted shape untinted in the matching
  `Skin.json` style. When it doesn't, today's tinted shape stays.

| Widget | Slots | Kit art (wood-toned) |
|---|---|---|
| Button (default) | `General/Button`, `…Hover`, `…Pressed`, `…Disabled` | `btn_primary_*` |
| Button (negative) | `General/ButtonNegative`, `…Hover`, `…Pressed` | `btn_crimson_*` |
| Button (positive) | `General/ButtonPositive`, `…Hover`, `…Pressed` | `btn_primary_*`, gold text |
| CheckBox | `General/CheckBox`, `…Checked`, `…Disabled`, `…CheckedDisabled` | `checkbox_*` |
| SelectBox | `General/SelectBox`, `…Hover`, `…Open`, `…Disabled` | `dropdown_*` |
| Slider | `General/SliderTrack`, `…Fill`, `…Knob`, `…KnobHover` | `slider_*` |
| ScrollPane | `General/ScrollKnob` | `scrollbar_grabber_v` |
| TextField | `General/TextField`, `…Focus`, `…Disabled` | `input_*` |
| List selection | `General/ListSelection` | gold-rim row |

**Rules for these slots**
- The disabled button style (`Button.disable()`) uses `General/ButtonDisabled`.
- The `Skin.json` drawables that the table above doesn't cover keep today's tinted shapes: the list background,
  the split-pane handle and the select-box scroll background.
- Text colours per state come from the slot's `foregroundColor`. Hover text must stay readable on the hover art;
  today's `dark-gray` would not be.
- Tabs in `TabbedPager` use `tab_active` and `tab_inactive` through new slots `General/Tab` and
  `General/TabSelected`, with the same fallback rule.

### 4. Parchment surfaces and dark ink

**Which surfaces are parchment**
- A surface is parchment when its skin slot has the new key `inkColor` in the skin config. That makes it data,
  not code.
- The new key is used instead of `foregroundColor` on purpose:
  - The modder docs' own example sets `foregroundColor` on `MainMenuScreen/MenuButton`. Reusing that key would
    re-colour existing mod skins.
  - `foregroundColor` keeps its documented meaning: the text colour of that element. Section 3 uses it for button
    states.
- The Classic config marks these, which is *my call* and still open to change by the owner:
  - **Civilopedia's entry pane:** the text on the right. This needs a new slot,
    `CivilopediaScreen/EntryPane`.
  - **Tutorial and help popups.** This needs a new slot, `General/Popup/TextBackground`, used by the tutorial
    popup.
  - **Description panes:**
    - `CityScreen/ConstructionInfoTable/SelectedConstructionTable`;
    - `OverviewScreen/ReligionOverviewTab/BeliefDescription`;
    - the tech picker's and the policy picker's description areas (new slots if they have none).
  - **Notifications and tooltips:**
    - `WorldScreen/Notification` and `OverviewScreen/NotificationOverviewTable/Notification`;
    - `General/Tooltip`.

    They are light surfaces with dark text today: CHARCOAL text, and tooltip text in `baseColor`. Parchment keeps
    that readable, and the ink rule leaves dark text alone. The notification-log colour slots
    (`OneTimeNotificationColor` and `HighlightColor1/2`) get parchment tones.
  - **Tooltip text colour.** `UncivTooltip` takes the tooltip slot's `foregroundColor` when it is set, and
    otherwise `baseColor` as today. That way `baseColor` can stay a background colour.
- Everything else stays dark: Options, new game, load and save, mod manager, the world-screen HUD panels, and
  confirm popups.

**How the ink works**
- When a table's background comes from such a slot, its labels get that colour, including labels added or changed
  later.
- Other text colours keep their hue but are darkened until readable on parchment. Dark colours stay as they are.
- The exact rule and the contrast threshold are the builder's. Aim for at least a 4.5:1 contrast ratio on the
  parchment.
- The ink must not allocate on every frame. Re-colour when content changes, not on each draw.

**The palette, taken from the Online boards**

| Use | Colour |
|---|---|
| Ink | `#26170C` |
| Secondary | `#5C3E22` |
| Titles | `#763210` |
| Gold titles on dark | `(250,224,150)` |
| Light text on dark | `(236,228,212)` |

### 4b. Surfaces whose tint carries meaning

Some surfaces show meaning only through a colour tint, and coloured wood art would hide it or turn it muddy. In
those places code-driven colour wins over the wood look.

**Light, neutral art.** These surfaces get pale, greyscale versions of the kit shapes, so the code's tint still
colours them as intended:

| Surface | What the tint shows |
|---|---|
| Tech buttons (`TechButton.setButtonColor`) | researched, researchable, current or queued |
| `BorderedTable` users: policy buttons and branches, promotion buttons | the state colours |
| `NewGameScreen/NationTable/*` | the nation colours |
| `CityScreen/CityPickerTable` and `VictoryScreen/CivGroup` | the civ colours |
| `General/Border` in the tech picker | its colour |
| `WorldScreenMusicPopup/TrackList` | up, over and down |
| `SmallButtonStyle` and `TabbedPager` tabs | their code tint, where it is set |

- For these slots the Classic config does not force white. Instead `defaultVariantTint` stays unset, and the
  slots for wood art set `tint` white one by one.
- The tool makes the neutral variants from the same kit pieces.

**Unchanged in this step: the map's city banners** (`CityTable`, `BorderedTable` on the map).
- They keep today's shapes, nation-colour fill and red war border; only their font changes.
- Restyling them, for example with a brass rim as in the Online mockups, is layout work for later.

**The test for all of these:** every state these surfaces show must still be told apart at a glance in the
screenshots.

### 5. Fonts

**Files**
- Bundle `AlegreyaSans-Medium.ttf` and `AlegreyaSC-Bold.ttf` with OFL.txt in `android/assets/fonts/`.
- The sources are in `~/Documents/unciv-ui-design/fonts/`. Take the OFL text from the Google Fonts repository.

**New skin-config keys**
- `font` and `titleFont` name the asset files.
- They are used when the player's font setting is "Default Font".

**Loading**
- Fonts must load from internal assets on both desktop and Android. Today they load only from local files.

**Heading text**
- Headings are labels made at exactly `Constants.headingFontSize` (24). That covers popup and screen titles.
- Other sizes stay in the body font, whether bigger or smaller. Examples:
  - main-menu and world-screen button labels (30), matching the mockups, which set button text in Alegreya Sans;
  - tooltip text (38, scaled down);
  - map-editor and player-picker glyphs (30 and 32).
- The rule sits in one place: `toLabel` and `setFontSize`.
- Headings render with the title font, which needs a second `BitmapFont` beside `Fonts.font`.
- Ruleset icons inside text keep working in both fonts.

### 6. Frame scale

- **New skin-config keys:**
  - `ninePatchScale`: skin-wide, default 1.
  - A per-variant `scale` on `skinVariants[path]`.
- **What scale changes:** a nine-patch drawn at scale s shows its corners, minimum size and padding at s times the
  art's size, from the same texture.
- **Picking the values:** the builder picks them from screenshots. Kit art is about 2× the size it should show,
  so start at 0.5.
- **Target:** a default text button is no taller than today's.

### 7. Default skin and docs

- `Constants.defaultSkin` becomes "Classic". The fallback skin stays Minimal.
- Players whose setting equals the old default get Classic. That's intended.
- `docs/Modders/Creating-a-UI-skin.md` documents the new keys and slots. The slot table is generated by
  `UiElementDocsWriter`; keep it in sync.

## Verification

**Kotlin unit tests**
- The new config keys parse, and their defaults keep today's behaviour.
- A widget style uses the slot image when present and the tinted shape when absent.
- The ink rule:
  - white becomes ink;
  - light colours darken to the contrast target;
  - dark colours stay.
- The font choice: the skin font is used with "Default Font", and the player's font wins otherwise.
- Nine-patch scale shrinks minimum size and padding.

**Tool tests** (section 1).

**Full test suites pass:** the engine suite and the tool suite.

**Screenshots on :77, on the canvas for the owner**
- Main menu, new game, world screen (unit table, tile info, notifications), city screen, Civilopedia, every
  Options tab, tech tree, policies, a tutorial popup, a confirm popup, diplomacy, empire overview, load game, mod
  manager.
- The same screens with Minimal, to show nothing changed there.

**Then the owner's run** on display :20.

**Report the skin atlas size.** There is no phone check, because there are no APK builds.

## Other branches

`feature/vanilla-no-religion` (the main checkout) makes three changes:
- it removes the font option;
- it fixes the font to "Default Font";
- it removes religion.

This design doesn't depend on it, and nothing here blocks a later merge:
- With the font fixed to default, the skin fonts always apply.
- The `BeliefDescription` parchment slot simply goes unused.
- Expect merge conflicts in `GameSettings` and the Options files. They're left for whenever the owner decides to
  merge.

## Left to the builder

- The exact slot-to-piece table, scales and paddings.
- Which extra slots to add for description panes.
- The ink colour rule's details.
- Code structure.
- Colour-only slot values, within the palette and shown to the owner.

## My calls for the owner to check

1. The look is the **wood-toned** Classic from the Online boards, not the kit's original grey.
2. The parchment surfaces in section 4: Civilopedia, tutorials, description panes, notifications and tooltips are
   parchment. Options and forms stay dark.
3. Only headings at the heading size (24) use Alegreya SC Bold. Buttons and everything else use Alegreya Sans.
4. Negative buttons are crimson. Positive and default buttons are wood, with gold text on positive.
5. Classic becomes the default skin for everyone who never changed it.
6. Surfaces whose colour carries meaning get pale, tintable art:
   - the tech tree states;
   - the policy and promotion states;
   - nation colours.

   The map's city banners stay as today except for the font.
