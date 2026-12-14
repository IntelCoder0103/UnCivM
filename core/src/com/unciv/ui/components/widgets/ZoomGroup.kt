package com.unciv.ui.components.widgets

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup
import com.badlogic.gdx.scenes.scene2d.utils.Layout

/**
 *  Shows [content] at [zoom], for use inside a scroll pane: the group's size is the content's times the zoom, so the
 *  pane scrolls over the zoomed content, while the content keeps its own (unzoomed) layout and is drawn scaled.
 *
 *  Owner 2026-12-11: "can't we zoom-in, zoom-out in tech screen?"
 */
class ZoomGroup(
    private val content: Group,
    val minZoom: Float,
    val maxZoom: Float
) : WidgetGroup() {
    var zoom = 1f
        set(value) {
            val clamped = value.coerceIn(minZoom, maxZoom)
            if (clamped == field) return
            field = clamped
            invalidateHierarchy()
            tellContentWhatIsOnScreen()
        }

    /** The pane's on-screen area in this group's (zoomed) units, and the same in the content's own units */
    private var paneArea: Rectangle? = null
    private val contentArea = Rectangle()

    init {
        content.isTransform = true
        addActor(content)
    }

    private val contentWidth get() = (content as? Layout)?.prefWidth ?: content.width
    private val contentHeight get() = (content as? Layout)?.prefHeight ?: content.height

    override fun getPrefWidth() = contentWidth * zoom
    override fun getPrefHeight() = contentHeight * zoom

    /** The content culls its children in its own units (owner 2026-12-14: zoomed out, the tech tree drew one card) */
    override fun setCullingArea(cullingArea: Rectangle?) {
        super.setCullingArea(cullingArea)
        paneArea = cullingArea
        tellContentWhatIsOnScreen()
    }

    private fun tellContentWhatIsOnScreen() {
        val area = paneArea
        if (area == null) { content.setCullingArea(null); return }
        contentArea.set(area.x / zoom, area.y / zoom, area.width / zoom, area.height / zoom)
        content.setCullingArea(contentArea)
    }

    override fun draw(batch: Batch?, parentAlpha: Float) {
        tellContentWhatIsOnScreen()   // the pane moves the same rectangle as it scrolls
        super.draw(batch, parentAlpha)
    }

    override fun layout() {
        // a pane larger than the zoomed content gives it the room, so a content that centres itself stays centred
        content.setSize(maxOf(contentWidth, width / zoom), maxOf(contentHeight, height / zoom))
        content.setOrigin(0f, 0f)
        content.setScale(zoom)
        content.setPosition(0f, 0f)
    }
}
