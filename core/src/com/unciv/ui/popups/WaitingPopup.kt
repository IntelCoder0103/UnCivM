package com.unciv.ui.popups

import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.setInkFor
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 *  A small box saying what the game is waiting for ("Sending your land...").
 *
 *  Owner 2026-12-11: the waiting boxes were far too big; picked a small parchment scroll with a spinning wax seal. A
 *  skin with the scroll ([SCROLL]) and the seal ([SEAL]) draws them; other skins get today's popup, sized to the text.
 */
class WaitingPopup(screen: BaseScreen, text: String) : Popup(screen, scrollability) {
    companion object {
        /** One table, no separate (empty, padded) button row: the box stays the scroll's own size */
        val scrollability = Scrollability.None
        const val SCROLL = "General/Popup/Waiting"
        const val SEAL = "General/Popup/WaitingSeal"
        const val sealSize = 36f
        const val turnSeconds = 1.6f
    }

    init {
        BaseScreen.skinStrings.getUiStateImage(SCROLL)?.let { scroll ->
            innerTable.background = scroll
            innerTable.pad(scroll.topHeight, scroll.leftWidth, scroll.bottomHeight, scroll.rightWidth)  // Popup set 20
            innerTable.setInkFor(SCROLL)
        }
        seal()?.let { drawable ->
            val image = Image(drawable)
            image.setSize(sealSize, sealSize)
            image.setOrigin(sealSize / 2, sealSize / 2)
            image.addAction(Actions.forever(Actions.rotateBy(-360f, turnSeconds)))
            add(image).size(sealSize).padRight(10f)
        }
        add(text.toLabel())
    }

    private fun seal(): Drawable? = if (!BaseScreen.hasSkin) null
        else BaseScreen.skinStrings.getUiImageLocation(SEAL)?.let { ImageGetter.getDrawable(it) }
}
