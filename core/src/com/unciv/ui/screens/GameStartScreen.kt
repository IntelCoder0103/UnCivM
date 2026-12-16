package com.unciv.ui.screens

import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 * Shown while the game loads, before the atlas and the skin exist: the scene for the time of day ([SplashScene]), its
 * title and a shimmering gold bar filling as [progress] goes ([SplashLayout] places them).
 */
class GameStartScreen(val progress: LoadingProgress = LoadingProgress()) : BaseScreen() {
    private val picture = SplashScene.now()
    private val scene = ImageGetter.getExternalImage(picture.scene)
    private val title = ImageGetter.getExternalImage(picture.title)
    private val bar = ShimmerBar { progress.fraction }
    private val sceneW = scene.drawable.minWidth
    private val sceneH = scene.drawable.minHeight
    private val titleW = title.drawable.minWidth
    private val titleH = title.drawable.minHeight

    init {
        stage.addActor(scene)
        stage.addActor(title)
        stage.addActor(bar)
        layout()
    }

    override fun resize(width: Int, height: Int) {
        super.resize(width, height)
        layout()
    }

    private fun layout() {
        val boxes = SplashLayout.of(stage.width, stage.height, sceneW, sceneH, titleW, titleH)
        boxes.scene.run { scene.setBounds(x, y, width, height) }
        boxes.title.run { title.setBounds(x, y, width, height) }
        boxes.bar.run { bar.setBounds(x, y, width, height) }
    }

    override fun dispose() {
        bar.dispose()
        super.dispose()
    }
}
