package com.unciv.logic.online.fight

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.headless.HeadlessFiles
import com.unciv.UncivGame
import com.unciv.app.server.online.OnlineStore
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.Me
import com.unciv.logic.online.OnlineBarbarians
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.online.Player
import com.unciv.models.metadata.GameSettings
import com.unciv.models.ruleset.RulesetCache
import com.unciv.ui.screens.online.fight.ChooseUnitsPopup
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * A test-only bot player: registers, chooses a country, makes its starter land, and plays its fight turns through
 * [OnlineFightPlay] with the computer stand-in giving its orders. Used in-process by the tests, and against the dev
 * server for the several-windows check ([OnlineBotsMain]).
 */
class OnlineBot(val client: OnlineClient, val me: Me) {
    val play = OnlineFightPlay(client, me.id)
    val id get() = me.id

    suspend fun player(): Player = ok(client.players()).players.first { it.id == me.id }

    /** The units at home that can go to a fight */
    suspend fun unitIds(): List<Int> = ChooseUnitsPopup.canFight(OnlineLands.open(ok(client.land(me.id))), me.id.toString()).map { it.id }

    suspend fun attack(defender: OnlineBot): FightInfo = ok(play.attack(defender.player(), player(), unitIds()))

    suspend fun join(fight: FightInfo, defender: OnlineBot, role: FightRole = FightRole.Attacker): FightInfo =
        ok(play.join(fight, defender.player(), player(), role, unitIds()))

    /**
     * Plays the fight's current turn when it is mine, or when the deadline has passed ([now] on the server's clock) and
     * I am in the fight or waiting to join it. Null when there was nothing to play; otherwise the server's answer.
     */
    suspend fun playIfDue(fightId: Long, now: Long = System.currentTimeMillis()): OnlineResult<FightInfo>? {
        val info = (play.latest(fightId) as? OnlineResult.Ok)?.value ?: return null
        if (info.state != "Running") return null
        val mine = info.currentPlayer == me.id
        // in the fight, or waiting to join it: the server decides
        val late = now > info.deadline
        if (!mine && !late) return null
        val open = (play.open(fightId) as? OnlineResult.Ok)?.value ?: return null
        return play.playLateTurn(open)
    }

    companion object {
        /** A new player [name] of [nation] with a starter land */
        suspend fun create(client: OnlineClient, name: String, nation: String = "Rome", password: String = "secret1",
                           clearBarbarians: Boolean = false): OnlineBot {
            val login = client.register(name, password).let { if (it is OnlineResult.Ok) it else client.login(name, password) }
            client.token = ok(login).token
            val me = ok(client.me()).let { if (it.nation != null) it else ok(client.chooseCountry(nation)) }
            val land = ok(OnlineLands.ensureMyLand(client, me))
            // a bot founds its capital at once, as a player does on their first turn
            val game = OnlineLands.open(land)
            val found = game.getCivilization(me.id.toString()).cities.isEmpty()
            if (found) StarterLand.foundCapital(game, me.id.toString())
            val camps = game.tileMap.values.filter { it.isBarbarianEncampment() }
            val barbarians = game.getBarbarianCivilization().units.getCivUnits().toList()
            if (clearBarbarians) {
                for (tile in camps) tile.removeImprovement()
                for (unit in barbarians) unit.destroy()
            }
            if (found || clearBarbarians && (camps.isNotEmpty() || barbarians.isNotEmpty()))
                ok(client.putLand(OnlineLands.save(game), land.version, barbarians = OnlineBarbarians.report(game)))
            return OnlineBot(client, ok(client.me()))
        }

        fun <T> ok(result: OnlineResult<T>): T {
            check(result is OnlineResult.Ok) { "expected Ok, got $result" }
            return result.value
        }
    }
}

/**
 * Bots that sit on the world map for a person to test against: no barbarians and no new-player protection, so they can
 * be attacked at once, and they play their own fight turns (with the computer stand-in) while [serveOnce] runs.
 */
object WorldBots {
    /** Player [name] of [nation], open to attack; [db] is the server's database, where the protection is ended */
    suspend fun open(client: OnlineClient, name: String, nation: String, db: File): OnlineBot {
        val bot = OnlineBot.create(client, name, nation, clearBarbarians = true)
        OnlineStore(db).endImmunity(bot.id)
        return bot
    }

    /** Plays each due turn of [bots]' running fights and brings home units of fights that ended; returns what happened */
    suspend fun serveOnce(bots: List<OnlineBot>, now: Long): List<String> {
        val happened = ArrayList<String>()
        for (bot in bots) {
            val fights = (bot.client.myFights() as? OnlineResult.Ok)?.value ?: continue
            for (fight in fights.filter { it.state == "Running" }) {
                val played = bot.playIfDue(fight.id, now) ?: continue
                happened += "${bot.me.username} played in fight ${fight.id}: " +
                    if (played is OnlineResult.Ok) "${played.value.state}, round ${played.value.round}" else "$played"
            }
            val land = (bot.client.land(bot.id) as? OnlineResult.Ok)?.value ?: continue
            if (land.deliveries.isNotEmpty() && OnlineLands.settle(bot.client, bot.id) is OnlineResult.Ok)
                happened += "${bot.me.username} brought units home"
        }
        return happened
    }
}

