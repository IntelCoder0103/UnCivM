package com.unciv.ui.screens.pickerscreens

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.utils.Align
import com.unciv.logic.civilization.managers.TechManager
import com.unciv.ui.objectdescriptions.TechnologyDescriptions
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.images.Portrait
import com.unciv.ui.images.PortraitUnavailableWonderForTechTree
import com.unciv.ui.components.extensions.colorFromRGB
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.components.extensions.addBorder
import com.unciv.ui.components.extensions.brighten
import com.unciv.ui.components.extensions.center
import com.unciv.ui.components.extensions.centerY
import com.unciv.ui.components.extensions.darken
import com.unciv.ui.components.extensions.setFontSize
import com.unciv.ui.components.extensions.toLabel

class TechButton(
    private val techName: String,
    private val techManager: TechManager,
    isWorldScreen: Boolean = true,
    private val techIconsIndex: TechnologyDescriptions.TechIconsIndex? = null,
    /** The tech tree's metal icons: given (and the skin has the cards), the button is a metal card (see [TechCardState]) */
    private val metalIcons: TechMetalIcons? = null
) : Table(BaseScreen.skin) {

    /** The metal card's parts, when the button is one */
    private class Plate(val frame: Image, val ring: Image, val icon: Image)
    private var plate: Plate? = null
    val isPlate get() = plate != null

    internal val text = "".toLabel().apply {
        wrap = false
        setFontSize(14)
        setAlignment(Align.left)
        setEllipsis(true)
    }

    internal val turns = "".toLabel().apply {
        setFontSize(14)
        setAlignment(Align.right)
    }

    private lateinit var backgroundImage: Image  // Table.background is the border

    init {
        touchable = Touchable.enabled
        if (metalIcons != null && !isWorldScreen && TechCardState.skinHasArt()) initPlate()
        else initClassic(isWorldScreen)
    }

    private fun initClassic(isWorldScreen: Boolean) {
        val path = "TechPickerScreen/TechButton"
        val default = BaseScreen.skinStrings.roundedEdgeRectangleMidShape
        backgroundImage = object : Image(BaseScreen.skinStrings.getUiBackground(path, default)){
            override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha)
        }
        background = BaseScreen.skinStrings.getUiBackground(path, default, Color.WHITE.darken(0.3f))

        addActor(backgroundImage)

        pad(5f, 5f, 5f, 0f)

        add(ImageGetter.getTechIconPortrait(techName, 46f))
            .padRight(5f).padLeft(2f).left()

        if (isWorldScreen) {
            val techCost = techManager.costOfTech(techName)
            val remainingTech = techManager.remainingScienceToTech(techName)
            val techThisTurn = techManager.civInfo.stats.statsForNextTurn.science

            val percentComplete = (techCost - remainingTech) / techCost.toFloat()
            val percentWillBeComplete = (techCost - (remainingTech-techThisTurn)) / techCost.toFloat()
            val progressBar = ImageGetter.ProgressBar(2f, 48f, true)
                    .setBackground(Color.WHITE)
                    .setSemiProgress(Color.BLUE.cpy().brighten(0.3f), percentWillBeComplete)
                    .setProgress(Color.BLUE.cpy().darken(0.5f), percentComplete)
            add(progressBar.addBorder(1f, Color.GRAY.cpy())).padLeft(0f).padRight(5f)
        }

        val rightSide = object : Table() {
            override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha)
        }

        rightSide.add(text).width(140f).top().left().padRight(15f)
        rightSide.add(turns).minWidth(40f).top().left().padRight(10f).row()

        addTechEnabledIcons(techName, rightSide)

        rightSide.centerY(this)
        add(rightSide).expandX().left()
        
        // Render both Skin images adjacently to reduce a texture swap between them
        rightSide.toBack()
        backgroundImage.toBack()
        pack()

        backgroundImage.setSize(width - 3f, height - 3f)
        backgroundImage.align = Align.center
        backgroundImage.center(this)

        pack()
    }

    fun setButtonColor(color: Color) {
        if (plate != null) return
        backgroundImage.color = color
        pack()
    }

    /** A metal card shows [state] in its frame's and icon's metal; a classic button is tinted [classicColor] */
    fun setState(state: TechCardState, classicColor: Color) {
        val plate = plate ?: return setButtonColor(classicColor)
        BaseScreen.skinStrings.getUiStateImage(state.cardPath)?.let { plate.frame.drawable = it }
        skinImage(state.ringPath)?.let { plate.ring.drawable = it }
        val metal = metalIcons?.drawable(techName, state)
        plate.icon.drawable = metal ?: ImageGetter.getDrawable("TechIcons/$techName")
        plate.icon.color = if (metal != null) Color.WHITE.cpy() else state.body
    }

    private fun skinImage(path: String) =
        BaseScreen.skinStrings.getUiImageLocation(path)?.let { ImageGetter.getDrawable(it) }

    // The metal card (owner 2026-12-11, mock-up T4FI4): its medallion overhangs the frame's left end, the name and
    // turns on top, the unlocks along the bottom; sizes are the mock-up's, made for phones
    private fun initPlate() {
        val frame = Image(BaseScreen.skinStrings.getUiStateImage(TechCardState.Locked.cardPath))
        frame.setBounds(medallionSize / 2, 0f, cardWidth - medallionSize / 2, cardHeight)
        addActor(frame)
        val ring = Image(skinImage(TechCardState.Locked.ringPath))
        ring.setBounds(0f, (cardHeight - medallionSize) / 2, medallionSize, medallionSize)
        addActor(ring)
        val iconSize = medallionSize * 0.56f
        val icon = Image(ImageGetter.getDrawable("TechIcons/$techName"))
        icon.setBounds(ring.x + (medallionSize - iconSize) / 2, ring.y + (medallionSize - iconSize) / 2, iconSize, iconSize)
        addActor(icon)
        plate = Plate(frame, ring, icon)

        text.setFontSize(25)
        text.color = cream
        turns.setFontSize(22)
        turns.color = cream
        val left = medallionSize + 14f
        pad(10f, left, 12f, 50f)
        top().left()
        // the name gives way (ellipsis) to a longer time: an online land shows "4 h 52 min" where offline shows turns
        add(text).expandX().fillX().minWidth(0f).left()
        add(turns).minWidth(turnsWidth).right().padLeft(8f).row()

        val unlocks = Table().apply { left(); defaults().padRight(6f) }
        val civ = techManager.civInfo
        val tech = civ.gameInfo.ruleset.technologies[techName]!!
        TechnologyDescriptions.getTechEnabledIcons(tech, civ, techIconSize = unlockSize, iconsIndex = techIconsIndex)
            .take(5)
            .forEach { unlocks.add(unlockMedallion(it)).size(unlockSize) }
        add(unlocks).colspan(2).left().bottom().expandY()
        setSize(cardWidth, cardHeight)
    }

    /** A building's, improvement's or resource's glyph in cream inside the small gold ring; unit pictures, full
     *  colour icons and marked ones (an unavailable wonder, an obsoleted object) stay as they are */
    private fun unlockMedallion(icon: Actor): Actor {
        if (icon !is Portrait || icon.isPortrait || icon is PortraitUnavailableWonderForTechTree) return icon
        val ring = skinImage(TechCardState.unlockRingPath) ?: return icon
        val drawable = icon.image.drawable
        val fullColour = !Portrait.wantsDisc(drawable)
        val glyph = if (fullColour || !ImageGetter.imageExists(icon.pathIcon)) null
            else metalIcons?.flat(icon.pathIcon, cream)
        if (glyph == null && !fullColour) return icon  // a glyph that cannot be recoloured keeps its own disc
        val group = Group().apply { isTransform = false; setSize(unlockSize, unlockSize) }
        group.addActor(Image(ring).apply { setSize(unlockSize, unlockSize) })
        val glyphSize = unlockSize * 0.62f
        group.addActor(Image(glyph ?: drawable).apply {
            setBounds((unlockSize - glyphSize) / 2, (unlockSize - glyphSize) / 2, glyphSize, glyphSize)
        })
        return group
    }

    override fun getPrefWidth() = if (plate != null) cardWidth else super.getPrefWidth()
    override fun getPrefHeight() = if (plate != null) cardHeight else super.getPrefHeight()

    companion object {
        const val cardWidth = 440f
        const val cardHeight = 124f
        const val medallionSize = 108f
        const val unlockSize = 46f
        private const val turnsWidth = 70f
        private val cream = colorFromRGB(252, 244, 228)
    }

    /** A skin's own art for the whole button, frame included, in place of the border and the tinted fill */
    fun setButtonBackground(art: Drawable) {
        background = art
        backgroundImage.isVisible = false
    }

    private fun addTechEnabledIcons(techName: String, rightSide: Table) {
        val techEnabledIcons = object : Table(){
            init { align(Align.left) }
            override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha)
        }
        techEnabledIcons.background = BaseScreen.skinStrings.getUiBackground(
            "TechPickerScreen/TechButtonIconsOutline",
            BaseScreen.skinStrings.roundedEdgeRectangleSmallShape,
            tintColor = ImageGetter.CHARCOAL.cpy().apply { a = 0.7f }
        )
        techEnabledIcons.pad(2f, 10f, 2f, 0f)
        techEnabledIcons.defaults().padRight(5f)

        val civ = techManager.civInfo
        val tech = civ.gameInfo.ruleset.technologies[techName]!!

        TechnologyDescriptions.getTechEnabledIcons(tech, civ, techIconSize = 30f, iconsIndex = techIconsIndex)
            .take(5)
            .forEach { techEnabledIcons.add(it) }

        rightSide.add(techEnabledIcons)
            .colspan(2)
            .minWidth(195f)
            .prefWidth(195f)
            .maxWidth(195f)
            .expandX().left().row()
        
        techEnabledIcons.toBack() // First thing in the table to render so the 2 skin textures are rendered back to back
    }

    override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha)

}
