package com.unciv.ui.screens.worldscreen.topbar

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.unciv.Constants
import com.unciv.logic.civilization.Civilization
import com.unciv.models.stats.Stats
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.colorFromRGB
import com.unciv.ui.components.extensions.setFontColor
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toStringSigned
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.ScalingTableWrapper
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.overviewscreen.EmpireOverviewCategories
import com.unciv.ui.screens.overviewscreen.EmpireOverviewScreen
import com.unciv.ui.screens.pickerscreens.PolicyPickerScreen
import com.unciv.ui.screens.pickerscreens.TechPickerScreen
import com.unciv.utils.Concurrency
import kotlin.math.ceil
import kotlin.math.roundToInt

class WorldScreenTopBarStats(topbar: WorldScreenTopBar) : ScalingTableWrapper() {

    /** The skin's one colour for the bar's text (Modern: the mock-up's cream), or null for each stat's own */
    private val skinText = skinTextColour()

    private val goldLabel = "0".toLabel(statInk(colorFromRGB(225, 217, 71), skinText), numberFontSize) // #ed1947
    private val goldPerTurnLabel = "+0"
        .toLabel(statInk(colorFromRGB(225, 217, 71), skinText), perTurnFontSize)

    private val scienceLabel = "0".toLabel(statInk(colorFromRGB(78, 140, 151), skinText), numberFontSize) // #4e8c97
    private val happinessLabel = "0".toLabel(fontSize = numberFontSize)
    private val cultureLabel = "0".toLabel(statInk(colorFromRGB(210, 94, 210), skinText), numberFontSize) // #d25ed2

    private val faithLabel = "0".toLabel(statInk(colorFromRGB(168, 196, 241), skinText), numberFontSize) // #a8c4f1
    private val faithPerTurnLabel = "+0"
        .toLabel(statInk(colorFromRGB(168, 196, 241), skinText), perTurnFontSize)

    private val happinessContainer = Group()

    // These are all to improve performance IE reduce update time (was 150 ms on my phone, which is a lot!)
    private val malcontentColor = colorFromRGB(239,83,80) // Color.valueOf("ef5350")
    private val happinessColor = colorFromRGB(92, 194, 77) // Color.valueOf("8cc24d")
    private val malcontentImage = statIcon("Malcontent").apply { setSize(defaultImageSize, defaultImageSize) }
    private val happinessImage = statIcon("Happiness").apply { setSize(defaultImageSize, defaultImageSize) }

    private val worldScreen = topbar.worldScreen


    companion object {
        const val defaultImageSize = 30f   // owner 2026-12-10: "can we make these icons bigger?" (was 20)
        /** Owner 2026-12-10: "and make numbers bigger" (were the default 18 and 14) */
        const val numberFontSize = 24
        const val perTurnFontSize = 18
        const val defaultHorizontalPad = 3f
        const val defaultTopPad = 2f   // was 8; owner: "so that top bar becomes slim"
        const val defaultBottomPad = 3f
        const val defaultImageBottomPad = 2f
        const val padRightBetweenStats = 20f
        /** Numbers sit this much lower in their cell (half of it shows): a label's box keeps room under the line for
         *  descenders, which digits don't use, so they stood above their icons (owner 2026-12-11 "fix vertical align") */
        const val numberDropPad = 8f

        /** A skin's top bar colours (its config's `skinColors`): the text, and the accent of the Overview divider */
        const val skinTextKey = "topBarText"
        const val skinAccentKey = "topBarAccent"
        /** Where a skin keeps its own stat icons for the bar (Modern: the silver ones recoloured gold) */
        const val skinIconFolder = "WorldScreen/TopBar/Icons/"

        fun skinTextColour(): Color? = skinColour(skinTextKey)
        fun skinAccentColour(): Color? = skinColour(skinAccentKey)
        private fun skinColour(key: String): Color? =
            if (BaseScreen.hasSkin) BaseScreen.skinStrings.skinConfig.skinColors[key] else null

        /** A stat number's colour: the skin's [skinText] if it has one, else the stat's [own]; a [warning] (unhappiness)
         *  keeps its own red either way */
        fun statInk(own: Color, skinText: Color?, warning: Boolean = false): Color =
            if (warning || skinText == null) own else skinText

        /** The skin's own picture of [stat] (at [skinLocation] + [skinIconFolder]) if [exists], else the game's */
        fun statIconPath(skinLocation: String, stat: String, exists: (String) -> Boolean): String =
            "$skinLocation$skinIconFolder$stat".takeIf(exists) ?: "StatIcons/$stat"

        fun statIcon(stat: String): Image = ImageGetter.getImage(
            if (BaseScreen.hasSkin) statIconPath(BaseScreen.skinStrings.skinLocation, stat, ImageGetter::imageExists)
            else "StatIcons/$stat")
    }

