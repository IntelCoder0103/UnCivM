package com.unciv.ui.screens.worldscreen.topbar

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.Container
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.logic.civilization.Civilization
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.center
import com.unciv.ui.components.extensions.darken
import com.unciv.ui.components.extensions.setFontSize
import com.unciv.ui.components.extensions.setFontColor
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.ClickableCircle
import com.unciv.ui.components.applyInk
import com.unciv.ui.components.setInkFor
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.input.onRightClick
import com.unciv.ui.images.ButtonIcons
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.overviewscreen.EmpireOverviewCategories
import com.unciv.ui.screens.worldscreen.BackgroundActor
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.mainmenu.WorldScreenMenuPopup
import kotlin.math.max


/**
 * Table consisting of the menu button, current civ, some stats and the overview button for the top of [WorldScreen].
 *
 * Calling [update] will refresh content and layout, and place the Table on the top edge of the stage, filling its width.
 *
 * [update] will also attempt geometry optimization:
 *  * When there's enough room, the top bar has the stats row ([WorldScreenTopBarStats]) and the resources
 *      row ([WorldScreenTopBarResources]), and the selected-civ ([SelectedCivilizationTable]) and overview
 *      ([OverviewAndSupplyTable]) button elements are overlaid (floating, not in a Cell) to the left and right.
 *  * When screen space gets cramped (low resolution or portrait mode) and one of the overlaid elements would
 *      cover parts of the stats and/or resources lines, we move them down accordingly - below the stats line
 *      if the resources still have enough room, below both otherwise.
 *  * But the elements should have a background - this is done with "filler cells". This Table is now 3x3,
 *      with the stats line as colspan(3) in the top row, resources also colspan(3) in the second row,
 *      and the third row is filler - empty - filler. These fillers do a background with just one rounded
 *      corner - bottom and to the screen center. The middle cell of that row has no actor and expands,
 *      and since the entire Table is Touchable.childrenOnly, completely transparent to the map below.
 *
 * Table layout in the "cramped" case:
 * ```
 * +----------------------------------------+
 * | WorldScreenTopBarStats      colspan(3) |
 * +----------------------------------------+
 * | WorldScreenTopBarResources  colspan(3) |
 * +----------------------------------------+
 * | Filler |    transparent!!!    | Filler |
 * +--------╝                      ╚--------+
 * ```
 * Reminder: Not the `Table`, the `Cell` actors (all except the transparent one) have the background.
 * To avoid gaps, _no_ padding except inside the cell actors, and all actors need to _fill_ their cell.
 */

//region Fields
class WorldScreenTopBar(internal val worldScreen: WorldScreen) : Table() {

    private val statsTable = WorldScreenTopBarStats(this)
    private val resourceTable = WorldScreenTopBarResources(this)
    private val selectedCivTable = SelectedCivilizationTable(worldScreen)
    private val overviewButton = OverviewAndSupplyTable(worldScreen)
    private val leftFiller: BackgroundActor
    private val rightFiller: BackgroundActor
    private var baseHeight = 0f
    private val statsBackground: Drawable?
    private val statsOnlyBackground: Drawable?
    private val resourceBackground: Drawable?
    /** The stats and the resources on one row, while both fit */
    private val oneRow = Table()