/**
 * Bots against a running dev server, as a plain `java` process (a Gradle test must not run while a game window runs
 * from the same worktree). Arguments: server URL, the defender's username, minutes to play, then bot names.
 * Each bot joins the running fight on the defender's land as an attacker, then plays its turns, and late turns of
 * others, until the time is up or the fight ends.
 */
object OnlineBotsMain {
    @JvmStatic
    /**
     * `<server> <defender> <minutes> <new bot names...>`: new bots join the fight on the defender's land and play it.
     * `<server> attack <who> <defender>`: an existing player attacks with every unit that can fight.
     * `<server> leave <who>`: an existing player leaves their running fight (played as their turn).
     * `<server> world <database> <minutes> <name:Nation...>`: bots on the world map, open to attack, defending
     *   themselves ([WorldBots]) for [minutes]; existing ones log in again.
     * `<who>` is a username with the password secret1, or `token=<login token>`.
     */
    fun main(args: Array<String>) = runBlocking {
        Gdx.files = HeadlessFiles()
        UncivGame.Current = UncivGame(true)
        UncivGame.Current.settings = GameSettings()
        UncivGame.Current.files = UncivFiles(Gdx.files)
        RulesetCache.loadRulesets(noMods = true)
        when (args.getOrNull(1)) {
            "attack" -> return@runBlocking attack(args[0], args[2], args[3])
            "leave" -> return@runBlocking leave(args[0], args[2])
            "world" -> return@runBlocking world(args[0], File(args[2]), args[3].toLong(), args.drop(4))
        }
        val (server, defenderName, minutes) = args
        val names = args.drop(3)

        val bots = names.map { OnlineBot.create(OnlineClient(server), it) }
        val players = OnlineBot.ok(bots.first().client.players()).players
        val defender = players.first { it.username.equals(defenderName, ignoreCase = true) }
        val fight = OnlineBot.ok(bots.first().client.runningFights()).first { it.defenderId == defender.id }
        for (bot in bots) {
            val joined = bot.play.join(fight, defender, bot.player(), FightRole.Attacker, bot.unitIds())
            println("${bot.me.username} joins fight ${fight.id}: $joined")
        }
        val end = System.currentTimeMillis() + minutes.toLong() * 60_000
        while (System.currentTimeMillis() < end) {
            for (bot in bots) {
                // a little room after a deadline for the late player's own upload
                val played = bot.playIfDue(fight.id, System.currentTimeMillis() - 3_000) ?: continue
                println("${bot.me.username} played: $played")
                if (played is OnlineResult.Ok && played.value.state != "Running") return@runBlocking
            }
            Thread.sleep(2_000)
        }
    }

    private suspend fun world(server: String, db: File, minutes: Long, namesAndNations: List<String>) {
        val bots = namesAndNations.map {
            val (name, nation) = it.split(":")
            WorldBots.open(OnlineClient(server), name, nation, db)
        }
        for (bot in bots) println("${bot.me.username} (${bot.me.nation}) is on the world map at ${bot.me.x},${bot.me.y}")
        val end = System.currentTimeMillis() + minutes * 60_000
        while (System.currentTimeMillis() < end) {
            // a little room after a deadline for the late player's own upload
            for (line in WorldBots.serveOnce(bots, System.currentTimeMillis() - 3_000)) println(line)
            Thread.sleep(2_000)
        }
    }

    private suspend fun existing(server: String, who: String): OnlineBot {
        val client = OnlineClient(server)
        client.token = if (who.startsWith("token=")) who.removePrefix("token=") else OnlineBot.ok(client.login(who, "secret1")).token
        return OnlineBot(client, OnlineBot.ok(client.me()))
    }

    private suspend fun attack(server: String, who: String, defenderName: String) {
        val bot = existing(server, who)
        val defender = OnlineBot.ok(bot.client.players()).players.first { it.username.equals(defenderName, ignoreCase = true) }
        println("${bot.me.username} attacks ${defender.username}: ${bot.play.attack(defender, bot.player(), bot.unitIds())}")
    }

    private suspend fun leave(server: String, who: String) {
        val bot = existing(server, who)
        val fight = OnlineBot.ok(bot.client.myFights()).first { it.state == "Running" && it.defenderId != bot.me.id }
        println("${bot.me.username} leaves fight ${fight.id}: ${bot.play.leave(OnlineBot.ok(bot.play.open(fight.id)))}")
    }
}
