package com.unciv.logic.online

import com.unciv.logic.GameInfo
import com.unciv.logic.online.fight.FightResultApplier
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

    /**
     * [game] (this land's game, or its copy with the next turn played) saved for sending, with the deliveries it holds.
     * Make it where [game] does not change meanwhile; deliveries added later are settled by a later save.
     */
    fun saveOf(game: GameInfo) = LandSave(saves.incrementAndGet(), settled.toList(), OnlineLands.save(game))
}

/** A land saved for sending: [order] tells newer saves from older ones; [settled] are the deliveries [text] holds */
class LandSave(val order: Int, val settled: List<Long>, val text: String)

/** How an upload of a land went */
sealed class LandAnswer {
    object Stored : LandAnswer()
    /** Stored meanwhile from elsewhere (another device, or units sent to a fight): reload it */
    object MovedOn : LandAnswer()
    /** A fight runs on the land: it is frozen until the fight ends */
    object UnderAttack : LandAnswer()
    /** A newer save of the land was sent already: this one is dropped */
    object Superseded : LandAnswer()
    class Refused(val message: String) : LandAnswer()
    class NoConnection(val reason: String) : LandAnswer()
}

/**
 * Playing my own land online, without a screen: open it, send it after every turn and when leaving, and add what comes
 * home from fights while it is open. Only this app writes the land; the server refuses an upload built on an old version.
 */
class OnlineLandPlay(private val client: OnlineClient, private val myId: Long) {
    suspend fun open(): OnlineResult<OpenLand> = when (val result = client.land(myId)) {
        is OnlineResult.Ok -> OnlineResult.Ok(OpenLand(OnlineLands.open(result.value), result.value.version, OnlineLands.settled(result.value)))
        is OnlineResult.Refused -> result
        is OnlineResult.NoConnection -> result
    }

    /** Sends [game] as [land]'s next version, with the deliveries it now holds */
    suspend fun upload(land: OpenLand, game: GameInfo): LandAnswer = uploadSaved(land, land.saveOf(game))

    /** Sends [save] (made by [OpenLand.saveOf]) as [land]'s next version, unless a newer save went out already */
    suspend fun uploadSaved(land: OpenLand, save: LandSave): LandAnswer = land.sending.withLock {
        if (save.order < land.newestSent) return@withLock LandAnswer.Superseded
        land.newestSent = save.order
        when (val result = client.putLand(save.text, land.version, save.settled)) {
            is OnlineResult.Ok -> {
                land.version = result.value.version
                land.settled.removeAll(save.settled.toSet())
                LandAnswer.Stored
            }
            is OnlineResult.Refused -> when (result.status) {
                OnlineLands.underAttack -> LandAnswer.UnderAttack
                409 -> LandAnswer.MovedOn
                else -> LandAnswer.Refused(result.message)
            }
            is OnlineResult.NoConnection -> LandAnswer.NoConnection(result.reason)
        }
    }

    /** Deliveries waiting on the server that [land] does not hold yet */
    suspend fun newDeliveries(land: OpenLand): OnlineResult<List<Delivery>> = when (val result = client.myDeliveries()) {
        is OnlineResult.Ok -> OnlineResult.Ok(result.value.filter { it.id !in land.added })
        is OnlineResult.Refused -> result
        is OnlineResult.NoConnection -> result
    }

    /** Adds [deliveries] to [game] (the game of [land]); the next upload settles them */
    fun addDeliveries(land: OpenLand, game: GameInfo, deliveries: List<Delivery>) {
        for (delivery in deliveries.filter { it.id !in land.added }) {
            FightResultApplier.deliver(game.getCivilization(myId.toString()), OnlineLands.readResult(delivery.result))
            land.added += delivery.id
            land.settled += delivery.id
        }
    }
}
