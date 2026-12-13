package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Container
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling
import com.unciv.logic.online.OnlineResult
import com.unciv.models.ruleset.RulesetCache
import com.unciv.models.ruleset.nation.Nation
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.enable
import com.unciv.ui.components.ButtonPurpose
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.KeyCharAndCode
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.popups.Popup
import com.unciv.ui.components.widgets.AutoScrollPane
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread

/**
 * Pick the nation to play in the online world. The server places the player. With [changingFrom] (my nation now), the
 * player pays gems for another one instead: the server takes them and the land becomes that nation when next opened.
 *
 * Owner 2026-12-10: "improve country selection screen.. add background, and enhance icon"; picked C2 of Codex mock-ups
 * (the war table painting, shield emblems) with G1 golden filigree card frames. The cards fit the screen's width and
 * scroll; the chosen country and its button sit in a bar at the bottom.
 */
class ChooseCountryScreen(private val changingFrom: String? = null) : BaseScreen() {
    companion object {
        /** In ExtraImages; painted by Codex */
        const val backgroundFile = "OnlineCountryBackground.jpg"
        const val cardWidth = 210f
        const val cardGap = 12f
        const val sideMargin = 20f
        /** A painted emblem's size on a card: as wide as the card's emblem cell, its rim included */
        const val emblemSize = 36f
        /** The plates over the painting (title, bottom bar): light text on them reads at 7:1 anywhere on it */
        val plateColor = Color(30 / 255f, 24 / 255f, 20 / 255f, 0.94f)
        private val plateEdge = Color(150 / 255f, 110 / 255f, 60 / 255f, 1f)
        private val light = Color(250 / 255f, 240 / 255f, 220 / 255f, 1f)
        private val lightSoft = Color(205 / 255f, 192 / 255f, 172 / 255f, 1f)

        /** As many card columns as fit [stageWidth], two to five (25 countries make five even rows) */
        fun columnsFor(stageWidth: Float): Int = ((stageWidth - 2 * sideMargin) / (cardWidth + cardGap)).toInt().coerceIn(2, 5)
    }

    private val online = game.settings.online
    /** The gems a change costs, as the server last said (null: not known) */
    private var price: Int? = null
    private val priceLabel = "".toLabel(lightSoft, 18)
    private val grid = Table()
    private val cards = HashMap<String, Table>()
    private var chosen: Nation? = null
    private val chosenEmblem = Table()
    private val chosenName = "Tap a country".toLabel(light, 22, hideIcons = true)
    private val chosenDetail = "".toLabel(lightSoft, 16, hideIcons = true)
    private val chooseButton = "Choose a country".toTextButton(ButtonPurpose.Confirm.style())
    /** Loaded outside the atlas, so freed with the screen */
    private val backgroundTexture: Texture

    init {
        // the painting covers the screen, cut at the edges rather than stretched
        val painting = ImageGetter.getExternalImage(backgroundFile).apply { setScaling(Scaling.fill); setFillParent(true) }
        backgroundTexture = (painting.drawable as TextureRegionDrawable).region.texture
        stage.addActor(painting)

        val closeButton = "Close".toTextButton(ButtonPurpose.Leave.style())
        closeButton.onActivation { game.popScreen() }
        closeButton.keyShortcuts.add(KeyCharAndCode.BACK)

        val title = if (changingFrom == null) "Choose your country" else "Change your country"
        val titlePlate = plate(Table().apply {
            pad(4f, 24f, 6f, 24f)
            add(title.toLabel(light, 30)).row()
            if (changingFrom != null) add(priceLabel)
        })
        val top = Table()
        top.add(closeButton).left().width(closeButton.prefWidth)
        top.add(titlePlate).expandX().center()
        top.add().width(closeButton.prefWidth)

        grid.defaults().pad(cardGap / 2)
        val scroll = AutoScrollPane(grid).apply { setScrollingDisabled(true, false); fadeScrollBars = false }

        chooseButton.disable()
        chooseButton.onClick { chosen?.let { confirm(it) } }
        val bottom = plate(Table().apply {
            pad(8f, 16f, 8f, 16f)
            add(chosenEmblem).size(40f, 48f).padRight(14f)
            add(Table().apply {
                left()
                add(chosenName).left().row()
                add(chosenDetail).left()
            }).growX()
            add(chooseButton).minWidth(200f)
        })

        val layout = Table().apply { setFillParent(true); pad(12f, sideMargin, 12f, sideMargin) }
        layout.add(top).growX().row()
        layout.add(scroll).grow().padTop(8f).padBottom(8f).row()
        layout.add(bottom).growX()
        stage.addActor(layout)
        loadNations()
    }

