package com.unciv.ui.images

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.viewport.ScreenViewport
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito

/** Owner 2026-12-14, "reduce CPU or RAM on legacy phones": images from files outside the atlases (tutorial pictures,
 *  the online backgrounds) made a new texture every time they were shown and never let it go */
@RunWith(GdxTestRunner::class)
class ExternalImageTest {
    private val file = Gdx.files.internal("ExtraImages/banner.png")
    private fun ExternalImage.texture() = (drawable as TextureRegionDrawable).region.texture

    @Test
    fun imagesOfOneFileShareOneTexture() {
        val a = ImageGetter.getExternalImage(file) as ExternalImage
        val b = ImageGetter.getExternalImage(file) as ExternalImage
        assertSame(a.texture(), b.texture())
        assertEquals(1, ExternalImage.loadedFiles())
        val stage = Stage(ScreenViewport(), Mockito.mock(Batch::class.java))
        stage.addActor(a)
        stage.addActor(b)
        a.remove()
        b.remove()
        assertEquals(0, ExternalImage.loadedFiles())
    }

    @Test
    fun theTextureGoesWhenNoImageOfItIsOnAStageAndComesBackWhenShownAgain() {
        val image = ImageGetter.getExternalImage(file) as ExternalImage
        val table = Table()
        table.add(image)   // laid out before it is shown: keeps its texture
        assertEquals(1, ExternalImage.loadedFiles())
        val stage = Stage(ScreenViewport(), Mockito.mock(Batch::class.java))
        stage.addActor(table)
        val before = image.texture()
        table.remove()
        assertEquals(0, ExternalImage.loadedFiles())
        stage.addActor(table)
        assertEquals(1, ExternalImage.loadedFiles())
        assertNotSame(before, image.texture())
        stage.dispose()
        assertEquals(0, ExternalImage.loadedFiles())
    }
}
