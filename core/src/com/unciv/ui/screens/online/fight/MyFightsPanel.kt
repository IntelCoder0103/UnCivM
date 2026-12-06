package com.unciv.ui.screens.online.fight

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.online.FightInfo
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.screens.basescreen.BaseScreen

/** My running fights, each with Open; a join waiting for the next turn shows as joining */
class MyFightsPanel(private val onOpen: (FightInfo) -> Unit) : Table() {
    private val rows = Table()

    init {
        background = BaseScreen.skinStrings.getUiBackground("OnlineScreen/MyFightsPanel", tintColor = Color(0.05f, 0.08f, 0.2f, 0.92f))
        pad(10f)
        add("My fights".toLabel(fontSize = 22)).left().padBottom(6f).row()
        add(rows).growX()
    }

    /** [names]: usernames by player ID */
    fun show(fights: List<FightInfo>, myId: Long, names: Map<Long, String>) {
        rows.clear()
        val running = fights.filter { it.state == "Running" }
        isVisible = running.isNotEmpty()
        for (fight in running) {
            val defender = names[fight.defenderId] ?: "?"
            val title = if (fight.defenderId == myId) "Your land" else "[$defender]'s land"
            val turn = if (fight.currentPlayer == myId) "Your turn" else "Round [${fight.round}]"
            rows.add(Table().apply {
                add(title.toLabel(fontSize = 18, hideIcons = true)).left().row()
                add(turn.toLabel(if (fight.currentPlayer == myId) Color.GOLD else Color.LIGHT_GRAY, 14, hideIcons = true)).left()
            }).left().growX()
            if (fight.players.any { it.id == myId && !it.left })
                rows.add("Open".toTextButton().apply { onActivation { onOpen(fight) } }).padLeft(8f).padTop(3f).padBottom(3f).row()
            else rows.add("Joining...".toLabel(Color.LIGHT_GRAY, 14)).padLeft(8f).row()
        }
        pack()
    }
}
