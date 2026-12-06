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

/** Pick the nation to play in the online world. The server places the player; the choice is permanent. */
class ChooseCountryScreen : PickerScreen() {
    private val online = game.settings.online
    private val grid = Table().apply { defaults().pad(6f) }
    private val cards = HashMap<String, Table>()
    private var chosen: Nation? = null

    init {
        setDefaultCloseAction()
        topTable.add("Choose your country".toLabel(fontSize = 30)).padTop(16f).padBottom(8f).row()
        topTable.add(grid).row()
        rightSideButton.setText("Choose a country".tr())
        rightSideButton.disable()
        rightSideButton.onClick { chosen?.let { confirm(it) } }
        loadNations()
    }

    private fun loadNations() {
        Concurrency.run("OnlineNations") {
            val result = OnlineEntry.client(online).nations()
            launchOnGLThread {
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
            touchable = Touchable.enabled
            onClick { select(nation) }
        }
    }

    private fun select(nation: Nation) {
        chosen = nation
        for ((name, card) in cards)
            card.background = if (name == nation.name) BaseScreen.skinStrings.getUiBackground("OnlineScreen/NationCardChosen", tintColor = Color.GOLD) else null
        descriptionLabel.setText("${nation.getLeaderDisplayName().tr()}\n${nation.uniqueName.tr()}")
        rightSideButton.setText("Choose [${nation.name}]".tr())
        rightSideButton.enable() // pick() only enables it on a world turn
    }

    private fun confirm(nation: Nation) {
        ConfirmPopup(this, "This choice is permanent. Choose [${nation.name}]?", "Choose", isConfirmPositive = true) {
            send(nation)
        }.open()
    }

    private fun send(nation: Nation) {
        rightSideButton.isDisabled = true
        Concurrency.run("OnlineChooseCountry") {
            val result = OnlineEntry.client(online).chooseCountry(nation.name)
            launchOnGLThread {
                if (game.screen !== this@ChooseCountryScreen) return@launchOnGLThread // the server has the choice; Online shows it next time
                rightSideButton.isDisabled = false
                when (result) {
                    is OnlineResult.Ok -> game.replaceCurrentScreen { OnlineEntry.worldScreen() }
                    is OnlineResult.Refused ->
                        if (result.status == 409) game.replaceCurrentScreen { OnlineEntry.worldScreen() } // chosen already, elsewhere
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
