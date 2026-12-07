package com.unciv.app.server.online

import kotlinx.serialization.Serializable

// What the online calls send and answer. The app keeps copies with the same field names (core, com.unciv.logic.online).

@Serializable data class Credentials(val username: String, val password: String)
@Serializable data class Login(val token: String)
/** [immuneUntil]: until when (epoch ms) the land cannot be attacked; 0 when it can */
@Serializable data class Me(val username: String, val nation: String? = null, val x: Int? = null, val y: Int? = null, val id: Long = 0,
                            val immuneUntil: Long = 0,
                            /** The player's master while they are a vassal, else 0 */
                            val masterId: Long = 0,
                            /** For a taken land: the player who holds it, else 0 */
                            val heldBy: Long = 0)
@Serializable data class Problem(val message: String)
@Serializable data class CountryChoice(val nation: String)
@Serializable data class Player(val username: String, val nation: String, val x: Int, val y: Int, val id: Long = 0,
                                val immuneUntil: Long = 0,
                                /** Their master while they are a vassal, else 0 */
                                val masterId: Long = 0,
                                /** For a taken land: the player who holds it, else 0 */
                                val heldBy: Long = 0,
                                /** A vassal cannot revolt before this time (epoch ms) */
                                val vassalLockUntil: Long = 0)
/** The world's settings, changed by the admin; a fight keeps the values it started with */
@Serializable data class WorldSettings(val rounds: Int = 10, val turnSeconds: Int = 120, val wakeDistance: Int = 3,
                                       val immuneHours: Int = 168, val immuneEndsOnAttack: Boolean = true,
                                       /** Each player's calendar: rows in order, each starting where the last ended */
                                       val calendar: List<CalendarRow> = defaultCalendar,
                                       /** The length of a server day, in minutes */
                                       val dayMinutes: Int = 1440,
                                       /** The year each era's techs open, by the ruleset's era name */
                                       val eraYears: Map<String, Int> = defaultEraYears,
                                       /** The gate era of techs whose ruleset era is not the one gated (Vanilla's late techs) */
                                       val techEras: Map<String, String> = defaultTechEras,
                                       val machineYears: Int = 100,
                                       val acceleratorSpeed: Int = 2,
                                       val acceleratorHours: Int = 24,
                                       /** A new vassal cannot revolt for this long */
                                       val vassalLockMinutes: Int = 10,
                                       /** How long the taker of a capital has to choose; then the choice is Vassal */
                                       val choiceMinutes: Int = 1440)

/** A calendar row: from [fromYear] to [toYear] (negative is BC) at [yearsPerDay] a server day */
@Serializable data class CalendarRow(val fromYear: Int, val toYear: Int, val yearsPerDay: Int)

/** The owner's table: 4000 BC to 2020 AD in 1,040 days */
val defaultCalendar = listOf(CalendarRow(-4000, -2500, 15), CalendarRow(-2500, 500, 10), CalendarRow(500, 1350, 5),
    CalendarRow(1350, 1750, 2), CalendarRow(1750, 2020, 1))

val defaultEraYears = linkedMapOf("Ancient era" to -4000, "Classical era" to -2500, "Medieval era" to 250,
    "Renaissance era" to 1275, "Industrial era" to 1710, "Modern era" to 1918, "Atomic era" to 1950,
    "Information era" to 2001, "Future era" to 2020)

/** Vanilla's late techs get the eras Gods & Kings gives them, for the gate only */
val defaultTechEras: Map<String, String> = buildMap {
    for (tech in listOf("Plastics", "Electronics", "Mass Media")) put(tech, "Modern era")
    for (tech in listOf("Pharmaceuticals", "Radar", "Atomic Theory", "Ecology", "Computers", "Rocketry", "Nuclear Fission"))
        put(tech, "Atomic era")
    for (tech in listOf("Lasers", "Globalization", "Robotics", "Satellites", "Stealth", "Advanced Ballistics"))
        put(tech, "Information era")
    for (tech in listOf("Particle Physics", "Nuclear Fusion", "Nanotechnology", "Future Tech")) put(tech, "Future era")
}
/**
 * A player's land save; [away] are the IDs of its units that are in fights, to leave out when it is opened, and
 * [awayIn] says which fight each of them is in
 */
@Serializable data class Land(val playerId: Long, val save: String, val version: Int, val away: List<Int> = emptyList(),
                              val awayIn: List<AwayUnit> = emptyList(),
                              /** What came home from fights and is not in [save] yet */
                              val deliveries: List<Delivery> = emptyList())

/** Survivors and gold coming home from fight [fightId]: [result] is the app's own text (a PlayerFightResult) */
@Serializable data class Delivery(val id: Long, val fightId: Long, val result: String)

/** A unit [unitId] of a land, away in fight [fightId] */
@Serializable data class AwayUnit(val unitId: Int, val fightId: Long)
/** [settled]: the deliveries [save] now holds; the server then forgets them and their away units */
@Serializable data class LandUpload(val save: String, val basedOn: Int, val settled: List<Long> = emptyList())
@Serializable data class Players(val players: List<Player>)

