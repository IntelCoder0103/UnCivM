# Online vassals, part 2 (managing vassals and taken lands): implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The master's four functions and the vassal's free time items, on top of part 1:
- tribute: a share of each vassal's gold income goes to the master;
- co-fighting: the master asks a vassal for up to 10 units in a fight; late answers are picked by the computer;
- tech transfer: the master gives a vassal or a taken land a tech, paying gems;
- free time items: a vassal behind their master gets time machines and accelerators;
- (hiring a computer controller was built in part 1.)

**Architecture:** Approach A, as in part 1: the server stores numbers and never reads a save; the apps change saves.
- **What arrives in a land** (tribute gold, a given tech) is a *delivery* with fight ID 0: the existing path that adds what
  comes home from fights. `PlayerFightResult` gains `techs`; `FightResultApplier.deliver` adds them.
- **Tribute** is paid by the vassal's app after each home Next turn: it takes the share out of the land's gold and sends
  it with the land upload, as a delivery for the master. The server checks only that the sender is a vassal.
- **Co-fighting** reuses waiting joins (`pending_joins`): a support join skips the neighbour and permission checks.
- **Free items** are worked out lazily by the server once per server day from both calendars (it has them) and the
  gate era each app reports with its home land upload.

**Tech stack:** Kotlin, libGDX Unciv engine, Ktor 3, SQLite, kotlinx.serialization, JUnit 4.

