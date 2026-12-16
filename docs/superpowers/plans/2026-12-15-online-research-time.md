# Online Research in Real Time Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In online lands, research advances by server time (science per turn becomes science per "research turn" of
real minutes, set per era), never falls behind the era's deadline, and has its own accelerator item.

**Architecture:** The server stores settings and the research accelerator (stock, running window) next to the calendar
items and sends them in `MyCalendar`; it runs no game rules. The app counts research: a pure `ResearchPace` (built from
`MyCalendar`, transient on `GameInfo` like `techGate`) turns a time span into science, and a saved clock on `GameInfo`
remembers where counting stopped. End turn stops adding science to research while a pace is installed.

**Tech Stack:** Kotlin, libGDX scene2d (app), Ktor + SQLite (server), JUnit 4 (`GdxTestRunner` for app tests, Ktor
`testApplication` for routes).

**Spec:** `~/Documents/unciv-ui-design/online-v1/2026-12-15-online-research-time-design.md`

## Global Constraints
- Online lands only; offline games, normal multiplayer and fight copies keep today's research by turns.
- Defaults: minutes per research turn 60 for every gate era; research accelerator speed 2, lasts 24 hours; catch-up
  margin 1 day; last era's window 30 days.
- Admin ranges: minutes per research turn 1 to 1440 (each era); research accelerator speed 2 to 10; hours 1 to 168;
  catch-up margin 0 to 7 days (in minutes: 0 to 10080); last era days 1 to 365.
- Time is server time: `MyCalendar.now` plus monotonic elapsed time (`System.nanoTime`), never the phone's wall clock.
- A second research accelerator while one runs extends it (does not stack); not usable while the own land is under
  attack (423 "Not while your land is under attack"); none in stock: 409 "You have no research accelerators".
- The research accelerator multiplies the science-based rate, not the catch-up rate.
- Settings changes apply from the next count on; counted research is never recounted.
- Instant tech gains (gift, Great Scientist, ruins, free techs) unchanged.
- Never commit `docs/Modders/uniques.md`; commit only when the owner asks.

## Review Focus
1. Phone clock moved forward while the app runs: research must not jump (Task 3 test `phoneClockChangeDoesNotCount`).
2. Land opened after a long absence (days): counted once, at the rate saved, overflow carried through several techs,
   gated techs never researched (Task 2 test `aLongAbsenceFinishesSeveralTechsButNoGatedOne`).
3. A land saved by an older app (clock 0): no research credited for the time before this version (Task 2 test
   `aClockOfZeroStartsCountingNow`).
4. Deadline already passed (admin moved an era earlier, or a time machine jumped past it): catch-up must stay finite
   and finish the open techs within an hour, not divide by zero (Task 2 test `aPassedDeadlineFinishesWithinAnHour`).
5. End turn in the land itself adds no science; a fight copy (no pace installed) still researches by turns, but
   `FightResultApplier` brings back only gifted techs (`PlayerFightResult.techs`), so the land is unaffected
   (Task 3 test `endTurnAddsNoScienceInAnOnlineLand`).

---

### Task 1: Server: research settings, the research accelerator and the admin page

**Files:**
- Modify: `server/src/com/unciv/app/server/online/OnlineMessages.kt` (WorldSettings, MyCalendar, Gift, AdminPlayer)
- Modify: `core/src/com/unciv/logic/online/OnlineMessages.kt` (mirror WorldSettings and MyCalendar fields)
- Modify: `server/src/com/unciv/app/server/online/OnlineClockStore.kt`
- Modify: `server/src/com/unciv/app/server/online/OnlineAdminRoutes.kt` (route, validation, give)
- Modify: `server/src/com/unciv/app/server/online/AdminPage.kt`
- Modify: `core/src/com/unciv/logic/online/OnlineClient.kt`
- Test: `tests/src/com/unciv/app/server/online/OnlineCalendarRoutesTest.kt`, `OnlineSettingsTest.kt`, `OnlineAdminTest.kt`

**Interfaces:**
- Produces, both `OnlineMessages.kt`:
  - `WorldSettings`: `researchMinutes: Map<String, Int> = defaultResearchMinutes` (every key of `defaultEraYears` → 60),
    `researchAcceleratorSpeed: Int = 2`, `researchAcceleratorHours: Int = 24`, `catchUpMarginMinutes: Int = 1440`,
    `lastEraDays: Int = 30`.
  - `MyCalendar` (new fields with defaults, after `freeAccelerators`): `researchAccelerators: Int = 0`,
    `researchAcceleratorUntil: Long = 0`, `researchMinutes: Map<String, Int> = emptyMap()`,
    `researchAcceleratorSpeed: Int = 2`, `researchAcceleratorHours: Int = 24`, `catchUpMarginMinutes: Int = 1440`,
    `lastEraDays: Int = 30`.
  - Server `Gift`: `researchAccelerators: Int = 0`; `AdminPlayer`: `researchAccelerators: Int = 0`,
    `researchAcceleratorUntil: Long = 0`.
