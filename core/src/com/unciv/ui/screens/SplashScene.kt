package com.unciv.ui.screens

import java.util.Calendar

/**
 * The start screen's three pictures, chosen by the phone's clock (owner 2026-12-15: keep all three, "per timer like
 * morning or evening"): the clear day, the red dusk (also at dawn) and the moonlit night, each with its title.
 */
enum class SplashScene(val scene: String, val title: String) {
    Day("Splash-Day.jpg", "SplashTitle-Navy.png"),
    Dusk("Splash-Dusk.jpg", "SplashTitle-Red.png"),
    Night("Splash-Night.jpg", "SplashTitle-Navy.png");

    companion object {
        /** The picture for an [hour] of the day, 0 to 23 */
        fun at(hour: Int) = when (hour) {
            in 7..16 -> Day
            5, 6, in 17..19 -> Dusk
            else -> Night
        }

        fun now() = at(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }
}
