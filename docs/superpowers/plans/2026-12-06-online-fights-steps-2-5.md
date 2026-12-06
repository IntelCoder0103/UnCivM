# Online fights, steps 2 to 5: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Players in the online world attack and help their neighbours in shared, turn-based fights played on the
normal world screen, with the server keeping lands, fights, turns and deadlines.

**Architecture:** Approach A of the design. The server stores each player's land and each fight as opaque save
strings plus a little metadata (whose turn, version, deadline, players and roles, units away from home). It runs no game
rules: the app plays turns with the step 1 engine (`com.unciv.logic.online.fight`) and uploads them; the server refuses
the wrong player, a stale version, a second upload for a version, and checks neighbours, immunity and the six-player limit.

**Tech Stack:** Kotlin, libGDX, Ktor 3.5.2 server and client, SQLite (sqlite-jdbc), kotlinx-serialization, JUnit with
`testApplication` and `GdxTestRunner`.

**Spec:** `~/Documents/unciv-ui-design/online-v1/2026-12-02-online-fights-design.md` (steps 2 to 5), with
`2026-12-02-online-world-design.md` (immune period, admin settings) and the step 0 findings
`~/Documents/unciv-ui-design/online-v1/step0-findings.md` (which world-screen controls a fight must hide). Base: online
v1 (commit 617dc7bae) and the fight engine (24892d0bc, 6e370169d), worktree `~/Documents/unciv-online`, branch
`feature/online-mode`.

