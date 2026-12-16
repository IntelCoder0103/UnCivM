package com.unciv.logic.online

import com.unciv.logic.GameInfo
import com.unciv.logic.online.fight.FightResultApplier
import com.unciv.logic.online.fight.PlayerFightResult
import com.unciv.logic.online.vassal.TechTransfer
import com.unciv.logic.online.vassal.Tribute
import com.unciv.logic.online.time.ResearchClock
import com.unciv.logic.online.time.ResearchPace
import com.unciv.logic.online.time.ServerTime
import com.unciv.logic.online.time.TechGate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * A land opened to play: [version] is the stored one it builds on; [settled] are deliveries added but not sent yet.
 * Uploads may come from several threads (Next turn, a retry, leaving): they go one at a time, and a save made before
 * another one that was already sent is dropped, so an older turn never overwrites a newer one.
 */
class OpenLand(val game: GameInfo, version: Int, settled: List<Long>) {
    @Volatile var version: Int = version
        internal set
    val settled: MutableList<Long> = CopyOnWriteArrayList(settled)
    /** Every delivery already in [game] */
    internal val added: MutableSet<Long> = ConcurrentHashMap.newKeySet<Long>().apply { addAll(settled) }
    private val saves = AtomicInteger()
    internal val sending = Mutex()
    /** The newest save that went out (or tried to) */
    internal var newestSent = 0
    /** Tribute taken out of this land's turns since it was opened (see [OnlineLandPlay.payTribute]) */
    @Volatile var takenTribute: Int = 0
        internal set
    /** The part of [takenTribute] a stored save has paid: saves carry the total, so two in flight never pay twice */
    @Volatile var paidTribute: Int = 0
        internal set
    /** Tribute taken and not stored yet: the next stored save pays it */
    val unpaidTribute get() = takenTribute - paidTribute
    /** My calendar as the server last gave it; its era gate is on [game] */
    @Volatile var calendar: MyCalendar? = null
        private set

    /** The server's time, as of [calendar]'s answer */
    @Volatile var serverTime: ServerTime? = null
        private set

    /** Takes [calendar] as mine now: [game] gets its era gate and research pace */
    fun setCalendar(calendar: MyCalendar) {
        this.calendar = calendar
        serverTime = ServerTime(calendar.now)
        game.techGate = TechGate.of(calendar)
        game.researchPace = ResearchPace.of(calendar)
    }

    /**
     * Puts my calendar's era gate and research pace on [game] (this land's game as shown, maybe a later copy), and counts
     * its research to now. Call it on the GL thread between turns. The science added.
     */
    fun installOn(game: GameInfo): Int {
        val calendar = calendar ?: return 0
        TechGate.of(calendar).install(game)
        game.researchPace = ResearchPace.of(calendar)
        return countResearch(game)
    }

    /** Counts [game]'s research to now, with the pace it has; the science added */
    fun countResearch(game: GameInfo): Int = serverTime?.let { ResearchClock.countTo(game, it.now()) } ?: 0

    /**
     * [game] (this land's game, or its copy with the next turn played) saved for sending, with the deliveries it holds.
     * Make it where [game] does not change meanwhile; deliveries added later are settled by a later save.
     */
    fun saveOf(game: GameInfo): LandSave {
        val era = runCatching { TechTransfer.eraIndex(game.getCurrentPlayerCivilization(), game.techGate) }.getOrDefault(-1)
        return LandSave(saves.incrementAndGet(), settled.toList(), OnlineLands.save(game), takenTribute, era, OnlineBarbarians.report(game))
    }
}

/**
 * A land saved for sending: [order] tells newer saves from older ones; [settled] are the deliveries [text] holds;
 * [tributeTaken] is all the gold taken out of the land's turns for my master since it was opened (the upload pays
 * what no stored save paid yet); [era] my gate era's index
 */
class LandSave(val order: Int, val settled: List<Long>, val text: String, val tributeTaken: Int = 0, val era: Int = -1,
               /** Barbarians left in the land: a home land's upload tells them (none left opens world fights) */
               val barbarians: BarbarianCount? = null)

/** How an upload of a land went */
sealed class LandAnswer {
    object Stored : LandAnswer()
    /** Stored meanwhile from elsewhere (another device, or units sent to a fight): reload it */
    object MovedOn : LandAnswer()
    /** A fight runs on the land: it is frozen until the fight ends */
    object UnderAttack : LandAnswer()
    /** The taker of the land's capital has not chosen yet: it is frozen until they do */
    class Waiting(val message: String) : LandAnswer()
    /** A newer save of the land was sent already: this one is dropped */
    object Superseded : LandAnswer()
    class Refused(val message: String) : LandAnswer()
    class NoConnection(val reason: String) : LandAnswer()
}

/**
 * Playing a land online, without a screen: open it, send it after every turn and when leaving, and add what comes
 * home from fights while it is open. Only this app writes the land; the server refuses an upload built on an old version.
 * [landId] is my own land, or a taken land I hold (its civ ID is the land's ID); either way the era gate is my calendar's.
 */
class OnlineLandPlay(private val client: OnlineClient, private val myId: Long, val landId: Long = myId) {
    private val isMine get() = landId == myId

