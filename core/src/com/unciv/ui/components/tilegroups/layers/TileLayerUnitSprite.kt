package com.unciv.ui.components.tilegroups.layers

import com.unciv.view.isCivilian
import com.unciv.UncivGame
import com.unciv.view.CivView
import com.unciv.view.ForeignMapUnitView
import com.unciv.ui.components.NonTransformGroup
import com.unciv.ui.components.tilegroups.TileGroup
import com.badlogic.gdx.graphics.Color
import com.unciv.models.tilesets.TileSetConfig
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.images.TrimmedRegionDrawable
import com.unciv.ui.images.UnitSetImages
import kotlin.math.abs

class UnitSpriteSlot {
    val spriteGroup = NonTransformGroup()
    var currentImageLocation = ""
    /** The unit picture shown, `TileSets/<set>/Units/<name>` */
    var location = ""
}

class TileLayerUnitSprite(tileGroup: TileGroup, size: Float) : TileLayer(tileGroup, size) {

    companion object {
        /** Opacity of the dark ground shadow under units whose unit set paints one (`<unit>-shadow`, white, tinted
         *  black here). Owner 2026-12-18 picked look 2: units stand out from the trees and resources behind them. */
        const val SHADOW_ALPHA = 0.6f
        private const val SHADOW_SUFFIX = "-shadow"
        fun isShadow(actor: Actor) = actor.name?.endsWith(SHADOW_SUFFIX) == true

        /** [color] with its brightness (the largest channel) lifted [lift] of the way to full, every channel scaled
         *  alike so hue and colour strength stay; black becomes a grey of [lift] (see [TileSetConfig.unitColourLift]) */
        fun lifted(color: Color, lift: Float): Color {
            if (lift <= 0f) return Color(color)
            val value = maxOf(color.r, color.g, color.b)
            if (value <= 0f) return Color(lift, lift, lift, color.a)
            val scale = (value + (1f - value) * lift) / value
            return Color(color.r * scale, color.g * scale, color.b * scale, color.a)
        }
    }

    // Slots are only filled if units exist, and images for those units exist
    private var civilianSlot: UnitSpriteSlot? = null
    private var militarySlot: UnitSpriteSlot? = null


    fun getSpriteSlot(unitView: ForeignMapUnitView) = if (unitView.isCivilian()) civilianSlot else militarySlot

    private fun updateSlot(currentSlot: UnitSpriteSlot?, unitView: ForeignMapUnitView?, isShown: Boolean): UnitSpriteSlot? {

        var location = ""
        var nationName = ""

        if (unitView != null && isShown && UncivGame.Current.settings.showPixelUnits) {
            location = strings.getUnitImageLocation(unitView)
            nationName = "${unitView.civName}-"
        }

        if (currentSlot == null && location == "") return null // No-op - had none, has none
        val facingLeft = unitView?.facingLeft == true
        val key = "$nationName$location" + if (UnitSetImages.mirrored(location, facingLeft)) "|mirrored" else ""
        if (currentSlot?.currentImageLocation == key) return currentSlot // No-op - had, has

        if (location == "" || !ImageGetter.imageExists(location)){
            currentSlot?.spriteGroup?.let { removeOwnedActor(it) }
            return null
        }

        val slot = currentSlot ?: UnitSpriteSlot().apply {
            // Position the container at the tile origin so children use tile-local coords.
            // This keeps spriteGroup visible to viewport culling and preserves the
            // tile-local child positions that WorldMapHolder's animation code relies on.
            spriteGroup.setPosition(tileX, tileY)
            spriteGroup.setSize(size, size)
            addOwnedActor(spriteGroup)
        }
        slot.currentImageLocation = key
        slot.location = location
        slot.spriteGroup.clear()

        val civView = unitView!!.civ()
        val lift = strings.unitSetConfig.unitColourLift
        val pixelUnitImages = ImageGetter.getLayeredImageColored(
            location,
            null,
            lifted(civView.getInnerColor(), lift),
            lifted(civView.getOuterColor(), lift)
        )
        val shadowLocation = location + SHADOW_SUFFIX
        val shadow = if (!ImageGetter.imageExists(shadowLocation)) null else ImageGetter.getImage(shadowLocation).apply {
            name = shadowLocation
            color = Color(0f, 0f, 0f, SHADOW_ALPHA)
        }
        if (shadow != null) { // first, so it lies under the unit
            slot.spriteGroup.addActor(shadow)
            shadow.setHexagonSize(tileLocal = true)
        }
        for (pixelUnitImage in pixelUnitImages) {
            slot.spriteGroup.addActor(pixelUnitImage)
            // tileLocal=true: spriteGroup is already at (tileX,tileY) so children only need
            // the hex-local offset (hexagonImagePosition), not the full absolute position.
            pixelUnitImage.setHexagonSize(tileLocal = true)
        }
        face(pixelUnitImages + listOfNotNull(shadow), location, facingLeft)
        return slot
    }

    /** Shows a unit's layered pictures facing the way it moved (owner 2026-12-15): mirrored about the base picture's
     *  visible centre, so the unit keeps its place on the hex. Sets the state outright, so it may be called again,
     *  e.g. on the pictures [com.unciv.ui.screens.worldscreen.worldmap.WorldMapHolder] slides to the next tile. */
    fun face(images: List<Actor>, location: String, facingLeft: Boolean) {
        val mirrored = UnitSetImages.mirrored(location, facingLeft)
        val base = images.firstOrNull { !isShadow(it) } as? Image ?: return
        val axis = (base.drawable as? TrimmedRegionDrawable)?.contentCentreX ?: 0.5f
        for (image in images) {
            val scale = abs(image.scaleX)
            image.scaleX = if (mirrored) -scale else scale
            image.x = tileGroup.hexagonImagePosition.first +
                if (mirrored) UnitSetImages.mirrorShift(axis * image.width, image.originX, scale) else 0f
        }
    }

    fun dim() {
        forEachOwnedActor { it.color.a = 0.5f }
    }

    override fun doUpdate(viewingCiv: CivView?) {

        val isPixelUnitsEnabled = UncivGame.Current.settings.showPixelUnits
        val isViewable = isViewable(viewingCiv)

        val isCivilianSlotShown = isPixelUnitsEnabled && isViewable
        val isMilitarySlotShown = isPixelUnitsEnabled && isViewable

        civilianSlot = updateSlot(civilianSlot, tileGroup.tileView.civilianUnit, isShown = isCivilianSlotShown)
        militarySlot = updateSlot(militarySlot, tileGroup.tileView.militaryUnit, isShown = isMilitarySlotShown)
    }

    override fun determineVisibility() {
        isVisible = civilianSlot != null || militarySlot != null
    }

    fun reset() {
        civilianSlot?.spriteGroup?.let { removeOwnedActor(it) }
        militarySlot?.spriteGroup?.let { removeOwnedActor(it) }
        civilianSlot = null
        militarySlot = null
    }
}
