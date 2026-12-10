package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.online.OnlineResult
import com.unciv.models.ruleset.RulesetCache
import com.unciv.models.ruleset.nation.Nation
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.enable
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.input.onClick
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.pickerscreens.PickerScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread

/**
 * Pick the nation to play in the online world. The server places the player. With [changingFrom] (my nation now), the
 * player pays gems for another one instead: the server takes them and the land becomes that nation when next opened.
 */
class ChooseCountryScreen(private val changingFrom: String? = null) : PickerScreen() {
    private val online = game.settings.online
    /** The gems a change costs, as the server last said (null: not known) */
    private var price: Int? = null
    private val priceLabel = "".toLabel(Color.LIGHT_GRAY, 18)
    private val grid = Table().apply { defaults().pad(6f) }
    private val cards = HashMap<String, Table>()
    private var chosen: Nation? = null

    init {
        setDefaultCloseAction()
        val title = if (changingFrom == null) "Choose your country" else "Change your country"
        topTable.add(title.toLabel(fontSize = 30)).padTop(16f).padBottom(8f).row()
        if (changingFrom != null) topTable.add(priceLabel).padBottom(8f).row()
        topTable.add(grid).row()
        rightSideButton.setText("Choose a country".tr())
        rightSideButton.disable()
        rightSideButton.onClick { chosen?.let { confirm(it) } }
        loadNations()
    }

    private fun loadNations() {
        Concurrency.run("OnlineNations") {
            val client = OnlineEntry.client(online)
            val result = client.nations()
            // what a change costs and what I have, for the line under the title
            val settings = if (changingFrom == null) null else client.settings()
            val calendar = if (changingFrom == null) null else client.myCalendar()
            launchOnGLThread {
                if (settings is OnlineResult.Ok) {
                    price = settings.value.countryChangeGems
                    val gems = (calendar as? OnlineResult.Ok)?.value?.gems
                    priceLabel.setText(if (gems == null) "Changing costs [${price}] gems".tr()
                        else "Changing costs [${price}] gems. You have [$gems].".tr())
                }
                if (game.screen !== this@ChooseCountryScreen) return@launchOnGLThread
                when (result) {
                    is OnlineResult.Ok -> showNations(result.value)
                    is OnlineResult.Refused -> message(result.message)
                    is OnlineResult.NoConnection -> NoConnectionPopup(this@ChooseCountryScreen, onBack = { game.popScreen() }) { loadNations() }.open(force = true)
                }
            }
        }
    }

    private fun showNations(names: List<String>) {
        val ruleset = RulesetCache.getVanillaRuleset()
        grid.clear()
        cards.clear()
        val columns = if (stage.width > stage.height) 5 else 3
        names.mapNotNull { ruleset.nations[it] }.forEachIndexed { index, nation ->
            val card = card(nation)
            cards[nation.name] = card
            grid.add(card).fill()
            if (index % columns == columns - 1) grid.row()
        }
    }

    private fun card(nation: Nation): Table {
        val inner = Table().apply {
            background = BaseScreen.skinStrings.getUiBackground("OnlineScreen/NationCard", tintColor = nation.getOuterColor())
            pad(8f)
            add(ImageGetter.getNationPortrait(nation, 50f)).padRight(8f)
            add(Table().apply {
                left()
                add(nation.name.toLabel(nation.getInnerColor(), 20, hideIcons = true)).left().row()
                add(nation.leaderName.toLabel(nation.getInnerColor(), 15, hideIcons = true)).left()
            }).growX()
        }
        return Table().apply {
            pad(3f)
            add(inner).width(210f).minHeight(70f)
            if (nation.name == changingFrom) {
                // my nation now: shown, not chosen
                color.a = 0.35f
                touchable = Touchable.disabled
            } else {
                touchable = Touchable.enabled
                onClick { select(nation) }
            }
        }
    }

    private fun select(nation: Nation) {
        chosen = nation
        for ((name, card) in cards)
            card.background = if (name == nation.name) BaseScreen.skinStrings.getUiBackground("OnlineScreen/NationCardChosen", tintColor = Color.GOLD) else null
        descriptionLabel.setText("${nation.getLeaderDisplayName().tr()}\n${nation.uniqueName.tr()}")
        rightSideButton.setText((if (changingFrom == null) "Choose [${nation.name}]" else "Change to [${nation.name}]").tr())
        rightSideButton.enable() // pick() only enables it on a world turn
    }

    private fun confirm(nation: Nation) {
        val question = when {
            changingFrom == null -> "Choose [${nation.name}]? You can change it later for gems."
            price == null -> "Change to [${nation.name}]?"
            else -> "Change to [${nation.name}] for [$price] gems?"
        }
        ConfirmPopup(this, question, if (changingFrom == null) "Choose" else "Change", isConfirmPositive = true) {
            send(nation)
        }.open()
    }

    private fun send(nation: Nation) {
        rightSideButton.isDisabled = true
        Concurrency.run("OnlineChooseCountry") {
            val client = OnlineEntry.client(online)
            val result = if (changingFrom == null) client.chooseCountry(nation.name) else client.changeCountry(nation.name)
            launchOnGLThread {
                if (game.screen !== this@ChooseCountryScreen) return@launchOnGLThread // the server has the choice; Online shows it next time
                rightSideButton.isDisabled = false
                when (result) {
                    is OnlineResult.Ok -> if (changingFrom == null) game.replaceCurrentScreen { OnlineEntry.worldScreen() } else {
                        // back to a fresh world map: its loading converts and uploads my land
                        game.popScreen()
                        game.replaceCurrentScreen { OnlineEntry.worldScreen() }
                    }
                    is OnlineResult.Refused ->
                        if (result.status == 409 && changingFrom == null) game.replaceCurrentScreen { OnlineEntry.worldScreen() } // chosen already, elsewhere
                        else message(result.message)
                    is OnlineResult.NoConnection -> NoConnectionPopup(this@ChooseCountryScreen) { send(nation) }.open(force = true)
                }
            }
        }
    }

    private fun message(text: String) = Popup(this).apply {
        addGoodSizedLabel(text).row()
        addCloseButton()
        open(force = true)
    }
}
