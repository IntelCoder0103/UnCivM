package com.unciv.ui.screens.worldscreen.mainmenu

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.onLongPress
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.savescreens.LoadGameScreen
import com.unciv.ui.screens.online.land.LandMode
import com.unciv.ui.screens.victoryscreen.VictoryScreen
import com.unciv.ui.screens.worldscreen.WorldScreen

/** The in-game menu called from the "Hamburger" button top-left
 *
 *  Popup automatically opens as soon as it's initialized
 */
class WorldScreenMenuPopup(
    val worldScreen: WorldScreen,
    expertMode: Boolean = false
) : Popup(worldScreen, scrollable = Scrollability.All) {
    private var singleColumn = false
    private fun <T: Actor?> Cell<T>.nextColumn() {
        if (!singleColumn && column == 0) return
        row()
    }

    init {
        worldScreen.autoPlay.stopAutoPlay()
        defaults().fillX()

        val land = worldScreen.land
        val entries = entries(inFight = worldScreen.fight != null, inLand = land != null,
            onlineMultiplayer = worldScreen.gameInfo.gameParameters.isOnlineMultiplayer,
            showMusic = worldScreen.game.musicController.isMusicAvailable(), expertMode = expertMode)
        val buttonCount = entries.size + 1 // and Close

        val emptyPrefHeight = this.prefHeight
        var first = true
        for (entry in entries) {
            val cell = when (entry) {
                "World map" -> addButton(entry) { close(); land?.leave(LandMode.Leave.World) }
                // my online land is sent before leaving it
                "Main menu" -> addButton(entry) { if (land != null) { close(); land.leave(LandMode.Leave.MainMenu) } else worldScreen.game.goToMainMenu() }
                "Civilopedia" -> addButton(entry, KeyboardBinding.Civilopedia) { close(); worldScreen.openCivilopedia() }
                "Save game" -> addButton(entry, KeyboardBinding.SaveGame) { close(); worldScreen.openSaveGameScreen() }
                "Load game" -> addButton(entry, KeyboardBinding.LoadGame) { close(); worldScreen.game.pushScreen { LoadGameScreen() } }
                "Start new game" -> addButton(entry, KeyboardBinding.NewGame) { close(); worldScreen.openNewGameScreen() }
                "Victory status" -> addButton(entry, KeyboardBinding.VictoryScreen) {
                    close()
                    worldScreen.game.pushScreen { VictoryScreen(worldScreen) }
                }
                "Options" -> addButton(entry, KeyboardBinding.Options) { close(); worldScreen.openOptionsPopup() }.also {
                    it.actor.onLongPress {
                        close()
                        worldScreen.openOptionsPopup(withDebug = true)
                    }
                }
                "Music" -> addButton(entry, KeyboardBinding.MusicPlayer) { close(); WorldScreenMusicPopup(worldScreen).open(force = true) }
                "Developer Console" -> addButton(entry, KeyboardBinding.DeveloperConsole) { close(); worldScreen.openDeveloperConsole() }
                else -> addButton(entry) { close(); if (land != null) land.leave(LandMode.Leave.Exit) else Gdx.app.exit() }
                    .apply { actor.style = BaseScreen.skin.get("negative", TextButtonStyle::class.java) }
            }
            if (first) {
                first = false
                singleColumn = worldScreen.isCrampedPortrait() ||
                    2 * prefWidth > maxPopupWidth ||  // Very coarse: Assume width of translated "Main menu" is representative
                    buttonCount * (prefHeight - emptyPrefHeight) + emptyPrefHeight < maxPopupHeight
            }
            cell.nextColumn()
        }

        addCloseButton().run { colspan(if (singleColumn || column == 1) 1 else 2) }
        pack()

        open(force = true)
    }

    companion object {
        /**
         * The menu's entries before Close. In an online fight or land: no saving or loading (a retry for better luck), no
         * new game, no victory status; my land adds "World map" (back to the online world, the land sent first).
         */
        fun entries(inFight: Boolean, inLand: Boolean, onlineMultiplayer: Boolean, showMusic: Boolean, expertMode: Boolean): List<String> {
            val online = inFight || inLand
            val showSave = !onlineMultiplayer && !online
            return buildList {
                if (inLand) add("World map")
                add("Main menu")
                add("Civilopedia")
                if (showSave) add("Save game")
                if (!online) {
                    add("Load game")
                    add("Start new game")
                    add("Victory status")
                }
                add("Options")
                if (showMusic) add("Music")
                if (showSave && expertMode) add("Developer Console")
                add("Exit")
            }
        }
    }
}
