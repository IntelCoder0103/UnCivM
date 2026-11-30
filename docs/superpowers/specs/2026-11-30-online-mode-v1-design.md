# Online mode, version 1: design (draft, waiting for the owner's approval)

Screens: canvas "Unciv Unit Styles", section "Online mode v1". Items marked *(call)* are the author's and can be changed.

## Intent
The owner wants an online game where each player has a country in one shared, permanent world, improves it over time and
fights others (overall logic like mobile base-building strategy games, with our own content). More requirements will
come, so version 1 is the base: account, country, world map with neighbours. Built one step at a time.

## Goals
1. Main menu: Online and Offline. Offline is today's single player, unchanged (mods and religion included).
2. Register and log in (username, password). The app remembers the login *(call)*.
3. First login: choose a country from the Vanilla list of 25. The choice is permanent *(call)*. **Open:** may several
   players pick the same country? The screens show one player per country, which limits a world to 25 players.
4. **On the world map every player is exactly one hex (owner, 2026-11-30).** The server gives a new player a free land hex
   near others *(call)*, so neighbours exist from the start. A hex belongs to one player at most.
5. World map: pan, zoom, go to my country. Each hex shows its player's colour, flag and name; the player's own has a gold
   outline. Tap a hex to see its player, country, capital and distance in hexes.
   What is *inside* a player's hex (their own land to improve) is a separate view, not part of version 1.
6. The world and its countries are kept when the server restarts.
7. No connection: a clear message and "Try again". Nothing is lost.

## Non-goals for version 1
Growing over time, armies, fights, alliances, chat, email or Google login, password reset, several worlds per player.
The room-based multiplayer is hidden from the menu; its code stays.

## Constraints
- **Trusted players (owner, 2026-11-30):** no cheaters, no cracked apps. The app may do the game calculations and the
  server believes it. The server still decides what two players could clash on (one country, one place) and what time it
  is. Passwords are still stored hashed and sent over HTTPS outside development: that protects players, not the rules.
- Trust is cheap now and expensive to undo, so every message goes through one small set of server calls that could check
  more later.
- No religion and no mods online. The locked-rules plan is dropped: offline stays open, online has its own content.
- Unciv is MPL 2.0; country names, flags and data come from Unciv and need replacing or clearing before a public release.
- No APK builds for now; checked on desktop.

## Approaches
- **A. Thin new online server (recommended, owner to confirm).** Accounts, worlds and countries in a database; map and
  calculations in the app. The trust rule makes it much smaller.
- **B. Unciv's turn engine on the server.** More game for free, but turn-based, and one world is one big save.
- **C. Extend the save-file server.** Two players saving at once overwrite each other, so it cannot hold a shared world.

## How it works (A)
- **World file:** a desktop command uses the existing map generator to make one world, saved as a file. Every land hex
  that is not a mountain can hold a player. The server only stores it, so it needs no game code.
- **Server:** the existing `server` module (Ktor) gains `/online/...` calls: register, log in, world list and state, map
  file, choose country (and receive a hex). Storage is SQLite, one file, no install *(call)*; the calls hide it, so it can move to
  PostgreSQL. Taking a country and a hex is one transaction, so two players can never get the same hex.
- **App:** new screens under `ui/screens/online`. The map reuses the drawing the map editor uses, which needs no running
  game. The app asks for world changes every 30 seconds *(call)*.
- **Look:** built first with the current skin, then the approved kit is applied to these screens as the last step *(call)*.

## Steps, each playable or testable on its own
0. **Test the biggest unknown:** draw a full world (about 87 x 57 hexes) with a player on hundreds of them, from a file, and measure it. Throwaway.
1. World maker command.
2. Server: accounts and log in.
3. Screens: main menu, register, log in, no connection.
4. Server and screen: choose a country.
5. Screen: world map, one hex per player, flags and names, my country.
6. Neighbour panel and live updates.
7. The approved look on these screens.

Later, each with its own design: improving your country over time, fights, alliances and chat.

## Left to the builder
Exact wording, animations, loading states, how the app caches the map.

## Open questions, needed before the next version (not version 1)
How a country grows, what a fight looks like, what is lost when attacked, protection for new players, alliances.
