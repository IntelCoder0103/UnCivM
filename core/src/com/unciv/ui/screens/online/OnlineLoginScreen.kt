package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.utils.Align
import com.unciv.logic.online.Login
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineResult
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.enable
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.UncivTextField
import com.unciv.ui.screens.pickerscreens.PickerScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread

/** Log in or register on the online server. The server's own words explain any refusal. */
class OnlineLoginScreen : PickerScreen() {
    private val online = game.settings.online
    private val nameField = UncivTextField("Name", online.username)
    private val passwordField = UncivTextField("Password").apply { isPasswordMode = true; setPasswordCharacter('*') }
    private val serverField = UncivTextField("Server", online.serverUrl)
    private val message = "".toLabel(Color.ORANGE).apply { wrap = true; setAlignment(Align.center) }
    private val loginButton = "Log in".toTextButton()
    private val registerButton = "Register".toTextButton()

    init {
        setDefaultCloseAction()
        rightSideButton.isVisible = false

        val form = Table().apply { defaults().pad(8f) }
        form.add("Online".toLabel(fontSize = 30)).colspan(2).padBottom(20f).row()
        form.add("Name".toLabel()).right()
        form.add(nameField).width(360f).row()
        form.add("Password".toLabel()).right()
        form.add(passwordField).width(360f).row()
        form.add(message).colspan(2).width(440f).row()
        val buttons = Table().apply { defaults().pad(8f).minWidth(160f) }
        buttons.add(loginButton)
        buttons.add(registerButton)
        form.add(buttons).colspan(2).padTop(12f).row()
        form.add("Server".toLabel(fontSize = 16)).right().padTop(30f)
        form.add(serverField).width(360f).padTop(30f).row()
        topTable.add(form).expand().center()

        loginButton.onClick { send { client, name, password -> client.login(name, password) } }
        registerButton.onClick { send { client, name, password -> client.register(name, password) } }
        stage.keyboardFocus = if (online.username.isEmpty()) nameField else passwordField
    }

    private fun send(call: suspend (OnlineClient, String, String) -> OnlineResult<Login>) {
        val name = nameField.text.trim()
        val password = passwordField.text
        online.serverUrl = serverField.text.trim().ifEmpty { online.serverUrl }
        setBusy(true)
        message.setText("")
        Concurrency.run("OnlineLogin") {
            val result = call(OnlineClient(online.serverUrl), name, password)
            launchOnGLThread {
                if (game.screen !== this@OnlineLoginScreen) {
                    // left while waiting: keep a new login, but do not move whatever screen is shown now
                    if (result is OnlineResult.Ok) { online.username = name; online.token = result.value.token; game.settings.save() }
                    return@launchOnGLThread
                }
                setBusy(false)
                when (result) {
                    is OnlineResult.Ok -> {
                        online.username = name
                        online.token = result.value.token
                        game.settings.save()
                        OnlineEntry.open(this@OnlineLoginScreen, replace = true)
                    }
                    is OnlineResult.Refused -> message.setText(result.message)
                    is OnlineResult.NoConnection -> NoConnectionPopup(this@OnlineLoginScreen) { send(call) }.open(force = true)
                }
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        for (button in listOf<TextButton>(loginButton, registerButton)) if (busy) button.disable() else button.enable()
    }
}
