package com.unciv.ui.images

import com.unciv.dev.FontDesktop
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.fonts.Fonts
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-14, "reduce CPU or RAM on legacy phones": the base game's AbsoluteUnits and EasterEggs sheets are
 *  rarely shown, so their pixels load only when one of their images is first wanted; their names are known at once */
@RunWith(GdxTestRunner::class)
class OnDemandAtlasesTest {
    private val warrior = "TileSets/AbsoluteUnits/Units/Warrior"

    @Before
    fun setUp() {
        ImageGetter.resetAtlases()   // another test may have loaded them already
        Fonts.fontImplementation = FontDesktop()
        ImageGetter.setNewRuleset(TestGame().ruleset)
    }

    @Test
    fun rarelyShownSheetsAreNotLoadedAtStart() {
        assertNull(ImageGetter.getSpecificAtlas("AbsoluteUnits"))
        assertNull(ImageGetter.getSpecificAtlas("EasterEggs"))
        assertNotNull(ImageGetter.getSpecificAtlas("Skin"))
    }

    @Test
    fun theirImagesAndSetsAreKnownBeforeLoading() {
        assertTrue(ImageGetter.imageExists(warrior))
        assertTrue("AbsoluteUnits" in ImageGetter.getAvailableUnitsets())
        assertTrue(warrior in ImageGetter.getAllImageNames())
        assertNull(ImageGetter.getSpecificAtlas("AbsoluteUnits"))
    }

    @Test
    fun wantingOneOfTheirImagesLoadsTheSheet() {
        val drawable = ImageGetter.getDrawableOrNull(warrior)
        assertNotNull(drawable)
        assertNotNull(ImageGetter.getSpecificAtlas("AbsoluteUnits"))
        assertTrue(drawable === ImageGetter.getDrawable(warrior))
    }
}
