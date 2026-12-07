# Online calendar, era gate, time items and admin page: implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Each online player has their own server calendar (4000 BC on the day they choose a country, moving every
server day) that gates research by era. Time machines and accelerators move it on, and an admin web page sets every
number, gives items and resets lands.

**Architecture:** Approach A of the world design. The server keeps each player's clock as plain numbers (a year reached
at a time, the accelerator's end, item stocks) and works out the year by arithmetic. It sends the app the year and when
each era opens. The app puts a `TechGate` on the land's game (a transient on `GameInfo`, copied by `clone()`), and
`TechManager.isUnresearchable` refuses techs whose gate era has not opened. The server never reads a save.

**Tech stack:** Kotlin, libGDX Unciv engine, Ktor 3 server, SQLite (JDBC), kotlinx.serialization, JUnit 4 with
`GdxTestRunner` and Ktor `testApplication`.

**Spec:** `~/Documents/unciv-ui-design/online-v1/2026-12-02-online-world-design.md` (sections Calendar, Era gate, Time
items, Admin page). Land play (`docs/superpowers/plans/2026-12-06-online-land-play.md`) is built; the immune period and
the settings store already exist.

## Global constraints
- Worktree `~/Documents/unciv-combined`, branch `feature/combined`. No commits until the owner asks. Land play is
  uncommitted too; its tree is snapshotted as `ec089b2bd` (scratchpad `land-play-tree.txt`) to cut the review diff.
- Never commit or keep changes to `docs/Modders/uniques.md`; restore it after desktop runs.
- Offline mode must not change: no new `Speeds.json` entry, no saved field added to `GameInfo` (the gate is
  `@Transient`), and the gate is null outside online lands.
- A calendar never goes backwards. An admin change never wipes progress: calendars keep the year reached and move at the
  new rates from then on.
- Default numbers, verbatim from the spec:
  - Calendar rows: 4000 BC→2500 BC 15/day; 2500 BC→500 AD 10; 500→1350 5; 1350→1750 2; 1750→2020 1 (1,040 days).
  - Server day 24 hours. The calendar stops at 2020.
  - Era start years: Ancient −4000, Classical −2500, Medieval 250, Renaissance 1275, Industrial 1710, Modern 1918,
    Atomic 1950, Information 2001, Future 2020.
  - Gate eras of the 16 late Vanilla techs: Modern = Plastics, Electronics, Mass Media. Atomic = Pharmaceuticals,
    Radar, Atomic Theory, Ecology, Computers, Rocketry, Nuclear Fission. Information = Lasers, Globalization, Robotics,
    Satellites, Stealth, Advanced Ballistics. Future = Particle Physics, Nuclear Fusion, Nanotechnology, Future Tech.
  - Time machine 100 years. Accelerator 2 times for 24 hours.
- Time items cannot take the calendar past 2020 and cannot be used while the player's own land is under attack. A
  second accelerator extends the running one; it does not stack.
- The admin page lives on the same Ktor server, at `GET /admin`; its calls are under `/online/admin/` and need the
  existing `X-Admin-Key` header.
- Dev server port 18080; port 8080 belongs to another program.

## Review focus
1. **An admin change while accelerators run or calendars sit mid-row.** Every clock must be rebased with the old
   settings before the new ones are saved. Otherwise years jump backwards or forwards. (Task 2 test
   `aSettingsChangeKeepsTheYearReached`.)
2. **Clock edges.** These include a player who chose a country before clocks existed (dev databases), an accelerator
   that ended in the past, and a time machine that would pass 2020. (Task 1 and 2 tests.)
3. **The gate during Next turn.** Next turn plays on `GameInfo.clone()`. If the clone loses the gate, automated
   explorers that pop ruins mid-turn get gated techs. (Task 4 test `theGateSurvivesTheNextTurnCopy`.)
4. **Everything open is researched and the rest is gated.** The world screen must not demand "Pick a tech" with nothing
   to pick. (Task 4 test `nothingToPickWhenTheRestIsGated`.)
5. **A land reset by the admin while its owner plays it.** The owner's next upload must reopen a fresh starter land,
   not fail. (Task 5 test `aResetLandOpensAsAStarterLand`.)

---

### Task 1: Calendar arithmetic and the settings that drive it (server, pure)

**Files:**
- Create: `server/src/com/unciv/app/server/online/OnlineCalendar.kt`
- Modify: `server/src/com/unciv/app/server/online/OnlineMessages.kt`, `core/src/com/unciv/logic/online/OnlineMessages.kt`
  (same new fields), `server/src/com/unciv/app/server/online/OnlineRoutes.kt` (`problemWith(settings)`)
