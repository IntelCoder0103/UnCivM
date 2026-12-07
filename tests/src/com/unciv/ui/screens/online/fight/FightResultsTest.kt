package com.unciv.ui.screens.online.fight

import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.WorldSettings
import com.unciv.models.metadata.OnlineSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class FightResultsTest {
    private fun fight(id: Long, state: String = "Ended") =
        FightInfo(id, 1, state, 3, 1, 0, 2, emptyList(), WorldSettings(), "The defence won.")

    private fun settings(user: String = "ana") = OnlineSettings().apply { username = user }

    @Test
    fun firstLookShowsNoOldResults() {
        val settings = settings()
        assertEquals(emptyList<Long>(), FightResults.toShow(listOf(fight(1), fight(2), fight(3, "Running")), settings).map { it.id })
        // a fight that ends after that shows
        assertEquals(listOf(3L), FightResults.toShow(listOf(fight(1), fight(2), fight(3)), settings).map { it.id })
    }

    @Test
    fun aResultShowsOnceEvenAfterARestart() {
        val settings = settings()
        FightResults.toShow(listOf(fight(5, "Running")), settings)
        assertEquals(listOf(5L), FightResults.toShow(listOf(fight(5)), settings).map { it.id })
        // the settings are what a restart keeps
        assertEquals(emptyList<Long>(), FightResults.toShow(listOf(fight(5)), settings).map { it.id })
    }

    @Test
    fun anotherAccountStartsAfresh() {
        val settings = settings()
        FightResults.toShow(listOf(fight(5, "Running")), settings)
        settings.username = "bob"
        assertEquals(emptyList<Long>(), FightResults.toShow(listOf(fight(7)), settings).map { it.id })
    }

    @Test
    fun onlyTheLastTwentyAreKept() {
        val settings = settings()
        FightResults.toShow(emptyList(), settings)
        // newest first, as the server lists them
        FightResults.toShow((30L downTo 1L).map { fight(it) }, settings)
        assertEquals((11L..30L).toList(), settings.shownResults)
        assertEquals(emptyList<Long>(), FightResults.toShow((30L downTo 21L).map { fight(it) }, settings).map { it.id })
    }

    @Test
    fun aResultSeenOnTheFightScreenDoesNotShowAgainOnTheWorld() {
        val settings = settings()
        FightResults.toShow(listOf(fight(5, "Running")), settings)
        // the fight screen showed fight 5's result when it ended there
        FightResults.markShown(5, settings)
        assertEquals(emptyList<Long>(), FightResults.toShow(listOf(fight(5)), settings).map { it.id })
    }
}
