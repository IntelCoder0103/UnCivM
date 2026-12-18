package com.unciv.ui.screens.worldscreen.topbar

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.Container
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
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
import com.unciv.ui.components.widgets.AutoScrollPane
import com.unciv.ui.images.ButtonIcons
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.overviewscreen.EmpireOverviewCategories
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.mainmenu.WorldScreenMenuPopup
import kotlin.math.max


/**
 * Table consisting of the menu button, current civ, some stats and the overview button for the top of [WorldScreen].
 *
 * Calling [update] will refresh content and layout, and place the Table on the top edge of the stage, filling its width.
 *
 * The stats ([WorldScreenTopBarStats]) and the resources ([WorldScreenTopBarResources]) share one row, framed by the
 * bar's background, with the selected-civ ([SelectedCivilizationTable]) and overview ([OverviewAndSupplyTable])
 * elements overlaid (floating, not in a Cell) at the left and right. While the row fits it sits in the middle of the
 * bar; when it is longer than the room between those two it scrolls sideways, and an arrow at an edge shows there is
 * more past it (owner 2026-12-18: "make it scrollable, and show indicator if overflow, rather than wrap").
 */

//region Fields
class WorldScreenTopBar(internal val worldScreen: WorldScreen) : Table() {

    private val statsTable = WorldScreenTopBarStats(this)
    private val resourceTable = WorldScreenTopBarResources(this)
    private val selectedCivTable = SelectedCivilizationTable(worldScreen)
    private val overviewButton = OverviewAndSupplyTable(worldScreen)
    private var baseHeight = 0f
    private val statsOnlyBackground: Drawable?
    /** The stats and the resources on one row */
    private val oneRow = Table()
    /** The row scrolls sideways when it is longer than the room between the name and Overview */
    private val rowScroll = object : AutoScrollPane(oneRow) {
        override fun act(delta: Float) {
            super.act(delta)
            updateMarks()
        }
    }.apply {
        setScrollingDisabled(false, true)
        setOverscroll(false, false)
    }
    private val markInk = BaseScreen.skinStrings.getInkColor("WorldScreen/TopBar/StatsTable")
        ?: WorldScreenTopBarStats.skinTextColour() ?: Color.WHITE
    private val leftMark = scrollMark(-1f)
    private val rightMark = scrollMark(1f)
    /** The row with its edge arrows over it */
    private val rowStack = Stack(rowScroll, Table().apply {
        touchable = Touchable.childrenOnly
        add(leftMark).growY().left()
        add().growX()
        add(rightMark).growY().right()
    })
    /** The bar's frame around the scrolling row */
    private val barRow = Table()

    /** A chevron at the row's edge over a fade into the bar, so the cut-off stat reads as "more this way"; a tap
     *  scrolls that way. Owner 2026-12-18: "use this < and > for overflow indicator" - the same mark as Overview's */
    private fun scrollMark(direction: Float): Table {
        val bar = if (BaseScreen.skinStrings.getInkColor("WorldScreen/TopBar/StatsTable") != null)
            BaseScreen.skinStrings.paperColor else markBarColour
        fun shade(alpha: Float) = ImageGetter.getWhiteDot().apply { color = bar.cpy().apply { a = alpha } }
        val chevron = scrollMarkText(direction).toLabel(markInk, markFontSize)
        val core = Table().apply {
            background = ImageGetter.getWhiteDotDrawable().tint(bar.cpy().apply { a = 0.95f })
            add(chevron).pad(0f, 5f, 0f, 5f)
        }
        return Table().apply {
            isVisible = false
            touchable = Touchable.enabled
            val fade = listOf(shade(0.25f), shade(0.5f), shade(0.75f))
            if (direction > 0) { fade.forEach { add(it).width(markFadeStep).growY() }; add(core).growY() }
            else { add(core).growY(); fade.reversed().forEach { add(it).width(markFadeStep).growY() } }
            onClick { rowScroll.scrollX = (rowScroll.scrollX + direction * markScrollShare * rowScroll.width).coerceIn(0f, rowScroll.maxX) }
        }
    }

