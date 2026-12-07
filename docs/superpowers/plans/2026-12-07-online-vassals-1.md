# Online vassals, part 1 (when a capital falls): implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement the capital-fall choice and everything it creates:
- When a fight ends with a capital taken, the taker chooses Vassal, Deport or Merge.
- Vassals play under their master's rules: permission to attack, a lock time, and revolt.
- A deported player restarts on a new hex.
- The taker holds the old land as a taken land, played personally or by the computer controller.

**Architecture:** Approach A of the vassals design.
- **Server:** it stores choices, ties, permissions and holdings and enforces who may attack. It never reads a save.
- **App:** the taker's app builds both new saves for Deport and Merge, the taken land and the restart land, and uploads
  them in one call with a version check.
- **Taken land:** it is stored as a land of a *land account*. That is an account row nobody can log in to, with its own
  country row on the old hex and `held_by` = the holder. So fights, lands, the world map and the immune rules all work
  on it unchanged. In the save, the land's civ ID is the land account's ID. The engine's own `moveToCiv` moves the
  towns into that new civ.

**Tech stack:** Kotlin, libGDX Unciv engine, Ktor 3, SQLite, kotlinx.serialization, JUnit 4.

**Spec:** `~/Documents/unciv-ui-design/online-v1/2026-12-02-online-vassals-design.md`. Part 2 (tribute, co-fighting,
tech transfer, gems, free time items) is a separate plan built right after this one.

## Global constraints
- Worktree `~/Documents/unciv-combined`, branch `feature/combined`. No commits until the owner asks. The previous work is
  uncommitted; its tree is snapshotted as `f0cf9873f` (scratchpad `calendar-tree.txt`) to cut this review's diff.
- Never keep changes to `docs/Modders/uniques.md`. Dev server port 18080, admin key `devkey`.
- Offline mode must not change. Engine helpers live under `com.unciv.logic.online`; nothing in the engine itself changes.
- Owner rules:
  - the taker chooses Vassal, Deport or Merge;
  - a vassal keeps their towns, has no foreign affairs, and attacks only with permission;
  - the lock time is 10 minutes, an admin setting; after it the vassal revolts by declaring it;
  - Deport and Merge: B restarts elsewhere with their techs, as many settlers as they had towns, their Great Generals and
    their units. A takes the old land, which Deport runs personally and Merge by the computer controller, switchable
    both ways at any time;
  - lands share nothing.
- Calls from the design:
  - **The choice:** one server day to choose (admin setting `choiceMinutes`, default 1440), otherwise Vassal.
  - **Deport and Merge:** B's towns move as they are. B gets a free hex by the new-player rule and a new immune period,
    and keeps their own calendar. The new land has no town.
  - **Vassal rules:**
    - Foreign affairs means starting a fight, or joining one as attacker or helper.
    - A permission is one approved request for one attack on one target.
    - Others may attack a vassal; the master may help them even without being a neighbour.
    - A master cannot attack their own vassal or their own taken land.
  - **Capitals falling again:**
    - If C takes a vassal's capital, the tie ends and C chooses.
    - If a master's capital falls, their vassals are freed.
  - **Taken lands:**
    - A taken land keeps its techs, and its gate follows the holder's calendar.
    - The controller plays one turn of each controlled taken land per home-land Next turn, in the holder's app.
    - When a taken land's capital falls, the holder loses it.

## Review focus
1. **A choice made twice, or racing its deadline.** Two devices, or the deadline turning it into Vassal while Deport
   uploads, must leave exactly one outcome. (Task 2 tests `aChoiceIsMadeOnce` and `aLateChoiceIsVassal`.)
2. **The loser's land between the fight's end and the choice.** It is frozen (423 "waiting for … to choose"), so B's
   orders cannot be lost to a Deport. (Task 2 test `theLosersLandWaitsForTheChoice`.)
3. **IDs after a Deport.** B's old away units and waiting joins must not hide units in B's new land, whose unit IDs start
   again. (Task 2 test `aDeportForgetsTheOldAwayUnits`.)
4. **A vassal's tie when capitals fall again.** If C takes the vassal's capital, or the master's own capital falls, the
   tie must be gone. (Task 2 tests.)
5. **A taken land that is itself attacked.** The computer defends it, the holder loses it to the taker, and no restart
   is made. (Task 2 test `aTakenLandFallsToItsTaker`.)

---

### Task 1: Taken land and restart land (engine helpers)

