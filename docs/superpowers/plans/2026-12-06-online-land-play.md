# Online land play Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A player opens their own land from the online world and plays it like offline; every Next turn and every
leaving sends it to the server.

**Architecture:** Approach A as before: the server stores opaque land saves with a version and runs no rules. The app
plays the land on the normal world screen with a `LandMode` attached (as `FightMode` is for fights). Units coming home
from a fight become a **delivery** the server keeps until the land's owner's app adds it to the land, so only the
owner's app writes a land, except the frozen defender's land at a fight's end.

**Tech Stack:** Kotlin, libGDX, Ktor 3 server with SQLite, kotlinx-serialization messages, `testApplication` tests.

**Spec:** `~/Documents/unciv-ui-design/online-v1/2026-12-02-online-world-design.md` ("Land play", goal 1) and
`2026-12-02-online-fights-design.md` ("Units are in one place", endings). Owner, 6 December 2026: land play before
vassals; land play is offline play with the differences below.

## Global Constraints
- Branch `feature/combined`, worktree `~/Documents/unciv-combined`. Commit only when the owner asks; never commit
  `docs/Modders/uniques.md` (restore it after desktop runs).
- Offline mode does not change.
- Dev server port 18080 (8080 is another program's). Desktop checks on screen `:77`; never stop Xvfb 96-99.
- Never run Gradle tests while a game runs from this worktree.
- Owner UI rules: everything clearly visible on a phone; no textures behind content; labelled buttons are a white flat
  symbol on a dark disc.
- A land turn is an offline turn (world design): same steps and costs, the starter land's game speed.

## Decisions this plan makes *(calls)*
- **Frozen land:** while a running fight is on a player's land, the server refuses their land upload (409, "Your land
  is under attack"). The fight starts from the land as last uploaded (world design), so orders since the last Next
  turn are lost.
- **Deliveries replace writing other lands at a fight's end.** The ending writes only the defender's land. Each
  attacker and helper with survivors or gold gets a delivery: the fight, their survivors and their gold. Their away
  units for that fight stay listed until the delivery is settled, so a land save that still holds the sent units never
  shows them again.
- **Settling:** `OnlineLands.open` removes away units and adds every delivery (survivors next to the capital, gold). An
  upload carries the IDs of the deliveries it settled; the server deletes those deliveries and that fight's away rows
  in the same transaction. A crash before the upload settles nothing, so nothing is added twice.
- **A defender's waiting deliveries are not in a fight on their land:** the units are still on their way home
  (replaces the steps 0-1 pre-flight ruling "survivors of a player whose land is under attack go home at once"; the
  fights design said they come home after that fight).
- **Who settles:** the land's owner's app only: when the online world loads, before attacking or joining, and while the
  land is open (each look for fights, every 10 s).
- **Uploads:** after every Next turn (in the next-turn thread, like multiplayer's upload) and when leaving the land
  (World map or Main menu). A refused upload because the land moved on (another device) reloads the server's land with
  a message; under attack, the app shows the attack alert and leaves the land.
- **No autosave** of a land (as fights): loaded offline it would be a game of its own.
- **Menu in a land:** World map, Main menu, Civilopedia, Options, Exit, Close. No Save, Load, New game.

## Review Focus
1. A fight ends while the attacker is playing their land: the survivors appear in the open land, and the next upload
   is accepted (no lost turn).
2. Two devices on one land: the second upload is refused and that device reloads; the first device's turn is kept.
3. Attacked while the land is open: the app leaves the land with the alert, and no upload overwrites the fight's start.
4. A delivery opened twice before an upload (crash, two devices): survivors are added once in the stored land.
5. Units away in a running fight are never in an uploaded land, and come back only through the delivery.

---

### Task 1: Server: frozen lands and deliveries

**Files:**
- Modify: `server/src/com/unciv/app/server/online/OnlineMessages.kt`, `core/src/com/unciv/logic/online/OnlineMessages.kt`
- Modify: `server/src/com/unciv/app/server/online/OnlineStore.kt`, `OnlineRoutes.kt`, `OnlineFightStore.kt`
- Test: `tests/src/com/unciv/app/server/online/OnlineLandsTest.kt`, `OnlineFightsTest.kt`

**Interfaces:**
- Produces (both message files, same fields):
  - `@Serializable data class Delivery(val id: Long, val fightId: Long, val result: String)`: `result` is a
    `PlayerFightResult` written with libGDX Json (opaque to the server).
  - `Land(..., deliveries: List<Delivery> = emptyList())`
  - `LandUpload(save, basedOn, settled: List<Long> = emptyList())`
  - `@Serializable data class NewDelivery(val playerId: Long, val result: String)`
  - `FightEnding(result, lands, deliveries: List<NewDelivery> = emptyList())`
- Server store: `deliveries(accountId): List<Delivery>`; `putLand(accountId, save, basedOn, settled: List<Long> = emptyList(), now)`
  returns `PutLand` = `Stored | MovedOn | UnderAttack | UnknownDelivery`.

- [ ] **Step 1: Failing tests** in `OnlineLandsTest`:
  - `uploadRefusedWhileTheLandIsUnderAttack`: start a fight on Ana's land; Ana's `PUT /online/land` answers 409 with
    "Your land is under attack"; after the fight ends it is accepted.
  - `settlingADeliveryRemovesItAndItsAwayUnits`: a delivery for Bob from fight F (made by an ending) and Bob's away row
    for F; `GET /lands/{bob}` lists the delivery and the away unit; a `PUT` with `settled = [id]` stores the land, and
    afterwards both are gone.
  - `settlingAnUnknownDeliveryIsRefused`: `settled = [999]` answers 400 and stores nothing.
  In `OnlineFightsTest`: `endingWritesOnlyTheDefendersLandAndStoresDeliveries`: an ending with the defender's land and a
  delivery for Bob writes Ana's land only; Bob's land version is unchanged and his delivery is listed; Bob's away rows
  for the fight remain. Existing ending tests change: `ending.lands` may only hold the defender (400 "The ending writes
  a land outside the fight" otherwise), and `deliveries` only players of the fight.
- [ ] **Step 2: Run** `$S/combined/ut.sh "app.server.online.*"`. Expected: the new tests fail.
- [ ] **Step 3: Implement.** Table `deliveries(id INTEGER PRIMARY KEY, account_id, fight_id, result TEXT)`. The fight
  ending stores the defender's land (version check as now) and the deliveries, and releases only the defender's away
  rows (none) - others' away rows wait for settling. `PUT /land` checks: running fight on my land -> 409 under attack;
  version -> 409 "Your land changed, reload it"; every settled ID must be mine -> 400; then writes, deletes the settled
  deliveries and `away_units` of those fights for me, in one transaction.
- [ ] **Step 4: Run** the same command. Expected: all server online tests pass.

### Task 2: App logic: open with deliveries, endings make deliveries

**Files:**
- Modify: `core/src/com/unciv/logic/online/OnlineLands.kt`, `core/src/com/unciv/logic/online/OnlineClient.kt`
- Modify: `core/src/com/unciv/logic/online/fight/FightResultApplier.kt`, `OnlineFightPlay.kt`
- Test: `tests/src/com/unciv/logic/online/OnlineLandsOpenTest.kt`, `fight/FightResultApplierTest.kt`, `fight/OnlineFightPlayTest.kt`

**Interfaces:**
- Consumes: Task 1 messages.
- Produces:
  - `FightResultApplier.applyToDefender(result: FightResult, defenderLand: GameInfo)` (the defender part of today's `apply`)
  - `FightResultApplier.deliver(civ: Civilization, result: PlayerFightResult)`: survivors next to the capital (first
    town, else nothing placed), gold added
  - `OnlineLands.open(land: Land): GameInfo` also delivers every `land.deliveries`
  - `OnlineLands.settled(land: Land): List<Long>` = the delivery IDs `open` added
  - `OnlineLands.settle(client, me): OnlineResult<Land>`: my land opened and, if it had deliveries, uploaded with them
    settled (one retry after "changed")
  - `OnlineClient.putLand(save, basedOn, settled: List<Long> = emptyList())`
  - `OnlineLands.writeResult(result: PlayerFightResult): String` / `readResult(text): PlayerFightResult` (libGDX Json)

- [ ] **Step 1: Failing tests:**
  - `OnlineLandsOpenTest.deliveriesAreAddedWhenALandOpens`: a land with one delivery (2 survivors, 30 gold) opens with
    two more units next to the capital and 30 more gold; `settled(land)` is its ID.
  - `OnlineLandsOpenTest.openingTwiceWithoutUploadAddsTheDeliveryToEachOpeningOnly`: the stored save is unchanged.
  - `FightResultApplierTest.deliverPlacesSurvivorsAtTheCapital` (from today's attacker part of `apply`).
  - `OnlineFightPlayTest.wholeFightEndsAndLandsAreWritten` becomes `wholeFightEndsWithDefenderWrittenAndDeliveries`:
    only Ana's land version moves; Bob's land opened afterwards has his survivors; after `settle` the delivery is gone.
  - `OnlineFightPlayTest.endingKeepsUnitsAwayInAnotherFight` keeps passing through deliveries.
  - `OnlineFightPlayTest.attackSettlesMyDeliveriesFirst`: with a delivery waiting, `attack` uploads my land with it
    settled before starting, and the units I send can include a delivered survivor.
- [ ] **Step 2: Run** `$S/combined/ut.sh "logic.online.*"`. Expected: the new tests fail.
- [ ] **Step 3: Implement.** The ending reads only the defender's land (`endingTries` as now) and makes one
  `NewDelivery` per other player with survivors or gold. `attack` and `join` call `OnlineLands.settle` first.
  `OnlineWorldScreen.load` settles instead of `ensureMyLand` alone.
- [ ] **Step 4: Run** `$S/combined/ut.sh "logic.online.*" "app.server.online.*"`. Expected: all pass.

### Task 3: Land play without a screen

**Files:**
- Create: `core/src/com/unciv/logic/online/OnlineLandPlay.kt`
- Test: `tests/src/com/unciv/logic/online/OnlineLandPlayTest.kt`

**Interfaces:**
- Produces `class OnlineLandPlay(client: OnlineClient, me: Me)`:
  - `suspend fun open(): OnlineResult<OpenLand>`; `class OpenLand(val game: GameInfo, var version: Int, val settled: List<Long>)`
  - `suspend fun upload(land: OpenLand, game: GameInfo): LandAnswer` - sends with `basedOn = land.version` and the
    not-yet-sent settled IDs; on success the version moves on and the settled list empties.
  - `suspend fun newDeliveries(land: OpenLand): List<Delivery>`: deliveries on the server not yet added to this open land
  - `fun addDeliveries(land: OpenLand, game: GameInfo, deliveries: List<Delivery>)`: adds them and remembers their IDs
    for the next upload
  - `sealed class LandAnswer { Stored; MovedOn; UnderAttack; NoConnection(reason) }`
- [ ] **Step 1: Failing tests** (`testApplication`, as `OnlineFightPlayTest`):
  - `nextTurnIsStored`: open, play one `nextTurn`, upload: the server's version is 2 and its save is at turn 1.
  - `secondDeviceIsRefused`: two `open`s, both upload: the second gets `MovedOn`, the server keeps the first.
  - `underAttackIsRefused`: open, Bob attacks, upload: `UnderAttack`, the server's land is the fight's start.
  - `deliveryArrivesWhileOpen`: open; a fight Bob is in ends; `newDeliveries` lists it; after `addDeliveries` and
    `upload`, the server's land has the survivors once and no delivery.
- [ ] **Step 2: Run** `$S/combined/ut.sh "logic.online.OnlineLandPlayTest"`. Expected: fail (no class).
- [ ] **Step 3: Implement** `OnlineLandPlay`.
- [ ] **Step 4: Run** it again. Expected: pass.

### Task 4: The land on the world screen

**Files:**
- Create: `core/src/com/unciv/ui/screens/online/land/LandMode.kt`
- Modify: `core/src/com/unciv/UncivGame.kt` (`loadGame(..., land: LandMode? = null)`, no autosave with a land),
  `ui/screens/worldscreen/WorldScreen.kt` (`var land: LandMode?`; after `gameInfoClone.nextTurn` call
  `land?.afterNextTurn(gameInfoClone)` where multiplayer uploads), `ui/screens/worldscreen/mainmenu/WorldScreenMenuPopup.kt`,
  `ui/screens/online/OnlineWorldScreen.kt` (button "My land"; my own hex's popup gets "Open my land")
- Test: `tests/src/com/unciv/ui/screens/online/land/LandMenuTest.kt`

**Interfaces:**
- Consumes: `OnlineLandPlay` (Task 3), `FightAlert` and `OnlineFightPlay.open` (fights).
- Produces `class LandMode(play: OnlineLandPlay, land: OpenLand)`: `attach(screen)`, `afterNextTurn(game)`,
  `leave(then: () -> Unit)` (uploads, then `then`), polling every 10 s for my fights and deliveries.
- `WorldScreenMenuPopup.entries(inFight: Boolean, inLand: Boolean, ...): List<String>` (pure, for the test)

- [ ] **Step 1: Failing test** `LandMenuTest.landMenuHasWorldMapAndNoSaving`: `entries(inFight = false, inLand = true)`
  is `[World map, Main menu, Civilopedia, Options, Exit, Close]` (music when available, as today).
- [ ] **Step 2: Run** `$S/combined/ut.sh "ui.screens.online.land.*"`. Expected: fail.
- [ ] **Step 3: Implement.** Opening: "Opening your land..." popup, then `loadGame(game, land = mode)`. After Next
  turn: upload; `MovedOn` -> popup "Your land changed on another device" and reload; `UnderAttack` -> leave to the
  fight's alert; `NoConnection` -> `NoConnectionPopup` with retry. Polling: a running fight on my land -> alert "[name]
  is attacking your land!" with Open only (the land is frozen), leaving without an upload; my turn in a fight -> the
  world screen's alert with Later and Open (Open uploads the land first); new deliveries -> added on the GL thread,
  notification "Your units came home from the fight". World map uploads and opens the online world; Main menu uploads
  first.
- [ ] **Step 4: Run** `$S/combined/ut.sh "ui.screens.online.*" "ui.screens.worldscreen.*"`. Expected: pass.
- [ ] **Step 5: Full suite** `$S/combined/suite.sh`. Expected: `failed 0`.

### Task 5: Desktop check

- [ ] Server on 18080 with a fresh world; Ana and Bob windows (separate data dirs), one at a time; bots for others.
- [ ] Ana: My land -> found nothing new needed, build a Worker, Next turn three times; the server version moves on
  with each; World map and back shows the same turn.
- [ ] Bob attacks Ana while her land is open: Ana gets the alert and leaves the land; her land on the server is the
  fight's start.
- [ ] Bob plays his land while his fight runs; the fight ends (bots); his survivors appear in the open land with the
  notification; his next Next turn is stored.
- [ ] Screenshots and notes to `~/Documents/unciv-ui-design/online-v1/land-built/`.

### Finish
- Final whole-branch review on the most capable model, one fix pass, report with rulings and deferred minors.
