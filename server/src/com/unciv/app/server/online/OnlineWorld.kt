package com.unciv.app.server.online

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/** The world file as the server reads it: the same fields as the app's OnlineWorldFile, without game code */
@Serializable
class WorldFile(val map: String, val slots: List<Slot>, val nations: List<String>)

/** A hex of the world map, in the game's hex coordinates */
@Serializable
data class Slot(val x: Int, val y: Int)

/**
 * The shared world: which hexes players can have, and which hex a new player gets. Hex maths copied from the game's
 * HexMath (OnlineWorldHexTest pins the copy to the game).
 */
class OnlineWorld(file: File) {
    private val world = Json { ignoreUnknownKeys = true }.decodeFromString(WorldFile.serializer(), file.readText())
    val mapText: String get() = world.map
    val nations: List<String> get() = world.nations
    val slots: List<Slot> get() = world.slots
    private val middle = Slot(0, 0)

    /**
     * The hex for a new player: the free hex touching a taken one that is nearest the middle (ties: smaller x, then
     * smaller y); the first player gets the middle. The world map is an endless background with the hexes placed
     * relative to each other (owner 2026-12-11), so the world never fills: never null. The map file's slots are no
     * longer a limit.
     */
    fun nextSlot(taken: Set<Slot>): Slot? {
        if (taken.isEmpty()) return middle
        val candidates = taken.flatMap { neighbours(it) }.filter { it !in taken }.toSet()
        return candidates.minWithOrNull(compareBy({ distance(it, middle) }, { it.x }, { it.y }))
    }

    fun neighbours(slot: Slot): List<Slot> = neighbourOffsets.map { (dx, dy) -> Slot(slot.x + dx, slot.y + dy) }

    fun distance(a: Slot, b: Slot): Int {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return if (dx * dy >= 0) max(abs(dx), abs(dy)) else abs(dx) + abs(dy)
    }

    private val neighbourOffsets = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, -1 to -1)
}
