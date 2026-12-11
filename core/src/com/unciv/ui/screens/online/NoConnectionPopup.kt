package com.unciv.ui.screens.online

import com.unciv.ui.components.ButtonPurpose
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 * The server did not answer: try again, or go back.
 * [onBack] runs after Back closes the popup; a screen with nothing to show passes one that leaves it.
 */
class NoConnectionPopup(screen: BaseScreen, onBack: () -> Unit = {}, retry: () -> Unit) : Popup(screen) {
    init {
        addGoodSizedLabel("Cannot reach the online server.").colspan(2).row()
        addButton("Back", style = ButtonPurpose.Leave.style()) {
            close()
            onBack()
        }
        addButton("Try again") {
            close()
            retry()
        }
    }
}
