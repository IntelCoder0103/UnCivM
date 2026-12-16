package com.unciv.ui.screens.online.vassal

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.Constants
import com.unciv.logic.online.Choice
import com.unciv.logic.online.SupportRequest
import com.unciv.logic.online.Ties
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.disable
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
    /** Shows my vassal's land to look at, changing nothing */
    fun lookAt(vassalId: Long)
    fun choose(choice: Choice)
    fun setTribute(vassalId: Long, percent: Int)
    fun askSupport(fightId: Long, vassalId: Long)
    fun giveTech(receiverId: Long)
    fun sendSupport(request: SupportRequest)
}

/** What the popup needs beyond my ties: the tribute limit and the running fight I attack in (to ask for support) */
class VassalExtras(val maxTribute: Int, val myAttack: Long?)

/** My choices to make, my master, my vassals and my taken lands, each section shown only when it has something */
class VassalsPopup(screen: BaseScreen, ties: Ties, names: Map<Long, String>, now: Long, extras: VassalExtras,
                   actions: VassalActions) : Popup(screen) {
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
            addGoodSizedLabel(VassalTexts.myTributeText(ties.myTribute, ties.masterId, names), 16).row()
            for (request in ties.supportAsked) add(Table().apply {
                add(VassalTexts.supportText(request, names, now).toLabel(fontSize = 16)).padRight(12f)
                if (request.state == "Waiting")
                    add("Send units".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.sendSupport(request) } })
            }).left().padBottom(4f).row()
            for (request in ties.myRequests)
                addGoodSizedLabel(VassalTexts.myRequestText(request, names), 16, color = Color.LIGHT_GRAY).row()
        }
        if (ties.vassals.isNotEmpty()) {
            heading("My vassals")
            for (vassal in ties.vassals) {
                addGoodSizedLabel(names[vassal] ?: "?", 20).left().row()
                val tribute = ties.tribute[vassal] ?: 0
                add(Table().apply {
                    add(VassalTexts.tributeText(tribute).toLabel(fontSize = 16)).padRight(8f)
                    add("−".toTextButton().apply {
                        if (tribute <= 0) disable()
                        else onActivation { this@VassalsPopup.close(); actions.setTribute(vassal, (tribute - 5).coerceAtLeast(0)) }
                    }).padRight(4f)
                    add("+".toTextButton().apply {
                        if (tribute >= extras.maxTribute) disable()
                        else onActivation { this@VassalsPopup.close(); actions.setTribute(vassal, (tribute + 5).coerceAtMost(extras.maxTribute)) }
                    }).padRight(12f)
                    add("Give a tech".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.giveTech(vassal) } }).padRight(6f)
                    add("Look at their land".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.lookAt(vassal) } }).padRight(6f)
                    val fight = extras.myAttack
                    if (fight != null && ties.supportAsking.none { it.fightId == fight && it.vassalId == vassal })
                        add("Ask for support".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.askSupport(fight, vassal) } })
                }).left().padBottom(4f).row()
                for (request in ties.supportAsking.filter { it.vassalId == vassal })
                    addGoodSizedLabel(VassalTexts.askingText(request, names), 16, color = Color.LIGHT_GRAY).left().row()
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
                add("Give a tech".toTextButton().apply { onActivation { this@VassalsPopup.close(); actions.giveTech(land.id) } }).padRight(6f)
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
