package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.online.OnlineWorldView
import com.unciv.models.ruleset.Ruleset
import com.unciv.ui.components.extensions.surroundWithCircle
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.mapeditorscreen.EditorMapHolder
import com.unciv.ui.screens.online.vassal.VassalTexts

/**
 * The players' badges (portrait and name) over the online map. The map draws only its own tile layers, so the badges
 * live in this stage-level layer, which copies the map's position and zoom every frame (Task 0 finding).
 * Own hex and neighbours are tinted with the map's own tile highlight, so those move with the map by themselves.
 */
class OnlineWorldOverlay(private val holder: EditorMapHolder) : Group() {
    private val names = ArrayList<Table>()
    private val origin = Vector2()

    init {
        touchable = Touchable.disabled // taps go through to the map
    }

    /** [underAttack]: player IDs whose land has a running fight; players still protected get a shield mark */
    fun show(view: OnlineWorldView, ruleset: Ruleset, underAttack: Set<Long> = emptySet(), now: Long = System.currentTimeMillis()) {
        clearChildren()
        names.clear()
        for (group in holder.tileGroups.values) group.layerOverlay.hideHighlight()
        val neighbours = view.neighbours().toSet()
        val usernames = view.players.associate { it.id to it.username }
        for (player in view.players) {
            val tile = holder.tileMap.getIfTileExistsOrNull(player.x, player.y) ?: continue
            val group = holder.tileGroups[tile] ?: continue
            val isMe = player == view.myPlayer
            when {
                isMe -> group.layerOverlay.showHighlight(myColor, 0.55f)
                player in neighbours -> group.layerOverlay.showHighlight(neighbourColor, 0.5f)
            }
            val badge = Table()
            val portrait = Table()
            ruleset.nations[player.nation]?.let { portrait.add(ImageGetter.getNationPortrait(it, 30f)) }
            // the game's war mark (black) on a bright red disc for a land under attack; a white shield on dark blue for a protected one
            when {
                player.id in underAttack -> portrait.add(mark(NotificationIcon.War, Color.BLACK, underAttackColor)).padLeft(2f)
                player.immuneUntil > now || player.clearing -> portrait.add(mark("OtherIcons/Shield", Color.WHITE, protectedColor)).padLeft(2f)
            }
            // a vassal's chain; a taken land's puppet mark (its badge names the holder)
            if (player.masterId != 0L) portrait.add(mark("OtherIcons/Link", Color.WHITE, tieColor)).padLeft(2f)
            if (player.heldBy != 0L) portrait.add(mark("OtherIcons/Puppet", Color.WHITE, tieColor)).padLeft(2f)
            badge.add(portrait).row()
            val name = Table().apply {
                background = BaseScreen.skinStrings.getUiBackground("OnlineScreen/NameTag", tintColor = nameTagColor)
                add(badgeName(VassalTexts.badgeText(player, usernames)).toLabel(if (isMe) myColor else Color.WHITE, 14, hideIcons = true)).pad(1f, 5f, 1f, 5f)
            }
            names += name
            badge.add(name).padTop(2f)
            badge.pack()
            badge.setPosition(group.x + group.width / 2 - badge.width / 2, group.y + group.height / 2 - badge.height / 2 - 6f)
            addActor(badge)
        }
    }

    private fun mark(icon: String, symbol: Color, disc: Color) =
        ImageGetter.getImage(icon).apply { color = symbol }.surroundWithCircle(26f, color = disc)

    override fun act(delta: Float) {
        super.act(delta)
        val map = holder.actor ?: return
        map.localToStageCoordinates(origin.set(0f, 0f))
        setPosition(origin.x, origin.y)
        setScale(holder.scaleX)
        val showNames = holder.scaleX >= namesFromZoom
        for (name in names) name.isVisible = showNames
    }

    companion object {
        /** Names are unreadable below this zoom (Task 0 finding); portraits stay */
        const val namesFromZoom = 0.75f
        private const val badgeNameLength = 8

        /** Names longer than a hex is wide are cut on the map; the panel and the neighbour list show them whole */
        fun badgeName(username: String) =
            if (username.length <= badgeNameLength) username else username.take(badgeNameLength - 2) + "..."
        val myColor: Color = Color.GOLD
        val neighbourColor: Color = Color(0.9f, 0.15f, 0.1f, 1f)
        private val nameTagColor = Color(0f, 0f, 0f, 0.65f)
        private val underAttackColor = Color(0.95f, 0.3f, 0.25f, 1f)
        private val protectedColor = Color(0.08f, 0.2f, 0.45f, 1f)
        private val tieColor = Color(0.3f, 0.12f, 0.4f, 1f)
    }
}
