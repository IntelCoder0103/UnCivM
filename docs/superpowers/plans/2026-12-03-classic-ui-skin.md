# Classic UI Skin Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a built-in "Classic" UI skin with wood and brass frames, parchment text panes, real button states and the Alegreya fonts. Today's screen layouts stay as they are.

**Architecture:**
- The art is made by a Python tool from the CC0 kit and written as `.9.png` files into `android/Images.Skin/Skins/Classic/`, configured by `jsons/Skins/Classic.json`.
- Small engine additions read the new optional config keys and slots:
  - nine-patch scale;
  - state images for widgets;
  - ink on parchment;
  - bundled fonts.
- When the keys and slots are absent, the game behaves exactly as today.

**Tech Stack:** Kotlin and libGDX Scene2D (core, desktop, android); Python 3 with PIL and numpy (`tools/ui-skin`); JUnit with `GdxTestRunner`; Python unittest.

**Spec:** `docs/superpowers/specs/2026-12-03-classic-ui-skin-design.md`

## How the work is split (the owner asked for step-by-step)

There are six steps. After each step that changes the look (2 to 5), stop and show the owner screenshots on the design canvas. Wait for an OK before starting the next step. Commit only when the owner asks.

| Step | Result | Owner check |
|---|---|---|
| 1 | Engine groundwork. No visible change. | no |
| 2 | First Classic look: buttons, widgets, windows, tabs. Classic becomes the default. | yes |
| 3 | Fonts: Alegreya Sans and Alegreya SC headings. | yes |
| 4 | Parchment panes with dark ink. | yes |
| 5 | The remaining screens, plus pale tintable art for colour-coded parts. | yes |
| 6 | Docs, full verification, the owner's run on display :20. | yes |

## Global Constraints

**Keep old behaviour**
- Every new config key and slot is optional. When absent, behaviour is byte-for-byte today's, so Minimal and mod skins are unchanged.
- Nullable new config keys must survive `SkinConfig.updateConfig` when a mod config omits them.

**Layout**
- Layouts must not move: each slot's content padding equals today's Minimal padding for that slot.
- Kit art is drawn at `ninePatchScale` 0.5. Source padding markers are 2× today's padding.

**Fonts**
- A font chosen by the player in Options always wins over the skin's fonts.

**Ink on parchment**
- Body ink `#26170C`, secondary `#5C3E22`, titles `#763210`.
- On dark surfaces, light text is `(236,228,212)` and gold titles are `(250,224,150)`.
- Contrast target on parchment is 4.5:1.

**Licences**
- Kit art is CC0. Copy the kit README next to the kit images.
- Fonts are SIL OFL 1.1. Ship `OFL.txt` next to them.

**Repository rules**
- Never commit `docs/Modders/uniques.md`.
- Commit or push only when the owner asks; push goes to remote `fork` only.
- No APK builds. Android must still compile: `./gradlew android:compileDebugKotlin` if the SDK allows, otherwise say so.

**Testing**
- Run on desktop only, under Xvfb :77, started with `./gradlew desktop:run`, which packs atlases at start.
- Never stop Xvfb displays 96–99.
- Engine tests: `./gradlew tests:test`.
- Tool tests: `cd tools/ui-skin && python3 -m unittest discover -s tests`.

## Review Focus

1. **Switching skins at runtime** (Options → UI Skin, Classic → Minimal and back).
   - Parchment ink must stop on Minimal.
   - Fonts and state images must follow the new skin.
   - Test: `setUiBackgroundRemovesInkWhenSlotNotParchment` (Task 4.2).
2. **A mod's skin config merged into Classic** (`updateConfig`).
   - Keys the mod omits must keep Classic's values.
   - Test: `updateConfigKeepsUnsetNewKeys` (Task 1.1).
3. **Label colour changed after it appeared on parchment** (`label.color = …`, `setFontColor`, `setText`).
   - The ink must follow.
   - Test: `relinksLabelWhoseColourChangedLater` (Task 4.2).
4. **Long translations in framed buttons.**
   - German Options and new-game buttons must not overflow or clip.
   - Check: Step 2's screenshot set includes German.
5. **Languages outside Alegreya's scripts** (for example Chinese).
   - Glyphs must fall back to the system font, not boxes.
   - Check: Step 3's screenshot set includes one CJK language.

---

## Step 1: Engine groundwork (no visible change)

### Task 1.1: New skin-config keys and scaled nine-patches

**Files:**
- Modify: `core/src/com/unciv/models/skins/SkinConfig.kt`
- Modify: `core/src/com/unciv/models/skins/SkinStrings.kt`
- Modify: `core/src/com/unciv/ui/images/ImageGetter.kt:247` (`getNinePatch`)
- Test: `tests/src/com/unciv/models/skins/SkinConfigKeysTest.kt`

