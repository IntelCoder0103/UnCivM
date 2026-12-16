package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.OnlineWorldView
import com.unciv.models.ruleset.Ruleset
import com.unciv.ui.components.extensions.surroundWithCircle
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.online.vassal.VassalTexts

/**
 * The players' lands on the world map, in map units ([KingdomLayout]): each hex's border in a colour its touching
 * players don't have, its village (mine: the castle in a gold frame), the emblem on top and the name on a ribbon below
 * it (owner 2026-12-11, world map look 1 "living kingdom"). Without the skin's pieces each land is a hexagon in its
 * colour with the emblem and a dark name tag.
 *
 * Owner 2026-12-11 "place infinite background, and place hex relatively": borders, villages and frames are drawn
 * straight for the hexes on screen only, and badges off screen are skipped, so a world of thousands draws about as
 * cheaply as a few. How much each hex shows follows the zoom ([KingdomLayout.detail]).
 */
class OnlineWorldOverlay(private val zoom: () -> Float) : Group() {
    /** One land as drawn: its middle, colour, village */
    private class Land(val centre: Vector2, val colour: Color, val settlement: Drawable?, val isMe: Boolean)

    private var lands = emptyList<Land>()
    /** What is on screen, in these coordinates (the map sets it before drawing) */
    val area = Rectangle()
    private val seen = Rectangle()
    private val pieces = Pieces()
    private val badges = Group()
    /** Everyone else's country emblem, alone on its hex */
    private val others = Group()
    private val names = Group()
    /** Each name ribbon's rise above its hex centre (userObject belongs to the input code: a Float there broke key presses) */
    private val ribbonRises = HashMap<Actor, Float>()
    private val tapped = Group()
    private var tappedCentre: Vector2? = null
    private val kingdom = kingdomPieces()
    private val frame: Drawable? = if (kingdom) drawable("Frame") else null
    private val fill: Drawable = ImageGetter.getDrawable("OtherIcons/Hexagon")
    private val dot = ImageGetter.getWhiteDotDrawable().region

    init {
        touchable = Touchable.disabled // taps go through to the map
        addActor(pieces)
        addActor(others)
        addActor(badges)
        addActor(names)
        addActor(tapped)
    }

    /** Shows [label] on hex [hex] (owner 2026-12-11: "when user click that area, shows nation and users"), or none */
    fun showTapped(hex: HexCoord?, label: Actor?) {
        tapped.clearChildren()
        tappedCentre = null
        if (hex == null || label == null) return
        tappedCentre = KingdomLayout.centre(hex.x, hex.y)
        if (label is Group) label.isTransform = true   // else its scale (one screen size at any zoom) is ignored
        tapped.addActor(label)
    }

    /** [underAttack]: player IDs whose land has a running fight; players still protected get a shield mark */
    fun show(view: OnlineWorldView, ruleset: Ruleset, underAttack: Set<Long> = emptySet(), now: Long = System.currentTimeMillis()) {
        badges.clearChildren()
        others.clearChildren()
        names.clearChildren()
        ribbonRises.clear()
        ribbonsAtZoom = 0f   // the new ribbons get sized at the next act
        val colours = view.colours()
        val usernames = view.players.associate { it.id to it.username }
        val h = KingdomLayout.hexHeight
        // owner 2026-12-11 "showing my land and neighbors and vessals only": the rest show when tapped ([TapLabel])
        val named = view.named()
        val newLands = ArrayList<Land>(named.size)
        for (player in named) {
            val isMe = player == view.myPlayer
            val centre = KingdomLayout.centre(player.x, player.y)
            val colour = if (isMe) myColor else borderColours[(colours[player.id] ?: 0) % borderColours.size]
            newLands += Land(centre, colour, if (kingdom) drawable(settlement(isMe, player.id)) else null, isMe)

            val badge = Table()
            ruleset.nations[player.nation]?.let { badge.add(ImageGetter.getNationPortrait(it, if (isMe) myEmblemSize else emblemSize)) }
            // the game's war mark (black) on a bright red disc for a land under attack; a white shield on dark blue for a protected one
            when {
                player.id in underAttack -> badge.add(mark(NotificationIcon.War, Color.BLACK, underAttackColor)).padLeft(2f)
                player.immuneUntil > now || player.clearing -> badge.add(mark("OtherIcons/Shield", Color.WHITE, protectedColor)).padLeft(2f)
            }
            // a vassal's chain; a taken land's puppet mark (its badge names the holder)
            if (player.masterId != 0L) badge.add(mark("OtherIcons/Link", Color.WHITE, tieColor)).padLeft(2f)
            if (player.heldBy != 0L) badge.add(mark("OtherIcons/Puppet", Color.WHITE, tieColor)).padLeft(2f)
            badge.touchable = Touchable.disabled
            // mine as in the design: the emblem in the middle of the frame, the castle behind it, the ribbon below
            badges.addActor(placeInside(badge, centre, h * (if (isMe) myEmblemRise else emblemRise)))
            val name = ribbon(badgeName(VassalTexts.badgeText(player, usernames)), isMe)
            val rise = h * (if (isMe) myRibbonRise else ribbonRise)
            names.addActor(placeInside(name, centre, rise).apply { ribbonRises[this] = rise; isTransform = true })
        }
        lands = newLands
        // owner 2026-12-15: everyone else's hex shows their country, so it never looks empty; no village, border or name
        for (player in view.unnamed()) {
            val nation = ruleset.nations[player.nation] ?: continue
            val emblem = Table().apply {
                add(ImageGetter.getNationPortrait(nation, otherEmblemSize))
                touchable = Touchable.disabled
            }
            others.addActor(placeInside(emblem, KingdomLayout.centre(player.x, player.y), 0f))
        }
    }

