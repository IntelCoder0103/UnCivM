package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.unciv.UncivGame
import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.OnlineWorldView
import com.unciv.logic.online.WorldTerrain
import com.unciv.models.ruleset.Ruleset
import com.unciv.ui.audio.SoundPlayer
import com.unciv.ui.components.widgets.ZoomableScrollPane
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.Log
import com.unciv.models.UncivSound
import kotlin.math.floor

/**
 * The world map (owner 2026-12-11: "design and build world-map differently from current land hex ... just place
 * infinite background, and place hex relatively"): the natural world's terrain ([WorldTerrainLayer], land wherever
 * players live, sea past them; Codex's meadow only where that cannot be drawn), and the players' lands
 * ([OnlineWorldOverlay]) placed on it by hex maths ([KingdomLayout]). No game map: the world grows with its players.
 * Pan, pinch or wheel to zoom, tap a land.
 */
class OnlineKingdomMap(private val onTap: (HexCoord) -> Unit) : ZoomableScrollPane(minZoom = KingdomLayout.minZoom, maxZoom = KingdomLayout.maxZoom) {
    /** Owner 2026-12-18: the Realistic tileset's world is painted realistic ([WorldLook]); first, the rest read it */
    private val look = WorldLook.current()
    private val content = Content()
    val overlay = OnlineWorldOverlay(look) { scaleX }
    private val terrain = WorldTerrainLayer(look)
    private var world = WorldTerrain(emptyList())

    init {
        content.addActor(overlay)
        actor = content
        content.addListener(object : ActorGestureListener(20f, 0.25f, 1.1f, Int.MAX_VALUE.toFloat()) {
            override fun tap(event: InputEvent?, x: Float, y: Float, count: Int, button: Int) {
                Concurrency.runOnGLThread("Sound") { SoundPlayer.play(UncivSound.Click) }
                onTap(KingdomLayout.hexAt(x + content.origin.x, y + content.origin.y))
            }
        })
    }

    /** Shows the lands of [view]; the map grows to hold them, the view staying where it was */
    fun show(view: OnlineWorldView, ruleset: Ruleset, underAttack: Set<Long>) {
        val centre = if (content.width > 0f) Vector2(scrollX + content.origin.x, maxY - scrollY + content.origin.y) else null
        val hexes = view.players.map { HexCoord(it.x, it.y) }
        world = WorldTerrain(hexes)
        terrain.setPlayers(hexes)
        content.setNamed(view.named().map { HexCoord(it.x, it.y) })
        content.fit(view)
        overlay.setPosition(-content.origin.x, -content.origin.y)
        overlay.show(view, ruleset, underAttack)
        contentResized()
        if (centre != null) scrollTo(centre.x - content.origin.x, maxY - (centre.y - content.origin.y), immediately = true)
    }

    /** Whether [hex] lies in the sea of the natural world */
    fun isWater(hex: HexCoord) = world.isWater(hex)

    fun centreOn(hex: HexCoord, immediately: Boolean = false) {
        val c = KingdomLayout.centre(hex.x, hex.y)
        scrollTo(c.x - content.origin.x, maxY - (c.y - content.origin.y), immediately)
    }

