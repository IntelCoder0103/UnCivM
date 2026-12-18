package com.unciv.ui.components.tilegroups.layers

import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.ui.components.tilegroups.TileGroup
import com.unciv.view.CivView

/** Holds the tile images a tileset lists in [com.unciv.models.tilesets.TileSetConfig.drawnAboveTerrain] (cities).
 *  Its map layer is drawn after every tile's ground, light and roads, so such an image can be scaled past its own hex
 *  without the ground of the tiles in front covering it. [TileLayerTerrain] picks, sizes and colours the images and
 *  hands them over with [show]; this layer only keeps them in the back-to-front order of the tiles. */
class TileLayerAboveTerrain(tileGroup: TileGroup, size: Float) : TileLayer(tileGroup, size) {

    private val images = ArrayList<Image>()

    fun show(newImages: List<Image>) {
        if (newImages.isEmpty() && images.isEmpty()) return
        for (image in images) removeOwnedActor(image)
        images.clear()
        val layer = parentMapLayer
        var at = if (layer != null) insertIndex(layer) else -1
        for (image in newImages) {
            images.add(image)
            if (at >= 0) {
                ownedActors.add(image)
                layer!!.addActorAt(at++, image)
            } else addOwnedActor(image)
        }
    }

    /** Where this tile's images go in [layer]: before the first image of any tile drawn after this one (tiles further
     *  front), so a city founded later still goes behind the cities in front of it; -1 = at the end */
    private fun insertIndex(layer: TileMapLayer<*>): Int {
        val tiles = layer.tileLayers
        for (i in tiles.indexOf(this) + 1 until tiles.size) {
            val next = tiles[i].firstOwnedActor() ?: continue
            return layer.children.indexOf(next, true)
        }
        return -1
    }

    fun reset() {
        isVisible = false
    }

    override fun doUpdate(viewingCiv: CivView?) {} // filled by TileLayerTerrain
}