**Interfaces:**
- Produces, on `SkinConfig`: `var ninePatchScale: Float? = null`, `var font: String? = null`, `var titleFont: String? = null`, `var paperColor: Color? = null`.
  - `updateConfig` copies each new key only when the other config's value is non-null.
  - `clone` keeps them.
- Produces, on `SkinElement`: `val scale: Float? = null`, `val inkColor: Color? = null`.
- Produces, on `SkinStrings`:
  - `fun ninePatchScaleFor(path: String): Float` returns the variant's `scale`, else the skin's `ninePatchScale`, else `1f`.
  - `fun getInkColor(path: String): Color?` returns the variant's `inkColor`.
  - `getUiBackground` scales images taken from this skin by `ninePatchScaleFor(path)`. Images from the fallback skin use the fallback config's own scale.
- Produces, on `ImageGetter`: `fun getNinePatch(fileName: String?, tintColor: Color? = null, scale: Float = 1f): NinePatchDrawable`.
  - When `scale != 1f`, it builds a new `NinePatchDrawable(NinePatch(base.patch).apply { scale(scale, scale) })` before tinting.
  - It never mutates the cached drawable.

- [ ] **Step 1: Write the failing tests**

```kotlin
@RunWith(GdxTestRunner::class)
class SkinConfigKeysTest {
    @Test fun newKeysDefaultToNull() {
        val c = SkinConfig()
        assertNull(c.ninePatchScale); assertNull(c.font); assertNull(c.titleFont); assertNull(c.paperColor)
    }
    @Test fun updateConfigKeepsUnsetNewKeys() {
        val base = SkinConfig().apply { ninePatchScale = 0.5f; font = "fonts/A.ttf"; titleFont = "fonts/B.ttf" }
        base.updateConfig(SkinConfig())           // a mod config that sets none of them
        assertEquals(0.5f, base.ninePatchScale); assertEquals("fonts/A.ttf", base.font); assertEquals("fonts/B.ttf", base.titleFont)
    }
    @Test fun updateConfigOverridesSetNewKeys() {
        val base = SkinConfig().apply { ninePatchScale = 0.5f }
        base.updateConfig(SkinConfig().apply { ninePatchScale = 0.75f })
        assertEquals(0.75f, base.ninePatchScale)
    }
    @Test fun scalePrecedence() {   // variant scale > skin scale > 1
        SkinCache["ScaleTest"] = json().fromJson(SkinConfig::class.java,
            """{"ninePatchScale":0.5,"skinVariants":{"A/B":{"scale":0.25}}}""")
        val s = SkinStrings("ScaleTest")
        assertEquals(0.25f, s.ninePatchScaleFor("A/B")); assertEquals(0.5f, s.ninePatchScaleFor("C/D"))
        SkinCache["ScaleTest"] = SkinConfig()
        assertEquals(1f, SkinStrings("ScaleTest").ninePatchScaleFor("C/D"))
    }
    @Test fun inkColorParsed() {
        SkinCache["InkTest"] = json().fromJson(SkinConfig::class.java,
            """{"skinVariants":{"P/Q":{"inkColor":"26170cff"}}}""")
        assertEquals(Color.valueOf("26170cff"), SkinStrings("InkTest").getInkColor("P/Q"))
        assertNull(SkinStrings("InkTest").getInkColor("X/Y"))
    }
}
```

If `NinePatch` can be built headless from a `Pixmap`-backed `Texture`, also add `scaledNinePatchHalvesMinSizeAndPadding`. It asserts that `minWidth`, `minHeight`, `leftWidth` and `topHeight` are half the unscaled drawable's. If it can't, say so in the task report.

- [ ] **Step 2: Run and see them fail.** Run `./gradlew tests:test --tests "com.unciv.models.skins.SkinConfigKeysTest"`. Expect compile errors (unresolved `ninePatchScale` and the others).
- [ ] **Step 3: Implement the interfaces above.** In `SkinStrings`, keep the existing lookup order unchanged. Only pass `scale` into `ImageGetter.getNinePatch`.
- [ ] **Step 4: Run the tests and see them pass.** Run the same command. Expect PASS.

### Task 1.2: State images for widgets

**Files:**
- Create: `core/src/com/unciv/ui/screens/basescreen/SkinWidgetStyles.kt`
- Modify: `core/src/com/unciv/models/skins/SkinStrings.kt`, to add `getUiStateImage`
- Modify: `core/src/com/unciv/ui/screens/basescreen/BaseScreen.kt:194-226` (`setSkin`)
- Modify: `core/src/com/unciv/ui/components/widgets/TabbedPager.kt:146,364-385`
- Test: `tests/src/com/unciv/ui/screens/basescreen/SkinWidgetStylesTest.kt`