    /** The zoom the ribbons were last sized for */
    private var ribbonsAtZoom = 0f

    override fun act(delta: Float) {
        super.act(delta)
        val detail = KingdomLayout.detail(zoom())
        badges.isVisible = detail != KingdomLayout.Detail.Colours
        others.isVisible = badges.isVisible
        names.isVisible = detail == KingdomLayout.Detail.Names
        // owner 2026-12-11 "add user name ribbon": further out the ribbons grow, as far as their hex allows, to stay readable
        if (names.isVisible && zoom() != ribbonsAtZoom) {
            ribbonsAtZoom = zoom()
            for (ribbon in names.children) {
                val rise = ribbonRises[ribbon] ?: continue
                ribbon.setOrigin(ribbon.width / 2, ribbon.height / 2)
                ribbon.setScale(KingdomLayout.ribbonScale(ribbonsAtZoom, ribbon.width, ribbon.height, rise, insideMargin))
            }
        }
        // the tapped hex's label keeps the same size on screen at any zoom, centred on its hex
        val centre = tappedCentre ?: return
        val label = tapped.children.firstOrNull() ?: return
        label.setScale(1f / zoom())
        label.setPosition(centre.x - label.width * label.scaleX / 2, centre.y - label.height * label.scaleY / 2)
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        // a hex's width more than the screen, for emblems and ribbons reaching past their hex
        val margin = KingdomLayout.hexWidth
        seen.set(area.x - margin, area.y - margin, area.width + 2 * margin, area.height + 2 * margin)
        badges.setCullingArea(seen)
        others.setCullingArea(seen)
        names.setCullingArea(seen)
        super.draw(batch, parentAlpha)
    }

    /** [table] centred [rise] above the hex's middle, shrunk if it would reach past the hex (owner 2026-12-11 "make hex
     *  bigger enough to include name and icon in it, so it doesn't look overloaded when lots of players placed together") */
    private fun placeInside(table: Table, centre: Vector2, rise: Float): Table {
        table.pack()
        table.setPosition(centre.x - table.width / 2, centre.y + rise - table.height / 2)
        val scale = KingdomLayout.fitScale(table.width, table.height, rise, insideMargin)
        if (scale < 1f) {
            table.isTransform = true
            table.setOrigin(table.width / 2, table.height / 2)
            table.setScale(scale)
        }
        return table
    }

    private fun drawable(name: String): Drawable? =
        BaseScreen.skinStrings.getUiImageLocation("$kingdomFolder$name")?.let { ImageGetter.getDrawable(it) }

    private fun ribbon(text: String, isMe: Boolean): Table {
        val slot = if (isMe) "OnlineScreen/MyNameTag" else "OnlineScreen/NameTag"
        return Table().apply {
            touchable = Touchable.disabled
            if (kingdom) {
                background = BaseScreen.skinStrings.getUiBackground(slot)
                add(text.toLabel(BaseScreen.skinStrings.getInkColor(slot) ?: Color.WHITE, 14, hideIcons = true)).pad(0f, 2f, 1f, 2f)
            } else {
                background = BaseScreen.skinStrings.getUiBackground("OnlineScreen/NameTag", tintColor = nameTagColor)
                add(text.toLabel(if (isMe) myColor else Color.WHITE, 14, hideIcons = true)).pad(1f, 5f, 1f, 5f)
            }
            pack()
        }
    }

    private fun mark(icon: String, symbol: Color, disc: Color) =
        ImageGetter.getImage(icon).apply { color = symbol }.surroundWithCircle(markSize, color = disc)

