package com.unciv.ui.screens.pickerscreens

import org.junit.Assert.assertEquals
import org.junit.Test

/** The "Adopt" bar of a policy branch has its own skin colours, so a skin can show its cast plate as painted while
 *  the policy buttons keep theirs; skins without them look as before */
class PolicyAdoptBarColorTest {
    @Test
    fun adoptBarDefaultsMatchTheOldButtonColours() {
        assertEquals(PolicyColors.ButtonBGPickable.default, PolicyColors.BranchAdoptPickable.default)
        assertEquals(PolicyColors.ButtonBGNotPickable.default, PolicyColors.BranchAdoptNotPickable.default)
    }
}