**Interfaces:**
- Consumes: `SkinStrings.ninePatchScaleFor` (Task 1.1).
- Produces, on `SkinStrings`: `fun getUiStateImage(path: String): NinePatchDrawable?`.
  - It looks only in this skin: the variant `image`, else the image at `path`. It never falls back to a base shape or to the fallback skin.
  - The image is scaled, and tinted only by the variant's own `tint`.
  - It returns null when absent.
- Produces: `object SkinWidgetStyles` with:
  - `fun apply(skin: Skin, image: (String) -> Drawable?, textColor: (String) -> Color?)`;
  - `fun tabStyle(selected: Boolean): Button.ButtonStyle?`, which is null unless the current skin has `General/Tab`.
- `setSkin()` calls `SkinWidgetStyles.apply(skin, skinStrings::getUiStateImage, skinStrings::getUIFontColor)` after the existing font assignments.

**Slot mapping.** Each style field is set only when its image or colour is non-null:

| Style (`Skin.json` name) | Field ← slot |
|---|---|
| TextButtonStyle `default` | `up` ← `General/Button`, `over` ← `General/ButtonHover`, `down` ← `General/ButtonPressed`, `disabled` ← `General/ButtonDisabled`; `fontColor` ← `foregroundColor` of `General/Button`, `overFontColor` ← of `…Hover`, `downFontColor` ← of `…Pressed`, `disabledFontColor` ← of `…Disabled` |
| TextButtonStyle `positive` | the same with `General/ButtonPositive`, `…Hover`, `…Pressed` |
| TextButtonStyle `negative` | the same with `General/ButtonNegative`, `…Hover`, `…Pressed` |
| TextButtonStyle `disabled` | `up`, `down`, `over` ← `General/ButtonDisabled`; `fontColor` ← its `foregroundColor` |
| ButtonStyle `default` | `up`, `over`, `down` from the same `General/Button*` slots |
| CheckBoxStyle `default` | `checkboxOff` ← `General/CheckBox`, `checkboxOn` ← `…Checked`, `checkboxOffDisabled` ← `…Disabled`, `checkboxOnDisabled` ← `…CheckedDisabled` |
| SelectBoxStyle `default` | `background` ← `General/SelectBox`, `backgroundOver` ← `…Hover`, `backgroundOpen` ← `…Open`, `backgroundDisabled` ← `…Disabled` |
| SliderStyle `default-horizontal` | `background` ← `General/SliderTrack`, `knobBefore` ← `General/SliderFill`, `knob` ← `General/SliderKnob`, `knobOver` and `knobDown` ← `General/SliderKnobHover` |
| ScrollPaneStyle `default`, `select-box-scroll`, `mods-scroll` | `vScrollKnob` and `hScrollKnob` ← `General/ScrollKnob` |
| TextFieldStyle `default` | `background` ← `General/TextField`, `focusedBackground` ← `…Focus`, `disabledBackground` ← `…Disabled` |
| ListStyle `default` | `selection` ← `General/ListSelection` |

**Tabs in `TabbedPager`.**
- When `tabStyle(false)` is non-null, each page button gets that style.
- `selectPage` swaps to `tabStyle(true)` and leaves `color` white, instead of tinting with `highlightColor`.
- Otherwise the colour tint stays as today.

- [ ] **Step 1: Write the failing tests.** Build a `Skin()` in the test with plain default styles (no `Skin.json` needed). Use a fake `image` lambda that returns a marker `BaseDrawable` for some slots.

```kotlin
@Test fun buttonUsesSlotImagesWhenPresent()   // default.up === img("General/Button"), .over === img("…Hover"), .down, .disabled
@Test fun buttonKeepsTintedShapeWhenAbsent()  // image = { null } -> default.up is the original drawable, unchanged
@Test fun buttonTextColoursFromForegroundColor() // textColor("General/ButtonHover") = X -> default.overFontColor == X
@Test fun negativeAndPositiveUseOwnSlots()
@Test fun disabledStyleUsesButtonDisabled()
@Test fun checkBoxSelectSliderScrollTextFieldListMapped() // one assertion per row of the table above
```

- [ ] **Step 2: Run and see them fail.** Run `./gradlew tests:test --tests "*SkinWidgetStylesTest"`. Expect FAIL (unresolved `SkinWidgetStyles`).
- [ ] **Step 3: Implement** `SkinWidgetStyles`, `getUiStateImage`, the `setSkin` call and the TabbedPager change.
- [ ] **Step 4: Run the tests and see them pass.** Then run the full `./gradlew tests:test`. Expect all PASS. (The current baseline is 1038 tests.)

### Step 1 check (no owner stop)

