package com.unciv.ui.screens.online.fight

import com.unciv.ui.components.ButtonPurpose
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.online.fight.FightRole
import com.unciv.ui.components.extensions.isEnabled
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.worldscreen.WorldScreen

/**
 * The fight's own bar at the top right, where the overview button and income would be: the round, whose turn it is and
 * the time left, the players by side, and End turn, Switch side and Leave (the last two not for the land's owner).
 */
class FightBar(private val mode: FightMode, private val screen: WorldScreen) : Table(BaseScreen.skin) {
    private val roundLabel = "".toLabel(fontSize = 18, hideIcons = true)
    private val turnLabel = "".toLabel(fontSize = 24, hideIcons = true)
    private val timeLabel = "".toLabel(fontSize = 24, hideIcons = true)
    private val sidesLabel = "".toLabel(fontSize = 16, hideIcons = true)
    private val noteLabel = "".toLabel(fontColor = Color.ORANGE, fontSize = 16, hideIcons = true)
    private val endTurnButton = "End turn".toTextButton()
    private val switchButton = "Switch side".toTextButton()
    private val leaveButton = "Leave".toTextButton(ButtonPurpose.Leave.style())
    private var shownSeconds = -1L

    init {
        background = BaseScreen.skinStrings.getUiBackground("OnlineScreen/FightBar", tintColor = Color(0.05f, 0.08f, 0.2f, 0.92f))
        pad(10f)
        defaults().pad(3f, 8f, 3f, 8f)
        add(roundLabel).left()
        add(turnLabel).expandX()
        add(timeLabel).right().row()
        add(sidesLabel).colspan(3).left().row()
        add(noteLabel).colspan(3).row()
        val buttons = Table()
        buttons.defaults().pad(4f)
        buttons.add(endTurnButton)
        if (!mode.isOwner) {
            buttons.add(switchButton)
            buttons.add(leaveButton)
        }
        add(buttons).colspan(3).right()

        endTurnButton.onActivation(binding = KeyboardBinding.NextTurn) { mode.endTurn() }
        switchButton.onActivation {
            ConfirmPopup(screen, "Are you sure? You go over to the other side and your turn ends.", "Switch side") { mode.switchSide() }.open()
        }
        leaveButton.onActivation {
            ConfirmPopup(screen, "Are you sure? You leave the fight; your units come home when it ends.", "Leave") { mode.leave() }.open()
        }
    }

    fun update() {
        val state = mode.state
        roundLabel.setText(FightBarText.round(state))
        turnLabel.setText(if (mode.isRunning) FightBarText.turn(state, mode.me, nameMap()) else "The fight is over")
        turnLabel.color = if (mode.isMyTurn) Color.GOLD else Color.WHITE
        sidesLabel.setText(sides())
        noteLabel.setText(when {
            mode.sending -> "Sending the turn..."
            mode.offline -> "Cannot reach the online server."
            else -> ""
        })
        val canAct = mode.isMyTurn && !mode.sending
        endTurnButton.isEnabled = canAct
        switchButton.isEnabled = canAct
        leaveButton.isEnabled = canAct
        updateTime()
        pack()
        place()
    }

    override fun act(delta: Float) {
        super.act(delta)
        updateTime()
    }

    private fun updateTime() {
        val now = System.currentTimeMillis()
        val seconds = (mode.open.info.deadline - now) / 1000
        if (seconds == shownSeconds) return
        shownSeconds = seconds
        timeLabel.setText(if (mode.isRunning) FightBarText.timeLeft(mode.open.info.deadline, now) else "")
    }

    /** Top right; below the top bar when the screen is too narrow for both side by side */
    private fun place() {
        val stage = screen.stage
        val left = screen.topBar.getSelectedCivWidth()
        val y = if (left + width + 20f > stage.width) screen.topBar.y - height - 5f else stage.height - height - 5f
        setPosition(stage.width - width - 5f, y)
    }

    private fun nameMap(): Map<String, String> = mode.state.allPlayerIds().associateWith { mode.nameOf(it) }

    private fun sides(): String {
        val state = mode.state
        val players = state.allPlayerIds().filter { it != state.defenderId && it !in state.leftIds }
        val attackers = players.filter { state.sideOf(it) == FightRole.Attacker }.map { mode.nameOf(it) }
        val defence = listOf(mode.nameOf(state.defenderId)) + players.filter { state.sideOf(it) == FightRole.Helper }.map { mode.nameOf(it) }
        return "Attackers: ${attackers.joinToString(", ")}    Defence: ${defence.joinToString(", ")}"
    }
}
