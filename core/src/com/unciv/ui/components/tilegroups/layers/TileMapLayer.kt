package com.unciv.ui.components.tilegroups.layers

import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable

/** Container holding all [TileLayer] instances of one subtype across the whole map,
 *  forming a single rendering/interaction layer in [com.unciv.ui.components.tilegroups.TileGroupMap].
 *
 *  Keeping each layer type in its own Group lets [com.unciv.ui.components.tilegroups.TileGroupMap]
 *  short-circuit [hit] and [act] at the layer boundary instead of iterating every tile actor:
 *  non-interactive layers have [touchable] = [Touchable.disabled] so [hit] returns null without
 *  recursing into N children; [act] is suppressed unless [actable] is true. */
open class TileMapLayer<T : TileLayer>(
    initialCapacity: Int,
    private val actable: Boolean = false,
    touchable: Boolean = false,
) : Group() {

    val tileLayers = ArrayList<T>(initialCapacity)

    init {
        isTransform = false
        this.touchable = if (touchable) Touchable.childrenOnly else Touchable.disabled
        children.ensureCapacity(initialCapacity * 2) // rough estimate: ~2 images/tile on average
    }

    /** Register a tile-layer and flush its buffered images into this Group. */
    fun add(layer: T, tileX: Float, tileY: Float) {
        tileLayers.add(layer)
        layer.attachTo(this, tileX, tileY)
    }

    override fun act(delta: Float) {
        if (actable) super.act(delta)
    }
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
    override fun hit(x: Float, y: Float, touchable: Boolean): Actor? = super.hit(x, y, touchable)
}

// individual inheritors for perf data only
class TerrainMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerTerrain>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

/** Draws the [LandscapeLight] pieces multiplied over what is already drawn (see [LightPiece]): mid-grey leaves the
 *  terrain as it is, darker shades it and lighter lights it while keeping its colours (a plain see-through overlay
 *  would wash them out). Alpha in the frame buffer is left alone. One blend switch per frame. */
class LightMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerLight>(initialCapacity, actable, touchable) {
    /** 0..1, how strongly the light is drawn; [com.unciv.ui.components.tilegroups.TileGroupMap] lowers it when zoomed out */
    var strength = 1f

    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) {
        if (!hasChildren() || strength <= 0f) return
        val src = batch.blendSrcFunc
        val dst = batch.blendDstFunc
        val srcAlpha = batch.blendSrcFuncAlpha
        val dstAlpha = batch.blendDstFuncAlpha
        batch.setBlendFunctionSeparate(GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ZERO, GL20.GL_ONE)
        super.draw(batch, parentAlpha)
        batch.setBlendFunctionSeparate(src, dst, srcAlpha, dstAlpha)
    }
}

class FeaturesMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerFeatures>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class AboveTerrainMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerAboveTerrain>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class BordersMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerBorders>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class ResourceMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerResource>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class ImprovementMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerImprovement>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class MiscMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerMisc>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class YieldMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerYield>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class UnitSpriteMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerUnitSprite>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class OverlayMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerOverlay>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class UnitFlagMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerUnitFlag>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}

class CityButtonMapLayer(initialCapacity: Int, actable: Boolean = false, touchable: Boolean = false):
    TileMapLayer<TileLayerCityButton>(initialCapacity, actable, touchable) {
    override fun act(delta: Float) = super.act(delta)
    override fun draw(batch: Batch, parentAlpha: Float) = super.draw(batch, parentAlpha)
}
