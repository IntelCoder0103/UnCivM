package com.unciv.ui.screens.online.vassal

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.Constants
import com.unciv.logic.online.Choice
import com.unciv.logic.online.Ties
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen

/** What the vassals popup can ask for; each one closes it */
interface VassalActions {
    fun revolt()
    fun answer(requestId: Long, approve: Boolean)
    fun setController(landId: Long, on: Boolean)
    fun openHeld(landId: Long)
    fun choose(choice: Choice)
}

/** My choices to make, my master, my vassals and my taken lands, each section shown only when it has something */
class VassalsPopup(screen: BaseScreen, ties: Ties, names: Map<Long, String>, now: Long, actions: VassalActions) : Popup(screen) {
    init {
        addGoodSizedLabel("Vassals", Constants.headingFontSize).row()
        ties.waitingFor?.let { addGoodSizedLabel(VassalTexts.waitingText(it, names), 16).padBottom(6f).row() }
        if (ties.choicesToMake.isNotEmpty()) {
            heading("Choices to make")
            for (choice in ties.choicesToMake) add(Table().apply {
                add(VassalTexts.choiceText(choice, names).toLabel(fontSize = 20)).padRight(12f)
                add(VassalTexts.timeLeftText(choice, now).toLabel(Color.LIGHT_GRAY, 16)).padRight(12f)
                add("Choose".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.choose(choice) } })
            }).left().padBottom(4f).row()
        }
        if (ties.masterId != 0L) {
            heading("My master: [${names[ties.masterId] ?: "?"}]")
            if (ties.lockUntil > now) addGoodSizedLabel(VassalTexts.lockText(ties.lockUntil, now), 16).row()
            // popup cells fill their width by default: a lone button would stretch across the popup
            else add("Revolt".toTextButton().apply { onActivation { close(); actions.revolt() } }).fill(false, false).padBottom(6f).row()
            for (request in ties.myRequests)
                addGoodSizedLabel(VassalTexts.myRequestText(request, names), 16, color = Color.LIGHT_GRAY).row()
        }
        if (ties.vassals.isNotEmpty()) {
            heading("My vassals")
            for (vassal in ties.vassals) {
                addGoodSizedLabel(names[vassal] ?: "?", 20).left().row()
                for (request in ties.requests.filter { it.vassalId == vassal }) add(Table().apply {
                    add(VassalTexts.requestText(request, names).toLabel(fontSize = 16)).padRight(12f)
                    add("Approve".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.answer(request.id, true) } }).padRight(6f)
                    add("Deny".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.answer(request.id, false) } })
                }).left().padBottom(4f).row()
            }
        }
        if (ties.held.isNotEmpty()) {
            heading("My taken lands")
            for (land in ties.held) add(Table().apply {
                add((names[land.id] ?: "?").toLabel(fontSize = 20)).padRight(12f)
                val playedBy = if (land.controller) "The computer plays it" else "You play it"
                add(playedBy.toLabel(Color.LIGHT_GRAY, 16)).padRight(12f)
                val switch = if (land.controller) "Play it myself" else "Let the computer play it"
                add(switch.toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.setController(land.id, !land.controller) } }).padRight(6f)
                add("Open".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.openHeld(land.id) } })
            }).left().padBottom(4f).row()
        }
        if (ties.masterId == 0L && ties.vassals.isEmpty() && ties.held.isEmpty() && ties.choicesToMake.isEmpty() && ties.waitingFor == null)
            addGoodSizedLabel("You have no master, no vassals and no taken lands. Take a neighbour's capital in a fight to win one.", 16).row()
        addCloseButton()
    }

    private fun heading(text: String) {
        addGoodSizedLabel(text, 22).padTop(10f).padBottom(4f).row()
    }
}