- [ ] Start the game on :77 with Minimal. Screenshot the main menu, Options → Display, a confirm popup and the world screen.
- [ ] Compare them with the same shots taken from `feature/painted-terrain` before Step 1. They must look the same; small pixel noise from the map is OK.

---

## Step 2: First Classic look (owner check)

### Task 2.1: The `tools/ui-skin` art tool

**Files:**
- Create: `tools/ui-skin/kit/`, holding the kit PNGs used plus `README.txt` from `~/Documents/unciv-ui-design/classic-dark-fantasy-kit.zip`.
- Create:
  - `tools/ui-skin/skinart/recolour.py`
  - `skinart/ninepatch.py`
  - `skinart/slots.py`
  - `skinart/build.py`
  - `cli.py`
- Test:
  - `tools/ui-skin/tests/test_ninepatch.py`
  - `tests/test_slots.py`

**Interfaces:**
- Produces, in `recolour.py`: `def wood(img: Image) -> Image`. This is `warm()` from `~/Documents/unciv-ui-design/mockup-renderer/render.py`, unchanged in effect: grey goes to wood brown, while brass, gold and crimson stay.
- Produces, in `ninepatch.py`: `def write_ninepatch(img: Image, stretch: tuple[int,int,int,int], pad: tuple[int,int,int,int], path: Path) -> None`.
  - `stretch` and `pad` are `(left, top, right, bottom)` in source pixels.
  - It writes a 1-px border with one black stretch run per axis on the top and left edges, and the padding runs on the bottom and right edges.
- Produces, in `ninepatch.py`: `def read_ninepatch(path) -> (img, stretch, pad)`, for tests.
- Produces, in `slots.py`: `SLOTS: dict[str, Recipe]`, mapping a slot path (for example `"General/Button"` or `"roundedEdgeRectangle"`) to a `Recipe(source: str, treatment: str, stretch, pad)`. The treatment is one of `wood`, `parchment`, `light_well`, `neutral`, `as_is`.
- Produces, in `build.py`: `def build(out_dir: Path) -> list[Path]`.
- Produces: `cli.py build`, which writes to `android/Images.Skin/Skins/Classic/` and prints the slot count.

**Slots for Step 2.** These are listed in `SLOTS`; later steps add more.

| Slot | Kit art and treatment |
|---|---|
| base shapes `roundedEdgeRectangle`, `…-mid`, `…-mid-border`, `…-small`, `roundedTopEdgeRectangle-small`, `…-small-border`, `rectangleWithOutline` | `btn_primary_normal` or `panel_iron_dark`, wood |
| `select-box`, `select-box-pressed` | `dropdown_normal` / `dropdown_pressed`, wood |
| `checkbox`, `checkbox-pressed` | `checkbox_unchecked` / `checkbox_checked` |
| `General/Button`, `…Hover`, `…Pressed`, `…Disabled` | `btn_primary_*`, wood |
| `General/ButtonPositive`, `…Hover`, `…Pressed` | `btn_primary_*`, wood |
| `General/ButtonNegative`, `…Hover`, `…Pressed` | `btn_crimson_*`, wood rim |
| `General/CheckBox`, `…Checked`, `…Disabled`, `…CheckedDisabled` | `checkbox_*` |
| `General/SelectBox`, `…Hover`, `…Open`, `…Disabled` | `dropdown_*` |
| `General/SliderTrack`, `…Fill`, `…Knob`, `…KnobHover` | `slider_*` |
| `General/ScrollKnob` | `scrollbar_grabber_v` |
| `General/TextField`, `…Focus`, `…Disabled` | `input_*` |
| `General/ListSelection` | `input_focus`, gold rim |
| `General/Tab`, `General/TabHover`, `General/TabSelected` | `tab_inactive` / `tab_hover` / `tab_active`, wood |
| `General/Popup/Background` | `panel_stone_ornate`, wood |
| `General/Popup/InnerTable` | `panel_recessed_well` |
| `General/TabbedPager` | `panel_recessed_well` |
| `General/Tooltip` | `panel_tooltip` (dark for now; parchment in Step 4) |
| `MainMenuScreen/MenuButton`, `AnimatedMenu/Button`, `General/AnimatedMenu`, `General/KeyCapturingButton`, `General/ExpanderTab` | button or frame art, wood |

- [ ] **Step 1: Write the failing tests.**

```python
def test_roundtrip_markers():          # write then read: stretch and pad equal the inputs, one black run per edge
def test_every_slot_built():           # build(tmp) returns one file per SLOTS key, named <slot>.9.png
def test_padding_is_twice_minimal():   # for each base shape: pad == 2 x the Minimal .9.png's padding (read from android/Images.Skin/Skins/Minimal)
def test_wood_keeps_gold_and_crimson(): # mean hue of brass/crimson pixels unchanged within 3 deg after wood()
```

