# Online mode version 1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Online in the main menu: register or log in, choose a country once, and see the shared world map where every
player is one hex, with their neighbours marked.

**Architecture:** A thin online part of the existing Ktor `server` module keeps accounts, sessions and the players' hexes
in one SQLite file and serves a world file made once by a desktop command. The server has no game code. The app (core)
talks to it through one client class, and draws the world with the map editor's map holder plus an overlay of flags and
names.

**Tech Stack:** Kotlin, Ktor 3.5.2 (server and client, already in the build), kotlinx-serialization (already in the
build), SQLite through `org.xerial:sqlite-jdbc` (new), PBKDF2 from the JDK for passwords, libGDX scene2d for screens,
`io.ktor:ktor-server-test-host` (new, tests only).

**Spec:** `docs/superpowers/specs/2026-11-30-online-mode-v1-design.md` (steps 0 to 6; step 7, the approved look, is a later
plan). Companions: `~/Documents/unciv-ui-design/online-v1/2026-12-02-online-world-design.md` and
`2026-12-02-online-fights-design.md`, which build on this and are not part of this plan.

## Global Constraints
- Offline stays today's single player. The room-based multiplayer is hidden from the menu; its code stays.
- Trusted players: the server believes the app. It still decides what two players could clash on (one hex, one username)
  and what time it is.
- Passwords are stored hashed (PBKDF2WithHmacSHA256, 16-byte random salt, 120 000 rounds *(call)*), never logged.
  HTTPS is for outside development and not part of this plan.
- Every message goes through one small set of server calls under `/online/`.
- No religion and no mods online: the world and its countries use Vanilla. The 25 Vanilla major nations are the country
  list. Several players may pick the same country; the choice is permanent.
- One shared world. Every player is exactly one hex; a hex belongs to one player at most; touching hexes are neighbours.
  A new player always gets a free land hex touching at least one other player; the world fills outwards from its middle.
- The world and its countries are kept when the server restarts.
- No connection: a clear message and "Try again". Nothing is lost.
- The Attack button stays hidden until fights work.
- No APK builds; everything is checked on the desktop.
- Commit only when the owner asks. Never commit `docs/Modders/uniques.md`.

## Decisions this plan makes *(calls, all changeable)*
- Usernames: 3 to 20 characters, letters, digits and `_`; unique ignoring case. Passwords: at least 6 characters.
- A login is a random token (32 bytes, hex) kept in a `sessions` table with no expiry; the app stores the server address,
  username and token in `GameSettings.online`.
- Default server address `http://localhost:8080`.
- World: rectangular Vanilla map, `MapSize.Large`, pangaea, no wrap, made from a seed. Slots are the land hexes that are
  not mountains or other impassable tiles, on the largest landmass only, so the occupied area can always grow without
  gaps.
- Hex order for a new player: the free slot touching an occupied one with the smallest distance to the map's middle
  (0, 0); ties go to the smaller x, then the smaller y. The first player takes the slot nearest the middle.
- "Capital" in the hex panel is the nation's first city name.
- The app asks for the players list every 30 seconds while the world screen is open.
- Online routes run only when the server is started with `--online-world` (and `--online-db`, default `online.db`).

## Review Focus
1. Two players choosing a country at the same moment must get different hexes; one of them must not get an error.
   Test: `countryChoiceIsSafeWhenTwoChooseAtOnce` (Task 3).
2. "Bob" and "bob" are the same username. Test: `usernameIsUniqueIgnoringCase` (Task 2).
3. Restarting the server keeps accounts, logins and hexes. Test: `everythingSurvivesARestart` (Task 3).
4. A stored login the server no longer knows (database replaced) sends the player back to the login screen, not into an
   error loop. Test: `unknownTokenMeansLoggedOut` (Task 4), and the entry rule in Task 5.
5. A full world gives a clear message and does not take a hex twice. Test: `fullWorldRefusesKindly` (Task 3).

---

### Task 0: Throwaway check: a full world with hundreds of players on screen

The spec's step 0. Nothing from it is kept except the findings.

