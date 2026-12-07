package com.unciv.ui.screens.online.vassal

import com.unciv.Constants
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen

/** The techs I can give [receiver] (in tech tree order), what one costs and my gems; choosing one gives it */
class GiveTechPopup(screen: BaseScreen, receiver: String, techs: List<String>, cost: Int, gems: Int, onGive: (String) -> Unit) : Popup(screen) {
    init {
        addGoodSizedLabel("Give [$receiver] a tech", Constants.headingFontSize).row()
        addGoodSizedLabel(VassalTexts.techCostText(cost, gems), 16).padBottom(10f).row()
        if (techs.isEmpty())
            addGoodSizedLabel("Nothing to give: they have every tech of yours they can take now (their era, prerequisites first)", 16).row()
        // the font has no tech icons here: names only
        for (tech in techs) add(tech.toTextButton(hideIcons = true).apply {
            if (gems < cost) disable() else onActivation { this@GiveTechPopup.close(); onGive(tech) }
        }).minWidth(240f).padBottom(4f).row()
        addCloseButton()
    }
}
