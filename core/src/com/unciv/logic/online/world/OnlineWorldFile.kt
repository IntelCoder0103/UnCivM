package com.unciv.logic.online.world

import kotlinx.serialization.Serializable

/**
 * The shared online world, made once by [OnlineWorldMaker] and stored by the server, which reads it without game code.
 * [map] is the map as the map editor saves it; [slots] are the hexes a player can have; [nations] are the countries
 * players can choose.
 */
@Serializable
class OnlineWorldFile(val map: String, val slots: List<Slot>, val nations: List<String>)

/** A hex of the world map, in the game's hex coordinates */
@Serializable
data class Slot(val x: Int, val y: Int)