- [ ] **Step 2: Run and see them fail.** Run `cd tools/ui-skin && python3 -m unittest discover -s tests`. Expect FAIL (import errors).
- [ ] **Step 3: Implement the tool.** Read stretch margins from the kit's `metadata/nine_slice_margins.json`. For a slot whose kit frame is thicker than its padding, thin the frame in the art; never push the content inwards.
- [ ] **Step 4: Run the tests and see them pass.** Then run `python3 cli.py build`.

### Task 2.2: Classic config, default skin and first screenshots

**Files:**
- Create: `android/assets/jsons/Skins/Classic.json`
- Modify: `core/src/com/unciv/Constants.kt:125` (`defaultSkin = "Classic"`)
- Test: `tests/src/com/unciv/models/skins/ClassicSkinConfigTest.kt`

**The `Classic.json` keys:**
- `"fallbackSkin": "Minimal"`, `"ninePatchScale": 0.5`;
- `clearColor` and `baseColor`: dark wood tones, which the builder picks from the art;
- per slot: `"tint": "ffffffff"` on every wood slot;
- `foregroundColor` on button slots:
  - default text `(236,228,212)`;
  - hover `(250,224,150)`;
  - positive `(250,224,150)`;
  - disabled `(150,140,124)`.

- [ ] **Step 1: Write the failing test.** `classicConfigLoads`: parse the file. It asserts `fallbackSkin == "Minimal"`, `ninePatchScale == 0.5f` and that `skinVariants["General/Button"]!!.tint == Color.WHITE`.
- [ ] **Step 2: Run, fail, implement, pass.** Run `./gradlew tests:test --tests "*ClassicSkinConfigTest"`.
- [ ] **Step 3: Screenshots on :77.** Delete or ignore the old settings so the default applies. Capture:
  - the main menu;
  - Options, every tab, in English and German;
  - a confirm popup;
  - the new game screen;
  - the world screen with a unit selected.