**Files:**
- Create: `core/src/com/unciv/logic/online/vassal/LandTransfer.kt`
- Test: `tests/src/com/unciv/logic/online/vassal/LandTransferTest.kt` (GdxTestRunner, `FightTestKit.prepare/restore`)

**Interfaces (produces):**
- `object LandTransfer`:
  - `fun takenLand(loserLand: GameInfo, loserId: String, landId: String, holderNation: String): GameInfo`
    - Makes a new civ `landId` of `holderNation` with the loser's techs (no notifications) and gold.
    - Moves every town with `CityConquestFunctions.moveToCiv`, at the health it has, keeping population and buildings.
    - Gives the new civ the loser's units that are neither military nor Great Generals (Workers, Settlers, Work Boats).
    - Drops the loser's civ from the game and makes `landId` the current player.
    - Returns the game after a save round trip.
  - `fun restartPackage(loserLand: GameInfo, loserId: String): RestartPackage`
  - `class RestartPackage(val techs: List<String>, val settlers: Int, val units: List<MapUnit>)`
    - `settlers` is the number of towns.
    - `units` are the military units and Great Generals at home.
  - `fun restartLand(nation: String, playerId: String, seed: Long, pack: RestartPackage): GameInfo`
    - Starts like `StarterLand.create` but without founding a town.
    - Puts `settlers` Settlers and the package units near the start tile. Each unit keeps the health, name, promotions
      and XP it had, copied like `FightResultApplier.copyState`.
    - Adds the techs and round-trips the save.
  - `StarterLand` gets an internal `startGame(nation, playerId, seed): Pair<GameInfo, Civilization>` that both use.

- [ ] **Step 1: Write the failing tests:**
  - `takenLandHoldsTheTownsAsTheyWere`: a land whose town has 3 population and a Monument, at half health. In the
    taken land, civ "99" has the town with 3 population, the Monument, the same health, a capital, and the loser's techs
    and gold. Civ "1" is gone, and `currentPlayer == "99"`.
  - `takenLandKeepsWorkersAndDropsArmies`: the loser has a Worker and 2 Warriors. The taken land has 1 Worker of civ
    "99" and no Warriors.
  - `takenLandPlaysATurn`: a save round trip, then `nextTurn()` runs, and civ "99" is alive and not defeated.
  - `restartPackageCountsTownsAndArmies`: a land with 2 towns, 2 Warriors (one at 50 health), 1 Archer, 1 Great General
    and 1 Worker. The package has 2 settlers, 4 units without the Worker, and the loser's techs.
  - `restartLandHasNoTownButSettlersAndUnits`:
    - 0 cities, 2 Settlers, and the units with the same health and promotions;
    - the techs;
    - the civ is not defeated;
    - `nextTurn()` runs.
- [ ] **Step 2: Run** `$S/combined/ut.sh "logic.online.vassal.LandTransferTest"`. Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** it, then `logic.online.fight.*`. Expected: all pass.

### Task 2: Choices, ties and land accounts (server)

**Files:**
- Create: `server/src/com/unciv/app/server/online/OnlineVassalStore.kt`, `server/src/com/unciv/app/server/online/OnlineVassalRoutes.kt`
- Modify:
  - both `OnlineMessages.kt` files;
  - `OnlineFightStore.kt`: the ending creates the choice; the land frozen while a choice waits;
  - `OnlineStore.kt`: `players()` gains master and holder; a land account cannot log in; `land` and `putLand` allow a
    holder;
  - `OnlineAdminRoutes.kt`: settings validation;
  - `OnlineRoutes.kt`: mounting.
- Test: `tests/src/com/unciv/app/server/online/OnlineVassalsTest.kt`

**Interfaces (produces):**
- **Message changes:**
  - `FightEnding.capitalTakerId: Long? = null`.
  - `Player` and `Me` gain `masterId: Long = 0`, `heldBy: Long = 0` and `vassalLockUntil: Long = 0` (Player only).
  - `WorldSettings` gains `vassalLockMinutes: Int = 10` and `choiceMinutes: Int = 1440`.
- **New messages:**
  - `Choice(fightId: Long, takerId: Long, loserId: Long, deadline: Long, takenLand: Boolean)`. `takenLand`: the loser
    is a land account, so there is no Vassal and no restart.
  - `ChoiceMade(choice: String /* Vassal, Deport, Merge */, takenSave: String? = null, restartSave: String? = null, basedOn: Int = 0)`.
  - `Ties(choicesToMake: List<Choice>, waitingFor: Choice?, masterId: Long, lockUntil: Long, vassals: List<Long>, held: List<HeldLand>, requests: List<Permission>, myRequests: List<Permission>)`.
  - `HeldLand(id: Long, controller: Boolean)`.
  - `Permission(id: Long, vassalId: Long, targetId: Long, state: String /* Waiting, Approved, Denied, Used */)`.
