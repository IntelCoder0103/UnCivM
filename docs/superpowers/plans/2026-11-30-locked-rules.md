# Locked Rules Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Players can only play the built-in Gods & Kings rules, through every route.

**Architecture:** A small `RulesLock` object holds the switch and the checks. It is called at three central points
(ruleset loading, game start, game load) and by the screens that offer other rules.

**Tech Stack:** Kotlin, libGDX, JUnit 4 (`BaseTestRunner`).

**Spec:** docs/superpowers/specs/2026-11-30-locked-rules-design.md

## Global Constraints
- Playable ruleset: `BaseRuleset.Civ_V_GnK.fullName` ("Civ V - Gods & Kings"), no mods. Vanilla stays loaded.
- Refusal copy: `This game needs rules that are not available in this version: [rules]` (add to template.properties).
- The lock is on by default, and off in the existing test suite. Cheats are gated by lock AND `Log.backend.isRelease()`.
- Never commit docs/Modders/uniques.md. Run tests with `--rerun-tasks`.

## Review Focus
1. Last game setup saved with Vanilla or mods: New Game and Quickstart open and start Gods & Kings (Task 2).
2. Autosave that needs refused rules: Resume shows the message and stays usable (Task 2).
3. A mod folder named `Civ V - Gods & Kings`: built-in rules win (Task 1).
4. Multiplayer list with one refused game: other games still open (Task 3).
5. `reloadSingleRuleset` cannot add a ruleset while locked (Task 1).

### Task 1: The lock and ruleset loading
**Files:** Create core/src/com/unciv/models/ruleset/RulesLock.kt; modify RulesetCache.kt:27-110, Constants.kt,
tests/src/com/unciv/testing/BaseTestRunner.kt; test tests/src/com/unciv/models/ruleset/RulesLockTest.kt

**Interfaces, produces:**
- `Constants.lockRules: Boolean = true`
- `object RulesLock { var enabled: Boolean; val allowedBaseRuleset: String; fun refused(baseRuleset: String, mods: Collection<String>): List<String>; fun enforce(parameters: GameParameters); fun enforce(parameters: MapParameters); fun cheatsAllowed(): Boolean }`
- `class LockedRulesException(rules: List<String>) : UncivShowableException`

- [ ] Write failing tests: with a temp mods folder holding an extension mod and a mod named `Civ V - Gods & Kings`
  with one altered unit, `loadRulesets()` leaves exactly the built-in names and the unit unchanged; the same setup with
  `enabled = false` loads the extension; `reloadSingleRuleset` adds nothing when locked; `refused(GnK, [])` is empty;
  `refused(Vanilla, [])` is `[Vanilla]`; `refused(GnK, ["X"])` is `["X"]`; `refused` is always empty when off;
  `enforce` sets Gods & Kings and clears mods; `cheatsAllowed()` is false only when locked and release.
- [ ] Run `./gradlew tests:test --tests '*RulesLockTest*' --rerun-tasks`; expect failure (RulesLock missing).
- [ ] Implement. `loadRulesets` treats `noMods` as true when locked. `BaseTestRunner` sets `enabled = false` before each
  class; RulesLockTest turns it on and restores it.
- [ ] Desktop override: when locked and not in console mode, read built-in rules through `Gdx.files.classpath` if that
  file exists there, else `Gdx.files.internal` (Android assets, and running from source). Test the chooser with a fake `Files`.
- [ ] Run the test, then the whole suite; expect 0 failures. Commit.

### Task 2: Starting and loading games
**Files:** modify GameStarter.kt:52-69, GameInfo.kt (start of `setTransients`, after `convertOldSavesToNewSaves()`),
GameSetupInfo.kt `fromSettings`, MapFileSelectTable.kt:251-266, MapEditorLoadTab.kt:107-120; test RulesLockTest.kt

**Interfaces, consumes:** everything Task 1 produces.

- [ ] Write failing tests: a game started with Vanilla parameters has Gods & Kings and no mods; `setTransients` throws
  `LockedRulesException` for a Vanilla save (reuse LoadGameTest's string) and loads the Gods & Kings one; a
  `lastGameSetup` with Vanilla and a mod comes back from `fromSettings` enforced; a save with `godMode = true` is cleared
  in release and kept otherwise; loading a refused autosave raises an exception that Resume's handler catches.
- [ ] Implement: `enforce` in GameStarter and `fromSettings`; `refused` check in `setTransients`, before the ruleset is
  combined. MapFileSelectTable does not select a map whose rules are refused and shows the copy; MapEditorLoadTab throws
  `LockedRulesException`.
- [ ] Run the tests and the whole suite; expect 0 failures. Commit.

### Task 3: Screens and downloads
**Files:** modify MainMenuScreen.kt:185-192, GameOptionsTable.kt (base-ruleset box, mod checkboxes),
MapEditorMainTabs.kt:49, MapEditorScreen.kt (paste parameters), NewGameScreen.kt (mods panel in both layouts),
LoadGameScreen.kt:223-228, LoadOrSaveScreen.kt:249, MultiplayerScreen.kt:80-100, MapOptionsTable.kt (scenario type)

- [ ] Write failing tests: `loadMissingMods` throws `LockedRulesException` before any network call when locked; the
  multiplayer join check refuses a Vanilla preview and passes a Gods & Kings one.
- [ ] Implement: hide the Mods button, base-ruleset box, mods panel, editor Mods tab and scenario map type when locked;
  no download offers; pasted map parameters go through `enforce`.
- [ ] Run the tests and the whole suite; expect 0 failures. Commit.

### Task 4: Cheats
**Files:** modify WorldScreen.kt `openDeveloperConsole`, WorldScreenMenuPopup.kt:35, OptionsPopupPages.kt:33,
MainMenuScreen.kt:192, GameParameters.kt `godMode`

- [ ] Write failing tests: with a release log backend and the lock on, the Debug page is not visible even with
  `withDebug = true`; `godMode` reads false; with a debug backend both work.
- [ ] Implement using `RulesLock.cheatsAllowed()` everywhere; the console shortcut does nothing when not allowed.
- [ ] Run the tests and the whole suite; expect 0 failures. Commit.

### Task 5: Check in the real game
- [ ] Build the desktop jar. Run it in an empty folder that also holds a `jsons/Civ V - Gods & Kings` folder with an
  altered Warrior and a `mods` folder with one extension; confirm from the log and Civilopedia data that neither loads.
- [ ] Owner checks: main menu has no Mods; New Game has no ruleset or mods choice; a Gods & Kings save loads; a
  Vanilla save shows the message. No APK build (owner, 2026-11-30). Report which checks were done and by whom.
