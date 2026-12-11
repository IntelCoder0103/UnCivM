package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import com.unciv.logic.online.Login
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineResult
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.enable
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.ButtonPurpose
import com.unciv.ui.components.input.KeyCharAndCode
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.UncivTextField
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread

/**
 * Log in or register on the online server. The server's own words explain any refusal.
 * A painted valley behind a dark plate holding the form; Close in the top-left corner (no picker bottom bar: owner,
 * 10 Dec 2026, "what is the need of bottom field?").
 */
class OnlineLoginScreen : BaseScreen() {
    companion object {
        /** In ExtraImages; painted by Codex, the owner's pick B4 "valley at dawn" */
        const val backgroundFile = "OnlineLoginBackground.jpg"
        /** The plate under the form: dark enough that its light text reads at 7:1 over any part of the painting */
        val plateColor = Color(30 / 255f, 24 / 255f, 20 / 255f, 0.88f)
        private val plateEdge = Color(150 / 255f, 110 / 255f, 60 / 255f, 1f)
    }

    private val online = game.settings.online
    private val nameField = UncivTextField("Name", online.username)
    private val passwordField = UncivTextField("Password").apply { isPasswordMode = true; setPasswordCharacter('*') }
    private val serverField = UncivTextField("Server", online.serverUrl)
    private val message = "".toLabel(Color.ORANGE).apply { wrap = true; setAlignment(Align.center) }
    private val loginButton = "Log in".toTextButton()
    private val registerButton = "Register".toTextButton()
    /** Loaded outside the atlas, so freed with the screen */
    private lateinit var backgroundTexture: Texture

    init {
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
        // the painting covers the screen, cut at the edges rather than stretched
        val painting = ImageGetter.getExternalImage(backgroundFile).apply { setScaling(Scaling.fill); setFillParent(true) }
        backgroundTexture = (painting.drawable as TextureRegionDrawable).region.texture
        stage.addActor(painting)

        val shape = skinStrings.roundedEdgeRectangleMidShape
        val plate = Table().apply {
            background = skinStrings.getUiBackground("OnlineLoginScreen/Plate", shape, plateColor)
            pad(12f, 24f, 16f, 24f)
            add(form)
        }
        val edge = Table().apply {
            background = skinStrings.getUiBackground("OnlineLoginScreen/PlateEdge", shape, plateEdge)
            pad(3f)
            add(plate)
        }
        val closeButton = "Close".toTextButton(ButtonPurpose.Leave.style())
        closeButton.onActivation { game.popScreen() }
        closeButton.keyShortcuts.add(KeyCharAndCode.BACK)

        val layout = Table().apply { setFillParent(true) }
        layout.add(closeButton).top().left().pad(16f).row()
        layout.add(edge).expand().center().padBottom(40f)
        stage.addActor(layout)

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

    override fun dispose() {
        backgroundTexture.dispose()
        super.dispose()
    }

    private fun setBusy(busy: Boolean) {
        for (button in listOf<TextButton>(loginButton, registerButton)) if (busy) button.disable() else button.enable()
    }
}
