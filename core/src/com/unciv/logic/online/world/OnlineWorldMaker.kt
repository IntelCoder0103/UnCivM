package com.unciv.logic.online.world

import com.unciv.logic.files.MapSaver
import com.unciv.logic.map.MapParameters
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.MapSize
import com.unciv.logic.map.MapType
import com.unciv.logic.map.mapgenerator.MapGenerator
import com.unciv.logic.map.tile.Tile
import com.unciv.models.ruleset.RulesetCache
import kotlinx.serialization.json.Json

/** Makes the shared online world: a Vanilla map whose player hexes are one connected piece of land */
object OnlineWorldMaker {
    private val json = Json { ignoreUnknownKeys = true }

    fun make(seed: Long): OnlineWorldFile {
        val ruleset = RulesetCache.getVanillaRuleset()
        val map = MapGenerator(ruleset).generateMap(MapParameters().apply {
            shape = MapShape.rectangular
            mapSize = MapSize(MapSize.Predefined.Huge)
            type = MapType.pangaea
            worldWrap = false
            this.seed = seed
        })
        val slots = largestLandPiece(map.values.filter { it.isLand && !it.isImpassible() }.toSet())
            .map { Slot(it.position.x, it.position.y) }
            .sortedWith(compareBy({ it.x }, { it.y }))
        val nations = ruleset.nations.values.filter { it.isMajorCiv }.map { it.name }
        return OnlineWorldFile(MapSaver.mapToSavedString(map), slots, nations)
    }

    /** The largest group of [land] hexes that touch each other: the occupied area can then always grow without gaps */
    private fun largestLandPiece(land: Set<Tile>): Set<Tile> {
        val seen = HashSet<Tile>()
        var largest = emptySet<Tile>()
        for (start in land) {
            if (start in seen) continue
            val piece = HashSet<Tile>()
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) {
                val tile = queue.removeFirst()
                if (!piece.add(tile)) continue
                tile.neighbors.filter { it in land && it !in piece }.forEach { queue.add(it) }
            }
            seen += piece
            if (piece.size > largest.size) largest = piece
        }
        return largest
    }

    fun toJson(world: OnlineWorldFile): String = json.encodeToString(OnlineWorldFile.serializer(), world)
    fun fromJson(text: String): OnlineWorldFile = json.decodeFromString(OnlineWorldFile.serializer(), text)
}
