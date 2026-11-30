# Offline mode and global settings: Vanilla only, no religion (approved and built 2026-11-30)

## Intent
Requested by the owner on 2026-11-30: remove religion and god-related content from offline mode and the settings, and
pin Vanilla as the default rules. Replace rather than delete, so balance stays the same. Keep names that are not critical.

## Approaches
- **A. Replace (chosen by the owner).** Same effects, neutral names, icons and text.
- B. Delete. Leaves holes: Opera House needs Temple, policies lose a branch, the tech tree needs rewiring.
- C. Hide only the religion system. Every name stays.

## Names replaced (effects unchanged)
| Old | New | Icon and translations |
|---|---|---|
| Theology (technology) | Drama and Poetry | exist, 35 languages |
| Temple | Amphitheater | exist, 33 languages |
| Monastery | Guildhall | reuse a neutral icon; new text |
| Mud Pyramid Mosque (Songhai) | Mudbrick Hall | reuse; new |
| Temple of Artemis | Petra | exist, 33 languages |
| Statue of Zeus | Terracotta Army | exist, 33 languages |
| Sistine Chapel | Alhambra | exist, 31 languages |
| Cristo Redentor | CN Tower | exist, 31 languages |
| Piety (policy branch) | Heritage | reuse; new |
| Organized Religion | Public Festivals | reuse; new |
| Mandate Of Heaven | Royal Mandate | reuse; new |
| Theocracy | Public Works | reuse; new |
| Reformation | Renewal | reuse; new |
| Free Religion | Cultural Freedom | reuse; new |
| Secularism | Academia | reuse; new |
| title "the Pious" | "the Wise" | new text |
| Deity (difficulty) | Legendary | new text |

## Removed (nothing uses them in Vanilla, or they cannot work without religion)
Holy site, the quests Contest Faith and Spread Religion, the Religious city-state type and its quest weights, the
"Religion: Off" label in the top bar, religion and Faith entries in keyboard settings and menus, the five religion
tutorials, the "God mode" option, and the Easter Eggs option with its religious holidays.

## Text rewritten
About 51 lines by keyword search: 40 leader lines, 7 wonder quotes, 4 technology quotes. Bible and god quotes are replaced
by other real, sourced quotes or left without a quote, never invented ones. The search can miss lines, so the whole text
of Nations, Buildings and Techs is also read by eye. The owner gets every old and new line in a table.

## Kept, not critical
Stonehenge, The Pyramids, Chichen Itza, Machu Picchu, Mausoleum of Halicarnassus, Taj Mahal, Hagia Sophia, Notre Dame,
Angkor Wat, The Oracle, Wat, Burial Tomb, King Solomon's Mines, city names (San Francisco,
Saint Etienne), ordinary words (spirit, miracle, soul).

## Vanilla pinned
- Default everywhere it is Gods & Kings now: new games, maps, map editor, Civilopedia, reset to defaults.
- Not offered: Mods button, ruleset and mod choices in New Game and map editor, Gods & Kings. A remembered last game that
  used anything else starts as Vanilla.
- Gods & Kings stays in the project: code and 11 test files use it. Players never see it. Players are trusted, so no
  protection against tampering.

## Costs
Saves from Gods & Kings do not open (clear message). Vanilla saves with old names are converted once when loaded. New names show in English in other
languages until translated. Games no longer match official Unciv's multiplayer. Upstream updates to Vanilla need merging.

## Steps, each shown to the owner before the next
1. Pin Vanilla (menus, defaults, old saves).
2. Top bar and settings (label, shortcuts, options, tutorials, Civilopedia).
3. Technology, buildings, wonders, policies, difficulty: names and icons.
4. Text: leader lines and quotes, with the before/after table.
5. A test that fails if any listed religious name or word returns to Vanilla, and a play check on desktop.

## What was built differently
- **Text:** 81 replacements instead of about 51, because reading found what word searches missed. All are in
  2026-11-30-vanilla-text-changes.md. Wonders and technologies that got a new name also got a fitting quote.
- **Icons:** nine new ones were drawn instead of reusing existing ones, so no two policies look alike.
- **Espionage** is hidden too: only Gods & Kings eras grant spies, so it did nothing in Vanilla.
- **Embassies and Espionage tutorials** are hidden, and the World Screen help picture is retouched.
- Nine visible tutorials mentioned religion or Gods & Kings besides the five that hide themselves.
- "Prayaga" (a city), "Fountain of Youth" and ordinary words such as "spirit" are kept.
