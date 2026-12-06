package com.unciv.logic.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.logic.map.TileMap

/** The online world as one player sees it: who sits on which hex, and who touches whom */
class OnlineWorldView(private val map: TileMap, val players: List<Player>, val me: String) {
    private val byHex = players.associateBy { HexCoord(it.x, it.y) }

    val myPlayer: Player? = players.firstOrNull { it.username.equals(me, ignoreCase = true) }

    fun playerAt(position: HexCoord): Player? = byHex[position]

    fun myPosition(): HexCoord = myPlayer?.let { HexCoord(it.x, it.y) } ?: HexCoord()

    /** Players on the tiles next to mine, in the map's own neighbour order */
    fun neighbours(): List<Player> {
        val mine = myPlayer ?: return emptyList()
        val tile = map.getIfTileExistsOrNull(mine.x, mine.y) ?: return emptyList()
        return tile.neighbors.mapNotNull { playerAt(it.position) }.filter { it != mine }.toList()
    }

    fun distanceTo(player: Player): Int = HexMath.getDistance(myPosition(), HexCoord(player.x, player.y))
}