- **Tables:**
  - `choices (fight_id PK, taker_id, loser_id, deadline, made TEXT)`
  - `ties (vassal_id PK, master_id, since, lock_until)`
  - `permissions (id PK, vassal_id, target_id, state)`
  - `held_lands (land_id PK, holder_id, controller INTEGER)`
  - accounts gain `land_account INTEGER NOT NULL DEFAULT 0`.
- **At a fight's ending with `capitalTakerId`** (it must be an attacker in the fight):
  - A choice is made with deadline = now + `choiceMinutes`.
  - The loser's own tie as a vassal ends, and the loser's vassals are freed.
  - When the loser is a land account, the land stays held until the choice is made.
- **Routes** (all need a login):
  - `GET /online/ties` → `Ties`. Choices whose deadline passed become Vassal first, lazily on every read and write.
  - `POST /online/choices/{fightId}` with `ChoiceMade`:
    - 403 unless the caller is the taker; 409 once made. A Vassal for a taken land is 400.
    - **Vassal:** a tie with `lock_until = now + vassalLockMinutes`.
    - **Deport and Merge of a player B:**
      - A land account `L` is made: username "Land of <B>" (with " <n>" when taken), B's old hex and A's nation.
      - B's land row becomes L's, holding `takenSave` at version 1.
      - `held_lands(L, A, controller = Merge)`.
      - B gets the free hex by `world.nextSlot`, `chosen_at = now`, `immune_ended = 0`, and a land of `restartSave` at
        B's old version + 1.
      - B's `away_units`, `pending_joins` and Waiting/Approved permissions are deleted. B's deliveries stay.
      - B's clock stays.
      - `basedOn` must equal B's land version (409 otherwise).
    - **Deport and Merge of a land account L:** `held_lands` holder := A, controller := Merge, and `takenSave` replaces
      L's land (basedOn checked). No restart.
  - `POST /online/held/{id}/controller` `{"on": true|false}`: the holder only.
  - `PUT /online/lands/{id}`: like `PUT /online/land`, for the land's holder.
- The loser's land is frozen while its choice waits: a put → 423 "Waiting for <taker> to choose".

- [ ] **Step 1: Write the failing tests** (testApplication, `TestClock`, three players Ana, Bob and Cleo; Bob attacks
  Ana, and the turn upload that ends the fight carries `capitalTakerId = Bob`):
  - `takingACapitalMakesAChoice`: Bob's ties list the choice for Ana with deadline +1440 min; Ana's ties show
    `waitingFor`.
  - `theLosersLandWaitsForTheChoice`: Ana's put → 423 until the choice is made.
  - `vassalMakesATie`: Bob chooses Vassal.
    - Ana's `masterId` is Bob, `lockUntil` is +10 min, and Bob's vassals are [Ana].
    - Ana's land is writable again, and her hex is unchanged.
  - `aLateChoiceIsVassal`: +1 day with no choice → the tie exists; Bob's Deport then → 409.
  - `aChoiceIsMadeOnce`: two Deports → the second gets 409.
  - `deportMovesTheLoser`: Bob deports.
    - A land account appears on Ana's old hex as "Land of Ana", `heldBy` Bob, with `takenSave`.
    - Ana has a new free hex touching another player, `immuneUntil` in the future, her land = `restartSave` at the
      old version + 1, and her calendar unchanged.
  - `mergeStartsWithTheController`: `held` is [HeldLand(L, true)]; Bob switches it off; a non-holder switching gets 403.
  - `onlyTheTakerChooses`: Cleo → 403; a Vassal for a land account → 400.
  - `aDeportForgetsTheOldAwayUnits`: Ana had units away in another fight and a waiting join. Afterwards Ana's land shows
    no away units, and the join is gone.
  - `theHolderWritesTheTakenLand`: Bob puts L's land (version check); Cleo → 403.
  - `aLandAccountCannotLogIn`: login as "Land of Ana" with any password → 401.
  - `aMastersFallFreesTheVassals`: Ana is Bob's vassal; Cleo takes Bob's capital → Ana's `masterId` is 0.
  - `aVassalTakenByAnotherChangesHands`: Ana is Bob's vassal; Cleo takes Ana's capital → Ana's tie is gone, and Cleo
    has the choice.
  - `aTakenLandFallsToItsTaker`: Cleo takes L's capital, which Bob holds; Cleo deports → `heldBy` is Cleo and nobody
    restarts.
  - `brokenVassalSettingsAreRefused` (lock minutes 0, choice minutes 0) in `OnlineAdminTest`.