    companion object {
        /** Owner 2026-12-10: "make menu icon smaller, and darker" (was 36) */
        const val menuIconSize = 24f
        /** The nation's emblem beside its name: bigger than the stat icons, as the mock-up (owner 2026-12-11, was 25) */
        const val nationIconSize = 34f
        /** The flat menu glyph, which takes the bar's dark ink (a redrawn metal icon keeps its own colours) */
        fun menuIconName(exists: (String) -> Boolean): String = ButtonIcons.flatName("OtherIcons/MenuIcon", exists)
        /** Overview as a text link (owner: "maybe we can use text button rather than contained", picked S2) */
        const val overviewFontSize = 22

        /** When the "fillers" are used, this is added to the required height, alleviating the "gap" problem a little. */
        const val gapFillingExtraHeight = 1f

        /** The civ's name sits on the stats row and takes its ink; in a fight that row is hidden and the name sits on
         *  the dark map, so it stays white */
        fun civNameInk(inFight: Boolean, statsInk: Color?): Color? = if (inFight) null else statsInk

        /** The name and menu icon's colour where no paper ink applies: the skin's bar text colour on the bar, white
         *  on the map in a fight (the stats row hidden) */
        fun plainInk(inFight: Boolean, skinText: Color?): Color = if (inFight) Color.WHITE else skinText ?: Color.WHITE

        /** Overview is underlined, unless the skin gives the bar an accent: then the mock-up's solid divider and
         *  plain words (owner 2026-12-11 "matching design") */
        fun overviewUnderlined(accent: Color?): Boolean = accent == null

        /** How far the name and Overview rise above the bar's centre: as far as the stats inside its padding do
         *  (a skin's bar may have a heavier border at the bottom, e.g. Modern's rail and brass balls) */
        fun overlayLift(topPad: Float, bottomPad: Float): Float = (bottomPad - topPad) / 2f

        /** Whether the resources sit on the stats row: there are some, and both fit between the civ's name and the
         *  Overview button (each about [sideWidth]). Owner 2026-12-09: "top bar is wrapped" */
        fun resourcesInline(targetWidth: Float, statsWidth: Float, resourceWidth: Float, sideWidth: Float): Boolean =
            resourceWidth > 0f && statsWidth + resourceWidth + 2f * sideWidth <= targetWidth
    }
    //endregion

    init {
        // init only prepares, the cells are created by update()

        defaults().center()
        setRound(false) // Prevent Table from doing internal rounding which would provoke gaps

        val backColor = BaseScreen.skinStrings.skinConfig.baseColor.darken(0.5f)
        statsBackground = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/StatsTable", tintColor = backColor)
        // The stats row alone, while there are no resources to show: a skin may frame it as the whole bar
        statsOnlyBackground = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/StatsTableOnly", tintColor = backColor)
        resourceBackground = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/ResourceTable", tintColor = backColor)
        // A skin may make the bar light paper: then its text takes the ink. The civ's name sits on the stats row
        statsTable.setInkFor("WorldScreen/TopBar/StatsTable")
        resourceTable.setInkFor("WorldScreen/TopBar/ResourceTable")

        val leftFillerBG = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/LeftAttachment", BaseScreen.skinStrings.roundedEdgeRectangleShape, backColor)
        leftFiller = BackgroundActor(leftFillerBG, Align.topLeft)
        val rightFillerBG = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/RightAttachment", BaseScreen.skinStrings.roundedEdgeRectangleShape, backColor)
        rightFiller = BackgroundActor(rightFillerBG, Align.topRight)
    }

    internal fun update(civInfo: Civilization) {
        setLayoutEnabled(false)
        // a fight pays no income and has no overview: the fight bar takes their place
        val inFight = worldScreen.fight != null
        statsTable.isVisible = !inFight
        resourceTable.isVisible = !inFight
        overviewButton.isVisible = !inFight
        selectedCivTable.setInk(civNameInk(inFight, BaseScreen.skinStrings.getInkColor("WorldScreen/TopBar/StatsTable")),
            plainInk(inFight, WorldScreenTopBarStats.skinTextColour()))
        statsTable.update(civInfo)
        resourceTable.update(civInfo)
        selectedCivTable.update(worldScreen)
        overviewButton.update(worldScreen)
        updateLayout()
        setLayoutEnabled(true)
    }

    internal fun getYForTutorialTask(): Float = y + height - baseHeight

    /** Width of the menu button and the viewed civ's name at the top left */
    internal fun getSelectedCivWidth(): Float = selectedCivTable.width

