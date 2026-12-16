# New app icon and splash screen - build plan

> For agentic workers: executed inline (superpowers:executing-plans); owner approved the design 2026-12-15 ("yes looks good now").

**Goal:** the A1 navy app icon everywhere and the moonlit "Ages 2" splash with the UNCIV title and a shimmering gold bar.

**Spec:** ~/Documents/unciv-ui-design/app-icon/2026-12-15-icon-splash-design.md

**Architecture:** Codex art is installed by a script outside the repo (`~/Documents/unciv-ui-design/app-icon/install.py`:
cut, scale, mask only). In the game, a pure `SplashLayout` decides where the scene, the title and the bar go for a screen
size; `GameStartScreen` draws them with plain textures (it runs before the atlas and skin load) and a `ShimmerBar` actor.

## Global constraints
- Commit only when the owner asks; never commit docs/Modders/uniques.md; restore it after every Gradle run.
- All art by Codex; code only cuts, scales, crops and masks.
- Labels and art readable on phones; no new text on the splash.

## Review focus
1. A tall screen (portrait phone) and a square window: the scene still covers it, the title fits the width.
2. Resize or rotation while the splash shows: everything is laid out again.
3. Non-continuous rendering (a setting): the bar still moves (it asks for frames while shown).
4. The splash's textures are freed when the main menu replaces it (ExternalImage lets go off stage; the bar's own
   1x1 texture is disposed with the screen).
5. Android 12+: the system splash background is navy; older Android keeps the transparent window.

### Task 1: SplashLayout (pure)
**Files:** Create `core/src/com/unciv/ui/screens/SplashLayout.kt`; Test `tests/src/com/unciv/ui/screens/SplashLayoutTest.kt`.
**Produces:** `SplashLayout.of(screenW, screenH, sceneW, sceneH, titleW, titleH): SplashLayout.Boxes(scene, title, bar)`
with `Box(x, y, width, height)` in stage units, y up; `SplashLayout.bandStart(seconds, barWidth): Float`.
Rules (from the approved mock-ups): the scene covers the screen, scaled by max(W/sw, H/sh), centred across, its top at
the top; the bar is half the width, centred, height max(6, 1.2% of H), its top at 9% of H; the title is 32% of W wide
(W >= H) or 80% (W < H), centred, its bottom at 13% of H; the shimmer band is 20% of the bar wide and sweeps from
-band to the bar's width every 1.6 s.
Tests: `sceneCoversAWideScreenFromTheTop` (2400x1080, 1536x1024 -> 0, -520, 2400, 1600),
`sceneCoversATallScreenCentred` (1080x2400 -> -1260, 0, 3600, 2400), `titleIsAThirdOfAWideScreenAboveTheBar`
(title 1000x400 -> 816, 140.4, 768, 307.2; bar 600, 84.24, 1200, 12.96), `titleIsMostOfATallScreen` (864 wide),
`aSquareWindowCountsAsWide`, `theBandSweepsAcrossAndRepeats`.

### Task 2: GameStartScreen and ShimmerBar
**Files:** Modify `core/src/com/unciv/ui/screens/GameStartScreen.kt`; Create `core/src/com/unciv/ui/screens/ShimmerBar.kt`.
**Consumes:** Task 1. Images `ExtraImages/Splash.jpg`, `ExtraImages/SplashTitle.png` via `ImageGetter.getExternalImage`.
The screen lays out on creation and on resize; the bar animates by act(delta) and requests rendering; its 1x1 white
texture is disposed in dispose(). Checked on desktop and the emulator (no unit test: GL).

### Task 3: Art and Android resources
**Files:** `android/assets/ExtraImages/Splash.jpg`, `SplashTitle.png`, `ExtraImages/Icons/Unciv32.png`, `Unciv128.png`;
`android/res/mipmap-*/uncivicon.png`, `uncivicon_round.png`, `uncivicon_foreground.png`;
`android/res/values/uncivicon_background.xml` (navy); new `android/res/values-v31/styles.xml`
(GdxTheme + `android:windowSplashScreenBackground` = `@color/uncivicon_background`).
Made by `install.py` from `icon-navy.png`, `scene-ages2-r3.png`, `logo-navy.png`. Adaptive foreground: the art at
76/108 of the layer, centred, so the 72 dp viewport is fully covered. Check: the APK builds and the emulator shows the
icon and both splashes.

### Task 4: Suite, APK
Full suite green; APK built after a desktop run (atlases repacked) and copied to ~/Documents/unciv-apk.

## Changed after the build (owner, 2026-12-15)
Realistic scenes and titles, all three kept and chosen by the phone's clock: `SplashScene` (Day 07-16, Dusk 05-06 and
17-19, Night 20-04; test `SplashSceneTest`), files `ExtraImages/Splash-{Day,Dusk,Night}.jpg` and
`SplashTitle-{Navy,Red}.png` (the old `Splash.jpg`/`SplashTitle.png` are gone). Bar gold #C69648.
