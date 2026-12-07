package com.unciv.app.server.online

import kotlinx.serialization.Serializable

// What the online calls send and answer. The app keeps copies with the same field names (core, com.unciv.logic.online).

@Serializable data class Credentials(val username: String, val password: String)
@Serializable data class Login(val token: String)
/** [immuneUntil]: until when (epoch ms) the land cannot be attacked; 0 when it can */
@Serializable data class Me(val username: String, val nation: String? = null, val x: Int? = null, val y: Int? = null, val id: Long = 0,
                            val immuneUntil: Long = 0)
@Serializable data class Problem(val message: String)
@Serializable data class CountryChoice(val nation: String)
@Serializable data class Player(val username: String, val nation: String, val x: Int, val y: Int, val id: Long = 0,
                                val immuneUntil: Long = 0)
/** The world's settings, changed by the admin; a fight keeps the values it started with */
@Serializable data class WorldSettings(val rounds: Int = 10, val turnSeconds: Int = 120, val wakeDistance: Int = 3,
                                       val immuneHours: Int = 168, val immuneEndsOnAttack: Boolean = true)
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
@Serializable data class FightEnding(val result: String, val lands: List<EndingLand>, val deliveries: List<NewDelivery> = emptyList())
@Serializable data class NewDelivery(val playerId: Long, val result: String)
@Serializable data class TurnUpload(val basedOn: Int, val save: String, val currentPlayer: Long, val round: Int,
                                    val players: List<FightPlayer>, val appliedJoins: List<AppliedJoin> = emptyList(),
                                    val ending: FightEnding? = null)
