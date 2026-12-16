package com.unciv.logic.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath

/** The online world as one player sees it: who sits on which hex, and who touches whom. Plain hex maths, no game map:
 *  the world is an endless background with the players' hexes placed relative to each other (owner 2026-12-11) */
class OnlineWorldView(val players: List<Player>, val me: String) {
    private val byHex = players.associateBy { HexCoord(it.x, it.y) }

    val myPlayer: Player? = players.firstOrNull { it.username.equals(me, ignoreCase = true) }

    fun playerAt(position: HexCoord): Player? = byHex[position]

    fun myPosition(): HexCoord = myPlayer?.let { HexCoord(it.x, it.y) } ?: HexCoord()

    /** Players on the hexes next to mine */
    fun neighbours(): List<Player> = myPlayer?.let { touching(it) } ?: emptyList()

    /** Owner 2026-12-11 "showing my land and neighbors and vessals only": the lands the world map names; the rest show
     *  only when tapped */
    fun named(): List<Player> {
        val me = myPlayer ?: return emptyList()
        // owner 2026-12-15: my taken lands' neighbours too, as I can attack them from there
        val touching = (listOf(me) + myTakenLands()).flatMap { touching(it) }.toSet()
        return players.filter { it == me || it in touching || (me.id != 0L && (it.masterId == me.id || it.heldBy == me.id)) }
    }

    /** The lands I took (Deport or Merge), on the world map where their owners were */
    fun myTakenLands(): List<Player> {
        val me = myPlayer ?: return emptyList()
        return if (me.id == 0L) emptyList() else players.filter { it.heldBy == me.id }
    }

    /**
     * The hex my army attacks [target] from: my own when it touches [target], otherwise a taken land of mine that does
     * (owner 2026-12-15: "even i conquered and take it, i can't attack its neighbors"); null when none touches it
     */
    fun attackFrom(target: Player): Player? {
        val me = myPlayer ?: return null
        if (target == me) return null
        return (listOf(me) + myTakenLands()).firstOrNull { it != target && target in touching(it) }
    }

    /** Owner 2026-12-15 "show country icons on other tiles (which is not neighbors)": everyone [named] leaves out,
     *  shown with just their country's emblem so a lived-in hex never looks empty */
    fun unnamed(): List<Player> {
        val named = named().toSet()
        return players.filter { it !in named }
    }

    fun distanceTo(player: Player): Int = HexMath.getDistance(myPosition(), HexCoord(player.x, player.y))

    /** The players on the hexes next to [player]'s (the server's OnlineWorld uses the same six) */
    fun touching(player: Player): List<Player> =
        neighbourOffsets.mapNotNull { (dx, dy) -> playerAt(HexCoord(player.x + dx, player.y + dy)) }.filter { it != player }

    /** Each player's border colour, by ID: an index below [colourCount] that no touching player has (owner
     *  2026-12-11 "they don't need to have unique color, just different from neighbours"). The older players (lower
     *  ID) choose first, each the first index its touching players don't use, so a newcomer never changes anyone's */
    fun colours(): Map<Long, Int> {
        val chosen = HashMap<Long, Int>()
        for (player in players.sortedWith(compareBy({ it.id }, { it.username }))) {
            val taken = touching(player).mapNotNull { chosen[it.id] }.toSet()
            chosen[player.id] = (0 until colourCount).first { it !in taken }
        }
        return chosen
    }

    companion object {
        /** A hex touches at most 6 others, so 7 colours always suffice; 8 keeps the choice varied */
        const val colourCount = 8
        val neighbourOffsets = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 0, -1 to -1, 0 to -1)
    }
}