- Produces: `OnlineClockStore.useResearchAccelerator(accountId: Long, now: Long): FightAnswer<MyCalendar>`; route
  `POST /online/calendar/research-accelerator` (authenticated, same place as `/calendar/accelerator`);
  `OnlineClient.useResearchAccelerator(): OnlineResult<MyCalendar>`.
- Storage: `ALTER TABLE clocks ADD COLUMN research_accelerators INTEGER NOT NULL DEFAULT 0` and
  `research_accelerator_until INTEGER NOT NULL DEFAULT 0`, the same `runCatching` pattern as `gems`; written only by
  gifts and uses, never by `write()`.

- [ ] **Step 1: Write the failing tests**
  - `OnlineCalendarRoutesTest.aResearchAcceleratorRunsForItsHours`: give 1, use it at `now`; answer has
    `researchAccelerators == 0` and `researchAcceleratorUntil == now + 24 * 3_600_000`.
  - `OnlineCalendarRoutesTest.aSecondResearchAcceleratorExtends`: give 2, use at `now`, use again at `now + 1h`;
    until `== now + 48h`.
  - `OnlineCalendarRoutesTest.noResearchAcceleratorIsRefused`: 409, message "You have no research accelerators".
  - `OnlineCalendarRoutesTest.aResearchAcceleratorWaitsWhileUnderAttack`: 423 while the land is in a fight.
  - `OnlineCalendarRoutesTest.theCalendarCarriesTheResearchSettings`: `researchMinutes["Ancient era"] == 60`,
    `catchUpMarginMinutes == 1440`, `lastEraDays == 30`.
  - `OnlineSettingsTest`: refused: a `researchMinutes` value 0 and 1441, `researchAcceleratorSpeed` 1 and 11,
    `researchAcceleratorHours` 0 and 169, `catchUpMarginMinutes` -1 and 10081, `lastEraDays` 0 and 366; accepted:
    `researchMinutes = mapOf("Ancient era" to 240)` reads back.
  - `OnlineAdminTest.theAdminGivesResearchAccelerators`: give 3 to one player; their `AdminPlayer.researchAccelerators == 3`.
- [ ] **Step 2: Run them**
  Run: `utc.sh app.server.online.OnlineCalendarRoutesTest app.server.online.OnlineSettingsTest app.server.online.OnlineAdminTest`
  Expected: compile failure (fields and route missing).