    /** The lands, on the meadow drawn over whatever part of the map is on screen, even past the lands' edges */
    private inner class Content : Group() {
        /** The map point at this group's (0, 0) */
        val origin = Vector2()
        private val viewport = Rectangle()
        private val ground: Drawable? = if (BaseScreen.hasSkin)
            BaseScreen.skinStrings.getUiImageLocation(groundImage)?.let { ImageGetter.getDrawable(it) } else null
        private val plain = ImageGetter.getWhiteDotDrawable()
        /** Codex's painted peaks, woods and dunes by name (tools/ui-skin/skinart/world_features.py) */
        private val featureImages: Map<String, Drawable> = if (!BaseScreen.hasSkin) emptyMap() else
            WorldFeatures.names.mapNotNull { name ->
                BaseScreen.skinStrings.getUiImageLocation(look.featureFolder + name)?.let { name to ImageGetter.getDrawable(it) }
            }.toMap()
        /** Each hex's feature, worked out once: an index into [WorldFeatures.names], -1 for none */
        private val featureOf = HashMap<Long, Int>()
        /** The named lands' hexes: their towns stand there instead of a feature */
        private val named = HashSet<Long>()
        private val onScreen = ArrayList<HexCoord>()

        fun setNamed(hexes: List<HexCoord>) {
            named.clear()
            hexes.mapTo(named) { key(it.x, it.y) }
            featureOf.clear()
        }

        /** Room for every land and [marginHexes] around them */
        fun fit(view: OnlineWorldView) {
            val centres = view.players.map { KingdomLayout.centre(it.x, it.y) }.ifEmpty { listOf(Vector2()) }
            val margin = marginHexes * KingdomLayout.hexWidth
            val left = centres.minOf { it.x } - margin
            val bottom = centres.minOf { it.y } - margin
            origin.set(left, bottom)
            setSize(centres.maxOf { it.x } + margin - left, centres.maxOf { it.y } + margin - bottom)
        }

        // the scroll pane gives what is on screen; every child is drawn, the lands skip what is off screen themselves
        override fun setCullingArea(cullingArea: Rectangle?) {
            if (cullingArea != null) viewport.set(cullingArea)
        }

        private val mapView = Rectangle()

        override fun drawChildren(batch: Batch, parentAlpha: Float) {
            mapView.set(viewport.x + origin.x, viewport.y + origin.y, viewport.width, viewport.height)
            val painted = !UncivGame.Current.settings.plainWorldMap
            if (painted && terrain.draw(batch, mapView, origin.x, origin.y, parentAlpha)) drawFeatures(batch, parentAlpha)
            else drawGround(batch, parentAlpha)
            overlay.area.set(viewport.x + origin.x, viewport.y + origin.y, viewport.width, viewport.height)
            super.drawChildren(batch, parentAlpha)
        }

        /** The features of the hexes on screen, the far ones (higher up) first so the near ones stand in front; gone
         *  when hexes get too small to make them out */
        private fun drawFeatures(batch: Batch, parentAlpha: Float) {
            if (featureImages.size < WorldFeatures.names.size) return
            val zoom = this@OnlineKingdomMap.scaleX
            val w = KingdomLayout.hexWidth
            val h = KingdomLayout.hexHeight
            val fade = ((w * zoom - featuresFromPixels) / featuresFromPixels).coerceIn(0f, 1f)
            if (fade <= 0f) return
            val corners = listOf(KingdomLayout.hexAt(mapView.x, mapView.y), KingdomLayout.hexAt(mapView.x + mapView.width, mapView.y),
                KingdomLayout.hexAt(mapView.x, mapView.y + mapView.height), KingdomLayout.hexAt(mapView.x + mapView.width, mapView.y + mapView.height))
            onScreen.clear()
            for (x in corners.minOf { it.x } - 1..corners.maxOf { it.x } + 1)
                for (y in corners.minOf { it.y } - 1..corners.maxOf { it.y } + 1) {
                    val cx = WorldTerrain.centreX(x, y) * KingdomLayout.hexRadius
                    val cy = WorldTerrain.centreY(x, y) * KingdomLayout.hexRadius
                    if (cx < mapView.x - w || cx > mapView.x + mapView.width + w || cy < mapView.y - h || cy > mapView.y + mapView.height + 2 * h) continue
                    onScreen.add(HexCoord(x, y))
                }
            onScreen.sortByDescending { WorldTerrain.centreY(it.x, it.y) }
            if (featureOf.size > 50_000) featureOf.clear()
            val old = batch.color.cpy()
            val tone = look.tone
            batch.setColor(tone, tone, tone, parentAlpha * fade)
            for (hex in onScreen) {
                val k = key(hex.x, hex.y)
                if (k in named) continue
                val index = featureOf.getOrPut(k) { WorldFeatures.at(world, hex)?.let { WorldFeatures.names.indexOf(it) } ?: -1 }
                if (index < 0) continue
                val image = featureImages.getValue(WorldFeatures.names[index])
                val fw = w * (featureSize + featureSizeSpread * WorldFeatures.roll(hex.x, hex.y, 3))
                val fh = fw * image.minHeight / image.minWidth
                val cx = WorldTerrain.centreX(hex.x, hex.y) * KingdomLayout.hexRadius + w * featureShift * (WorldFeatures.roll(hex.x, hex.y, 4) - 0.5f)
                val cy = WorldTerrain.centreY(hex.x, hex.y) * KingdomLayout.hexRadius + h * featureShift * (WorldFeatures.roll(hex.x, hex.y, 5) - 0.5f)
                image.draw(batch, cx - fw / 2 - origin.x, cy - h * featureDrop - origin.y, fw, fh)
            }
            batch.color = old
            if (onScreen.size > slowFeatures) Log.debug("World features: %d hexes on screen", onScreen.size)
        }

        /** Tiles anchored at the map's point (0, 0), so they never move as the world grows */
        private fun drawGround(batch: Batch, parentAlpha: Float) {
            val old = batch.color.cpy()
            if (ground == null) {
                batch.setColor(plainGround.r, plainGround.g, plainGround.b, parentAlpha)
                plain.draw(batch, viewport.x, viewport.y, viewport.width, viewport.height)
                batch.color = old
                return
            }
            batch.setColor(1f, 1f, 1f, parentAlpha)
            val tw = groundWidth
            val th = groundWidth * ground.minHeight / ground.minWidth
            val firstX = floor((viewport.x + origin.x) / tw) * tw - origin.x
            val firstY = floor((viewport.y + origin.y) / th) * th - origin.y
            var y = firstY
            while (y < viewport.y + viewport.height) {
                var x = firstX
                while (x < viewport.x + viewport.width) {
                    ground.draw(batch, x, y, tw, th)
                    x += tw
                }
                y += th
            }
            batch.color = old
        }
    }

    companion object {
        /** The skin's meadow (tools/ui-skin/skinart/world_ground.py) */
        const val groundImage = "OnlineScreen/WorldGround"
        /** Map units one repeat of the meadow covers: about four hexes, so its trees sit small beside the villages */
        const val groundWidth = 420f
        /** Hexes of meadow kept around the lands to pan over */
        const val marginHexes = 12
        /** Features show once hexes are this wide on screen */
        private const val featuresFromPixels = 16f
        /** A feature's width in hexes' widths, and how much more it may be */
        private const val slowFeatures = 3000
        private const val featureSize = 0.72f
        private const val featureSizeSpread = 0.3f
        /** How far off its hex's middle a feature may stand, in hexes */
        private const val featureShift = 0.3f
        /** A feature's foot below its hex's middle, in hexes' heights */
        private const val featureDrop = 0.4f
        private fun key(x: Int, y: Int): Long = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)
        private val plainGround = Color(0.33f, 0.45f, 0.22f, 1f)
    }
}