**Files:** temporary only (a scratch launcher under `desktop/src/.../OnlineSpike.kt`, deleted afterwards).
Findings: `~/Documents/unciv-ui-design/online-v1/v1-step0-findings.md` with screenshots in `v1-step0/`.

- [ ] **Step 1:** Generate a Vanilla rectangular map of about 87 x 57 hexes, show it with `EditorMapHolder`, and add one
  overlay actor (nation portrait 30 px plus a name label) for 400 random land hexes. The overlay is a separate `Group`
  added on top of the map holder's `TileGroupMap`, each child placed at its tile group's `x, y` (the map regroups tile
  layers, so actors added to a tile group may not draw).
- [ ] **Step 2:** On display :77 (software rendering), record frames per second while panning and fully zoomed out, the
  time to show the screen, and memory used. Take screenshots zoomed in and out.
- [ ] **Step 3:** Write the findings: go or no-go, numbers, what the overlay approach needs. Delete the scratch launcher.
  If drawing 400 overlays is too slow, rule in the ledger: hide names below a zoom level (keep flags).

### Task 1: World maker

**Files:**
- Create: `core/src/com/unciv/logic/online/world/OnlineWorldFile.kt`, `core/src/com/unciv/logic/online/world/OnlineWorldMaker.kt`
- Create: `desktop/src/com/unciv/app/desktop/OnlineWorldMakerCommand.kt`; Modify: `desktop/build.gradle.kts` (task `makeOnlineWorld`)
- Test: `tests/src/com/unciv/logic/online/world/OnlineWorldMakerTest.kt`

**Interfaces:**
- Produces: `@Serializable class OnlineWorldFile(val map: String, val slots: List<Slot>, val nations: List<String>)`,
  `@Serializable class Slot(val x: Int, val y: Int)`; `map` is `MapSaver.mapToSavedString`.
  `object OnlineWorldMaker { fun make(seed: Long): OnlineWorldFile; fun toJson(world: OnlineWorldFile): String; fun fromJson(text: String): OnlineWorldFile }`.
- Command: `./gradlew desktop:makeOnlineWorld --args="<seed> <output file>"`, set up headless as `ConsoleLauncher` does.