- Test: `tests/src/com/unciv/app/server/online/OnlineCalendarTest.kt`

**Interfaces (produces):**
- `@Serializable data class CalendarRow(val fromYear: Int, val toYear: Int, val yearsPerDay: Int)`, in both message files.
- `WorldSettings` gains these fields, with defaults from Global constraints:
  - `calendar: List<CalendarRow>`
  - `dayMinutes: Int = 1440`
  - `eraYears: Map<String, Int>`, keyed by the ruleset's era names ("Ancient era" …)
  - `techEras: Map<String, String>`, tech name → era name, the 16 late techs only
  - `machineYears: Int = 100`
  - `acceleratorSpeed: Int = 2`
  - `acceleratorHours: Int = 24`
- `object OnlineCalendar`:
  - `fun advance(year: Double, from: Long, to: Long, acceleratorUntil: Long, settings: WorldSettings): Double`: the
    year at `to`, for a calendar that was at `year` at `from`. Time before `acceleratorUntil` counts
    `acceleratorSpeed` times. The year never passes the last row's `toYear`.
  - `fun whenReaches(target: Int, year: Double, now: Long, acceleratorUntil: Long, settings): Long`: the epoch ms when
    a calendar at `year` now reaches `target`, assuming no further items. `now` if it is there already; `Long.MAX_VALUE`
    past the end.
  - `fun start(settings) = settings.calendar.first().fromYear`, `fun end(settings) = settings.calendar.last().toYear`.
- `problemWith(settings)` also refuses each of these:
  - Rows that are empty, not contiguous (each `fromYear` = the previous `toYear`), or have `fromYear >= toYear`.
  - `yearsPerDay` outside 1..1000.
  - `dayMinutes` outside 1..100_000.
  - An era year outside the calendar.
  - `machineYears` outside 1..2000.
  - `acceleratorSpeed` outside 2..100.
  - `acceleratorHours` outside 1..10_000.

- [ ] **Step 1: Write the failing tests** in `OnlineCalendarTest` (plain JUnit; `day = 86_400_000L`, defaults):
  - `startsAt4000BC`: `advance(-4000.0, 0, 0, 0, s) == -4000.0`.
  - `theOwnersTableReaches2020OnDay1040`:
    - day 100 → −2500.0;
    - day 375 → 250.0;
    - day 1040 → 2020.0;
    - day 2000 → 2020.0.
  - `aDayIsTheAdminsLength`: with `dayMinutes = 10`, 10 minutes → −3985.0.
  - `theAcceleratorRunsTwiceAsFast`: from 0, until = 1 day, to = 1 day → −3970.0; to = 2 days → −3955.0.
  - `anAcceleratorThatEndedEarlierCountsNothing`: from = 5 days, until = 1 day, to = 6 days → year + 15.
  - `whenReachesIsTheInverse`:
    - `whenReaches(-2500, -4000.0, 0, 0, s) == 100 * day`;
    - `whenReaches(250, …) == 375 * day`;
    - past the end → `Long.MAX_VALUE`;
    - a year already reached → `now`.
  - `brokenSettingsAreRefused` (route test in `OnlineAdminTest`, Task 2) covers validation; here only the arithmetic.
- [ ] **Step 2: Run** `$S/combined/ut.sh "app.server.online.OnlineCalendarTest"`. Expected: compile failure (no
  `OnlineCalendar`).
- [ ] **Step 3: Implement** `OnlineCalendar` by walking the rows. Effective days = real days + (speed − 1) × the overlap
  of [from, to] with [from, acceleratorUntil]. `whenReaches` walks the same way backwards to real time: it spends
  accelerated time first, while it lasts. Add the settings fields to both message files and the validation.
- [ ] **Step 4: Run** the same command. Expected: all pass.

### Task 2: Player clocks, time items and admin calls (server)

**Files:**
- Create: `server/src/com/unciv/app/server/online/OnlineClockStore.kt`, `server/src/com/unciv/app/server/online/OnlineAdminRoutes.kt`
- Modify:
  - `OnlineStore.kt`: create the clock row in `chooseCountry`; `saveSettings` rebases first.
  - `OnlineRoutes.kt`: mount the new routes; move `/admin/settings` into the admin routes.
  - Both `OnlineMessages.kt` files: the new messages.
- Test: `tests/src/com/unciv/app/server/online/OnlineCalendarRoutesTest.kt`, `tests/src/com/unciv/app/server/online/OnlineAdminTest.kt`

