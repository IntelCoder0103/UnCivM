package com.unciv.ui.popups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-11: waiting boxes ("Sending your land...") were far too big; picked mock-up 3, a small parchment
 *  scroll with a spinning wax seal (Codex art, ~/Documents/unciv-ui-design/round-1211) */
class WaitingPopupTest {
    private val skin = File("../Images.Skin/Skins/Modern")  // tests run in android/assets

    @Test
    fun theModernSkinHasTheScrollAndTheSeal() {
        assertTrue(File(skin, WaitingPopup.SCROLL + ".9.png").exists())
        assertTrue(File(skin, WaitingPopup.SEAL + ".png").exists())
    }

    @Test
    fun theSealIsSmallAndTurnsCalmly() {
        assertTrue(WaitingPopup.sealSize in 28f..44f)
        assertTrue(WaitingPopup.turnSeconds in 1f..3f)
    }

    /** Seen in game: the default layout put a padded text table and an empty padded button table inside the scroll,
     *  making it 178 px tall instead of ~76. One table, padded only by the scroll's own art, keeps it small */
    @Test
    fun theScrollHoldsOneTableWithNoButtonRow() {
        assertEquals(Popup.Scrollability.None, WaitingPopup.scrollability)
    }

    @Test
    fun onlineScreensUseIt() {
        val online = File("../../core/src/com/unciv/ui/screens/online")
        val offenders = online.walkTopDown().filter { it.extension == "kt" }
            .filter { f -> Regex("""addGoodSizedLabel\("[^"]*\.\.\."""").containsMatchIn(f.readText()) }.map { it.name }.toList()
        assertTrue(offenders.toString(), offenders.isEmpty())
    }
}
