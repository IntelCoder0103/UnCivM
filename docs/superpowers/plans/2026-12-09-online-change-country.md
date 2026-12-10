# Online: change country for gems — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** A player who has a country can pay gems to change to another nation; their home land becomes that nation.

**Architecture:** Approach A as before: the server keeps the nation and the gems and never reads saves. It changes both in
one transaction. The land it serves carries the nation the server holds; the app converts a land whose civ is of another
nation when it opens it, and the world screen uploads the converted land at once.

**Tech Stack:** Kotlin, libGDX Unciv core, Ktor 3 server on SQLite.

**Spec:** the owner's words (2026-12-09): "user can change their nation later but need to pay"; owner chose that the old
nation's special units and buildings turn into the new nation's versions (or the plain ones); owner approved the short
design below ("okay").

## Short design (approved)
- "Change country" button in my own hex's popup. It opens the country screen in change mode: my nation is greyed out,
  a line shows the price and my gems, the confirm reads "Change to [nation] for [n] gems?".
- Refused: during a fight (any role, or waiting to join), with too few gems, for my own nation, for an unknown nation,
  without a country. The server's words are shown.
- Gems go and the nation changes in one step. The land's civ becomes the new nation: special units and buildings of the
  old nation turn into the new nation's (or plain); health, experience and promotions stay; the old nation's special tile
  improvements (Vanilla has 2) are removed; city names stay. The hex shows the new nation (it reads the server).
- My calls: the price is admin setting `countryChangeGems` (default 100, 0..100000); taken lands keep their nation (only
  the account's own country row changes); no waiting time between changes.

## Global Constraints
- Never commit `docs/Modders/uniques.md`; commit only when the owner asks; push only to `fork`.
- Message classes exist twice (core `com.unciv.logic.online.OnlineMessages.kt`, server copy): same field names.
- Dev server port 18080. No APK builds.

## Review Focus
- A delivery from a fight that ended before the change, settled after it: the open converts after deliveries are added.
- A land account (taken land) has the holder's nation in its row: opening it converts nothing (row and save agree).
- Two devices: the change happens once on the server; whichever app opens the land first converts and uploads; the
  other gets a version conflict and reloads the converted land.
- Changing back to a nation the land used before: conversion goes by the save's current civ name, so it works.
- A unit or building of the old nation in the construction queue or in progress turns into the new one too.

---

### Task 1: Converting a land to another nation (core)
**Files:** Create `core/src/com/unciv/logic/online/NationChange.kt`; Test `tests/src/com/unciv/logic/online/NationChangeTest.kt`
**Produces:** `object NationChange { fun convert(game: GameInfo, civ: Civilization, nation: String) }`; `OnlineLands.open`
converts when `land.nation` names a nation the land's civ (`civID == playerId`) is not.
- [ ] Tests (starter land of Greece, then):
  - `civBecomesTheNewNation`: civName and nation are Egypt after `convert`.
  - `specialUnitsTurnIntoTheNewNations`: a Hoplite becomes a Spearman (Egypt has none); keeps health, xp, promotions.
  - `specialUnitsTurnIntoTheNewNationsOwn`: Egypt's War Chariot (from Chariot Archer) turned back to Greece's Chariot Archer;
    Greece → Egypt turns a Chariot Archer... (plain units stay plain: a Chariot Archer stays a Chariot Archer).
  - `specialBuildingsTurnIntoPlainOnes`: Greece has none in Vanilla; use England (Ship of the Line, no building) or a
    nation with one: Royal Library (China? no) — pick from Buildings.json at implementation: X's unique building becomes
    the plain one it replaces, in built, in-progress and queue.
  - `specialImprovementsAreRemoved`: a tile with the old nation's unique improvement has none afterwards.
  - `openConvertsALandOfAnotherNation` / `openLeavesALandOfItsNation`: `OnlineLands.open(Land(..., nation = …))`.
- [ ] Implement; tests green.

### Task 2: Server — price setting, change route
**Files:** both `OnlineMessages.kt` (`WorldSettings.countryChangeGems = 100`, `Land.nation: String? = null`,
`CountryChoice` reused), `OnlineClockStore.changeCountry(account, nation): FightAnswer<Unit>`, `OnlineRoutes`
`post("/country/change")` → `Me`, `OnlineStore.land` fills `nation`, `OnlineAdminRoutes` check, `AdminPage` field
"Changing country costs (gems)". Test `tests/src/com/unciv/app/server/online/OnlineChangeCountryTest.kt`.
- [ ] Tests: `changingTakesTheGemsAndTheNation`, `tooFewGemsChangesNothing` (409 "You need [100] gems"),
  `notDuringAFight` (409 "Not during a fight"), `notToMyOwnNation` (409), `unknownNation` (400),
  `withoutACountry` (409 "Choose a country first"), `theLandCarriesTheNation`, `takenLandsKeepTheirNation`,
  `adminSetsThePrice` (bad value refused).
- [ ] Implement; tests green.

### Task 3: App — client call, screens, upload of the converted land
**Files:** `OnlineClient.changeCountry(nation): OnlineResult<Me>`; `OnlineLands.settle` also uploads when the opened land
was converted; `ChooseCountryScreen(changing: Boolean = false)`; `OnlineWorldScreen` my-hex popup button "Change country".
Test: `OnlineLandsTest`/existing client tests: `settleUploadsAConvertedLand`.
- [ ] Test and implement; whole suite green; desktop check with the dev server (shots to
  `~/Documents/unciv-ui-design/online-v1/change-country-built/`).

## Added on 2026-12-09: settler start (owner: "start with settler instead? and user build capital themselves")
- `StarterLand.create`: a Settler, 2 Warriors, 1 Archer, no city; camps placed around the Settler's start.
  `StarterLand.foundCapital(game, playerId)` founds it where the Settler stands (tests, bots).
- My call: `OnlineBarbarians.report(game)` tells the server nothing while the land has no town, so the player stays
  "clearing" (protected, cannot attack) until their capital stands; `BarbarianText` says "Found your capital and clear
  your land of barbarians to fight on the world map". `OnlineFightPlay.attack` refuses a land with no capital.
- The first-choice confirm no longer says "permanent": "Choose [nation]? You can change it later for gems."