    init {
        isTransform = false

        defaults().pad(defaultTopPad, defaultHorizontalPad, defaultBottomPad, defaultHorizontalPad)

        fun addStat(
            icon: String,
            label: Label,
            noPad: Boolean = false,
            screenFactory: () -> BaseScreen?
        ) {
            val image = statIcon(icon)
            val action = {
                Concurrency.runOnGLThread { // To return event immediately - avoid ANR
                    // This is requited because pushScreen, the "regular" way we avoid ANRs on new screens,
                    //  only takes a non-nullable screen
                    val screen = screenFactory()
                    if (screen != null) worldScreen.game.pushScreen { screen }   
                }
                Unit // return type to fit onClick
            }
            label.onClick(action)
            image.onClick(action)
            add(image).padBottom(defaultImageBottomPad).size(defaultImageSize)
            add(label).padRight(if (noPad) 0f else padRightBetweenStats).padTop(numberDropPad)
        }

        fun addStat(
            icon: String,
            label: Label,
            overviewPage: EmpireOverviewCategories,
            noPad: Boolean = false
        ) = addStat(icon, label, noPad) {
            EmpireOverviewScreen(worldScreen.selectedGameView.civView, overviewPage)
        }

        fun addPerTurnLabel(label: Label) {
            add(label).padRight(padRightBetweenStats).padTop(numberDropPad)
                .height(numberFontSize.toFloat()).top()
        }


        addStat("Gold", goldLabel, EmpireOverviewCategories.Stats, true)
        addPerTurnLabel(goldPerTurnLabel)

        addStat("Science", scienceLabel) { TechPickerScreen(worldScreen.selectedGameView.civView.getCiv()) }

        val invokeResourcesPage = {
            worldScreen.openEmpireOverview(EmpireOverviewCategories.Resources)
        }
        happinessContainer.onClick(invokeResourcesPage)
        happinessLabel.onClick(invokeResourcesPage)
        add(happinessContainer).padBottom(defaultImageBottomPad).size(defaultImageSize)
        add(happinessLabel).padRight(padRightBetweenStats).padTop(numberDropPad)

        addStat("Culture", cultureLabel) {
            if (worldScreen.gameInfo.ruleset.policyBranches.isEmpty()) null
            else PolicyPickerScreen(worldScreen.selectedCiv, worldScreen.canChangeState)
        }

        if (worldScreen.gameInfo.isReligionEnabled()) {
            addStat("Faith", faithLabel, EmpireOverviewCategories.Religion, true)
            addPerTurnLabel(faithPerTurnLabel)
        }



    }


    fun update(civInfo: Civilization) {
        resetScale()

        val nextTurnStats = civInfo.stats.statsForNextTurn

        goldLabel.setText(civInfo.gold.tr())
        goldPerTurnLabel.setText(rateLabel(nextTurnStats.gold))

        scienceLabel.setText(rateLabel(nextTurnStats.science))

        happinessLabel.setText(getHappinessText(civInfo))

        if (civInfo.getHappiness() < 0) {
            happinessLabel.setFontColor(statInk(malcontentColor, skinText, warning = true))
            happinessContainer.clearChildren()
            happinessContainer.addActor(malcontentImage)
        } else {
            happinessLabel.setFontColor(statInk(happinessColor, skinText))
            happinessContainer.clearChildren()
            happinessContainer.addActor(happinessImage)
        }

        cultureLabel.setText(getCultureText(civInfo, nextTurnStats))

        faithLabel.setText(civInfo.religionManager.storedFaith.tr())
        faithPerTurnLabel.setText(rateLabel(nextTurnStats.faith))

        scaleToWidth(worldScreen.stage.width)
    }

    private fun getCultureText(civInfo: Civilization, nextTurnStats: Stats): String {
        var cultureString = rateLabel(nextTurnStats.culture)
        // kotlin Float division by Zero produces `Float.POSITIVE_INFINITY`, not an exception
        val turnsToNextPolicy = (civInfo.policies.getCultureNeededForNextPolicy() - civInfo.policies.storedCulture) / nextTurnStats.culture
        cultureString += when {
            turnsToNextPolicy <= 0f -> "\u2004(!)" // Can choose policy right now
            nextTurnStats.culture <= 0 -> "\u2004(${Fonts.infinity})" // when you start the game, you're not producing any culture
            else -> "\u2004(" + Fonts.turn + "\u2009" + ceil(turnsToNextPolicy).toInt().tr() + ")" // U+2004: Three-Per-Em Space, U+2009: Thin Space
        }
        return cultureString
    }

    private fun getHappinessText(civInfo: Civilization): String {
        var happinessText = civInfo.getHappiness().tr()
        val goldenAges = civInfo.goldenAges
        happinessText +=
            if (goldenAges.isGoldenAge())
                "    {GOLDEN AGE}(${goldenAges.turnsLeftForCurrentGoldenAge})".tr()
            else
                " (${goldenAges.storedHappiness.tr()}/${goldenAges.happinessRequiredForNextGoldenAge().tr()})"
        return happinessText
    }

    private fun rateLabel(value: Float): String {
        return if (value.roundToInt() == 0) "±0" else value.roundToInt().toStringSigned()
    }
}
