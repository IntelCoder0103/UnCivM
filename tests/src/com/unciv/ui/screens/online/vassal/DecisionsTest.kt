package com.unciv.ui.screens.online.vassal

import com.unciv.logic.online.Choice
import com.unciv.logic.online.Decided
import com.unciv.models.metadata.OnlineSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class DecisionsTest {
    private fun decided(fightId: Long) = Decided(Choice(fightId, 2, 1, 0), "Vassal")
    private fun settings(user: String = "ana") = OnlineSettings().apply { username = user }

    @Test
    fun firstLookShowsNoOldDecisions() {
        val settings = settings()
        assertEquals(emptyList<Long>(), Decisions.toShow(listOf(decided(1)), settings).map { it.choice.fightId })
        assertEquals(listOf(4L), Decisions.toShow(listOf(decided(1), decided(4)), settings).map { it.choice.fightId })
    }

    @Test
    fun aDecisionShowsOnceEvenAfterARestart() {
        val settings = settings()
        Decisions.toShow(emptyList(), settings)
        assertEquals(listOf(5L), Decisions.toShow(listOf(decided(5)), settings).map { it.choice.fightId })
        assertEquals(emptyList<Long>(), Decisions.toShow(listOf(decided(5)), settings).map { it.choice.fightId })
    }

    @Test
    fun anotherAccountStartsAfresh() {
        val settings = settings()
        Decisions.toShow(emptyList(), settings)
        settings.username = "bob"
        assertEquals(emptyList<Long>(), Decisions.toShow(listOf(decided(7)), settings).map { it.choice.fightId })
    }
}
