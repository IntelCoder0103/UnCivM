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
class ChooseUnitsPopup(screen: BaseScreen, land: GameInfo, myId: String, onChosen: (List<Int>) -> Unit) : Popup(screen) {
    init {
        val units = canFight(land, myId).sortedBy { it.name }
        val chosen = units.map { it.id }.toMutableSet()
        addGoodSizedLabel("Choose the units to send").padBottom(8f).row()
        lateinit var send: TextButton
        for (unit in units) {
            lateinit var box: CheckBox
            // the skin's boxes look alike ticked or not: the text says it, and a unit staying home is greyed
            fun show(ticked: Boolean) {
                box.setText(rowText(unit.name.tr(), unit.health, ticked))
                box.label.color = if (ticked) Color.WHITE else Color.LIGHT_GRAY
            }
            box = rowText(unit.name.tr(), unit.health, true).toCheckBox(true) { ticked ->
                if (ticked) chosen += unit.id else chosen -= unit.id
                send.isEnabled = chosen.isNotEmpty()
                show(ticked)
            }
            show(true)
            add(box).left().row()
        }
        addCloseButton("Cancel")
        send = addOKButton("Send") { onChosen(units.map { it.id }.filter { it in chosen }) }.actor
        send.isEnabled = chosen.isNotEmpty()
        equalizeLastTwoButtonWidths()
    }

    companion object {
        /** A unit's row: [name] (already translated), its health, and whether it goes or stays home */
        fun rowText(name: String, health: Int, ticked: Boolean) =
            "$name ($health%): " + (if (ticked) "goes" else "stays home")

        /** The units that can go to a fight: military land units */
        fun canFight(land: GameInfo, myId: String) =
            land.getCivilization(myId).units.getCivUnits().filter { it.isMilitary() && it.baseUnit.isLandUnit }.toList()
    }
}
