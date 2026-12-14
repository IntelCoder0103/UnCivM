package com.unciv.ui.images

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.Texture.TextureFilter
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable

/**
 * An image from a file outside the atlases ([ImageGetter.getExternalImage]): every image of one file shares one
 * texture, and it is let go once none of them is on a stage, to be loaded again if one is shown again (owner
 * 2026-12-14, "reduce CPU or RAM on legacy phones": a new texture was made each time and never let go, 30 MB for
 * the world screen tutorial's picture).
 */
class ExternalImage private constructor(private val file: FileHandle) : ImageWithCustomSize(region(take(file))) {
    /** Whether this image counts as a user of its file's texture: from when it is made until it leaves a stage */
    private var holding = true

    override fun setStage(stage: Stage?) {
        val was = this.stage
        super.setStage(stage)
        if (was != null && stage == null && holding) {
            holding = false
            letGo(file)
        } else if (stage != null && !holding) {
            holding = true
            drawable = region(take(file))
        }
    }

    companion object {
        private class Shared(val texture: Texture) { var users = 0 }
        private val shared = HashMap<String, Shared>()

        fun of(file: FileHandle) = ExternalImage(file)

        /** How many files' textures are loaded */
        fun loadedFiles() = shared.size

        private fun key(file: FileHandle) = "${file.type()}:${file.path()}"
        private fun region(texture: Texture) = TextureRegionDrawable(TextureRegion(texture))

        private fun take(file: FileHandle): Texture {
            val entry = shared.getOrPut(key(file)) {
                // not packed in an atlas, so no filter of their own: Linear helps the tutorials' pictures a lot
                Shared(Texture(file).apply { setFilter(TextureFilter.Linear, TextureFilter.Linear) })
            }
            entry.users++
            return entry.texture
        }

        private fun letGo(file: FileHandle) {
            val entry = shared[key(file)] ?: return
            if (--entry.users > 0) return
            shared.remove(key(file))
            entry.texture.dispose()
        }
    }
}