**Interfaces (produces):**
- Table `clocks (account_id INTEGER PRIMARY KEY, year REAL NOT NULL, at INTEGER NOT NULL, accelerator_until INTEGER
  NOT NULL DEFAULT 0, machines INTEGER NOT NULL DEFAULT 0, accelerators INTEGER NOT NULL DEFAULT 0)`.
  - It is made at country choice with `year = start`, `at = chosen_at`.
  - It is made on first use, from `chosen_at`, for countries chosen before clocks existed.
- Messages (both files):
  - `@Serializable data class EraOpening(val era: String, val year: Int, val opensAt: Long)`
  - `@Serializable data class MyCalendar(val year: Int, val end: Int, val machines: Int, val accelerators: Int, val acceleratorUntil: Long, val eras: List<EraOpening>, val techEras: Map<String, String>, val machineYears: Int, val acceleratorSpeed: Int, val acceleratorHours: Int, val now: Long)`.
    - `year` is the floor of the stored year.
    - `eras` follow the order of `eraYears`.
    - `now` is the server's time, so the app can show "in N days" without trusting its own clock.
  - `@Serializable data class Gift(val playerId: Long? = null, val machines: Int = 0, val accelerators: Int = 0)`
    (null = everyone).
  - `@Serializable data class AdminPlayer(val id: Long, val username: String, val nation: String, val year: Int, val machines: Int, val accelerators: Int, val acceleratorUntil: Long, val immuneUntil: Long, val inFight: Boolean)`
- `class OnlineClockStore(store: OnlineStore)`:
  - `fun calendar(accountId, now): MyCalendar?`
  - `fun useMachine(accountId, now): FightAnswer<MyCalendar>`
  - `fun useAccelerator(accountId, now): FightAnswer<MyCalendar>`
  - `fun give(gift, now): Int` (players given)
  - `fun rebaseAll(old: WorldSettings, now)`
  - `fun adminPlayers(now): List<AdminPlayer>`
  - `fun resetLand(accountId): FightAnswer<Unit>`
- Routes:
  - `GET /online/calendar`: login; 409 before choosing a country.
  - `POST /online/calendar/machine` and `POST /online/calendar/accelerator`: login.
  - Under `X-Admin-Key`:
    - `GET /online/admin/players`
    - `POST /online/admin/settings`: rebases, then saves.
    - `POST /online/admin/give`
    - `POST /online/admin/lands/{id}/reset`
- Refusals: these return the calendar unchanged:
  - 409 "You have no time machines" or "You have no accelerators".
  - 423 "Not while your land is under attack": a running fight with the player as defender.
  - 409 "Your calendar has reached [end]".
- A machine sets year = min(year + machineYears, end). An accelerator rebases to now, then sets
  `accelerator_until = max(now, accelerator_until) + hours`.
- `resetLand`:
  - It refuses with 409 "[name] is in a fight" while the player is in a running fight, in any role, or has a pending
    join.
  - Otherwise it deletes the player's `lands`, `away_units` and `deliveries` rows. Clocks and stocks stay.

- [ ] **Step 1: Write the failing tests.**
  - `OnlineCalendarRoutesTest` uses `testApplication` + `TestClock`, like `OnlineLandPlayTest`:
    - `aNewPlayersCalendarStartsAt4000BC`: year −4000, no items, Classical opensAt = chosen + 100 days.
    - `theCalendarMovesWhileAway`: +100 days → year −2500.
    - `aTimeMachineJumps100Years`: admin gives 2; use → −3900; machines 1.
    - `noItemsNoJump`: 409, year unchanged.
    - `notWhileUnderAttack`: Bob attacks Ana, Ana uses a machine → 423.
    - `neverPast2020`: day 1000 (year 1980), use → 2020; use again → 409.
    - `aSecondAcceleratorExtends`: two uses at t → until = t + 48 h; after 1 day the year is −3970.
    - `aCountryFromBeforeClocksCountsFromItsChoice`: delete the clock row via `store.connection`; the calendar is still
      counted from chosen_at.
  - `OnlineAdminTest`:
    - `adminCallsNeedTheKey`: 403 without the key, for players, give and reset.
    - `aSettingsChangeKeepsTheYearReached`: day 10 (−3850), change the first row to 30/day → still −3850; +1 day →
      −3820.
    - `aSettingsChangeKeepsARunningAccelerator`: the year keeps moving at the new rate × speed.
    - `brokenSettingsAreRefused`: gap between rows, `yearsPerDay` 0, era year 3000 → 400.
    - `giftsGoToOneOrEveryone`.
    - `playersListShowsYearsAndStocks`.
    - `resetDuringAFightIsRefused`.
    - `resetDeletesTheLandAndItsAwayUnits`: `GET /online/lands/{id}` → 404 afterwards; calendar kept.
