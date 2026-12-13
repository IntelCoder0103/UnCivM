package com.unciv.ui.components.widgets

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
        }

    init {
        content.isTransform = true
        addActor(content)
    }

    private val contentWidth get() = (content as? Layout)?.prefWidth ?: content.width
    private val contentHeight get() = (content as? Layout)?.prefHeight ?: content.height

    override fun getPrefWidth() = contentWidth * zoom
    override fun getPrefHeight() = contentHeight * zoom

    override fun layout() {
        // a pane larger than the zoomed content gives it the room, so a content that centres itself stays centred
        content.setSize(maxOf(contentWidth, width / zoom), maxOf(contentHeight, height / zoom))
        content.setOrigin(0f, 0f)
        content.setScale(zoom)
        content.setPosition(0f, 0f)
    }
}
