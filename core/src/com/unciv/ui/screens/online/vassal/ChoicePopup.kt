package com.unciv.ui.screens.online.vassal

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.logic.online.Choice
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 * I took [choice]'s capital: Vassal, Deport or Merge, each with what it means. A taken land offers Deport and Merge only.
 * Later closes it; it comes back at the next look, until the deadline makes it Vassal.
 */
class ChoicePopup(screen: BaseScreen, choice: Choice, names: Map<Long, String>, now: Long, onChoose: (String) -> Unit) : Popup(screen) {
    init {
        val loser = names[choice.loserId] ?: "?"
        addGoodSizedLabel(VassalTexts.choiceText(choice, names), Constants.headingFontSize).row()
        addGoodSizedLabel(VassalTexts.timeLeftText(choice, now), 16, color = Color.LIGHT_GRAY).padBottom(12f).row()
        if (!choice.takenLand)
            option("Vassal", "[$loser] keeps their towns and plays them, but attacks only with your permission") { close(); onChoose("Vassal") }
        option("Deport", if (choice.takenLand) "You take the land and play it yourself"
            else "You take their land and play it; [$loser] starts again elsewhere with their techs, settlers and army") { close(); onChoose("Deport") }
        option("Merge", if (choice.takenLand) "You take the land and the computer plays it for you"
            else "The same as Deport, but the computer plays the land for you") { close(); onChoose("Merge") }
        addCloseButton("Later")
    }

    private fun option(title: String, text: String, action: () -> Unit) {
        val row = Table()
        row.add(title.toTextButton().apply { onActivation { action() } }).minWidth(140f).padRight(16f)
        row.add(text.toLabel(fontSize = 16).apply { wrap = true; setAlignment(Align.left) }).width(stageToShowOn.width / 2 - 180f).left()
        add(row).width(stageToShowOn.width / 2).padBottom(10f).row()
    }
}