- [ ] **Step 2: Run** `$S/combined/ut.sh "app.server.online.OnlineCalendarRoutesTest" "app.server.online.OnlineAdminTest"`.
  Expected: compile failure.
- [ ] **Step 3: Implement** the store and routes. Each call is one `store.transaction`. `rebaseAll` writes each clock's
  `advance(...)` year at `now` with the old settings.
- [ ] **Step 4: Run** the Task 2 tests, then `OnlineFightsTest` and `OnlineRoutesTest` (the settings route moved).
  Expected: all pass.

### Task 3: The admin web page

**Files:**
- Create: `server/src/com/unciv/app/server/online/AdminPage.kt` (`internal val adminPageHtml: String`, one HTML document
  with inline CSS and JS, no external links)
- Modify: `OnlineRoutes.kt` or `UncivServer.kt`: `get("/admin") { call.respondText(adminPageHtml, ContentType.Text.Html) }`,
  mounted only when the online world is on.
- Test: `OnlineAdminTest.theAdminPageIsServed`
  - `GET /admin` → 200, `text/html`.
  - The body contains `id="key"`, `/online/admin/settings`, `/online/admin/give` and `/online/admin/players`.

**What the page does:**
- A key field; Load reads the settings and the players.
- A settings form with the fight numbers, immune hours and its on-attack switch, day minutes, machine years, and
  accelerator speed and hours. It also has a calendar rows table (add and remove a row), era years (one input per
  era), and the late techs' gate eras (one input per tech).
- A players table: name, nation, year, stocks, protected until, in fight. Each row has Give (machines and accelerators
  numbers) and Reset land, which asks to confirm.
- A Give-everyone line, and the server's refusals shown as text.

Owner UI rules apply: plain clear layout, no textures behind content, no header bands.

- [ ] **Step 1: Write** `theAdminPageIsServed`. **Step 2: Run**, expect 404. **Step 3: Implement.** **Step 4: Run**,
  expect pass.

### Task 4: The era gate in the engine (core)

**Files:**
- Create: `core/src/com/unciv/logic/online/time/TechGate.kt`
- Modify:
  - `core/src/com/unciv/logic/GameInfo.kt`: `@Transient var techGate: TechGate? = null`, copied in `clone()`.
  - `core/src/com/unciv/logic/civilization/managers/TechManager.kt`: `isUnresearchable` returns true when
    `civInfo.gameInfo.techGate?.isOpen(tech) == false`.
- Test: `tests/src/com/unciv/logic/online/time/TechGateTest.kt` (GdxTestRunner, Vanilla ruleset via `TestGame`)

**Interfaces (produces):**
- `class TechGate(val year: Int, val eraYears: Map<String, Int>, val techEras: Map<String, String>)`:
  - `fun gateEra(tech: Technology): String = techEras[tech.name] ?: tech.era()`
  - `fun opensIn(tech): Int?`: the era's year, or null for an era with no year (open).
  - `fun isOpen(tech): Boolean`
  - `companion fun of(calendar: MyCalendar)`
  - `fun playerGateEra(civ): String?`: the latest gate era among the techs the civ has. The vassals work uses it; it
    gets a test now because it is spec text.

- [ ] **Step 1: Write the failing tests:**
  - `lateTechsUseTheirGateEra`: at 1918, Plastics is open and Radar (Vanilla "Modern era") is not; at 1950 Radar is
    open.
  - `aGatedTechCannotBeResearched`: a `TestGame` civ with Plastics' prerequisites, gate at 1917:
    `canBeResearched("Plastics") == false`; gate 1918 → true; gate null → true.
  - `theGateSurvivesTheNextTurnCopy`: `game.clone().techGate === game.techGate`.
  - `nothingToPickWhenTheRestIsGated`: a civ with every Ancient tech, a city, no current research, gate −4000 →
    `shouldOpenTechPicker() == false`.
  - `defaultGateErasAreRealVanillaNames`: every key of `WorldSettings().techEras` is a Vanilla tech, and every value and
    every `eraYears` key is a Vanilla era.
  - `noTechOpensBeforeATechItNeeds`: with the defaults, for every Vanilla tech, the gate year ≥ each prerequisite's
    gate year.
  - `playerGateEraIsTheLatest`.
- [ ] **Step 2: Run** `$S/combined/ut.sh "logic.online.time.TechGateTest"`. Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** it, then `logic.civilization.*` and `logic.GameInfo*`. Expected: pass.

