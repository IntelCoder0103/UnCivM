package com.unciv.ui.screens.online.fight

import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen

/** The fight's result as the server keeps it; OK goes back to the online world */
class FightResultPopup(screen: BaseScreen, result: String, onOk: () -> Unit) : Popup(screen) {
    init {
        for (line in result.lines()) addGoodSizedLabel(line, hideIcons = true).row()
        addOKButton { onOk() }
    }
}