- [ ] **Step 4: Owner review.** Put the shots on a new canvas board "Skin Step 2" (canvas https://claude.ai/artifact/62RaN62uEskeBpvtLS22pR). Ask the owner, then fix and re-shoot until they OK it.

---

## Step 3: Fonts (owner check)

### Task 3.1: Fonts loaded from game assets, and the font choice

**Files:**
- Create: `android/assets/fonts/AlegreyaSans-Medium.ttf`, `AlegreyaSC-Bold.ttf` and `OFL.txt`.
  - The TTFs come from `~/Documents/unciv-ui-design/fonts/`.
  - `OFL.txt` comes from github.com/google/fonts `ofl/alegreyasans/OFL.txt`.
- Modify: `core/src/com/unciv/ui/components/fonts/FontFamilyData.kt` (add `val assetPath: String? = null`, which is not saved to settings because it's derived at runtime).
- Modify: `desktop/src/com/unciv/app/desktop/DesktopFont.kt:35-58`
- Modify: `android/src/com/unciv/app/AndroidFont.kt:60-85`
- Modify: `core/src/com/unciv/ui/components/fonts/Fonts.kt`
- Modify: `core/src/com/unciv/ui/screens/basescreen/BaseScreen.kt:194`
- Modify: `core/src/com/unciv/ui/images/ImageGetter.kt:81`
- Test: `tests/src/com/unciv/ui/components/fonts/SkinFontChoiceTest.kt`

**Interfaces:**
- Produces, on `Fonts`: `fun chooseFontFamily(setting: FontFamilyData, skinFontAsset: String?): FontFamilyData`.
  - It returns `setting` unless `setting == FontFamilyData.default` and `skinFontAsset != null`.
  - In that case it returns `FontFamilyData(name, name, assetPath = skinFontAsset)`, where `name` is the file name without extension.
- Produces, on `Fonts`: `fun resetFont(skinConfig: SkinConfig)`. The old no-argument call sites pass `BaseScreen.skinStrings.skinConfig`.
- Produces, on `Fonts`: `lateinit var titleFontImplementation: FontImplementation` and `var titleFont: BitmapFont?`.
  - `titleFont` is non-null only when the skin has `titleFont` and the player's font is the default.
- Produces, on `Fonts`: `fun fontForSize(size: Int): BitmapFont`. It returns `titleFont ?: font` when `size == Constants.headingFontSize`, and `font` otherwise.
- The launchers set `Fonts.titleFontImplementation = DesktopFont()` and `= AndroidFont()` next to the existing line.
- Loading by platform:
  - Desktop, when `assetPath != null`: `Font.createFont(Font.TRUETYPE_FONT, Gdx.files.internal(assetPath).read())`.
  - Android, when `assetPath != null`: `Typeface.createFromAsset` with the app's assets.
- Missing glyphs must still reach the existing fallback. On desktop that is `findFallbackFont`.
- `setSkin()` builds `skinStrings` first, then calls `Fonts.resetFont(skinStrings.skinConfig)`.

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun skinFontUsedWithDefaultSetting()  // chooseFontFamily(FontFamilyData.default, "fonts/AlegreyaSans-Medium.ttf").assetPath == that path
@Test fun playerFontWins()                  // chooseFontFamily(FontFamilyData("Arial"), "fonts/X.ttf") == FontFamilyData("Arial") && assetPath == null
@Test fun noSkinFontKeepsDefault()          // chooseFontFamily(FontFamilyData.default, null) == FontFamilyData.default
@Test fun headingSizeUsesTitleFont()        // with titleFont set to a stub: fontForSize(24) === titleFont, fontForSize(30) === font, fontForSize(18) === font
```

- [ ] **Step 2: Run, fail, implement.** Implement the interfaces above.
- [ ] **Step 3: Pass, then run the full suite.** Also try `./gradlew android:compileDebugKotlin`. Report if the SDK blocks it.

### Task 3.2: Headings use the title font

**Files:**
- Modify: `core/src/com/unciv/ui/components/extensions/Scene2dExtensions.kt:342-361` (`toLabel`) and `:384` (`setFontSize`).
- Modify `Fonts.kt` too: every place that refreshes `Fonts.font` glyphs must also refresh `titleFont` (grep for `Fonts.font`; there are 15 uses).
- Test: add `toLabelHeadingGetsTitleFont` to `SkinFontChoiceTest`.

The test: `"x".toLabel(fontSize = 24).style.font === Fonts.titleFont` when set, and `"x".toLabel(fontSize = 30).style.font === Fonts.font`.

- [ ] **Step 1: Write the failing test.**
- [ ] **Step 2: Run, fail, implement, pass.** Both functions use `Fonts.fontForSize(size)`.
- [ ] **Step 3: Set the font keys.** Set `"font": "fonts/AlegreyaSans-Medium.ttf"` and `"titleFont": "fonts/AlegreyaSC-Bold.ttf"` in `Classic.json`.
- [ ] **Step 4: Screenshots, as in Step 2.** Add Civilopedia and one CJK language (Simplified Chinese) on the main menu and in Options. Put them on canvas board "Skin Step 3" and wait for the owner's OK.

---

## Step 4: Parchment and ink (owner check)

### Task 4.1: The ink colour rule

**Files:**
- Create: `core/src/com/unciv/ui/components/ParchmentInk.kt`
- Test: `tests/src/com/unciv/ui/components/ParchmentInkTest.kt`

**Interfaces:**
- Produces: `object ParchmentInk`, with:
  - `fun contrast(a: Color, b: Color): Float`, the WCAG ratio;
  - `fun inkFor(color: Color, ink: Color, paper: Color): Color`, which returns a new Color and keeps alpha. The rule:
    1. If `contrast(color, paper) >= 4.5`, return the colour unchanged.
    2. Else, if it is near-white (HSV saturation < 0.15 and value > 0.8), return `ink`.
    3. Else, lower the HSL lightness while keeping hue and saturation, until the contrast reaches 4.5. Use a binary search with 12 steps.

- [ ] **Step 1: Write the failing tests.**

```kotlin
val paper = Color.valueOf("e6d5b0ff"); val ink = Color.valueOf("26170cff")
@Test fun whiteBecomesInk()        { assertEquals(ink, ParchmentInk.inkFor(Color.WHITE, ink, paper)) }
@Test fun goldDarkensKeepsHue()    // contrast(result, paper) >= 4.5 and |hue(result) - hue(GOLD)| <= 2 deg
@Test fun darkStaysUnchanged()     { assertEquals(ImageGetter.CHARCOAL, ParchmentInk.inkFor(ImageGetter.CHARCOAL, ink, paper)) }
@Test fun idempotent()             // for WHITE, GOLD, LIME, SKY: inkFor(inkFor(c)) == inkFor(c)
@Test fun alphaKept()              // inkFor(Color(1f,1f,1f,0.5f)).a == 0.5f
```

- [ ] **Step 2: Run, fail, implement, pass.** Run `./gradlew tests:test --tests "*ParchmentInkTest"`.

### Task 4.2: Ink on parchment tables, and `setUiBackground`

**Files:**
- Create: `core/src/com/unciv/ui/components/ParchmentInkAction.kt`
- Modify: `core/src/com/unciv/models/skins/SkinStrings.kt` (or an extension file next to it)
- Test: `tests/src/com/unciv/ui/components/ParchmentInkActionTest.kt`

**Interfaces:**
- Consumes: `ParchmentInk.inkFor` (Task 4.1), `SkinStrings.getInkColor` (Task 1.1), and `SkinConfig.paperColor`. When `paperColor` is unset, the paper colour defaults to `e6d5b0ff`.
- Produces: `class ParchmentInkAction(val ink: Color, val paper: Color) : Action`.
  - `act()` always returns false.
  - Each frame it walks the target's descendants with index loops and no allocation.
  - It skips subtrees rooted at a `Button`, and at a `Table` other than the target that has a non-null `background`.
  - For each `Label`, it computes the effective colour `style.fontColor × color`. If its contrast with `paper` is below 4.5:
    - it sets the style to a cached clone whose `fontColor` is `inkFor(effective)`;
    - it resets `color` to white, keeping alpha.
  - Styles are cached by font identity and RGBA8888.
- Produces, as an extension: `fun Table.setUiBackground(path: String, default: String? = null, tintColor: Color? = null)`.
  - It sets `background = skinStrings.getUiBackground(path, default, tintColor)`.
  - If `getInkColor(path)` is non-null, it adds one `ParchmentInkAction` (never two).
  - Otherwise it removes any `ParchmentInkAction`.

- [ ] **Step 1: Write the failing tests.** Use a `Table` holding a white label, a `Color.GOLD` label, a CHARCOAL label, a `TextButton`, and a nested `Table` with a background and a white label.

```kotlin
@Test fun whiteLabelGetsInk()
@Test fun goldLabelDarkened()
@Test fun charcoalLabelUntouched()             // same style instance as before
@Test fun buttonAndBackgroundedSubtablesSkipped()
@Test fun secondActChangesNothing()            // style identities unchanged on a second act(0f)
@Test fun relinksLabelWhoseColourChangedLater() // set label.color = Color.WHITE after first act; next act re-inks
@Test fun setUiBackgroundRemovesInkWhenSlotNotParchment() // call with an ink slot, then a non-ink slot: no ParchmentInkAction left
```

- [ ] **Step 2: Run, fail, implement, pass.**

### Task 4.3: Parchment slots

**Files to modify.** Each switches to `setUiBackground`:
- `ui/screens/civilopediascreen/CivilopediaScreen.kt:173`
  - New slot `CivilopediaScreen/EntryPane`, on `descriptionTable`.
- `ui/popups/Popup.kt:139`
  - Add `fun useTextBackground()`. It sets `innerTable`'s background from the new slot `General/Popup/TextBackground` when the skin has that image. Otherwise it keeps today's InnerTable background.
- `ui/screens/basescreen/TutorialController.kt:72`
  - Call `tutorialPopup.useTextBackground()`.
- `ui/screens/pickerscreens/PickerPane.kt:53`
  - New slot `PickerScreen/Description`, on `descriptionWithPad`.
- The existing `CityScreen/ConstructionInfoTable/SelectedConstructionTable` and `OverviewScreen/ReligionOverviewTab/BeliefDescription` call sites.
- `ui/screens/worldscreen/NotificationsScroll.kt:270,386` and `ui/screens/overviewscreen/NotificationsOverviewTable.kt:199`.
- `ui/components/UncivTooltip.kt:255-260`
  - Text colour = `getUIFontColor("General/Tooltip") ?: baseColor`.
  - Background through `setUiBackground`.

**Art and config.**
- Add the parchment recipes to `SLOTS`, all `panel_parchment_clean`, with padding equal to today's padding at each slot:
  - `CivilopediaScreen/EntryPane`;
  - `General/Popup/TextBackground`;
  - `PickerScreen/Description`;
  - the two existing description slots;
  - `WorldScreen/Notification`;
  - `OverviewScreen/NotificationOverviewTable/Notification`;
  - `General/Tooltip`.
- Add to `Classic.json`:
  - `inkColor` `26170cff` and `tint` white on these slots;
  - `paperColor`, measured from `panel_parchment_clean`'s centre;
  - `General/Tooltip` with `foregroundColor` `26170cff`;
  - `NotificationScroll/OneTimeNotificationColor` and `OverviewScreen/NotificationLog/HighlightColor1/2` as parchment tones.
- New slot names are documented in Step 6.

- [ ] **Step 1: Add the slots to the tool test.** Extend `test_every_slot_built` with the new slots. Run it and see it fail, then rebuild with `python3 cli.py build`.
- [ ] **Step 2: Run the full engine suite and see it pass.**
- [ ] **Step 3: Screenshots.**
  - Civilopedia (unit, building and tech entries);
  - a tutorial popup;
  - the tech picker with a tech selected;
  - the policy picker description;
  - city screen construction info;
  - world-screen notifications;
  - a tooltip;
  - the notification log.

  Put them on canvas board "Skin Step 4" and wait for the owner's OK.

---

## Step 5: Remaining screens and tintable art (owner check)

### Task 5.1: Art for the remaining slots

**Files:**
- Modify: `tools/ui-skin/skinart/slots.py`, `tests/test_slots.py`
- Modify: `android/assets/jsons/Skins/Classic.json`

**Wood or dark-well slots.** These get `tint` white. The builder picks frame or well per slot:
- `CityScreen/CitizenManagementTable/*`;
- `CityScreen/CityConstructionTable/*`, where `…Selected` gets a gold rim;
- `CityScreen/CityScreenTileTable/*`, `CityScreen/CityStatsTable/*`, `CityScreen/ConstructionInfoTable/Background`;
- `CivilopediaScreen/EntryButton`;
- `DiplomacyScreen/*`;
- `General/DisabledBox`, `General/HealthBar`;
- `LanguagePickerScreen/LanguageTable`;
- `LoadGameScreen/*`, `ModManagementOptions/ExpanderTab`, `ModManagementScreen/*`, `MultiplayerScreen/*`;
- `NewGameScreen/` `BottomTable`, `GameOptionsTable`, `MapOptionsTable`, `PlayerPickerTable`, `TopTable`, `PlayerPickerTable/PlayerTable`;
- `OverviewScreen/DiplomacyOverviewTab/CivTable`, `OverviewScreen/TradesOverviewTab/OffersTable`, `OverviewScreen/UnitOverviewTab/UnitSupplyTable`;
- `PlayerReadyScreen/Background`;
- `TechPickerScreen/Background`, `TechPickerScreen/BottomTable`;
- `WorldScreen/` `AirUnitTable`, `BattleTable`, `TileInfoTable`, `TileInfoTableBorder`, `TutorialTaskTable`, `UnitTable`, `PickTechButton`;
- `WorldScreen/CityButton/AirUnitTable`;
- `MapEditor/MapEditorToolsDrawer/Handle`.

**Neutral, pale and tintable slots.** These get no `tint`, so the code colours them:
- `NewGameScreen/NationTable/*`;
- `CityScreen/CityPickerTable`;
- `VictoryScreen/CivGroup`;
- `General/Border`;
- `PolicyScreen/*` images;
- `PromotionScreen/*`;
- `TechPickerScreen/TechButtonIconsOutline`;
- `WorldScreenMusicPopup/TrackList/*`.

`BorderedTable` and `TechButton` multiply their colour over these pale images.

**Colour-only slots.** `PolicyScreen/Colors/*` and the `TechPickerScreen/*Color` slots get palette values that keep every state apart. Show them to the owner.

**Unchanged:** the map's city banners (`CityTable`).

- [ ] **Step 1: Extend the tool tests.** Extend `test_every_slot_built`. Add `test_neutral_slots_are_greyscale`: the mean HSV saturation of opaque pixels is below 0.08. Run them and see them fail.
- [ ] **Step 2: Implement the recipes, rebuild, and see the tests pass.**
- [ ] **Step 3: Screenshots.**
  - the city screen;
  - the tech tree (researched, available, current and queued visible);
  - policies (adopted, pickable and not pickable);
  - promotions;
  - the new game nation picker;
  - diplomacy;
  - every overview tab;
  - load game;
  - the mod manager;
  - the victory screen;
  - a war city banner on the map.

  Put them on canvas board "Skin Step 5" and wait for the owner's OK.

---

## Step 6: Docs, verification and the owner's run

### Task 6.1: Modder docs and final checks

**Files:**
- Modify: `docs/Modders/Creating-a-UI-skin.md`
  - Document the new keys: `ninePatchScale`, per-variant `scale`, `inkColor`, `paperColor`, `font` and `titleFont`.
  - Document the new slots from Tasks 1.2 and 4.3.
  - Regenerate the slot table with `desktop/src/com/unciv/app/desktop/UiElementDocsWriter.kt` as that file describes.

- [ ] **Step 1: Update the docs.** Check that `git diff --stat` does not include `docs/Modders/uniques.md`. If it does, leave that file unstaged.
- [ ] **Step 2: Run both test suites.** Run `./gradlew tests:test` and the `tools/ui-skin` and `tools/terrain-art` suites. Expect all PASS. Report the counts.
- [ ] **Step 3: Check Minimal again.** Switch the skin to Minimal and repeat the Step 1 shots. They must match Step 1's baseline.
- [ ] **Step 4: Report the size of the new skin atlas.** Use `android/assets/Skin.atlas` page sizes.
- [ ] **Step 5: The owner's run.** Start the game on display :20 for the owner. Wait for their verdict, and commit and push only when they ask.