### Task 5: The calendar in the app

**Files:**
- Modify:
  - `core/src/com/unciv/logic/online/OnlineClient.kt`: `myCalendar()`, `useMachine()`, `useAccelerator()`.
  - `core/src/com/unciv/logic/online/OnlineLandPlay.kt`:
    - `OpenLand` holds `@Volatile var calendar: MyCalendar`.
    - `open()` reads the calendar and sets `game.techGate`.
    - `open()` makes a starter land when the server has none (404, after an admin reset) through
      `OnlineLands.ensureMyLand(client, me)`.
  - `core/src/com/unciv/ui/screens/online/land/LandMode.kt`: each look refreshes the calendar; a changed year updates
    `screen.gameInfo.techGate` and the top bar.
  - `core/src/com/unciv/ui/screens/worldscreen/topbar/WorldScreenTopBarStats.kt`:
    - In a land, the year text is the calendar year.
    - Clicking the turn and year label opens the calendar popup instead of the victory screen.
  - `core/src/com/unciv/ui/screens/pickerscreens/TechPickerScreen.kt`: a gated tech's button says
    "Opens [year] · [in N days]" and is disabled.
- Create: `core/src/com/unciv/ui/screens/online/land/CalendarPopup.kt`
- Test: `tests/src/com/unciv/logic/online/OnlineCalendarPlayTest.kt` (testApplication, like `OnlineLandPlayTest`),
  `tests/src/com/unciv/ui/screens/online/land/CalendarTextTest.kt`

**What the calendar popup shows:**
- The year.
- The next gate era: "[Industrial era] opens in [1710 AD] · in [188 days]", or "Every era is open".
- "Time machine ×N: jump [100] years at once" with a Use button, disabled at 0.
- "Accelerator ×N: the calendar runs [2] times faster for [24] hours" with Use. A running accelerator shows
  "Running until …".
- The rules line from the spec's calls: not while your land is under attack, never past 2020, a second accelerator makes
  the first last longer.
- "Get more: gifts from the admin".

Use calls the server. An answer updates the land's calendar, gate and top bar; a refusal is shown as its message.

**Interfaces (produces):**
- `object CalendarText`:
  - `fun waitText(fromMs: Long, toMs: Long): String`: "in 188 days", "in 5 hours", "in 12 minutes", "now".
  - `fun nextEra(calendar): EraOpening?`: the first era with `year > calendar.year`.

- [ ] **Step 1: Write the failing tests:**
  - `OnlineCalendarPlayTest.anOpenedLandCarriesTheGate`: open → `game.techGate.year == -4000`; Bronze Working can be
    researched, Philosophy cannot.
  - `OnlineCalendarPlayTest.aResetLandOpensAsAStarterLand`:
    - the land is open;
    - the admin resets it;
    - an upload → MovedOn;
    - `open()` → Ok, with a fresh starter land at version 1.
  - `OnlineCalendarPlayTest.usingAMachineMovesTheGate`.
  - `CalendarTextTest.waitTexts`: 188 days, 5 hours, 12 minutes, now.
  - `CalendarTextTest.nextEraSkipsOpenOnes`.
- [ ] **Step 2: Run** `$S/combined/ut.sh "logic.online.OnlineCalendarPlayTest" "ui.screens.online.land.CalendarTextTest"`.
  Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** them, then `logic.online.*` and `ui.screens.online.*`. Expected: pass.

### Task 6: Desktop check and the full suite
- [ ] Start the dev server (`$S/combined/server.sh start`). Through the admin calls, set `dayMinutes = 1`, so a
  calendar row moves on in minutes.
- [ ] Open Bob's land and check each of these, with a screenshot:
  - the top bar shows the calendar year;
  - the tech picker shows a gated tech as "Opens …";
  - the year label opens the calendar popup;
  - after an admin gift, Use machine moves the year and opens Classical techs.
- [ ] Load `http://localhost:18080/admin` in a headless browser if one is installed (otherwise curl plus a reading of
  the HTML). Change a setting, give an item and reset a land from the page.
- [ ] Notes and shots go to `~/Documents/unciv-ui-design/online-v1/calendar-built/`. Restore `docs/Modders/uniques.md`,
  then stop the server and the game.
- [ ] Run the full suite (`$S/combined/suite.sh`). Expected: 0 failures.

## Not in this plan
- Vassal settings on the admin page, gems and gifts of gems (vassals plan).
- A taken land's gate following its holder's calendar (vassals plan).
- Limits on land turns by real time (open in the spec).
- Shop, currency and missions.
