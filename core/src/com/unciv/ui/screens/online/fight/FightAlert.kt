package com.unciv.ui.screens.online.fight

import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen

/** Someone attacks my land: open the fight now, or later from the fights list */
class FightAlert(screen: BaseScreen, attacker: String, onOpen: () -> Unit) : Popup(screen) {
    init {
        addGoodSizedLabel("[$attacker] is attacking your land!", size = 24, hideIcons = true).padBottom(10f).row()
        addCloseButton("Later")
        addOKButton("Open") { onOpen() }
        equalizeLastTwoButtonWidths()
    }
}
