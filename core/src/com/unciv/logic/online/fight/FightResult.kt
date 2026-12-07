package com.unciv.logic.online.fight

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.mapunit.MapUnit

enum class FightOutcome { AttackersWon, DefenceWon }

/** How a fight ended, read from the fight copy and written back to the real lands */
class FightResult(
    var outcome: FightOutcome = FightOutcome.DefenceWon,
    /** The player whose unit took the capital: they later choose Vassal, Deport or Merge */
    var capturerId: String? = null,
    var players: HashMap<String, PlayerFightResult> = HashMap(),
    /** Every defender town's health at the end, by city ID */
    var townHealth: HashMap<String, Int> = HashMap(),
    var capitalTaken: Boolean = false,
    var pillaged: ArrayList<PillageMark> = ArrayList(),
)

class PlayerFightResult(
    var survivors: ArrayList<MapUnit> = ArrayList(),
    /** Where each of [survivors] stood in the fight copy (a saved unit does not keep its tile) */
    var positions: ArrayList<HexCoord> = ArrayList(),
    var lostUnitNames: ArrayList<String> = ArrayList(),
    var goldGained: Int = 0,
    /** IDs in the fight copy of the units the player entered with; for the land's owner these are its real units */
    var enteredIds: ArrayList<Int> = ArrayList(),
    /** Techs given by a master or holder (tech transfer); not set by fights */
    var techs: ArrayList<String> = ArrayList(),
)

class PillageMark(
    var position: HexCoord = HexCoord(),
    var improvementIsPillaged: Boolean = false,
    var roadIsPillaged: Boolean = false,
)