- [ ] **Step 2: Run** `$S/combined/ut.sh "app.server.online.OnlineVassalsTest"`. Expected: compile failure.
- [ ] **Step 3: Implement.** The store follows `OnlineClockStore`: one `store.transaction` per call.
- [ ] **Step 4: Run** `app.server.online.*`. Expected: all pass.

### Task 3: What a vassal and a master may do (server)

**Files:**
- Modify: `OnlineFightStore.kt` (start and join checks), `OnlineVassalStore.kt` and `OnlineVassalRoutes.kt` (permissions,
  revolt)
- Test: `OnlineVassalsTest`

**Interfaces (produces):**
- `POST /online/permissions` `{"targetId": n}`: a vassal only; one Waiting request per target.
- `POST /online/permissions/{id}/approve` and `.../deny`: the master only.
- `POST /online/revolt`: 409 "You can revolt from <time>" before the lock ends; afterwards it deletes the tie.
- `start`:
  - A vassal needs an Approved permission for that defender, which becomes Used; otherwise 403 "Ask <master> first".
  - A master attacking their own vassal or held land → 403.
- `join`:
  - A vassal joining as Attacker needs an Approved permission for that defender (Used). As Helper → 403 "A vassal does
    not join other fights".
  - The master of the defender may join as Helper without touching it.
  - A master joining as Attacker on their own vassal or held land → 403.

- [ ] **Step 1: Write the failing tests:**
  - `aVassalNeedsPermission`: no permission → 403; request, approve, start → OK; a second start against the same
    target after the fight ends → 403.
  - `aDeniedRequestStaysClosed`.
  - `aVassalDoesNotHelp`.
  - `aMasterDoesNotAttackTheirVassal`.
  - `aMasterHelpsTheirVassalFromAfar`: Ana, Bob's vassal, is attacked by Cleo, and Bob is not her neighbour; Bob joins
    as Helper → OK.
  - `revoltAfterTheLock`: 409 before +10 min; after it OK and the tie is gone; Bob may attack Ana again.
- [ ] **Step 2: Run.** Expected: failures.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `app.server.online.*`. Expected: pass.

### Task 4: The app's side, without screens

**Files:**
- Create: `core/src/com/unciv/logic/online/vassal/OnlineVassalPlay.kt`
- Modify:
  - `OnlineClient.kt`: ties, choose, controller, permissions, revolt; `putLand(…, landId)`.
  - `OnlineLandPlay.kt`: a land ID besides my ID.
  - `OnlineFightPlay.kt`: the ending sends `capitalTakerId`.
- Test: `tests/src/com/unciv/logic/online/vassal/OnlineVassalPlayTest.kt` (testApplication, like `OnlineLandPlayTest`)

**Interfaces (produces):**
- `OnlineLandPlay(client, myId, landId: Long = myId)`:
  - It opens `landId`.
  - It sends through `PUT /online/lands/{id}` when `landId != myId`.
  - It reads deliveries only for my own land; a held land's deliveries come with its opening.
- `class OnlineVassalPlay(client, myId)`:
  - `suspend fun ties(): OnlineResult<Ties>`
  - `suspend fun choose(choice: Choice, what: String, holderNation: String): OnlineResult<Unit>`
    - Vassal posts at once.
    - Deport and Merge read the loser's land, opened without away units.
    - For a player loser, it builds `takenLand(…, landId = "0")`; the server's land account ID is not known yet.
  - `suspend fun runControllers(): Int`: plays one computer turn of each held land with the controller on and sends it.
    It returns how many went out.
- **Ruling made here:** the taken land's civ ID must be the land account's ID, which only the server knows after the
  choice. So the choice is two calls:
  - `POST /online/choices/{id}/reserve` returns the new land account ID L (made and held for the choice, still without
    a land).
  - The app then builds the saves with `landId = L` and posts the choice.
  - Task 2's route takes an optional `landId` in `ChoiceMade` and uses the reserved account.
- A computer turn: `NextTurnAutomation.automateCivMoves(civ)`, then `game.nextTurn()`, with the holder's calendar gate
  on the game.

