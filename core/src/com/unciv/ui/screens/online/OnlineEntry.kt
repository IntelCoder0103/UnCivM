package com.unciv.ui.screens.online

import com.unciv.UncivGame
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineResult
import com.unciv.models.metadata.OnlineSettings
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.WaitingPopup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread

/** Where the Online button leads, from what the server says about the stored login */
enum class Destination { Login, ChooseCountry, World, NoConnection }

object OnlineEntry {
    /** Decides where to go. A login the server no longer knows is forgotten (the name is kept for the form). */
    suspend fun decide(client: OnlineClient, settings: OnlineSettings): Destination {
        if (settings.token.isEmpty()) return Destination.Login
        return when (val me = client.me()) {
            is OnlineResult.Ok -> if (me.value.nation == null) Destination.ChooseCountry else Destination.World
            is OnlineResult.Refused ->
                if (me.status == 401) {
                    settings.token = ""
                    Destination.Login
                } else Destination.NoConnection
            is OnlineResult.NoConnection -> Destination.NoConnection
        }
    }

    fun client(settings: OnlineSettings = UncivGame.Current.settings.online) = OnlineClient(settings.serverUrl, settings.token)

    /** Asks the server, then shows the right screen on top of [from] ([replace] swaps [from] out instead). */
    fun open(from: BaseScreen, replace: Boolean = false) {
        val game = UncivGame.Current
        val settings = game.settings.online
        val connecting = WaitingPopup(from, "Connecting...").apply { open(force = true) }
        Concurrency.run("OnlineEntry") {
            val destination = decide(client(settings), settings)
            launchOnGLThread {
                connecting.close()
                if (settings.token.isEmpty()) game.settings.save() // a forgotten login stays forgotten
                if (game.screen !== from) return@launchOnGLThread // the player left while we waited
                if (destination == Destination.NoConnection) {
                    NoConnectionPopup(from) { open(from, replace) }.open(force = true)
                    return@launchOnGLThread
                }
                val screen: () -> BaseScreen = when (destination) {
                    Destination.Login -> { { OnlineLoginScreen() } }
                    Destination.ChooseCountry -> { { ChooseCountryScreen() } }
                    else -> { { worldScreen() } }
                }
                if (replace) game.replaceCurrentScreen(screen) else game.pushScreen(getScreen = screen)
            }
        }
    }

    fun worldScreen(): BaseScreen = OnlineWorldScreen()

    /** From an online land or fight straight to the online world, with the main menu under it for Back. Leaving a land
     *  or fight means the login and country are known already; the world screen shows its own "no connection". */
    fun backToWorld() = UncivGame.Current.goToScreenOverMainMenu { worldScreen() }
}
