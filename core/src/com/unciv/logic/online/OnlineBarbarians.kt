package com.unciv.logic.online

import com.unciv.logic.GameInfo
import com.unciv.logic.civilization.NotificationCategory
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.map.tile.Tile
import com.unciv.models.ruleset.unique.UniqueType
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

/** Barbarian camps and units left in a land; a land with neither is clear for world fights */
class BarbarianCount(val camps: Int, val units: Int) {
    val clear get() = camps == 0 && units == 0
}

/**
 * Barbarians in online lands: as offline, but only the camps placed when the land is made
 * ([com.unciv.models.metadata.GameParameters.barbarianCampsAtStartOnly] stops new ones), so a player can clear them all.
 */
object OnlineBarbarians {
    /**
     * Places a land's camps as the engine's first turn would (a third of what the land holds, at least one), but only on
     * the land the player can walk to from [start], never within 4 tiles of it nor in sight, 7 tiles apart
     */
    fun placeStartingCamps(game: GameInfo, start: Tile) {
        val viewable = game.civilizations.filter { !it.isBarbarian && !it.isSpectator }.flatMap { it.viewableTiles }.toHashSet()
        val reachable = game.tileMap.values.filter { it.isLand && it.getContinent() == start.getContinent() }
        val fog = reachable.filter { it !in viewable }
        val tilesPerCamp = game.tileMap.values.size.toFloat().pow(0.4f).toInt()
        val wanted = max(1, fog.size / tilesPerCamp / 3)
        val nearStart = start.getTilesInDistance(4).toSet()
        val viable = fog.filter {
            !it.isImpassible() && it.resource == null && it !in nearStart
                && it.terrainFeatureObjects.none { feature -> feature.hasUnique(UniqueType.RestrictedBuildableImprovements) }
        }.toMutableList()
        val random = Random(game.tileMap.mapParameters.seed)
        var placed = 0
        while (placed < wanted && viable.isNotEmpty()) {
            val tile = viable.random(random)
            game.barbarians.createNewCamp(tile, random)
            viable.removeAll(tile.getTilesInDistance(7).toSet())
            placed++
        }
    }

    /**
     * What an upload tells the server: the [count], or null (nothing told) while the land's player has no town yet. A land
     * is clear for world fights only once its capital stands, so a player is never attacked or attacking without one.
     */
    fun report(game: GameInfo): BarbarianCount? =
        if (game.civilizations.none { it.isMajorCiv && it.cities.isNotEmpty() }) null else count(game)

    fun count(game: GameInfo) = BarbarianCount(game.tileMap.values.count { it.isBarbarianEncampment() },
        game.civilizations.filter { it.isBarbarian }.sumOf { it.units.getCivUnits().count() })

    /**
     * With no camp left, the barbarian units still in [game] flee (they are taken out, and the land's players told), so a
     * last unit lost in the fog or at sea never keeps a land from being clear. True when some fled.
     */
    fun fleeWithoutCamps(game: GameInfo): Boolean {
        if (game.tileMap.values.any { it.isBarbarianEncampment() }) return false
        val left = game.civilizations.filter { it.isBarbarian }.flatMap { it.units.getCivUnits().toList() }
        if (left.isEmpty()) return false
        for (unit in left) unit.destroy()
        for (civ in game.civilizations.filter { it.isMajorCiv })
            civ.addNotification("The last barbarians have fled your land", NotificationCategory.War, NotificationIcon.War)
        return true
    }

    /** Takes every camp and barbarian unit out of [game] */
    fun removeAll(game: GameInfo) {
        for (tile in game.tileMap.values.filter { it.isBarbarianEncampment() }) tile.removeImprovement()
        game.barbarians.encampments.clear()
        for (civ in game.civilizations.filter { it.isBarbarian })
            for (unit in civ.units.getCivUnits().toList()) unit.destroy()
    }
}