// Fights. The server keeps each fight's save without reading it; the app plays the turns.
/** [role]: Defender, Attacker or Helper */
@Serializable data class FightPlayer(val id: Long, val role: String, val left: Boolean = false)
/** [state]: Running or Ended; [result] is the short text shown to everyone once it ended */
@Serializable data class FightInfo(val id: Long, val defenderId: Long, val state: String, val version: Int, val currentPlayer: Long,
                                   val deadline: Long, val round: Int, val players: List<FightPlayer>, val settings: WorldSettings,
                                   val result: String? = null,
                                   /** The server's time of each player's last look at the fight (opening it), by player ID */
                                   val lastSeen: Map<Long, Long> = emptyMap())
@Serializable data class PendingJoin(val playerId: Long, val role: String, val side: Int, val unitIds: List<Int>)
@Serializable data class Fight(val info: FightInfo, val save: String, val pendingJoins: List<PendingJoin>)
@Serializable data class StartFight(val defenderId: Long, val unitIds: List<Int>, val side: Int, val save: String,
                                    val currentPlayer: Long, val round: Int)
@Serializable data class JoinFight(val role: String, val side: Int, val unitIds: List<Int>)
@Serializable data class AppliedJoin(val playerId: Long, val stayedHome: List<Int>)
@Serializable data class EndingLand(val playerId: Long, val save: String, val basedOn: Int)
/** [lands]: the defender's land only; everyone else who entered gets a delivery */
@Serializable data class FightEnding(val result: String, val lands: List<EndingLand>, val deliveries: List<NewDelivery> = emptyList(),
                                     /** The attacker whose unit took the defender's capital, when it was taken */
                                     val capitalTakerId: Long? = null)
@Serializable data class NewDelivery(val playerId: Long, val result: String)
@Serializable data class TurnUpload(val basedOn: Int, val save: String, val currentPlayer: Long, val round: Int,
                                    val players: List<FightPlayer>, val appliedJoins: List<AppliedJoin> = emptyList(),
                                    val ending: FightEnding? = null)

// Masters, vassals and taken lands
/**
 * [takerId] took [loserId]'s capital in fight [fightId] and chooses until [deadline] (then it is Vassal). [takenLand]: the
 * loser is a taken land, so there is no Vassal and no restart
 */
@Serializable data class Choice(val fightId: Long, val takerId: Long, val loserId: Long, val deadline: Long, val takenLand: Boolean = false)
/**
 * The taker's choice: Vassal, Deport or Merge. Deport and Merge of a player carry the taken land's save (civ ID [landId],
 * from the reserve call) and the loser's restart save; [basedOn] is the loser's land version they were made from
 */
@Serializable data class ChoiceMade(val choice: String, val takenSave: String? = null, val restartSave: String? = null,
                                    val basedOn: Int = 0, val landId: Long? = null)
/** The land account a Deport or Merge makes: the taken land's civ ID */
@Serializable data class Reserved(val landId: Long)
/** A taken land and whether the computer controller plays it */
@Serializable data class HeldLand(val id: Long, val controller: Boolean)
/** A vassal's request to attack [targetId]; [state]: Waiting, Approved, Denied or Used */
@Serializable data class Permission(val id: Long, val vassalId: Long, val targetId: Long, val state: String)
/**
 * A player's ties: choices to make and the one they wait for, their master and when they may revolt, their vassals and
 * taken lands, their vassals' requests ([requests]) and their own ([myRequests])
 */
@Serializable data class Ties(val choicesToMake: List<Choice> = emptyList(), val waitingFor: Choice? = null, val masterId: Long = 0,
                              val lockUntil: Long = 0, val vassals: List<Long> = emptyList(), val held: List<HeldLand> = emptyList(),
                              val requests: List<Permission> = emptyList(), val myRequests: List<Permission> = emptyList(),
                              val decided: List<Decided> = emptyList())
/** What the taker chose for my capital: Vassal, Deport, Merge, or Freed when the taker lost their own capital first */
@Serializable data class Decided(val choice: Choice, val made: String)
@Serializable data class ControllerSwitch(val on: Boolean)
@Serializable data class PermissionRequest(val targetId: Long)

// Calendars and time items
/** When era [era]'s techs open: at year [year], reached at [opensAt] (epoch ms; Long.MAX_VALUE: never) if no item is used */
@Serializable data class EraOpening(val era: String, val year: Int, val opensAt: Long)
/**
 * A player's calendar: [year] now (negative is BC), [end] where it stops, the time items in stock, until when a running
 * accelerator lasts, when each era opens, and the settings the app shows; [now] is the server's time
 */
@Serializable data class MyCalendar(val year: Int, val end: Int, val machines: Int, val accelerators: Int, val acceleratorUntil: Long,
                                    val eras: List<EraOpening>, val techEras: Map<String, String>, val machineYears: Int,
                                    val acceleratorSpeed: Int, val acceleratorHours: Int, val now: Long)
/** The admin gives time items to player [playerId], or to everyone when it is null */
@Serializable data class Gift(val playerId: Long? = null, val machines: Int = 0, val accelerators: Int = 0)
/** A player as the admin page lists them */
@Serializable data class AdminPlayer(val id: Long, val username: String, val nation: String, val year: Int, val machines: Int,
                                     val accelerators: Int, val acceleratorUntil: Long, val immuneUntil: Long, val inFight: Boolean)
