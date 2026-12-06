package com.unciv.logic.online

import kotlinx.serialization.Serializable

// Copies of the online server's messages (server module, com.unciv.app.server.online): same field names.

@Serializable data class Credentials(val username: String, val password: String)
@Serializable data class Login(val token: String)
@Serializable data class Me(val username: String, val nation: String? = null, val x: Int? = null, val y: Int? = null)
@Serializable data class Problem(val message: String)
@Serializable data class CountryChoice(val nation: String)
@Serializable data class Player(val username: String, val nation: String, val x: Int, val y: Int)
@Serializable data class Players(val players: List<Player>)