    /** Borders, villages and frames of the lands on screen; far out (or without the skin's pieces), each land a
     *  hexagon in its colour */
    private inner class Pieces : Actor() {
        private val box = Rectangle()

        private fun onScreen(land: Land) = box.set(land.centre.x - KingdomLayout.hexWidth, land.centre.y - KingdomLayout.hexHeight,
            2 * KingdomLayout.hexWidth, 2 * KingdomLayout.hexHeight).overlaps(seen)

        override fun draw(batch: Batch, parentAlpha: Float) {
            val w = KingdomLayout.hexWidth
            val h = KingdomLayout.hexHeight
            val old = batch.color.cpy()
            drawGrid(batch, parentAlpha)
            val far = KingdomLayout.detail(zoom()) == KingdomLayout.Detail.Colours
            if (far || !kingdom) {
                for (land in lands) {
                    if (!onScreen(land)) continue
                    batch.setColor(land.colour.r, land.colour.g, land.colour.b, parentAlpha * (if (land.isMe) 1f else fillAlpha))
                    fill.draw(batch, land.centre.x - w * fillInset / 2, land.centre.y - h * fillInset / 2, w * fillInset, h * fillInset)
                }
                batch.color = old
                if (far || !kingdom) return
            }
            // a thin line with a soft glow, as the design's borders; mine is the gold frame instead
            for ((width, alpha) in listOf(borderGlowWidth to borderGlowAlpha, borderWidth to 1f))
                for (land in lands) {
                    if (land.isMe || !onScreen(land)) continue
                    batch.setColor(land.colour.r, land.colour.g, land.colour.b, alpha * parentAlpha)
                    val corners = hexCorners(land.centre.x, land.centre.y, w, h, borderInset)
                    for (i in corners.indices) line(batch, corners[i], corners[(i + 1) % corners.size], width)
                }
            batch.setColor(1f, 1f, 1f, parentAlpha)
            for (land in lands) {
                val settlement = land.settlement ?: continue
                if (!onScreen(land)) continue
                val sw = w * (if (land.isMe) castleWidth else villageWidth)
                val sh = sw * settlement.minHeight / settlement.minWidth
                settlement.draw(batch, land.centre.x - sw / 2, land.centre.y - h * (if (land.isMe) castleDrop else settlementDrop), sw, sh)
            }
            if (frame != null) for (land in lands) {
                if (!land.isMe || !onScreen(land)) continue
                val fw = w * (1 + 2 * frameMarginX)
                val fh = h * (1 + 2 * frameMarginY)
                frame.draw(batch, land.centre.x - fw / 2, land.centre.y - fh / 2, fw, fh)
            }
            batch.color = old
        }

        /** Owner 2026-12-11 "show the hex grid on the entire world (in opacity)": every hex on screen, faint; each
         *  hex draws its three upper-left sides, its neighbours the rest. Gone when the hexes are too small to tap */
        private fun drawGrid(batch: Batch, parentAlpha: Float) {
            val zoom = zoom()
            if (KingdomLayout.hexWidth * zoom < gridFromPixels) return
            val fade = ((KingdomLayout.hexWidth * zoom - gridFromPixels) / gridFromPixels).coerceIn(0f, 1f)
            batch.setColor(gridColour.r, gridColour.g, gridColour.b, gridColour.a * fade * parentAlpha)
            val corners = listOf(KingdomLayout.hexAt(area.x, area.y), KingdomLayout.hexAt(area.x + area.width, area.y),
                KingdomLayout.hexAt(area.x, area.y + area.height), KingdomLayout.hexAt(area.x + area.width, area.y + area.height))
            val w = KingdomLayout.hexWidth
            val h = KingdomLayout.hexHeight
            val width = gridWidth / zoom
            for (x in corners.minOf { it.x } - 1..corners.maxOf { it.x } + 1)
                for (y in corners.minOf { it.y } - 1..corners.maxOf { it.y } + 1) {
                    val c = KingdomLayout.centre(x, y)
                    if (c.x < area.x - w || c.x > area.x + area.width + w || c.y < area.y - h || c.y > area.y + area.height + h) continue
                    val hex = hexCorners(c.x, c.y, w, h)
                    line(batch, hex[4], hex[5], width)   // top
                    line(batch, hex[5], hex[0], width)   // upper left
                    line(batch, hex[0], hex[1], width)   // lower left
                }
        }

        /** A side of a hex, reaching half a line further at both ends so the corners close */
        private fun line(batch: Batch, from: Vector2, to: Vector2, width: Float) {
            val angle = MathUtils.atan2(to.y - from.y, to.x - from.x) * MathUtils.radiansToDegrees
            val startX = from.x - MathUtils.cosDeg(angle) * width / 2
            val startY = from.y - MathUtils.sinDeg(angle) * width / 2
            batch.draw(dot, startX, startY - width / 2, 0f, width / 2, from.dst(to) + width, width, 1f, 1f, angle)
        }
    }

