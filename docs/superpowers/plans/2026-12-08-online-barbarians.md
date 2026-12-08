# Online barbarians: clear your land before world fights — implementation plan

**Goal:** Lands have barbarians as offline, but only the camps placed when the land is made. A player who has destroyed
every camp and every barbarian unit in their home land has a *clear* land: from then on, for good, they can fight on the
world map and can be attacked. Until then nobody can attack them, and they cannot start or join world fights.

**Owner, 2026-12-08:** "make it same as offline, so user should expand all his map and remove all barbarians to fight
on world map"; protection: "Protected until unlocked"; "make it reasonable for users".

**Engine facts:** camps spawn only on land nobody sees, one with a 50% chance per turn while under the cap
(fog land tiles / map size^0.4); on turn 1 a third of the cap. Measured on Small starter lands: 90% of the land is
explored by turn 21–65; every tile, sometimes never (unreachable land). So "no camp at some moment" with normal spawning
is close to unreachable: camps here are placed once.

**Architecture:** Approach A as before. The app counts camps and barbarian units in its home land and reports them with
each home upload; the server keeps the counts and a `cleared` flag that never goes back (except a restart after Deport or
Merge, whose new land has its own camps).

## Calls *(rulings)*
- Camps are placed once when a land is made (starter land and restart land), as the engine's first turn does (a third of
  the cap, at least 1), only on the capital's continent (no camp the player cannot walk to), never within 4 tiles of the
  capital, 7 apart. `GameParameters.barbarianCampsAtStartOnly` stops all later camps. Barbarian units still come out of
  camps and fight as offline.
- Clear = no camp and no barbarian unit left. Reported by the home land's uploads; taken lands report nothing.
- Protection is "not clear yet"; the old timed protection stays as an admin setting with default 0 hours.
- A player not clear yet cannot start a fight, join one (any side), or send support: 403 "Clear your land of barbarians
  first". Attacking them: 403 "[name] is still clearing their land of barbarians".
- Land accounts (taken lands) are clear from the start. Old rows (before this change) are not clear until their next home
  upload reports none left (an old land has no barbarians, so its next upload clears it).
- A fight's copy of a land drops any barbarian camps and units (a defender is clear, so this only guards old saves).

## Tasks
1. Engine and lands: the flag, the placement, the counts (`OnlineBarbarians`), starter and restart lands, fight copies.
2. Server: columns `cleared`, `camps_left`, `barbarian_units`; `LandUpload.campsLeft/barbarianUnits`; `Me.clearing`,
   `Me.campsLeft`, `Me.barbarianUnits`, `Player.clearing`; the fight checks; land accounts clear; restart not clear;
   `immuneHours` default 0.
3. App: the upload counts; world screen: no Attack on a player still clearing, a shield mark, the line "Still clearing
   their land of barbarians: cannot be attacked yet"; for me, "Clear your land of barbarians to fight: [n] camps and [m]
   units left" and no fight actions; a toast in the land when it becomes clear.
4. Desktop check, full suite, final review on a fresh agent, one fix pass.

## Review focus
1. A player who was clear must never become unclear by a later upload (new barbarian units cannot appear without camps,
   but a stale or held-land upload must not reset it).
2. Every way into a world fight is gated: start, join as attacker or helper, support (own send and the master's late send).
3. Old players and land accounts keep working (no one is locked out after the update).
4. Offline games keep normal barbarians (the flag defaults off).
5. Fight tests and fight copies do not get barbarians moving inside fights.
