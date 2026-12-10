# Locked rules: design

Approved by the owner on 2026-11-30 ("ok go"). Items marked **added** were found afterwards while reading the code and
are the author's calls, to be confirmed with the plan.

## Intent
Players of this fork play one fixed ruleset, Gods & Kings as shipped. They cannot add, pick or download other rules.

## Goals
1. Only built-in rules load, however a mod got onto the device.
2. No Mods button or shortcut on the main menu.
3. No mod or base-ruleset choice in New Game or the map editor; every new game is Gods & Kings without mods.
4. Saves, multiplayer games and maps that need other rules (Vanilla included) are refused with a clear message.
   Nothing is downloaded.
5. Cheats (developer console, god mode) are unavailable in **release** builds.
6. One switch turns the lock off for development.
7. **added** Cheats include the whole hidden Debug tab (long-press on Options, or secret keys): supercharged, reveal
   map, simulate, unlock all techs, free resources. A save with god mode on has it cleared when loaded in release.
8. **added** Desktop: loose files in a `jsons` folder next to the game must not override the packaged rules.
   libGDX `FileHandle.read()` prefers an existing file over the classpath for internal files.
9. **added** Scenarios come only from mod folders, so they disappear with the mods.

## Non-goals
- Stopping someone who unpacks and rebuilds the app, or edits a save (that needs server-side checks).
- Forbidding modified versions: Unciv is MPL 2.0, which grants recipients that right.
- Blocking visual, audio and font mods already on the device. They change no rules and, without the Mods screen, no
  new ones can be added.
- Game options (difficulty, speed, victory types, barbarians...). They stay.

## Constraints
- Vanilla must stay *loaded*: the engine uses it as a fallback (`RulesetCache.getVanillaRuleset`). It is only not playable.
- The lock must sit where rules are loaded and games are started or loaded, not only in the UI.
- The owner's rule changes go into the built-in json files.
- `Log.backend.isRelease()` is false for the debug APK, so that APK keeps its cheats. Goal 5 needs a signed release build.

## Approaches
- **A. Hide the UI only.** Smallest; mod folders, saves, maps and multiplayer still bring other rules in.
- **B. Lock the load, start and save-load points, then tidy the UI (chosen).** A few central checks cover every route.
- **C. Delete the mod code.** Strongest, but a very large change that makes merging upstream updates hard.

## Left to the builder
Message wording within the plan's copy; where each small UI check goes.