- [ ] **Step 1: Write the failing tests** (a real server in testApplication, real lands; Bob takes Ana's capital by
  setting the defender's capital owner in a fight copy, as `FightTestKit.takeTown` does, and ending the turn):
  - `theEndingNamesTheCapitalTaker`: Bob's ties list the choice.
  - `deportBuildsBothLands`:
    - Bob chooses Deport.
    - The land account's land has Ana's town under civ L.
    - Ana's land has no town, settlers = 1, her surviving army and her techs.
  - `vassalLeavesTheLandsAlone`: the save bytes are unchanged.
  - `theControllerPlaysATurn`: Merge, then `runControllers()` == 1. The taken land's `turns` went up by 1 and its
    version moved on.
  - `aHeldLandIsPlayedByItsHolder`: `OnlineLandPlay(client, bob, landId = L).open()`, then `upload` → Stored.
- [ ] **Step 2: Run** `$S/combined/ut.sh "logic.online.vassal.*"`. Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `logic.online.*` and `app.server.online.*`. Expected: pass.

### Task 5: Screens

**Files:**
- Create:
  - `core/src/com/unciv/ui/screens/online/vassal/ChoicePopup.kt`
  - `core/src/com/unciv/ui/screens/online/vassal/VassalsPopup.kt`
  - `core/src/com/unciv/ui/screens/online/vassal/VassalTexts.kt` (pure, tested)
- Modify:
  - `OnlineWorldScreen.kt`: a "Vassals" button; a choice to make shows `ChoicePopup`; a waiting loser cannot open their
    land and is told why.
  - `FightChoices.kt`: vassal and master rules, with Ask permission.
  - `OnlineWorldOverlay.kt`: the tie marks.
  - `LandMode.kt`: a held land's ID; after my home land's Next turn, `runControllers()` in the background.
  - The admin page: the two new settings.
- Test: `tests/src/com/unciv/ui/screens/online/vassal/VassalTextsTest.kt` and `FightChoicesTest` additions

**What the screens show:**
- **`ChoicePopup`:** "You took [Ana]'s capital" and the time left. It offers three choices:
  - **Vassal:** "[Ana] keeps her towns and plays them, but attacks only with your permission".
  - **Deport:** "You take her land and play it; she starts again elsewhere with her techs, settlers and army".
  - **Merge:** "The same, but the computer plays the land for you".
- **`VassalsPopup`:** sections are shown only when not empty.
  - *My master:* name, "You can revolt in …" or a Revolt button, and my requests with their state.
  - *Vassals:* each name, with that vassal's waiting requests ("Wants to attack [Cleo]" Approve / Deny).
  - *Taken lands:* name, "Computer plays it" On/Off, and Open (opens it like My land).
- **`FightChoices`:**
  - A vassal sees "Ask to attack" instead of Attack, unless a permission is Approved.
  - A vassal never sees Help or Join elsewhere.
  - A master sees no Attack on their own vassal or held land.
  - A master sees Help on a fight on their vassal's land, even when not touching it.
- **Overlay:**
  - A vassal's hex gets a small chain mark.
  - A held land's label is "Land of Ana · Bob" (the holder's name after the dot).
- **`VassalTexts`:** `choiceText(choice, names)`, `lockText(lockUntil, now)` and `requestText(permission, names)`.

- [ ] **Step 1: Write the failing tests:**
  - `VassalTextsTest`: lock "You can revolt in 7 minutes" / "You can revolt now"; request texts; held label.
  - `FightChoicesTest`:
    - `aVassalAsksFirst`
    - `aVassalWithPermissionAttacks`
    - `aMasterDoesNotAttackTheirVassal`
    - `aMasterHelpsFromAfar`
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `ui.screens.online.*`. Expected: pass.

### Task 6: Desktop check and the full suite
- [ ] Dev server with `--online-admin-key devkey`. Bots or a second window take a capital, so the taker's window shows
  `ChoicePopup`.
- [ ] Check these, with a screenshot each:
  - Vassal: the vassal's window shows My master, the lock and Revolt.
  - Deport: the taken land opens from Vassals → Open, and the loser starts again with settlers.
  - Merge: Next turn in the home land moves the taken land on by one turn.
- [ ] Notes and shots go to `~/Documents/unciv-ui-design/online-v1/vassals-built/`. Restore uniques.md; stop the server
  and the game.
- [ ] Full suite: 0 failures.

## Not in this plan (part 2)
- Tribute, co-fighting, tech transfer, gems and free time items for vassals.
- The armies "with the master" coming home on a revolt (co-fighting).