- [ ] **Step 1: Write the failing tests** `slotsAreLandOnOneLandmass` (every slot's tile is land, passable, same continent),
  `slotsAreConnected` (a walk over slot-to-slot neighbours from any slot reaches all of them), `nationsAreTheVanillaMajors`
  (25 names, no city-states, no Barbarians or Spectator), `sameSeedSameWorld`, `survivesJson` (`fromJson(toJson(w))` gives
  the same map string, slots and nations).
- [ ] **Step 2: Run** `./gradlew tests:test --tests "com.unciv.logic.online.world.*"`. Expected: compile failure.
- [ ] **Step 3: Implement** `OnlineWorldMaker`, then the command and Gradle task.
- [ ] **Step 4: Run** the tests. Expected: PASS. Run the command once; expected a file of a few MB at most.
- [ ] **Step 5: Commit** (when the owner asks).

### Task 2: Server accounts

**Files:**
- Modify: `build.gradle.kts` (server: `org.xerial:sqlite-jdbc`; tests: `project(":server")` and `ktor-server-test-host`), `gradle/libs.versions.toml`
- Create: `server/src/com/unciv/app/server/online/PasswordHash.kt`, `OnlineStore.kt`, `OnlineRoutes.kt`, `OnlineMessages.kt`
- Modify: `server/src/com/unciv/app/server/UncivServer.kt` (options `--online-world`, `--online-db`; `onlineRoutes(...)` inside `routing`)
- Test: `tests/src/com/unciv/app/server/online/OnlineAccountsTest.kt`

**Interfaces:**
- `object PasswordHash { fun hash(password: String): String; fun matches(password: String, stored: String): Boolean }`
  (stored as `pbkdf2$<rounds>$<salt hex>$<hash hex>`).
- `class OnlineStore(dbFile: File)`: `register(username, password): String?` (token, null if taken),
  `login(username, password): String?`, `accountOf(token): Account?`; `class Account(val id: Long, val username: String)`.
  Tables `accounts(id, username COLLATE NOCASE UNIQUE, password)`, `sessions(token PRIMARY KEY, account_id)`.
- Messages (kotlinx `@Serializable`, same field names in Task 4's client): `Credentials(username, password)`,
  `Login(token)`, `Me(username, nation: String?, x: Int?, y: Int?)`, `Problem(message)`.
- Routes: `POST /online/register` → 200 `Login` | 400 `Problem` (bad name or password) | 409 `Problem("That name is taken")`;
  `POST /online/login` → 200 `Login` | 401 `Problem("Wrong name or password")`; `GET /online/me` with
  `Authorization: Bearer <token>` → 200 `Me` | 401.
- `fun Route.onlineRoutes(store: OnlineStore)`; Task 3 changes it to `onlineRoutes(store: OnlineStore, world: OnlineWorld)`.

- [ ] **Step 1: Write the failing tests** with `testApplication`: `registerThenLogin`, `wrongPasswordRefused`,
  `usernameIsUniqueIgnoringCase` ("Bob" then "bob" → 409), `badNamesRefused` ("ab", "a b", 21 characters, password
  "12345" → 400), `meNeedsAToken` (no or unknown token → 401), `passwordIsNotStoredInClear` (the database file's bytes do
  not contain the password).
- [ ] **Step 2: Run** `./gradlew tests:test --tests "com.unciv.app.server.online.*"`. Expected: compile failure.
- [ ] **Step 3: Implement.** JDBC with prepared statements; one connection, calls `synchronized` on the store.
- [ ] **Step 4: Run.** Expected: PASS. Also run the server's existing tests if any, and `./gradlew server:run --args="--help"`
  lists the two new options.

### Task 3: Server world and country choice

**Files:**
- Create: `server/src/com/unciv/app/server/online/OnlineWorld.kt` (reads the world file, slot order, neighbours)
- Modify: `OnlineStore.kt` (table `countries(account_id PRIMARY KEY, nation, x, y, UNIQUE(x, y))`), `OnlineRoutes.kt`, `OnlineMessages.kt`
- Test: `tests/src/com/unciv/app/server/online/OnlineWorldTest.kt`

**Interfaces:**
- The server reads the world file as plain JSON with its own `@Serializable` copy of `OnlineWorldFile` and `Slot` (no
  core dependency). `class OnlineWorld(file: File)`: `val mapText: String`, `val nations: List<String>`,
  `fun nextSlot(taken: Set<Slot>): Slot?` (the rule in "Decisions"), `fun neighbours(slot: Slot): List<Slot>` (offsets
  ±1,0 / 0,±1 / 1,1 / −1,−1), `fun distance(a: Slot, b: Slot): Int` (as `HexMath.getDistance`).
- Messages: `CountryChoice(nation)`, `Player(username, nation, x, y)`, `Players(players: List<Player>)`.
- Routes: `GET /online/world/map` → the world file's `map` text; `GET /online/world/players` → `Players`;
  `GET /online/world/nations` → list of names; `POST /online/country` (token) → 200 `Me` | 400 unknown nation |
  409 `Problem("You already have a country")` | 503 `Problem("The world is full")`.

- [ ] **Step 1: Write the failing tests:** `firstPlayerGetsTheMiddle`, `nextPlayerTouchesAnother` (10 players, each new hex
  is a neighbour of an earlier one), `neighboursMatchTheGame` (for every slot, the server's neighbours equal the core
  `Tile.neighbors` that are slots: this pins the copied hex maths), `choiceIsPermanent` (second choice → 409),
  `unknownNationRefused`, `samePlayersSeeEachOther` (players list has both, with nation and hex),
  `countryChoiceIsSafeWhenTwoChooseAtOnce` (20 threads choosing at once: 20 different hexes, all 200),
  `fullWorldRefusesKindly` (a world file with 3 slots: the 4th player gets 503, hexes unchanged),
  `everythingSurvivesARestart` (a new store and world on the same files: login works, token works, hexes unchanged).
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement.** Hex choice and insert in one `synchronized` block and one transaction; the UNIQUE constraint
  is the last guard.
- [ ] **Step 4: Run** the online server tests. Expected: PASS. Then start the server on a world from Task 1 and check
  `curl localhost:8080/online/world/nations` lists 25 names.

### Task 4: App client and stored login

**Files:**
- Create: `core/src/com/unciv/logic/online/OnlineClient.kt`, `core/src/com/unciv/logic/online/OnlineMessages.kt`
- Modify: `core/src/com/unciv/models/metadata/GameSettings.kt` (`var online = OnlineSettings()`; `class OnlineSettings(var serverUrl: String = "http://localhost:8080", var username: String = "", var token: String = "")`)
- Test: `tests/src/com/unciv/logic/online/OnlineClientTest.kt`

**Interfaces:**
- `sealed class OnlineResult<out T> { class Ok<T>(val value: T); class Refused(val status: Int, val message: String); class NoConnection(val reason: String) }`
- `class OnlineClient(val serverUrl: String, var token: String = "", private val http: HttpClient = defaultHttp())` with
  suspend functions `register(username, password): OnlineResult<Login>`, `login(...)`, `me(): OnlineResult<Me>`,
  `nations(): OnlineResult<List<String>>`, `chooseCountry(nation): OnlineResult<Me>`, `players(): OnlineResult<Players>`,
  `worldMap(): OnlineResult<String>`. Timeout 10 s *(call)*; any I/O failure → `NoConnection`.
- Messages: copies of Task 2 and 3 messages with the same field names.

- [ ] **Step 1: Write the failing tests** against `testApplication` (its client passed as `http`): `registerLoginAndMe`,
  `chooseCountryAndSeePlayers`, `worldMapParsesAsATileMap` (`MapSaver.mapFromSavedString(worldMap)` works),
  `refusalCarriesTheServerMessage` (409 → `Refused(409, "That name is taken")`), `unknownTokenMeansLoggedOut`
  (`me()` with a made-up token → `Refused(401, …)`), `downServerIsNoConnection` (client on `http://localhost:1` →
  `NoConnection`), `settingsKeepTheLogin` (save and load `GameSettings` keeps `online`).
- [ ] **Step 2: Run** `./gradlew tests:test --tests "com.unciv.logic.online.OnlineClientTest"`. Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run.** Expected: PASS.

### Task 5: Main menu, log in, register, no connection

**Files:**
- Create: `core/src/com/unciv/ui/screens/online/OnlineEntry.kt`, `OnlineLoginScreen.kt`, `NoConnectionPopup.kt`
- Modify: `core/src/com/unciv/ui/screens/mainmenuscreen/MainMenuScreen.kt` (the "Multiplayer" button becomes "Online",
  same icon and key; it calls `OnlineEntry.open(game)`)
- Test: `tests/src/com/unciv/ui/screens/online/OnlineEntryTest.kt`

**Interfaces:**
- `object OnlineEntry { suspend fun decide(client: OnlineClient): Destination; fun open(game: UncivGame) }`,
  `enum class Destination { Login, ChooseCountry, World, NoConnection }`: no token → Login; `me()` Ok with no nation →
  ChooseCountry; Ok with nation → World; Refused 401 → clear the stored token, Login; NoConnection → NoConnection.
- `OnlineLoginScreen`: username and password fields, "Log in" and "Register" buttons, the server's message shown under
  the fields, the server address editable under "Server" *(call)*. On success it stores username and token and calls
  `OnlineEntry.open`.
- `NoConnectionPopup(screen, retry: () -> Unit)`: "Cannot reach the online server." with "Try again" and "Back". The
  login screen keeps what was typed.

- [ ] **Step 1: Write the failing tests** for `decide` with `testApplication`: `noTokenGoesToLogin`,
  `noCountryGoesToChoose`, `countryGoesToWorld`, `unknownTokenGoesToLoginAndForgetsIt`, `downServerGoesToNoConnection`.
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement** the entry, then the screens and the menu change.
- [ ] **Step 4: Run** the tests (PASS), then check on the desktop (display :77, server on a Task 1 world): register,
  wrong password message, log in, restart the app and land past the login, server stopped → popup, Try again after
  starting it. Screenshots to `~/Documents/unciv-ui-design/online-v1/v1-built/`.

### Task 6: Choose a country

**Files:**
- Create: `core/src/com/unciv/ui/screens/online/ChooseCountryScreen.kt`

**Interfaces:**
- Consumes `nations()` and `chooseCountry()`. Shows the 25 nations as portrait, name and leader, using the Vanilla
  ruleset's nation data. Choosing asks "This choice is permanent. Choose [nation]?" then calls the server; on Ok it opens
  the world; on 503 it shows "The world is full"; on NoConnection the popup.

- [ ] **Step 1:** No new logic beyond Task 4 and 5 (covered by `chooseCountryAndSeePlayers`, `noCountryGoesToChoose`).
- [ ] **Step 2:** Build the screen.
- [ ] **Step 3:** Check on the desktop with two accounts choosing the same country; screenshots.

### Task 7: World map screen

**Files:**
- Create: `core/src/com/unciv/ui/screens/online/OnlineWorldScreen.kt`, `OnlineWorldOverlay.kt`, `core/src/com/unciv/logic/online/OnlineWorldView.kt`
- Test: `tests/src/com/unciv/logic/online/OnlineWorldViewTest.kt`

**Interfaces:**
- `class OnlineWorldView(map: TileMap, players: List<Player>, me: String)`: `fun playerAt(position: HexCoord): Player?`,
  `fun myPosition(): HexCoord`, `fun neighbours(): List<Player>` (players on tiles next to mine), `fun distanceTo(player: Player): Int`.
- Screen: the map from `worldMap()` in `EditorMapHolder` (no editing), overlay as Task 0 found: per player hex the
  nation portrait and username; own hex a gold outline, neighbours a red outline (outline colours from the current skin's
  gold and red *(call)*). Buttons "My country" (centres on my hex) and "Back". Tapping a player's hex opens a panel:
  username, country, capital, distance in hexes. No Attack button.

- [ ] **Step 1: Write the failing tests** `findsPlayerByHex`, `neighboursAreTheTouchingPlayers` (a player two hexes away is
  not one), `distanceInHexes`.
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement** the view, then the screen.
- [ ] **Step 4: Run** (PASS), then check on the desktop with 3 accounts: own outline, neighbour outline, panel, My country.
  Screenshots.

### Task 8: Neighbour panel and live updates

**Files:**
- Modify: `OnlineWorldScreen.kt`; Create: `core/src/com/unciv/ui/screens/online/NeighbourPanel.kt`

**Interfaces:**
- A side panel lists my neighbours (up to 6): portrait, username, country, and "Go to" (centres the map on them).
- Every 30 seconds while the screen is shown, `players()` refreshes the overlay, the outlines and the panel; a
  NoConnection on refresh shows a small "Offline, retrying" note instead of a popup *(call)* and tries again next time.

- [ ] **Step 1:** Logic is `OnlineWorldView.neighbours` (Task 7). Add test `newPlayerNextToMeBecomesANeighbour`
  (a view rebuilt with one more player lists them).
- [ ] **Step 2:** Build the panel and the timer (`Concurrency.run`, cancelled when the screen is disposed).
- [ ] **Step 3:** Check on the desktop: register a fourth player while the first watches; within 30 s the new hex and
  neighbour appear. Stop the server: the note shows, the map stays. Screenshots.

### Finish
- [ ] Full suite `source ~/Android/unciv-env.sh; ./gradlew --console=plain tests:test`: 0 failures.
- [ ] `git status` shows nothing unexpected; `docs/Modders/uniques.md` restored if the desktop run changed it.
- [ ] Report to the owner with screenshots; commit when asked.