- [ ] **Step 3: Implement** the fields, columns, `useResearchAccelerator` (extend `maxOf(now, until) + hours`, refuse as
  in Global Constraints, no free-item branch), the route, `Gift`/`give` and `AdminPlayer`, validation messages
  ("Minutes per research turn: 1 to 1440", "Research accelerator: 2 to 10 times faster",
  "Research accelerator: 1 to 168 hours", "Catch-up margin: 0 to 10080 minutes", "Last era: 1 to 365 days"), and the
  admin page: a per-era "Minutes per research turn" input row (one number input per era in `eraYears`' order), the
  four numbers in `intFields`, a research-accelerator column and give box beside the existing ones.
- [ ] **Step 4: Run the tests** (same command). Expected: all pass.
- [ ] **Step 5: Commit** only when the owner asks; otherwise leave staged work for the final commit.

### Task 2: The research rule: `ResearchPace`

**Files:**
- Create: `core/src/com/unciv/logic/online/time/ResearchPace.kt`
- Test: `tests/src/com/unciv/logic/online/time/ResearchPaceTest.kt` (`@RunWith(GdxTestRunner::class)`, a `TestGame`
  with the Vanilla ruleset and a `TechGate`)

**Interfaces:**
- Consumes: `MyCalendar` fields from Task 1; `TechGate` (`gateEra`, `isOpen`).
- Produces:
  ```kotlin
  class ResearchPace(val minutesPerTurn: Map<String, Int>, val acceleratorSpeed: Int, val acceleratorUntil: Long,
                     /** epoch ms each gate era opens; Long.MAX_VALUE never */ val opensAt: Map<String, Long>,
                     val marginMillis: Long, val lastEraMillis: Long, val gate: TechGate) {
      /** Counts [civ]'s research from [from] to [to] (server ms) and returns the science added (the fraction left is
       *  kept in GameInfo.researchCarry). A [from] of 0 or later than [to] counts nothing. */
      fun count(civ: Civilization, from: Long, to: Long): Int
      /** Milliseconds until [civ]'s current tech is done at [now]; null when nothing is being researched or science is 0
       *  and no deadline applies */
      fun millisToFinish(civ: Civilization, now: Long): Long?
      companion object { fun of(calendar: MyCalendar): ResearchPace }
  }
  ```
- Rule, in counting order (the part the signature does not determine):
  1. Science-based rate per ms = `science per turn ÷ (minutesPerTurn[gate era of the current tech] (missing: 60) × 60_000)`,
     times `acceleratorSpeed` for the part of the span before `acceleratorUntil`. Science per turn is
     `civ.stats.statsForNextTurn.science`.
  2. Deadline = `opensAt` of the first gate era (in ruleset era order) with `opensAt > from`, or, when every era is
     open, the last era's `opensAt + lastEraMillis`; minus `marginMillis`.
  3. Catch-up rate per ms = remaining science of every unresearched, open tech ÷ `(deadline − from)`; when
     `deadline − from < 3_600_000`, divide by `3_600_000` instead.
  4. Rate = max(science-based, catch-up). Count in pieces: each piece ends at the earliest of `to`, the current tech's
     completion, or `acceleratorUntil`; after each piece call `civ.tech.addScience(whole points)` and recompute.
  5. No current tech: the science-based part goes to overflow (as `addScience` does with none queued); catch-up adds
     nothing without a current tech.

- [ ] **Step 1: Write the failing tests**
  - `anHourIsOneTurnOfScience`: science 10/turn, Ancient pace 60, span 1 h → 10 added.
  - `thePaceFollowsTheTechsEra`: `researchMinutes["Ancient era"] = 120`, span 1 h, science 10 → 5.
  - `theAcceleratorDoublesOnlyItsWindow`: accelerator until `from + 30 min`, span 1 h, science 10 → 15.
  - `catchUpCarriesAWeakLand`: science 0, remaining open science 100, deadline in `margin + 10 h`, span 1 h → 10.
  - `aStrongLandOutrunsTheDeadline`: science rate above catch-up → the science rate is used.
  - `aLongAbsenceFinishesSeveralTechsButNoGatedOne`: 30 days at science 50 with Classical closed → every open Ancient
    tech researched, no Classical tech, and the rest kept as overflow.
  - `aClockOfZeroStartsCountingNow`: `count(civ, 0, now) == 0`.
  - `aPassedDeadlineFinishesWithinAnHour`: deadline before `from`, remaining 600 → 600 counted over 1 h.
  - `millisToFinishUsesTheSameRate`: science 10, remaining 25, pace 60 → `2.5 h` (9_000_000).
- [ ] **Step 2: Run them.** `utc.sh logic.online.time.ResearchPaceTest`. Expected: compile failure.
- [ ] **Step 3: Implement `ResearchPace`.** Keep the fraction in `GameInfo.researchCarry: Double` (added in Task 3; for
  this task add the field to `GameInfo` too, saved, copied in `clone()`).
- [ ] **Step 4: Run them.** Expected: all pass.

### Task 3: The land counts research by time

**Files:**
- Modify: `core/src/com/unciv/logic/GameInfo.kt` (`researchClock: Long = 0`, saved, in `clone()`;
  `@Transient researchPace: ResearchPace? = null`, in `clone()` like `techGate`)
- Modify: `core/src/com/unciv/logic/civilization/managers/TurnManager.kt:327` and `TechManager.endTurn`
- Create: `core/src/com/unciv/logic/online/time/ServerTime.kt`
- Modify: `core/src/com/unciv/logic/online/OnlineLandPlay.kt` (`OpenLand.setCalendar`, `useResearchAccelerator`)
- Modify: `core/src/com/unciv/ui/screens/online/land/LandMode.kt` (`look`, `afterNextTurn`, `useItem`, `calendarChanged`)
- Test: `tests/src/com/unciv/logic/online/time/ResearchClockTest.kt`, `tests/src/com/unciv/logic/online/OnlineLandPlayTest.kt`

**Interfaces:**
- Consumes: `ResearchPace.of`, `count`, `GameInfo.researchCarry` (Task 2); `OnlineClient.useResearchAccelerator` (Task 1).
- Produces:
  - `class ServerTime(serverNow: Long, nanoAtReceipt: Long = System.nanoTime()) { fun now(nanoNow: Long = System.nanoTime()): Long }`.
  - `OpenLand.serverTime: ServerTime?`, set by `setCalendar` together with `game.researchPace = ResearchPace.of(calendar)`.
  - `object ResearchClock { fun countTo(game: GameInfo, now: Long) }`: counts the land player's civ from
    `game.researchClock` to `now` with `game.researchPace`, then sets `researchClock = now`; a clock of 0 is set to
    `now` and counts nothing; does nothing when `researchPace` is null.
  - `OnlineLandPlay.useResearchAccelerator(land: OpenLand): OnlineResult<MyCalendar>`.
- Call points (GL thread, between turns, like deliveries): when the land is opened (after `setCalendar`), at each
  `look`, in `afterNextTurn` on the played `game` before `play.upload`, and before using the research accelerator (count
  to now, then install the new pace).
- `TechManager.endTurn`: when `civInfo.gameInfo.researchPace != null`, record the last-8-turns science and return
  without adding science or overflow.

- [ ] **Step 1: Write the failing tests**
  - `ResearchClockTest.endTurnAddsNoScienceInAnOnlineLand`: pace installed, `tech.endTurn(50)` → current tech progress
    unchanged; without a pace → +50.
  - `ResearchClockTest.countToMovesTheClock`: clock `t0`, `countTo(now = t0 + 1h)` → science added and clock `== now`.
  - `ResearchClockTest.aSecondCountOfTheSameSpanAddsNothing`.
  - `ResearchClockTest.phoneClockChangeDoesNotCount`: `ServerTime(1_000, nanoAtReceipt = 0).now(nanoNow = 60e9)` is
    `61_000` whatever `System.currentTimeMillis()` is.
  - `ResearchClockTest.theClockTravelsWithTheSave`: save and load the land text (`OnlineLands.save`/load) → same
    `researchClock` and `researchCarry`.
  - `OnlineLandPlayTest.settingTheCalendarInstallsThePace`: after `setCalendar`, `game.researchPace != null` and
    `land.serverTime != null`.
- [ ] **Step 2: Run them.** `utc.sh logic.online.time.ResearchClockTest logic.online.OnlineLandPlayTest`.
  Expected: compile failure.
- [ ] **Step 3: Implement** the fields, `ServerTime`, `ResearchClock`, the `endTurn` change and the call points.
- [ ] **Step 4: Run them**, then the online tests: `utc.sh 'logic.online.*' 'app.server.online.*'`. Expected: all pass.

### Task 4: Time left on screen and the research accelerator button

**Files:**
- Create: `core/src/com/unciv/ui/screens/online/land/ResearchTimeText.kt`
- Modify: `core/src/com/unciv/ui/screens/pickerscreens/TechPickerScreen.kt:120,296`
- Modify: `core/src/com/unciv/ui/screens/worldscreen/TechPolicyDiplomacyButtons.kt:148-150`
- Modify: `core/src/com/unciv/ui/screens/online/land/CalendarPopup.kt` (a "Research accelerator" item)
- Test: `tests/src/com/unciv/ui/screens/online/land/ResearchTimeTextTest.kt`

**Interfaces:**
- Consumes: `ResearchPace.millisToFinish`, `GameInfo.researchPace`, `OpenLand.serverTime`, `LandMode.useItem`.
- Produces: `object ResearchTimeText { fun of(millis: Long?): String }`: null → `Fonts.infinity`; under 1 h → "45 min";
  under 1 day → "6 h 40 min" (minutes dropped when 0: "6 h"); otherwise "2 d 3 h" ("2 d" when hours are 0); always at
  least "1 min". `fun forTech(civ: Civilization, techName: String, now: Long): String?`: null offline (no pace), else
  the time for that tech (the current tech's time for the current tech; for a queued or other tech, its remaining
  science at the same rate as if it were current).
- `LandMode.useItem` gains a third kind: replace `machine: Boolean` with `enum class TimeItem { Machine, Accelerator,
  ResearchAccelerator }`; CalendarPopup lists "Research accelerator ×N": "Research runs N times faster for H hours",
  "Running now: ends …" while it runs, using `CalendarText.waitText`.

- [ ] **Step 1: Write the failing tests** `ResearchTimeTextTest`: 0 → "1 min"; 45 min → "45 min"; 6 h 40 min →
  "6 h 40 min"; 6 h → "6 h"; 51 h → "2 d 3 h"; 48 h → "2 d"; null → `Fonts.infinity.toString()`.
- [ ] **Step 2: Run them.** `utc.sh ui.screens.online.land.ResearchTimeTextTest`. Expected: compile failure.
- [ ] **Step 3: Implement** the text, use it where `turnsToTech` is shown (no turn symbol when it is time), and the
  popup item.
- [ ] **Step 4: Run them**, then the full suite (`combined/suite.sh`). Expected: all pass.
- [ ] **Step 5: Check on desktop** (`run.sh start`, `DATA=$S/w1000/desk`, test server 18081): open the land, the top
  bar shows the research time, the tech screen shows times, the calendar popup has the research accelerator; give one
  on the test server's admin page and use it: the time halves. Restore `docs/Modders/uniques.md` after the run.