    /** The land with my calendar's era gate; my own land the admin reset (none on the server) opens as a new starter land */
    suspend fun open(): OnlineResult<OpenLand> {
        val land = when (val result = client.land(landId)) {
            is OnlineResult.Ok -> result.value
            is OnlineResult.Refused -> if (result.status == 404 && isMine) when (val made = starterLand()) {
                is OnlineResult.Ok -> made.value
                is OnlineResult.Refused -> return made
                is OnlineResult.NoConnection -> return made
            } else return result
            is OnlineResult.NoConnection -> return result
        }
        val calendar = when (val result = client.myCalendar()) {
            is OnlineResult.Ok -> result.value
            is OnlineResult.Refused -> return result
            is OnlineResult.NoConnection -> return result
        }
        val open = OpenLand(OnlineLands.open(land), land.version, OnlineLands.settled(land))
        open.setCalendar(calendar)
        // no screen plays it yet
        open.installOn(open.game)
        return OnlineResult.Ok(open)
    }

    private suspend fun starterLand(): OnlineResult<Land> = when (val me = client.me()) {
        is OnlineResult.Ok -> OnlineLands.ensureMyLand(client, me.value)
        is OnlineResult.Refused -> me
        is OnlineResult.NoConnection -> me
    }

    /** My calendar as it is now, taken by [land] */
    suspend fun refreshCalendar(land: OpenLand): OnlineResult<MyCalendar> = taken(land, client.myCalendar())

    suspend fun useTimeMachine(land: OpenLand): OnlineResult<MyCalendar> = taken(land, client.useTimeMachine())

    suspend fun useAccelerator(land: OpenLand): OnlineResult<MyCalendar> = taken(land, client.useAccelerator())

    /** Research runs faster for a while; count the land's research to now first (GL thread), then [OpenLand.installOn] */
    suspend fun useResearchAccelerator(land: OpenLand): OnlineResult<MyCalendar> = taken(land, client.useResearchAccelerator())

    private fun taken(land: OpenLand, result: OnlineResult<MyCalendar>): OnlineResult<MyCalendar> {
        if (result is OnlineResult.Ok) land.setCalendar(result.value)
        return result
    }

    /**
     * A vassal's tribute for a turn of [land] played in [game]: [percent] of the gold gained since [goldBefore] is taken
     * out of it and carried by the land's next stored save (a refused one is reloaded, and the gold with it). The amount.
     */
    fun payTribute(land: OpenLand, game: GameInfo, goldBefore: Int, percent: Int): Int {
        if (!isMine) return 0
        val paid = Tribute.take(game.getCivilization(landId.toString()), goldBefore, percent)
        land.takenTribute += paid
        return paid
    }

    /** Sends [game] as [land]'s next version, with the deliveries it now holds */
    suspend fun upload(land: OpenLand, game: GameInfo): LandAnswer = uploadSaved(land, land.saveOf(game))

    /** Sends [save] (made by [OpenLand.saveOf]) as [land]'s next version, unless a newer save went out already */
    suspend fun uploadSaved(land: OpenLand, save: LandSave): LandAnswer = land.sending.withLock {
        if (save.order < land.newestSent) return@withLock LandAnswer.Superseded
        land.newestSent = save.order
        val tribute = (save.tributeTaken - land.paidTribute).coerceAtLeast(0)
        val result = if (isMine) client.putLand(save.text, land.version, save.settled, tribute,
            if (tribute > 0) OnlineLands.writeResult(PlayerFightResult(goldGained = tribute)) else null, save.era, save.barbarians)
            else client.putHeldLand(landId, save.text, land.version, save.settled)
        when (result) {
            is OnlineResult.Ok -> {
                land.version = result.value.version
                land.settled.removeAll(save.settled.toSet())
                land.paidTribute = maxOf(land.paidTribute, save.tributeTaken)
                LandAnswer.Stored
            }
            is OnlineResult.Refused -> when (result.status) {
                OnlineLands.underAttack -> if (result.message.startsWith("Waiting for")) LandAnswer.Waiting(result.message) else LandAnswer.UnderAttack
                409 -> LandAnswer.MovedOn
                else -> LandAnswer.Refused(result.message)
            }
            is OnlineResult.NoConnection -> LandAnswer.NoConnection(result.reason)
        }
    }

    /** Deliveries waiting on the server that [land] does not hold yet; a taken land gets none while open */
    suspend fun newDeliveries(land: OpenLand): OnlineResult<List<Delivery>> = if (!isMine) OnlineResult.Ok(emptyList())
    else when (val result = client.myDeliveries()) {
        is OnlineResult.Ok -> OnlineResult.Ok(result.value.filter { it.id !in land.added })
        is OnlineResult.Refused -> result
        is OnlineResult.NoConnection -> result
    }

    /** Adds [deliveries] to [game] (the game of [land]); the next upload settles them */
    fun addDeliveries(land: OpenLand, game: GameInfo, deliveries: List<Delivery>) {
        for (delivery in deliveries.filter { it.id !in land.added }) {
            FightResultApplier.deliver(game.getCivilization(landId.toString()), OnlineLands.readResult(delivery.result))
            land.added += delivery.id
            land.settled += delivery.id
        }
    }
}