    companion object {
        private const val badgeNameLength = 8

        /** Names longer than a hex is wide are cut on the map; the panel and the neighbour list show them whole */
        fun badgeName(username: String) =
            if (username.length <= badgeNameLength) username else username.take(badgeNameLength - 2) + "..."
        val myColor: Color = Color.GOLD
        private val nameTagColor = Color(0f, 0f, 0f, 0.65f)
        private val underAttackColor = Color(0.95f, 0.3f, 0.25f, 1f)
        private val protectedColor = Color(0.08f, 0.2f, 0.45f, 1f)
        private val tieColor = Color(0.3f, 0.12f, 0.4f, 1f)

        private const val kingdomFolder = "OnlineScreen/Kingdom/"
        /** The skin has every piece of look 1 (tools/ui-skin/skinart/kingdom_pieces.py) */
        fun kingdomPieces(): Boolean = BaseScreen.hasSkin &&
            listOf("Village1", "Village2", "Village3", "Castle", "Frame").all { BaseScreen.skinStrings.getUiImageLocation("$kingdomFolder$it") != null }

        /** My hex holds the castle; every other player one of the three villages, by ID so it never changes */
        fun settlement(isMe: Boolean, playerId: Long) = if (isMe) "Castle" else "Village${Math.floorMod(playerId, 3L) + 1}"

        /** The border colours [OnlineWorldView.colours] indexes: bright on the green land, none of them my gold */
        val borderColours = listOf(
            Color(0.86f, 0.24f, 0.2f, 1f), Color(0.3f, 0.55f, 0.95f, 1f), Color(0.68f, 0.36f, 0.86f, 1f),
            Color(0.2f, 0.78f, 0.72f, 1f), Color(0.95f, 0.55f, 0.15f, 1f), Color(0.92f, 0.4f, 0.68f, 1f),
            Color(0.62f, 0.86f, 0.3f, 1f), Color(0.95f, 0.95f, 0.95f, 1f))

        /** The corners of the flat-topped hexagon [w] x [h] around ([cx], [cy]), shrunk by [inset], from the left one
         *  anticlockwise in screen terms (y up): left, bottom-left, bottom-right, right, top-right, top-left */
        fun hexCorners(cx: Float, cy: Float, w: Float, h: Float, inset: Float = 1f): List<Vector2> {
            val rx = w / 2 * inset
            val ry = h / 2 * inset
            return listOf(Vector2(cx - rx, cy), Vector2(cx - rx / 2, cy - ry), Vector2(cx + rx / 2, cy - ry),
                Vector2(cx + rx, cy), Vector2(cx + rx / 2, cy + ry), Vector2(cx - rx / 2, cy + ry))
        }

        // where the pieces sit, in hex widths and heights from its centre (tuned on screenshots)
        /** The world's faint hex grid: a dark line about 1.2 pixels wide on screen (light lines vanish on snow),
         *  shown once hexes are this wide */
        private val gridColour = Color(0.12f, 0.09f, 0.05f, 0.3f)
        private const val gridWidth = 1.2f
        private const val gridFromPixels = 22f
        private const val borderInset = 0.95f
        private const val borderWidth = 1.1f       // map units; the design's lines are about 1% of a hex wide
        private const val borderGlowWidth = 3.6f
        private const val borderGlowAlpha = 0.28f
        private const val fillInset = 0.96f        // far out: each land a hexagon in its colour, a hair apart
        private const val fillAlpha = 0.8f
        private const val frameMarginX = 30f / 680f   // kingdom_pieces.FRAME_MARGIN over the frame's hexagon
        private const val frameMarginY = 30f / 589f
        // owner 2026-12-11 "make hex bigger enough to include name and icon in it": the emblem in the upper half, the
        // ribbon across the middle, the village below it; all inside the hex
        private const val villageWidth = 0.5f
        private const val castleWidth = 0.8f           // inside the gold frame, its pennant up by the frame's top
        private const val castleDrop = 0.35f
        private const val settlementDrop = 0.47f
        private const val emblemSize = 30f
        private const val myEmblemSize = 38f
        private const val otherEmblemSize = 30f   // as a neighbour's, alone in the middle of the hex   // the design's own emblem is a third larger than the others'
        private const val markSize = 22f
        private const val emblemRise = 0.22f
        private const val ribbonRise = 0.02f
        private const val myEmblemRise = 0.08f
        private const val myRibbonRise = -0.18f
        private const val insideMargin = 5f    // map units between a ribbon or emblem and the hex's edge
    }
}
