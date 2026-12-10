package com.unciv.logic.online

import com.unciv.logic.GameInfo
import com.unciv.logic.civilization.Civilization

/**
 * A land's civ becomes another nation (the player paid the server for it), and its things fit that nation, as Unciv's own
 * city capture does: the old nation's special units and tile improvements become the new nation's version of the thing
 * they replace, or the plain thing when it has none (a special thing that replaces nothing goes); every building, built
 * or planned, becomes the new nation's version (a plain Library becomes China's Paper Maker), so no city holds both.
 * Units keep their health, experience and promotions; cities keep their names. Transients are not refreshed: open the
 * land from its save again after this.
 */
object NationChange {
    fun convert(game: GameInfo, civ: Civilization, nation: String) {
        val old = civ.civName
        val newNation = game.ruleset.nations[nation] ?: return
        if (old == nation) return
        civ.changeNation(newNation)
        for (player in game.gameParameters.players) if (player.chosenCiv == old) player.chosenCiv = nation
        fit(game, civ)
    }

    /** Makes [civ]'s things fit its nation (see the object's comment); true when anything changed */
    fun fit(game: GameInfo, civ: Civilization): Boolean {
        val ruleset = game.ruleset
        val nation = civ.civName
        var changed = false

        /** The plain thing [name] stands for (itself when plain or my own); null when another nation's thing replaces nothing */
        fun <T> base(name: String, items: Map<String, T>, uniqueTo: (T) -> String?, replaces: (T) -> String?): String? {
            val item = items[name] ?: return name
            val owner = uniqueTo(item)
            if (owner == null || owner == nation) return replaces(item)?.takeIf { owner == nation && it in items } ?: name
            return replaces(item)?.takeIf { it in items }
        }
        /** My nation's version of plain [plain] */
        fun <T> mine(plain: String, items: Map<String, T>, uniqueTo: (T) -> String?, replaces: (T) -> String?): String =
            items.entries.firstOrNull { uniqueTo(it.value) == nation && replaces(it.value) == plain }?.key ?: plain

        /** A thing that stays where it is: only another nation's special one changes */
        fun <T> kept(name: String, items: Map<String, T>, uniqueTo: (T) -> String?, replaces: (T) -> String?): String? {
            val owner = items[name]?.let(uniqueTo)
            if (owner == null || owner == nation) return name
            return base(name, items, uniqueTo, replaces)?.let { mine(it, items, uniqueTo, replaces) }
        }
        /** A building, or anything I may build: always my version */
        fun <T> own(name: String, items: Map<String, T>, uniqueTo: (T) -> String?, replaces: (T) -> String?): String? =
            base(name, items, uniqueTo, replaces)?.let { mine(it, items, uniqueTo, replaces) }

        fun building(name: String) = own(name, ruleset.buildings, { it.uniqueTo }, { it.replaces })
        fun construction(name: String) =
            if (name in ruleset.units) own(name, ruleset.units, { it.uniqueTo }, { it.replaces }) else building(name)

        for (mapUnit in civ.units.getCivUnits().toList()) {
            when (val becomes = kept(mapUnit.name, ruleset.units, { it.uniqueTo }, { it.replaces })) {
                mapUnit.name -> Unit
                null -> { mapUnit.destroy(); changed = true }
                else -> { mapUnit.name = becomes; changed = true }
            }
        }

        for (city in civ.cities) {
            val constructions = city.cityConstructions
            val built = constructions.builtBuildings.mapNotNull { building(it) }.toHashSet()
            if (built != constructions.builtBuildings) { constructions.builtBuildings = built; changed = true }
            // two things in progress that become one keep the larger progress
            val progress = HashMap<String, Int>()
            for ((name, done) in constructions.inProgressConstructions)
                construction(name)?.let { progress.merge(it, done, ::maxOf) }
            if (progress != constructions.inProgressConstructions) {
                constructions.inProgressConstructions.clear()
                constructions.inProgressConstructions.putAll(progress)
                changed = true
            }
            val queue = constructions.constructionQueue.mapNotNull { construction(it) }
            if (queue != constructions.constructionQueue) {
                constructions.editQueue { clear(); addAll(queue) }
                changed = true
            }
        }

        for (tile in game.tileMap.values) {
            val improvement = tile.improvement
            if (improvement != null) when (val becomes = kept(improvement, ruleset.tileImprovements, { it.uniqueTo }, { it.replaces })) {
                improvement -> Unit
                null -> { tile.removeImprovement(); changed = true }
                else -> { tile.setImprovement(becomes); changed = true }
            }
            val working = tile.improvementInProgress
            if (working != null && kept(working, ruleset.tileImprovements, { it.uniqueTo }, { it.replaces }) != working) {
                tile.stopWorkingOnImprovement()
                changed = true
            }
        }
        return changed
    }
}