    /** Performs the layout tricks mentioned in the class Kdoc */
    private fun updateLayout() {
        val targetWidth = stage.width
        val resourceWidthIfShown = if (resourceTable.hasResources) resourceTable.prefWidth else 0f
        val inline = resourcesInline(targetWidth, statsTable.prefWidth, resourceWidthIfShown,
            max(selectedCivTable.minWidth, overviewButton.minWidth))
        // on one row the resources count as part of the stats row
        val statsWidth = statsTable.prefWidth + if (inline) resourceWidthIfShown else 0f
        val showResources = resourceTable.hasResources && !inline
        val resourceWidth = if (showResources) resourceTable.prefWidth else 0f
        val overviewWidth = overviewButton.minWidth
        val overviewHeight = overviewButton.minHeight
        val selectedCivWidth = selectedCivTable.minWidth
        val selectedCivHeight = selectedCivTable.minHeight
        // Since stats/resource lines are centered, the max decides when to snap the overlaid elements down
        val leftRightNeeded = max(selectedCivWidth, overviewWidth)
        // Height of the two "overlay" elements should be equal, but just in case:
        val overlayHeight = max(overviewHeight, selectedCivHeight)

        clear()
        // Without the explicit cell width, a 'stats' line wider than the stage can force the Table to
        // misbehave and place the filler actors out of bounds, even if Table.width is correct.
        oneRow.clearChildren()
        if (inline) {
            statsTable.background = null
            resourceTable.background = null
            oneRow.background = statsOnlyBackground
            oneRow.add(statsTable)
            oneRow.add(resourceTable).padLeft(20f)
            add(oneRow).colspan(3).growX().width(targetWidth).row()
        } else {
            statsTable.background = if (showResources) statsBackground else statsOnlyBackground
            resourceTable.background = resourceBackground
            add(statsTable).colspan(3).growX().width(targetWidth).row()
        }
        // Probability of a too-wide resources line is low in Vanilla, but mods may have lots more...
        if (showResources) add(resourceTable).colspan(3).growX().width(targetWidth).row()
        layout()  // force rowHeight calculation - validate is not enough - Table quirks
        val statsRowHeight = getRowHeight(0)
        baseHeight = statsRowHeight + if (showResources) getRowHeight(1) else 0f

        fun addFillers(fillerHeight: Float) {
            add(leftFiller).size(selectedCivWidth, fillerHeight + gapFillingExtraHeight)
            add().growX()
            add(rightFiller).size(overviewWidth, fillerHeight + gapFillingExtraHeight)
        }

        // Check whether it gets cramped on narrow aspect ratios
        val centerButtonsToHeight = when {
            leftRightNeeded * 2f > targetWidth - resourceWidth -> {
                // Need to shift buttons down to below both stats and resources
                addFillers(overlayHeight)
                overlayHeight
            }
            leftRightNeeded * 2f > targetWidth - statsWidth -> {
                // Shifting buttons down to below stats row is enough
                addFillers(statsRowHeight)
                overlayHeight
            }
            else -> {
                // Enough space to keep buttons to the left and right of stats and resources - no fillers
                baseHeight
            }
        }
        // beside a one-row bar, level with the stats in its padding
        val singleRowBackground = if (inline) oneRow.background else if (!showResources) statsTable.background else null
        val lift = if (centerButtonsToHeight == baseHeight && singleRowBackground != null)
            overlayLift(singleRowBackground.topHeight, singleRowBackground.bottomHeight) else 0f

        // Don't use align with setPosition as we haven't pack()ed and element dimensions might not be final
        setSize(targetWidth, prefHeight)  // sizing to prefHeight is half a pack()
        setPosition(0f, stage.height - prefHeight)

        selectedCivTable.setPosition(0f, (centerButtonsToHeight - selectedCivHeight) / 2f + lift)
        overviewButton.setPosition(targetWidth - overviewWidth, (centerButtonsToHeight - overviewHeight) / 2f + lift)
        addActor(selectedCivTable) // needs to be after size
        addActor(overviewButton)
    }

    private class OverviewAndSupplyTable(worldScreen: WorldScreen) : Table(BaseScreen.skin) {
        val unitSupplyImage = ImageGetter.getImage("OtherIcons/ExclamationMark")
            .apply { color = Color.FIREBRICK }
        val unitSupplyCell: Cell<Actor?>

        init {
            unitSupplyImage.onClick {
                worldScreen.openEmpireOverview(EmpireOverviewCategories.Units)
            }

            // a thin divider, then the underlined word and an arrow, in the bar's ink (white on a dark bar)
            val ink = BaseScreen.skinStrings.getInkColor("WorldScreen/TopBar/StatsTable")
                ?: WorldScreenTopBarStats.skinTextColour() ?: Color.WHITE
            val accent = WorldScreenTopBarStats.skinAccentColour()
            val word = Table()
            word.add("Overview".toLabel(ink, overviewFontSize)).row()
            if (overviewUnderlined(accent)) word.add(ImageGetter.getWhiteDot().apply { color = ink }).height(2f).growX()
            val overviewLink = Table()
            overviewLink.add(ImageGetter.getWhiteDot().apply { color = accent ?: ink.cpy().apply { a = 0.5f } })
                .width(2f).height(26f).padRight(14f)
            overviewLink.add(word)
            overviewLink.add("\u203A".toLabel(ink, overviewFontSize)).padLeft(6f)
            overviewLink.touchable = Touchable.enabled
            overviewLink.onActivation(binding = KeyboardBinding.EmpireOverview) {
                worldScreen.openEmpireOverview()
            }

            unitSupplyCell = add()
            // centred on the bar, as the stats now are; 2 px more above drops the words onto their line, as the numbers
            add(overviewLink).pad(10.5f, 10f, 8.5f, 16f)
            pack()
        }

