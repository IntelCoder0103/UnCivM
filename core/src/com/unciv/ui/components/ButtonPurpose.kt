package com.unciv.ui.components

import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.unciv.ui.screens.basescreen.BaseScreen

/** What a button does, and so which of the skin's button styles it wears (Modern: cast metals). Owner 2026-12-10:
 *  "use suitable button style for purpose not just brown for all". Skins without a style fall back to the default. */
enum class ButtonPurpose(val styleName: String) {
    /** Everything else: bronze */
    Normal("default"),
    /** Close, back, exit: leaves without changing anything - dark bronze (owner, same day: "don't use silver button,
     *  doesn't look good", picked dark bronze from the mock-ups) */
    Leave("darkbronze"),
    /** OK, start, pick, adopt: goes ahead - emerald */
    Confirm("positive"),
    /** Spends gold or gems - gold */
    Buy("gold"),
    /** Deletes, destroys, declares war - crimson */
    Danger("negative");

    /** The skin's style for this purpose, else its default style */
    fun style(): TextButtonStyle = BaseScreen.skin.optional(styleName, TextButtonStyle::class.java)
        ?: BaseScreen.skin.get(TextButtonStyle::class.java)
}
