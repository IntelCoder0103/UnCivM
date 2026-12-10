package com.unciv.ui.screens.worldscreen.topbar

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.civilization.Civilization
import com.unciv.models.translations.tr
import com.unciv.ui.components.MayaCalendar
import com.unciv.ui.components.YearTextUtil
import com.unciv.ui.components.extensions.darken
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.setInkFor
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.victoryscreen.VictoryScreen
import com.unciv.ui.screens.worldscreen.WorldScreen

/** The turn and the year, on a small plate of the top bar's own background above the tile info and minimap at the
 *  bottom right. Owner 2026-12-09 (phone): "top bar is wrapped, can we put time (BC date) into somewhere else rather
 *  than top bar?". A click opens what the top bar's turn label opened: my land's calendar online, the Maya calendar,
 *  or the victory screen */
class TurnDateTable(private val worldScreen: WorldScreen) : Table() {
    private val label = "".toLabel()

    init {
        background = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/StatsTableOnly",
            tintColor = BaseScreen.skinStrings.skinConfig.baseColor.darken(0.5f))
        add(label).pad(6f, 14f, 8f, 14f)
        setInkFor("WorldScreen/TopBar/StatsTable")
        onClick {
            val land = worldScreen.land
            if (land != null) {
                land.openCalendar()
            } else if (worldScreen.selectedCiv.isLongCountDisplay()) {
                val gameInfo = worldScreen.selectedCiv.gameInfo
                MayaCalendar.openPopup(worldScreen, worldScreen.selectedCiv, gameInfo.getYear())
            } else {
                worldScreen.game.pushScreen { VictoryScreen(worldScreen) }
            }
        }
    }

    fun update(civInfo: Civilization) {
        // in my online land the year is my calendar's
        val year = worldScreen.land?.calendar?.year ?: civInfo.gameInfo.getYear()
        val yearText = YearTextUtil.toYearText(year, civInfo.isLongCountDisplay())
        label.setText(Fonts.turn + " " + civInfo.gameInfo.turns.tr() + " | " + yearText) // U+2004: Three-Per-Em Space
        pack()
    }
}
