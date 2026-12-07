package com.unciv.ui.screens.online.fight

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.unciv.logic.GameInfo
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.isEnabled
import com.unciv.ui.components.extensions.toCheckBox
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen

/** My military land units at home, each with a box, all ticked at first; Send is off with none ticked */
/** Ticks the units to send; with [most] (support for a master), the strongest [most] are ticked first and no more go */
class ChooseUnitsPopup(screen: BaseScreen, land: GameInfo, myId: String, most: Int = Int.MAX_VALUE, onChosen: (List<Int>) -> Unit) : Popup(screen) {
    init {
        val units = canFight(land, myId).sortedBy { it.name }
        val chosen = startChosen(units.map { it.id to it.baseUnit.strength }, most).toMutableSet()
        addGoodSizedLabel("Choose the units to send").padBottom(if (most == Int.MAX_VALUE) 8f else 2f).row()
        if (most != Int.MAX_VALUE) addGoodSizedLabel("At most [$most] units", 16).padBottom(8f).row()
        lateinit var send: TextButton
        for (unit in units) {
            lateinit var box: CheckBox
            // the skin's boxes look alike ticked or not: the text says it, and a unit staying home is greyed
            fun show(ticked: Boolean) {
                box.setText(rowText(unit.name.tr(), unit.health, ticked))
                box.label.color = if (ticked) Color.WHITE else Color.LIGHT_GRAY
            }
            val goes = unit.id in chosen
            box = rowText(unit.name.tr(), unit.health, goes).toCheckBox(goes) { ticked ->
                if (ticked) chosen += unit.id else chosen -= unit.id
                send.isEnabled = canSend(chosen.size, most)
                show(ticked)
            }
            show(goes)
            add(box).left().row()
        }
        addCloseButton("Cancel")
        send = addOKButton("Send") { onChosen(units.map { it.id }.filter { it in chosen }) }.actor
        send.isEnabled = canSend(chosen.size, most)
        equalizeLastTwoButtonWidths()
    }

    companion object {
        /** A unit's row: [name] (already translated), its health, and whether it goes or stays home */
        fun rowText(name: String, health: Int, ticked: Boolean) =
            "$name ($health%): " + (if (ticked) "goes" else "stays home")

        /** The unit IDs ticked at first, of (ID, strength) pairs: all of them, or the strongest [most] */
        fun startChosen(units: List<Pair<Int, Int>>, most: Int): List<Int> =
            units.sortedByDescending { it.second }.take(most).map { it.first }

        fun canSend(count: Int, most: Int) = count in 1..most

        /** The units that can go to a fight: military land units */
        fun canFight(land: GameInfo, myId: String) =
            land.getCivilization(myId).units.getCivUnits().filter { it.isMilitary() && it.baseUnit.isLandUnit }.toList()
    }
}