**Spec:** `~/Documents/unciv-ui-design/online-v1/2026-12-02-online-vassals-design.md` ("The four functions", "Free time
items for vassals", "Admin settings"). Part 1: `docs/superpowers/plans/2026-12-07-online-vassals-1.md`.

## Global constraints
- Worktree `~/Documents/unciv-combined`, branch `feature/combined`. No commits until the owner asks. Part 1's tree is
  snapshotted (scratchpad `vassals-tree.txt`) to cut this review's diff.
- Never keep changes to `docs/Modders/uniques.md`. Dev server port 18080, admin key `devkey`.
- Offline mode must not change. Engine helpers live under `com.unciv.logic.online`.
- Owner rules: tribute is the share of resources a vassal pays; co-fighting sends up to 10 armies (admin setting) at a
  set time; tech transfer only up to the receiver's era and in order (prerequisites first), paying gems, also to the
  master's own taken lands; vassals get free time machines and accelerators from the time and tech gap to their master.
- Calls from the design:
  - tribute is a percentage of the vassal's gold income per home-land turn, set per vassal by the master, at most
    `maxTributePercent` (50); a vassal who stops playing pays nothing;
  - an army is one military unit; support units join from the fight's next round even without touching the defender;
    if the vassal has not answered by the set time, the computer picks up to the limit from their military units;
    survivors come home as for any attacker;
  - the era for tech transfer is the gate era (`TechGate.gateEra`), so Vanilla's late techs count as Modern, Atomic and
    Information; one gem cost for every tech (`techGemCost`);
  - free items, once per server day: one if the vassal's calendar is behind the master's (a time machine when the gap is
    at least `machineYears`, else an accelerator), a second the same way if the master's gate era is also later; free
    items never take the vassal past the master's year; admin switch `freeItems` (on).

## Review focus
1. **Tribute counted twice or lost.** A Next turn sent again after no answer, or refused (moved on), must not pay twice
   nor take gold that never reaches the master. (Task 4 test `tributeIsPaidOncePerStoredTurn`.)
2. **A support join on a land under attack, or after a revolt.** Units must stay home, and a revolt drops the vassal's
   waiting support joins. (Task 3 tests.)
3. **Gems spent on a tech that does not arrive.** A refused delivery must not cost gems: the spend and the delivery are
   one transaction. (Task 2 test `aTechCostsGemsOnce`.)
4. **Free items while the vassal is ahead, or after the tie ends.** No item when not behind; no daily item twice; a
   former vassal's free items are ordinary items. (Task 3 tests.)
5. **A given tech the receiver cannot take** (later era, missing prerequisites, already known): the app refuses it
   before paying. (Task 1 tests.)

---

### Task 1: Engine helpers
**Files:** Create `core/src/com/unciv/logic/online/vassal/Tribute.kt`, `core/src/com/unciv/logic/online/vassal/TechTransfer.kt`.
Modify `core/src/com/unciv/logic/online/fight/FightResult.kt` (`PlayerFightResult.techs: ArrayList<String>`),
`FightResultApplier.deliver` (adds `techs` the civ does not have, no notification spam: one notification).
Test: `tests/src/com/unciv/logic/online/vassal/TributeTest.kt`, `TechTransferTest.kt`, an applier test.

**Interfaces (produces):**
- `object Tribute { fun take(civ: Civilization, goldBefore: Int, percent: Int): Int }`: the share of the turn's gold
  gain (`civ.gold - goldBefore`, nothing when not positive), rounded down, taken out of `civ.gold`; returns it.
- `object TechTransfer`:
  - `fun problem(tech: Technology, giver: Civilization, receiver: Civilization, gate: TechGate?): String?` — null when it
    can be given; otherwise "You do not have [tech]", "They have [tech] already", "They need [prerequisite] first",
    "[tech] is past their era".
  - `fun givable(giver: Civilization, receiver: Civilization, gate: TechGate?): List<Technology>`.
  - The receiver's era: the latest gate era among its researched techs (era order by the ruleset's eras; no gate: the
    tech's own era).
- Tests: `tributeTakesTheShareOfTheGain`, `noTributeOnALoss`, `givableNeedsPrerequisites`, `givableStopsAtTheReceiversEra`,
  `lateTechsUseTheGateEra` (Computers counts as Atomic), `aDeliveredTechIsLearned`.

### Task 2: Server: tribute, gems and tech transfer, settings
**Files:** Modify both `OnlineMessages.kt`, `OnlineVassalStore.kt`, `OnlineVassalRoutes.kt`, `OnlineFightStore.kt`
(`writeLand`), `OnlineClockStore.kt`, `OnlineAdminRoutes.kt`, `AdminPage.kt`. Test: `OnlineVassalsTest`, `OnlineAdminTest`.

**Interfaces (produces):**
- `WorldSettings`: `maxTributePercent = 50`, `supportArmies = 10`, `supportMinutes = 10`, `techGemCost = 10`,
  `freeItems = true`; validation 0..100, 1..50, 1..10000, 0..100000.
- `ties.tribute INTEGER NOT NULL DEFAULT 0`. `Ties` gains `tribute: Map<Long, Int>` (my vassals' percentages) and
  `myTribute: Int`.
- `POST /online/vassals/{id}/tribute {"percent": n}`: the master only (403); 0..max (400).
- `LandUpload` gains `tribute: Int = 0, tributeResult: String? = null` (the app's delivery text for the master) and
  `era: Int = -1` (my land's gate era index, for free items). On my home land's stored upload with `tribute > 0` and a
  master: a delivery (fight 0) for the master, in the same transaction. Not a vassal: 400 "You have no master".
- Gems: `clocks.gems INTEGER NOT NULL DEFAULT 0`; `Gift.gems`; `MyCalendar.gems`; `/admin/give` 0..1000 gems.
- `POST /online/techs {"receiverId", "tech", "result"}`: the receiver is my vassal or a taken land I hold (403 otherwise);
  `gems >= techGemCost` (409 "You need [n] gems"); in one transaction the gems go and a delivery (fight 0) is added.
  Answers `MyCalendar`.
- Tests: `theMasterSetsTribute`, `tributeComesAsADelivery`, `onlyAVassalPaysTribute`, `aTechCostsGemsOnce`,
  `techsGoOnlyToMyVassalsAndLands`, `brokenPart2SettingsAreRefused`.

### Task 3: Server: co-fighting and free items
**Files:** Modify `OnlineVassalStore.kt`, `OnlineVassalRoutes.kt`, `OnlineFightStore.kt`, `OnlineClockStore.kt`, both
messages files. Test: `OnlineVassalsTest`.

**Interfaces (produces):**
- Table `supports (fight_id, vassal_id, deadline, state /* Waiting, Sent, Dropped */, PRIMARY KEY(fight_id, vassal_id))`.
- `SupportRequest(fightId, masterId, vassalId, defenderId, deadline, state)`; `Ties` gains `supportAsked` (to me) and
  `supportAsking` (mine as master).
- `POST /online/fights/{id}/support {"vassalId"}`: the master is an Attacker in that running fight and `vassalId` is
  their vassal; deadline = now + `supportMinutes`; one per fight and vassal (409).
- `POST /online/fights/{id}/support/send {"side", "unitIds"}`: the vassal, while Waiting, 1..`supportArmies` units;
  unit checks as any join (`unitProblem`); makes a pending join as Attacker with no neighbour or permission check;
  state Sent.
- `POST /online/fights/{id}/support/{vassalId}/late {"side", "unitIds"}`: the master, after the deadline, for a Waiting
  request: the same join on the vassal's behalf (the master's app picked the units from the vassal's land).
- A revolt, or the master's or vassal's capital falling, drops Waiting requests and the vassal's waiting support joins.
- Free items: `ties.last_free_at`; `countries.era INTEGER DEFAULT -1` (from uploads); `clocks.free_machines`,
  `clocks.free_accelerators`. On every calendar or ties read, for each tie whose day passed: the rule above, into the
  vassal's free stock. `useMachine`/`useAccelerator` use a free item first while behind the master, capped at the
  master's year (an accelerator ends when the vassal reaches it); a former vassal's free items are ordinary.
  `MyCalendar` gains `freeMachines`, `freeAccelerators`.
- Tests: `aMasterAsksForSupport`, `aVassalSendsSupportFromAfar`, `lateSupportIsSentByTheMaster`,
  `supportStaysHomeUnderAttack`, `aRevoltDropsSupport`, `aVassalBehindGetsAFreeItemADay`, `noFreeItemWhenAhead`,
  `aFreeMachineStopsAtTheMastersYear`, `aFormerVassalKeepsOrdinaryItems`.

### Task 4: The app's side
**Files:** Modify `OnlineClient.kt`, `OnlineLandPlay.kt` (`upload` carries tribute and era), `OnlineVassalPlay.kt`,
`LandMode.kt`, `OnlineLands.kt`. Test: `OnlineVassalPlayTest`.

**Interfaces (produces):**
- `OnlineLandPlay.upload(land, game, tribute: Int = 0)`; a save keeps its tribute, so a resend after no answer sends the
  same payment once; a refused upload pays nothing (the gold stays in the turn that was not stored).
- `LandMode.afterNextTurn`: a vassal takes `Tribute.take` from the new turn (gold before = the shown game's) at
  `myTribute` (read at each look) and sends it with the upload.
- `OnlineVassalPlay`: `setTribute(vassalId, percent)`, `giveTech(receiverId, tech)` (checks `TechTransfer.problem` on
  the receiver's land as the server has it first), `askSupport(fightId, vassalId)`, `sendSupport(request, unitIds)`,
  `sendLateSupport(): Int` (for my Waiting requests past the deadline: up to `supportArmies` military units at home
  from the vassal's land, strongest first).
- Tests: `tributeIsPaidOncePerStoredTurn`, `aGivenTechArrivesInTheVassalsLand`, `aGivenTechArrivesInATakenLand`,
  `supportJoinsTheMastersFight`, `lateSupportPicksTheVassalsArmy`.

### Task 5: Screens
**Files:** Modify `VassalsPopup.kt`, `VassalTexts.kt`, `OnlineWorldScreen.kt`, `CalendarPopup.kt`, `LandMode.kt`
(delivery toasts). Test: `VassalTextsTest`.
- `VassalsPopup`: per vassal a tribute line ("Tribute: [20]%" with − and +, steps of 5, 0..max), "Ask for support"
  when I am an attacker in a running fight, and "Give a tech" (a list of givable techs with the gem cost and my gems);
  per taken land "Give a tech"; as a vassal, "Tribute to [Ana]: [20]%" and each support request with "Send units"
  (the unit chooser, at most `supportArmies`).
- `OnlineWorldScreen`: a new support request shows an alert once; the master's app sends late support at each look.
- `CalendarPopup`: gems, and free items ("[2] free, from your master's lead").
- `LandMode`: tribute and tech deliveries get their own toasts ("Tribute arrived: [12] gold", "[Writing] arrived").
- `VassalTexts`: `tributeText`, `supportText(request, names, now)`, `deliveryText(result)`.

### Task 6: Desktop check and the full suite
- Dev server; Bob master of Ana (server calls for Ana as in part 1). Shots: tribute setting; tribute arriving;
  Give a tech list and the tech arriving; a support request and Send units; free items in the calendar.
- Notes and shots go to `~/Documents/unciv-ui-design/online-v1/vassals-2-built/`. Restore uniques.md; stop the server
  and the game. Full suite: 0 failures.
