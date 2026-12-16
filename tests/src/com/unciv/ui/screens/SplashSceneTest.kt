package com.unciv.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class SplashSceneTest {
    @Test
    fun theDaySceneShowsFromSevenToFive() {
        for (hour in 7..16) assertEquals("hour $hour", SplashScene.Day, SplashScene.at(hour))
    }

    @Test
    fun theRedDuskShowsAtDawnAndInTheEvening() {
        for (hour in listOf(5, 6, 17, 18, 19)) assertEquals("hour $hour", SplashScene.Dusk, SplashScene.at(hour))
    }

    @Test
    fun theNightShowsFromEightToFive() {
        for (hour in listOf(20, 21, 22, 23, 0, 1, 2, 3, 4)) assertEquals("hour $hour", SplashScene.Night, SplashScene.at(hour))
    }

    @Test
    fun theRedSceneHasTheRedTitleAndTheOthersTheNavyOne() {
        assertEquals("SplashTitle-Red.png", SplashScene.Dusk.title)
        assertEquals("SplashTitle-Navy.png", SplashScene.Day.title)
        assertEquals("SplashTitle-Navy.png", SplashScene.Night.title)
    }
}