    /** [content] on a dark plate with a thin bronze edge, as on the log-in screen */
    private fun plate(content: Table): Table {
        val shape = skinStrings.roundedEdgeRectangleMidShape
        content.background = skinStrings.getUiBackground("OnlineLoginScreen/Plate", shape, plateColor)
        return Table().apply {
            background = skinStrings.getUiBackground("OnlineLoginScreen/PlateEdge", shape, plateEdge)
            pad(2f)
            add(content).grow()
        }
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
        val columns = columnsFor(stage.width)
        names.mapNotNull { ruleset.nations[it] }.forEachIndexed { index, nation ->
            val card = card(nation)
            cards[nation.name] = card
            grid.add(card).fill()
            if (index % columns == columns - 1) grid.row()
        }
    }

    /** The nation's painted emblem (owner 2026-12-11) when it has one; else its symbol in its colours on the painted
     *  bronze shield; skins without the shield show the round portrait */
    private fun emblem(nation: Nation, height: Float): Actor {
        if (ImageGetter.imageExists("NationPortraits/${nation.name}"))
            return ImageGetter.getNationPortrait(nation, emblemSize)
        val rim = skinStrings.getUiImageLocation("OnlineScreen/NationShield")
        val field = skinStrings.getUiImageLocation("OnlineScreen/NationShieldField")
        if (rim == null || field == null) return ImageGetter.getNationPortrait(nation, height)
        val rimImage = ImageGetter.getImage(rim)
        val width = height * rimImage.width / rimImage.height
        val glyph = ImageGetter.getImage("NationIcons/${nation.name}").apply { color = nation.getInnerColor() }
        return Stack(
            ImageGetter.getImage(field).apply { color = nation.getOuterColor() },
            rimImage,
            Container(glyph).size(width * 0.74f).center(),
        ).apply { setSize(width, height) }
    }

    private fun card(nation: Nation): Table {
        val inner = Table().apply {
            // the golden filigree frame: the skin gives it its own colours; other skins show a dark card
            background = skinStrings.getUiBackground("OnlineScreen/NationCard", tintColor = plateColor)
            // the nation's colour as a strip just inside the frame's left side
            add(ImageGetter.getWhiteDot().apply { color = nation.getOuterColor() }).width(4f).height(44f).padLeft(-5f).padRight(7f)
            add(emblem(nation, 48f)).size(40f, 48f).padRight(10f)
            add(Table().apply {
                left()
                add(nation.name.toLabel(light, 20, hideIcons = true)).left().row()
                add(nation.leaderName.toLabel(lightSoft, 15, hideIcons = true)).left()
            }).growX()
        }
        return Table().apply {
            pad(3f)
            add(inner).width(cardWidth - 6f).minHeight(70f)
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
            card.background = if (name == nation.name) skinStrings.getUiBackground("OnlineScreen/NationCardChosen", tintColor = Color.GOLD) else null
        chosenEmblem.clear()
        chosenEmblem.add(emblem(nation, 48f)).size(40f, 48f)
        chosenName.setText("${nation.name.tr(hideIcons = true)} — ${nation.leaderName.tr(hideIcons = true)}")
        chosenDetail.setText(nation.uniqueName.tr(hideIcons = true))
        chooseButton.setText((if (changingFrom == null) "Choose [${nation.name}]" else "Change to [${nation.name}]").tr(hideIcons = true))
        chooseButton.enable()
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
        chooseButton.isDisabled = true
        Concurrency.run("OnlineChooseCountry") {
            val client = OnlineEntry.client(online)
            val result = if (changingFrom == null) client.chooseCountry(nation.name) else client.changeCountry(nation.name)
            launchOnGLThread {
                if (game.screen !== this@ChooseCountryScreen) return@launchOnGLThread // the server has the choice; Online shows it next time
                chooseButton.isDisabled = false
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

    override fun dispose() {
        backgroundTexture.dispose()
        super.dispose()
    }

    private fun message(text: String) = Popup(this).apply {
        addGoodSizedLabel(text).row()
        addCloseButton()
        open(force = true)
    }
}
