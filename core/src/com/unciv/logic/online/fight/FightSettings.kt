package com.unciv.logic.online.fight

/** A fight's settings, fixed for the whole fight (the admin's values when it started) */
class FightSettings(
    /** After this many rounds without the capital taken, the defence wins */
    var rounds: Int = 10,
    /** Real time a player has for one fight turn */
    var turnSeconds: Int = 120,
    /** A defender unit run by the computer moves only when an enemy unit is this close */
    var wakeDistance: Int = 3,
    /** Attackers arrive this many tiles from [FightState.entryTown] */
    var entryDistance: Int = 6,
)

/** The two sides of a fight besides the land's owner, who is always on the helpers' side */
enum class FightRole { Attacker, Helper }