    companion object {
        /** Owner 2026-12-10: "make menu icon smaller, and darker" (was 36) */
        const val menuIconSize = 24f
        /** The nation's emblem beside its name: bigger than the stat icons, as the mock-up (owner 2026-12-11, was 25) */
        const val nationIconSize = 34f
        /** The flat menu glyph, which takes the bar's dark ink (a redrawn metal icon keeps its own colours) */
        fun menuIconName(exists: (String) -> Boolean): String = ButtonIcons.flatName("OtherIcons/MenuIcon", exists)
        /** Overview as a text link (owner: "maybe we can use text button rather than contained", picked S2) */
        const val overviewFontSize = 22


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

        /** The room (left, right) the row leaves for the civ's name and Overview: the wider of the two on both sides,
         *  so the row stays in the middle of the bar, while that fits; else just their own widths, the row scrolling
         *  between them (owner 2026-12-18: "make it scrollable, and show indicator if overflow, rather than wrap") */
        fun rowSides(rowWidth: Float, barWidth: Float, nameWidth: Float, overviewWidth: Float): Pair<Float, Float> {
            val nameSide = nameWidth + rowSideGap
            val overviewSide = overviewWidth + rowSideGap
            val side = max(nameSide, overviewSide)
            return if (rowWidth + 2f * side <= barWidth) side to side else nameSide to overviewSide
        }
        /** The space between the row and the civ's name or Overview (owner 2026-12-18 on the name touching the gold:
         *  "add some more spacing here"), as between the stats and the resources */
        const val rowSideGap = 20f

        /** Whether part of the row is hidden past its left / right edge (half a pixel short of an end is the end) */
        fun moreToTheLeft(scrollX: Float, maxX: Float): Boolean = scrollX > 0.5f
        fun moreToTheRight(scrollX: Float, maxX: Float): Boolean = maxX - scrollX > 0.5f

        /** The arrows' size, and how far a tap on one scrolls (a share of the visible row) */
        /** the chevron at a cut-off edge: as Overview's, a bit bigger to be seen and tapped */
        fun scrollMarkText(direction: Float): String = if (direction > 0) "\u203A" else "\u2039"
        const val markFontSize = overviewFontSize + 14
        const val markFadeStep = 7f
        /** the dark bar's own colour under the stats, for the fade at a cut-off edge */
        val markBarColour = Color(0.16f, 0.14f, 0.12f, 1f)
        const val markScrollShare = 0.7f
    }
    //endregion

    init {
        // init only prepares, the cells are created by update()

        defaults().center()
        setRound(false) // Prevent Table from doing internal rounding which would provoke gaps

        val backColor = BaseScreen.skinStrings.skinConfig.baseColor.darken(0.5f)
        // The stats row alone, while there are no resources to show: a skin may frame it as the whole bar
        statsOnlyBackground = BaseScreen.skinStrings.getUiBackground("WorldScreen/TopBar/StatsTableOnly", tintColor = backColor)
        // A skin may make the bar light paper: then its text takes the ink. The civ's name sits on the stats row
        statsTable.setInkFor("WorldScreen/TopBar/StatsTable")
        resourceTable.setInkFor("WorldScreen/TopBar/ResourceTable")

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

    /** One row of stats and resources between the name and Overview, scrolled sideways when it is too long */
    private fun updateLayout() {
        val targetWidth = stage.width
        statsTable.background = null
        resourceTable.background = null
        oneRow.clearChildren()
        oneRow.add(statsTable)
        if (resourceTable.hasResources) oneRow.add(resourceTable).padLeft(20f)
        val overviewWidth = overviewButton.minWidth
        val selectedCivWidth = selectedCivTable.minWidth
        val background = statsOnlyBackground
        val (left, right) = rowSides(oneRow.prefWidth, targetWidth, selectedCivWidth, overviewWidth)

        clear()
        barRow.clearChildren()
        barRow.background = background
        barRow.add(rowStack).growX()
            .padLeft(max(0f, left - (background?.leftWidth ?: 0f)))
            .padRight(max(0f, right - (background?.rightWidth ?: 0f)))
        add(barRow).growX().width(targetWidth).row()
        layout()  // force rowHeight calculation - validate is not enough - Table quirks
        baseHeight = getRowHeight(0)
        rowScroll.layout()
        rowScroll.scrollX = rowScroll.scrollX.coerceIn(0f, rowScroll.maxX)
        rowScroll.updateVisualScroll()
        updateMarks()

        // beside the one-row bar, level with the stats in its padding
        val lift = if (background != null) overlayLift(background.topHeight, background.bottomHeight) else 0f
        // Don't use align with setPosition as we haven't pack()ed and element dimensions might not be final
        setSize(targetWidth, prefHeight)  // sizing to prefHeight is half a pack()
        setPosition(0f, stage.height - prefHeight)

        selectedCivTable.setPosition(0f, (baseHeight - selectedCivTable.minHeight) / 2f + lift)
        overviewButton.setPosition(targetWidth - overviewWidth, (baseHeight - overviewButton.minHeight) / 2f + lift)
        addActor(selectedCivTable) // needs to be after size
        addActor(overviewButton)
    }

    /** Arrows at the edges that hide more of the row */
    private fun updateMarks() {
        leftMark.isVisible = moreToTheLeft(rowScroll.scrollX, rowScroll.maxX)
        rightMark.isVisible = moreToTheRight(rowScroll.scrollX, rowScroll.maxX)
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