        fun update(worldScreen: WorldScreen) {
            val newVisible = worldScreen.selectedCiv.stats.getUnitSupplyDeficit() > 0
            if (newVisible == unitSupplyCell.hasActor()) return
            if (newVisible) unitSupplyCell.setActor(unitSupplyImage)
                .size(50f).padLeft(10f)
            else unitSupplyCell.setActor(null).size(0f).pad(0f)
            invalidate()
            pack()
        }
    }

    private class SelectedCivilizationTable(worldScreen: WorldScreen) : Table(BaseScreen.skin) {
        private var selectedCiv = ""
        // Instead of allowing tr() to insert the nation icon - we don't want it scaled with fontSizeMultiplier
        private var selectedCivIcon = Group()
        private val selectedCivIconCell: Cell<Group>
        private val selectedCivLabel = "".toLabel()

        private val menuButton = ImageGetter.getImage(menuIconName(ImageGetter::imageExists))
        private val menuButtonWrapper = Container(menuButton)
        private val menuButtonHitArea = ClickableCircle(Constants.headingFontSize * 2.25f)

        init {
            left()
            pad(10f)

            menuButton.touchable = Touchable.disabled
            menuButtonWrapper.size(menuIconSize)
            menuButtonWrapper.center()
            menuButtonHitArea.onActivation(binding = KeyboardBinding.Menu) { WorldScreenMenuPopup(worldScreen) }
            menuButtonHitArea.onRightClick { WorldScreenMenuPopup(worldScreen, true) }

            val onNationClick = {
                worldScreen.openCivilopedia(worldScreen.selectedCiv.nation.makeLink())
            }
            selectedCivLabel.setFontSize(Constants.headingFontSize)
            selectedCivLabel.onClick(onNationClick)
            selectedCivIcon.onClick(onNationClick)

            add(menuButtonWrapper)
            addActor(menuButtonHitArea) // Will be positioned over menuButtonWrapper in [update]
            selectedCivIconCell = add(selectedCivIcon).padLeft(Constants.defaultFontSize / 1.5f)
            add(selectedCivLabel).padTop(10f - Fonts.getDescenderHeight(Constants.headingFontSize))
                .padLeft(Constants.defaultFontSize / 2.0f)
            pack()
        }

        private var ink: Color? = null
        private var inkSet = false

        private var plain: Color = Color.WHITE

        /** The name and the white menu icon take [ink] where they sit on a light paper bar; `null` gives them [plain]
         *  (the skin's bar text colour, or white) */
        fun setInk(ink: Color?, plain: Color = Color.WHITE) {
            if (inkSet && ink == this.ink && plain == this.plain) return
            inkSet = true
            this.ink = ink
            this.plain = plain
            selectedCivLabel.setFontColor(plain)
            applyInk(ink, BaseScreen.skinStrings.paperColor)
            menuButton.color = ink ?: plain
        }

        fun update(worldScreen: WorldScreen) {
            val newCiv = worldScreen.selectedCiv.civID
            if (this.selectedCiv == newCiv) return
            this.selectedCiv = newCiv

            selectedCivIcon = ImageGetter.getNationPortrait(worldScreen.selectedCiv.nation, nationIconSize)
            selectedCivIconCell.setActor(selectedCivIcon)
            selectedCivLabel.setText(worldScreen.fight?.nameOf(newCiv) ?: worldScreen.land?.nameOf(newCiv) ?: newCiv.tr(hideIcons = true))
            invalidate()
            pack()
            menuButtonHitArea.center(menuButtonWrapper)
            menuButtonHitArea.moveBy(menuButtonWrapper.x, menuButtonWrapper.y)
        }
    }

    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha)
    override fun hit(x: Float, y: Float, touchable: Boolean): Actor? = super.hit(x, y, touchable)
}