## Global Constraints
- Offline mode does not change in any way. Engine changes are opt-in flags that default to today's behaviour.
- Vanilla rules, no mods. No APK builds; checked on the desktop (display :77, dev server on port 18080; port 8080 is
  another program's and is left alone).
- Settings defaults: rounds 10, turn time 120 s, defenders wake at 3 hexes, immune period 7 days, immune period ends when
  the player attacks (yes). Running fights keep the values they started with.
- At most six players besides the land's owner; one fight per land; a unit is in one place.
- The vassal choice (Vassal, Deport, Merge) is not built: a taken capital is applied as Vassal (the engine's result
  already leaves the town at half health) and the result message says the choice comes later.
- Never commit `docs/Modders/uniques.md`. Commit only when the owner asks.
- UI: mobile clarity first, no textures behind content, no header bands on dialogs, no outlined text.

## Decisions this plan makes *(calls)*
- **Lands:** the app makes the starter land (`StarterLand.create`) right after choosing a country and uploads it; the
  server keeps it as version 1. Seed = the account ID.
- **Units away from home:** a land save is only rewritten when a fight ends. Units sent to a fight are listed on the
  server as away (`away_units`); every app that opens a land removes the away units first (`OnlineLands.open`). The
  fight's end writes the land (survivors added) and clears that fight's away units in one transaction.
- **Joining during a fight:** a join is stored as a pending join on the server (role, side, unit IDs; the units are
  marked away at once). The app that uploads the next turn applies pending joins with `FightSetup.join` before it ends the
  turn and reports which units stayed home; the server releases those.
- **Switching side and leaving** happen inside a turn (`FightSides.switchSide`, `FightEnd.leave`) and reach the server
  as part of that turn's upload, which carries the players and roles. No separate calls.
- **Settings:** stored in the database; `GET /online/settings`; changed with `POST /online/admin/settings` and the
  header `X-Admin-Key`, enabled by the server option `--online-admin-key` (no key configured = admin calls answer 404).
  The full admin web page stays in the world design's own plan.
- **Player IDs:** the account ID (as text) is the civ ID in lands and fights; `Me` and `Player` gain `id`.
- **Entry side:** the clock position (2 to 12) of the player's hex as seen from the defender's hex.

## Review Focus
1. Two apps upload a turn for the same version at the same moment (the current player at the deadline and a stand-in):
   exactly one is kept, the other is told to reload, no turn is played twice. Test: `firstUploadWinsForAVersion` (Task 3).
2. A player closes the app in the middle of their turn: after the deadline another player's app plays the computer turn
   and the fight goes on; the absent player's later upload for the old version is refused. Tests:
   `lateTurnAcceptedFromAnyoneAfterDeadline` (Task 3), `absentPlayersTurnIsPlayedByAnotherApp` (Task 4).
3. A land changed while its fight was being finished (another fight returned survivors to it first): the ending is
   refused as a whole and retried on the fresh land, so no survivors are lost. Tests: `endingWritesAllLandsOrNone`
   (Task 3), `endingRetriesAfterALandChanged` (Task 4).
4. Units already in a fight are offered again or sent twice: the server refuses them and the app lists only units at
   home. Tests: `unitsInAFightCannotBeSentAgain` (Task 3), `openLandLeavesOutUnitsAway` (Task 1).
5. Attacking a player in their immune period, or a player who is not a neighbour: a clear message, nothing stored.
   Tests: `immuneLandCannotBeAttacked`, `onlyNeighboursCanBeAttacked` (Task 3).

---

### Task 1: Lands on the server, player IDs

**Files:**
- Modify: `server/src/com/unciv/app/server/online/OnlineMessages.kt`, `OnlineStore.kt`, `OnlineRoutes.kt`;
  `core/src/com/unciv/logic/online/OnlineMessages.kt`, `OnlineClient.kt`;
  `core/src/com/unciv/ui/screens/online/ChooseCountryScreen.kt`, `OnlineEntry.kt`
- Create: `core/src/com/unciv/logic/online/OnlineLands.kt`
- Test: `tests/src/com/unciv/app/server/online/OnlineLandsTest.kt`, `tests/src/com/unciv/logic/online/OnlineLandsOpenTest.kt`

**Interfaces:**
- Messages (both copies): `Me(id: Long, username, nation?, x?, y?)`, `Player(id: Long, username, nation, x, y)`,
  `Land(playerId: Long, save: String, version: Int, away: List<Int>)`, `LandUpload(save: String, basedOn: Int)`.
- Store: tables `lands(account_id PRIMARY KEY, save TEXT, version INTEGER)`,
  `away_units(account_id, unit_id, fight_id, PRIMARY KEY(account_id, unit_id))`.
  `fun land(accountId: Long): Land?`; `fun putLand(accountId: Long, save: String, basedOn: Int): Boolean` (true and
  version+1 when `basedOn` matches; a missing land counts as version 0).
- Routes: `GET /online/lands/{id}` → 200 `Land` | 404; `PUT /online/land` (own, logged in) → 200 `Land` | 409
  `Problem("Your land changed, reload it")`. Body cap: lands are bigger than the 4 KB cap; land and fight uploads may
  be up to 1 MB (`maxSaveBodyBytes`).
- Client: `land(id: Long)`, `putLand(save, basedOn)`.
- Core: `object OnlineLands { fun open(land: Land): GameInfo; fun save(game: GameInfo): String }`: `open` removes the
  units whose IDs are in `land.away` from the owner's civ.
- App: after `chooseCountry` succeeds, `StarterLand.create(nation, id.toString(), seed = id)` is uploaded with
  `basedOn = 0`. `OnlineEntry.decide` also does it when the player has a country but no land (an upload that failed).

- [ ] **Step 1: Write the failing tests.** Server: `firstLandUploadCreatesVersion1`, `staleLandUploadRefused` (409),
  `anyoneCanReadALand`, `meAndPlayersCarryTheId`. Core (GdxTestRunner, `FightTestKit.prepare()`):
  `openLandLeavesOutUnitsAway` (a starter land with 3 units, away = [first unit ID] → 2 units),
  `landSurvivesSaveAndOpen`.
- [ ] **Step 2: Run** `./gradlew tests:test --tests "com.unciv.app.server.online.OnlineLandsTest" --tests
  "com.unciv.logic.online.OnlineLandsOpenTest"`. Expected: compile failure.
- [ ] **Step 3: Implement** messages, store, routes, client, `OnlineLands`, then the app upload after choosing.
- [ ] **Step 4: Run** the tests and all `com.unciv.*online*` tests (the `Me`/`Player` change touches v1 tests).
  Expected: PASS.

### Task 2: Settings and immune period

**Files:**
- Modify: server `OnlineStore.kt` (tables `settings(key PRIMARY KEY, value)`; `countries` gains `chosen_at INTEGER`),
  `OnlineRoutes.kt`, `OnlineMessages.kt`, `UncivServer.kt` (option `--online-admin-key`, env `UncivServerOnlineAdminKey`);
  core `OnlineMessages.kt`, `OnlineClient.kt`
- Test: `tests/src/com/unciv/app/server/online/OnlineSettingsTest.kt`

**Interfaces:**
- `@Serializable data class WorldSettings(val rounds: Int = 10, val turnSeconds: Int = 120, val wakeDistance: Int = 3,
  val immuneHours: Int = 168, val immuneEndsOnAttack: Boolean = true)`.
- `GET /online/settings` → `WorldSettings`. `POST /online/admin/settings` with `X-Admin-Key` → 200 `WorldSettings` |
  403 `Problem("Wrong admin key")` | 404 when no key is configured. Values are checked: rounds 1..100, turnSeconds
  10..3600, wakeDistance 1..10, immuneHours 0..10000; otherwise 400.
- Immunity: `Player` and `Me` gain `immuneUntil: Long` (epoch ms; `chosen_at + immuneHours`; 0 once ended by an attack).
  Store: `fun isImmune(accountId: Long, now: Long): Boolean`, `fun endImmunity(accountId: Long)`.
- The routes take a clock: `onlineRoutes(store, world, adminKey: String? = null, clock: () -> Long = System::currentTimeMillis)`.

- [ ] **Step 1: Write the failing tests** `settingsHaveDefaults`, `adminChangesSettings`, `adminNeedsTheKey`,
  `adminOffWithoutAKey`, `badSettingRefused`, `newCountryIsImmuneForTheSetTime` (clock set, `immuneUntil` = chosen +
  168 h).
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run.** Expected: PASS.

### Task 3: Fights on the server

**Files:**
- Create: `server/src/com/unciv/app/server/online/OnlineFightStore.kt`, `OnlineFightRoutes.kt`
- Modify: `OnlineMessages.kt` (both copies), `OnlineRoutes.kt` (mount the fight routes), `OnlineTestKit.kt` (clock)
- Test: `tests/src/com/unciv/app/server/online/OnlineFightsTest.kt`

**Interfaces:**
- Tables: `fights(id INTEGER PRIMARY KEY, defender_id, state TEXT, version, current_player, deadline, round, save TEXT,
  settings TEXT, result TEXT)`, `fight_players(fight_id, account_id, role TEXT, left INTEGER, PRIMARY KEY(fight_id,
  account_id))`, `pending_joins(fight_id, account_id, role, side, unit_ids TEXT)`. A land has at most one fight whose
  state is `Running`.
- Messages:
  - `FightPlayer(id: Long, role: String /* Defender, Attacker, Helper */, left: Boolean = false)`
  - `FightInfo(id: Long, defenderId: Long, state: String /* Running, Ended */, version: Int, currentPlayer: Long,
    deadline: Long, round: Int, players: List<FightPlayer>, settings: WorldSettings, result: String? = null)`
  - `Fight(info: FightInfo, save: String, pendingJoins: List<PendingJoin>)`
  - `PendingJoin(playerId: Long, role: String, side: Int, unitIds: List<Int>)`
  - `StartFight(defenderId: Long, unitIds: List<Int>, side: Int, save: String, currentPlayer: Long, round: Int)`
  - `JoinFight(role: String, side: Int, unitIds: List<Int>)`
  - `TurnUpload(basedOn: Int, save: String, currentPlayer: Long, round: Int, players: List<FightPlayer>,
    appliedJoins: List<AppliedJoin> = emptyList(), ending: FightEnding? = null)`
  - `AppliedJoin(playerId: Long, stayedHome: List<Int>)`
  - `FightEnding(result: String /* short text for the result message */, lands: List<EndingLand>)`
  - `EndingLand(playerId: Long, save: String, basedOn: Int)`
- Routes (logged in):
  - `POST /online/fights` `StartFight` → 200 `FightInfo` | 400 not a neighbour / attacking yourself | 403
    `"[name] is protected until [date]"` (immune) | 409 `"Already under attack: join that fight"` | 409 `"Some of these
    units are already in a fight"`. Marks the units away, ends the attacker's immunity when `immuneEndsOnAttack`, sets
    `deadline = now + turnSeconds` and `version = 1`, stores the settings in force.
  - `POST /online/fights/{id}/join` `JoinFight` → 200 `FightInfo` | 400 not a neighbour of the defender, or the land's
    owner | 409 full (6), already in, units away, fight ended. Stores a pending join and marks its units away.
  - `GET /online/fights/{id}` → `Fight`. `GET /online/fights` → `List<FightInfo>` of fights I am in (running first,
    then the last 10 ended).
  - `POST /online/fights/{id}/turn` `TurnUpload` → 200 `FightInfo` | 409 `"The fight moved on, reload it"` when
    `basedOn` is not the stored version | 403 when the caller is not the current player and the deadline has not passed
    (any player in the fight may upload after it). On success: version + 1, save, current player, round, players and
    roles replaced; applied joins removed and their `stayedHome` units released; a new deadline when the current player
    changes. With `ending`: in the same transaction every `EndingLand` is written with its version check (any mismatch
    → 409 `"A land changed, reload it"` and nothing is written), this fight's away units are cleared, state `Ended`,
    `result` stored.

- [ ] **Step 1: Write the failing tests** (two to four registered players placed by the test world; saves are dummy
  strings, the server never reads them): `startFightOnNeighbour`, `onlyNeighboursCanBeAttacked`,
  `immuneLandCannotBeAttacked` (and attacking ends the attacker's own immunity), `onlyOneFightPerLand`,
  `unitsInAFightCannotBeSentAgain`, `turnFromWrongPlayerRefused`, `staleVersionRefused`,
  `lateTurnAcceptedFromAnyoneAfterDeadline` (clock moved past the deadline), `firstUploadWinsForAVersion`,
  `joinIsPendingUntilApplied` (pending listed in `GET`, gone after an upload with `appliedJoins`, stayed-home units can be
  sent again), `atMostSixBesidesTheOwner`, `endingWritesAllLandsOrNone`, `endingClearsAwayUnits`, `myFightsAreListed`.
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement** the store (synchronized, one transaction per call, as `OnlineStore.chooseCountry`) and routes.
- [ ] **Step 4: Run.** Expected: PASS.

### Task 4: The app's fight calls, without a screen

**Files:**
- Modify: `core/src/com/unciv/logic/online/OnlineClient.kt` (fight calls, settings)
- Create: `core/src/com/unciv/logic/online/fight/OnlineFightPlay.kt`
- Test: `tests/src/com/unciv/logic/online/fight/OnlineFightPlayTest.kt`

**Interfaces:**
- Client: `settings()`, `startFight(StartFight)`, `joinFight(id, JoinFight)`, `fight(id)`, `myFights()`,
  `uploadTurn(id, TurnUpload)`.
- `class OnlineFightPlay(private val client: OnlineClient, private val myId: Long)`:
  - `suspend fun attack(defender: Player, me: Player, unitIds: List<Int>): OnlineResult<FightInfo>`: opens both lands,
    `FightSetup.start` with the settings from the server, `FightSetup.join` as attacker, uploads `StartFight` with the
    entered units (units that could not enter stay home and are not sent).
  - `suspend fun join(info: FightInfo, defender: Player, me: Player, role: FightRole, unitIds: List<Int>)`.
  - `suspend fun open(id: Long): OnlineResult<OpenFight>` where `class OpenFight(val info: FightInfo, val state: FightState,
    val pendingJoins: List<PendingJoin>)`; `FightTurns.beginTurn` is called when it is the caller's turn and the turn
    has not begun (`version` not yet begun is tracked in `FightState`: add `var begunVersion = -1`).
  - `suspend fun endTurn(fight: OpenFight): OnlineResult<FightInfo>`: applies pending joins (opening each joiner's land),
    `FightTurns.endTurn`, uploads; when `state.result` is set it builds the ending: opens every player's land,
    `FightResultApplier.apply`, sends `FightEnding` with the result text. On 409 `"A land changed"` it reloads the lands
    and tries again, up to 3 times.
  - `suspend fun playLateTurn(fight: OpenFight)`: when the deadline has passed, `FightStandIn.markAbsent` for the
    current player, `FightStandIn.playTurn`, then `endTurn`.
  - `fun entrySide(defender: Player, me: Player): Int` (clock position via `HexMath.getClockPositionToHexcoord`).
  - `fun resultText(result: FightResult, names: Map<String, String>): String`: "[winner side] won", units lost per
    player, gold gained, and, when the capital fell, "The capital fell. The choice of vassal, deport or merge comes
    later."
- Players' roles in `TurnUpload.players` come from `FightState` (defender, attackers, helpers, `leftIds`).

- [ ] **Step 1: Write the failing tests** (GdxTestRunner, `FightTestKit.prepare()`, a `testApplication` server with a
  test world, two or three registered clients with starter lands): `attackStartsAFightOnTheServer`,
  `turnsPassBetweenTwoApps` (attacker ends a turn, defender's app opens it on its turn), `joinDuringAFightEntersNextRound`,
  `absentPlayersTurnIsPlayedByAnotherApp` (clock past the deadline), `wholeFightEndsAndLandsAreWritten` (attackers win
  or lose; the attacker's land afterwards holds its survivors and not its lost units), `endingRetriesAfterALandChanged`,
  `entrySideFacesThePlayersHex`.
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement.** The test server needs a clock the test can move: `onlineServer(db, world, clock)`.
- [ ] **Step 4: Run.** Expected: PASS.

### Task 5: The fight on the world screen

**Files:**
- Modify: `core/src/com/unciv/UncivGame.kt` (`loadGame(..., viewAs: String? = null)`: the civ to view as; default as
  today), `core/src/com/unciv/ui/screens/worldscreen/WorldScreen.kt` and the controls listed in the step 0 findings
  (menu Save/Load/New game/Victory status, Undo, Next turn button, tech/policy/diplomacy buttons, Overview, city screen
  on click, Upgrade action, top-bar income), each hidden or blocked when `worldScreen.fight != null`
- Create: `core/src/com/unciv/ui/screens/online/fight/FightMode.kt`, `FightBar.kt`, `FightResultPopup.kt`
- Test: `tests/src/com/unciv/ui/screens/online/fight/FightBarTextTest.kt`

**Interfaces:**
- `class FightMode(val play: OnlineFightPlay, var open: OpenFight, val names: Map<String, String>)`, set as
  `WorldScreen.fight` (null offline). It polls `fight(id)` every 3 s while shown; a newer version reloads the world
  screen with the new save (`loadGame(state.game, skipPlayerReadyScreen = true, viewAs = myId)`). It checks
  `FightEnd.checkAfterOrder` after every order (on each world-screen update) and ends the turn at once when the fight
  has ended. After the deadline on someone else's turn it calls `playLateTurn`.
- `FightBar`: round "Round [n] of [m]", whose turn "[name]'s turn" or "Your turn", time left "m:ss", the players by side,
  buttons End turn, Switch side (not for the land's owner), Leave (not for the land's owner). Leave and Switch side
  ask "Are you sure?" first.
- Pure texts for the test: `object FightBarText { fun round(state): String; fun turn(state, myId, names): String;
  fun timeLeft(deadline: Long, now: Long): String }`.
- The copy's civ names show the usernames (top bar, politics): `FightMode` sets each civ's display name hook *(the
  executor picks the smallest engine change and rules it)*.
- The city-captured popup never shows in a fight (the engine settles captures as Puppet).
- When the fight ends: `FightResultPopup` with the result text; OK returns to the online world screen.

- [ ] **Step 1: Write the failing test** `FightBarTextTest`: `roundText` ("Round 2 of 10"), `yourTurn`,
  `othersTurnShowsTheirName`, `timeLeftShowsMinutesAndSeconds` ("1:05"), `timeLeftNeverNegative` ("0:00").
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement** the texts, then `loadGame(viewAs)`, the fight mode, the bar and the hidden controls.
- [ ] **Step 4: Run** the test (PASS) and the full suite (offline unchanged). Desktop check on display :77 with a fight
  started by a test helper: the bar, End turn, the economy controls gone, waiting view on the other side's turn.
  Screenshots to `~/Documents/unciv-ui-design/online-v1/fights-built/`.

### Task 6: Attack, help, alerts and results in the online world

**Files:**
- Modify: `core/src/com/unciv/ui/screens/online/OnlineWorldScreen.kt` (player popup buttons, fights list, polling),
  `NeighbourPanel.kt`, `OnlineWorldOverlay.kt` (a crossed-swords mark on lands under attack, immune hexes marked)
- Create: `core/src/com/unciv/ui/screens/online/fight/ChooseUnitsPopup.kt`, `FightAlert.kt`, `MyFightsPanel.kt`
- Test: `tests/src/com/unciv/ui/screens/online/fight/FightChoicesTest.kt`

**Interfaces:**
- `object FightChoices { fun actionsFor(target: Player, me: Player, view: OnlineWorldView, fights: List<FightInfo>,
  now: Long): List<FightAction> }`, `enum class FightAction { Attack, JoinAttack, Help }`: Attack a touching neighbour with
  no running fight and no immunity; JoinAttack or Help when the target is under attack and touches me, I am not in that
  fight, and it has room. Nothing for myself, for players who are not neighbours, or while I have no unit at home.
- `ChooseUnitsPopup(screen, land: GameInfo, myId: String, onChosen: (List<Int>) -> Unit)`: my military land units with a
  check box each, all ticked at first; Send is off with none ticked.
- The online world polls `myFights()` every 10 s. A new running fight where I am the defender shows `FightAlert`:
  "[name] is attacking your land!" with Open and Later. A fight that ended since the last poll shows its result once.
  `MyFightsPanel` lists running fights with Open.

- [ ] **Step 1: Write the failing tests** `attackOnlyTouchingNeighbours`, `noAttackOnImmuneOrBusyLand`,
  `joinOrHelpALandUnderAttack`, `noActionsWithoutUnitsAtHome`, `fullFightOffersNothing`.
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** (PASS), then on the desktop: attack from the player popup, choose units, the fight opens; the
  defender in a second window gets the alert. Screenshots.

### Task 7: Several windows on one PC (design step 5)

**Files:**
- Create: `tests/src/com/unciv/logic/online/fight/OnlineBots.kt` (test-only helper: a bot player that registers, chooses
  a country, and plays its fight turns through `OnlineFightPlay`, with the stand-in for its orders)
- Test: `tests/src/com/unciv/logic/online/fight/OnlineSixAttackersTest.kt`

- [ ] **Step 1: Write the test** `sixAttackersAndADefenderFinish`: one defender and six attacker bots on a real
  `testApplication` server finish a fight; every land is written once; no unit is in two places (the union of land
  units and away units per player has no duplicates).
- [ ] **Step 2: Run** (expected PASS if Tasks 1 to 6 are right; a failure is a finding to fix in the owning task).
- [ ] **Step 3: Desktop:** two windows (`--data-dir` per window) as defender and attacker, plus bots from the test
  helper run against the dev server as the other attackers; play a few rounds by hand, let one window time out, close
  and reopen it. Screenshots and notes in `~/Documents/unciv-ui-design/online-v1/fights-built/notes.md`.

### Finish
- Full suite, restore `docs/Modders/uniques.md`, final whole-branch review by a fresh reviewer, one fix pass, report with
  screenshots, rulings and deferred minors. Commit only when the owner asks.
