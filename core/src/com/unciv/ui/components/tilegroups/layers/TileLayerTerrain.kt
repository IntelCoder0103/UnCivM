package com.unciv.ui.components.tilegroups.layers

import com.unciv.logic.map.HexCoord
import com.unciv.view.getBaseTerrain
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.view.CivView
import com.unciv.view.TileView
import com.unciv.logic.map.NeighborDirection
import com.unciv.ui.components.tilegroups.TileGroup
import com.unciv.ui.components.tilegroups.mix
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import yairm210.purity.annotations.Readonly
import kotlin.random.Random

class TileLayerTerrain(tileGroup: TileGroup, size: Float) : TileLayer(tileGroup, size) {

    companion object {
        /** Edge images (beaches, coasts) go right after the base ground, so features, resources and
         *  improvements are drawn over them instead of under them. */
        fun insertEdgesAfterBase(layers: List<String>, edges: List<String>): List<String> =
            layers.take(1) + edges + layers.drop(1)

        /** Index of the image variant to show on the tile at ([x], [y]). Normally a seeded random pick. With
         *  [coloring] and a multiple of 3 variants, the class (index % 3) is (x + y) mod 3, which differs for every
         *  pair of neighbouring hexes; the variant within that class is still picked at random. */
        /** Index of the variant of an edge image (Name, Name2, Name3...) for the edge between tiles [a] and [b].
         *  Both tiles get the same index, so the two halves of a border shape meet. */
        fun edgeVariantIndex(count: Int, a: HexCoord, b: HexCoord): Int {
            if (count <= 1) return 0
            val (first, second) = if (a.x < b.x || (a.x == b.x && a.y <= b.y)) a to b else b to a
            var h = first.x * 73856093 xor first.y * 19349663 xor second.x * 83492791 xor second.y * 50331653
            h = h xor (h ushr 13)
            h *= 0x5bd1e995
            h = h xor (h ushr 15)
            return Math.floorMod(h, count)
        }

        /** Whether the tile image at [location] is one the tileset draws above all terrain (see
         *  [com.unciv.models.tilesets.TileSetConfig.drawnAboveTerrain]), going by its name without the folder */
        /** Whether a tile picture fades while a unit stands on the tile ([com.unciv.models.tilesets.TileSetConfig.fadeBehindUnits]):
         *  its features' pictures (`ForestGH` included) and its resource's, but not hills, which matter for defence. */
        fun fadesBehindUnit(imageLocation: String, features: Collection<String>, resource: String?): Boolean {
            val name = imageLocation.substringAfterLast('/')
            return features.any { it != Constants.hill && name.startsWith(it) } || (resource != null && name == resource)
        }

        fun isDrawnAboveTerrain(location: String, names: Collection<String>): Boolean =
            names.isNotEmpty() && location.substringAfterLast('/') in names

        /** The town image a capital shows: [location] + "-Capital" when it is a city image (City center...) and
         *  the tileset paints one ([exists]), else [location] (Realistic paints capitals for later eras only) */
        fun capitalOrTown(location: String, isCapital: Boolean, exists: (String) -> Boolean): String {
            if (!isCapital || !location.substringAfterLast('/').startsWith(Constants.cityCenter)) return location
            val capital = "$location-Capital"
            return if (exists(capital)) capital else location
        }

        fun pickVariantIndex(count: Int, x: Int, y: Int, seed: Int, coloring: Boolean): Int {
            val random = Random(seed)
            if (!coloring || count < 3 || count % 3 != 0) return (0 until count).toList().random(random)
            val colorClass = ((x + y) % 3 + 3) % 3
            return (colorClass until count step 3).toList().random(random)
        }
    }

    val tileBaseImages: ArrayList<Image> = ArrayList()
    /** This tile's images that [TileLayerAboveTerrain] draws over all ground (cities), sized and coloured here */
    val raisedImages: ArrayList<Image> = ArrayList()
    /** The [tileBaseImages] that fade while a unit stands here, see [fadesBehindUnit] */
    private val imagesBehindUnits = ArrayList<Image>()
    private var tileImageIdentifiers = listOf<String>()
    private var bottomRightRiverImage: Image? = null
    private var bottomRiverImage: Image? = null
    private var bottomLeftRiverImage: Image? = null

    private fun getTerrainImageLocations(terrainSequence: Sequence<String>): List<String> {
        val allTerrains = terrainSequence.joinToString("+")
        if (strings.tileSetConfig.ruleVariants.containsKey(allTerrains))
            return strings.tileSetConfig.ruleVariants[allTerrains]!!.map { strings.getTile(it) }
        val allTerrainTile = strings.getTile(allTerrains)
        return if (ImageGetter.imageExists(allTerrainTile)) listOf(allTerrainTile)
        else terrainSequence.map { strings.orFallback { getTile(it) } }.toList()
    }

    private fun getImprovementAndResourceImages(resourceAndImprovementSequence: Sequence<String>): List<String> {
        val altogether = resourceAndImprovementSequence.joinToString("+").let { strings.getTile(it) }
        return if (ImageGetter.imageExists(altogether)) listOf(altogether)
        else resourceAndImprovementSequence.map { strings.orFallback { getTile(it) } }.toList()
    }

    private fun usePillagedImprovementImage(tileView: TileView): Boolean {
        if (!tileView.improvementIsPillaged || !UncivGame.Current.settings.showPixelImprovements) return false
        val shownImprovement = tileView.getShownImprovement() ?: return false
        return ImageGetter.imageExists(strings.getTile("$shownImprovement-Pillaged"))
    }

    private fun getTileBaseImageLocations(viewingCiv: CivView?): List<String> {

        val isForceVisible = tileGroup.tileView.isForceVisible()

        if (viewingCiv == null && !isForceVisible)
            return strings.hexagonList

        val tileView = tileGroup.tileView

        val shownImprovement = if (!UncivGame.Current.settings.showPixelImprovements) null
            else if (tileView.decorativeTownImage != null) Constants.cityCenter // a menu town, drawn as a city
            else tileView.getShownImprovement()

        val viewableResource = if (!UncivGame.Current.settings.showPixelImprovements) null
            else tileView.getViewableResource(if (isForceVisible) null else viewingCiv)

        val resourceAndImprovementSequence = if (viewableResource == null && shownImprovement == null)
            emptySequence()
        else sequence {
            if (viewableResource != null)  yield(viewableResource.name)
            if (shownImprovement != null) {
                if (usePillagedImprovementImage(tileView))
                    yield("$shownImprovement-Pillaged")
                else yield(shownImprovement)
            }
        }

        val terrainImages = when {
            tileView.naturalWonder != null -> sequenceOf(tileView.baseTerrain, tileView.naturalWonder!!)
            // very common case, most oceans have nothing else going on
            tileView.terrainFeatures.isEmpty() -> sequenceOf(tileView.baseTerrain)
            else -> sequenceOf(tileView.baseTerrain) + tileView.terrainFeatures.asSequence()
        }

        val edgeImages = getEdgeTileLocations()

        val allTogether = when {
            resourceAndImprovementSequence.any() -> (terrainImages + resourceAndImprovementSequence).joinToString("+")
            tileView.naturalWonder == null && tileView.terrainFeatures.isEmpty() -> tileView.baseTerrain // single string
            else -> terrainImages.joinToString("+")
        }
        val allTogetherLocation = strings.getTile(allTogether)


        val baseHexagon: ArrayList<String> = if (strings.tileSetConfig.useColorAsBaseTerrain)
            ArrayList<String>().apply { add(strings.hexagon) }
        else ArrayList()
        // Edges go right after the base terrain (the first layer), under features, resources and improvements.
        // A single whole-tile image (allTogether, natural wonder backup) still gets them on top.
        return when {
            strings.tileSetConfig.ruleVariants[allTogether] != null -> baseHexagon.apply {
                addAll(insertEdgesAfterBase(
                    strings.tileSetConfig.ruleVariants[allTogether]!!.map { strings.getTile(it) }, edgeImages.toList()))
            }
            ImageGetter.imageExists(allTogetherLocation) -> baseHexagon.apply {
                add(allTogetherLocation)
                addAll(edgeImages)
            }
            tileView.naturalWonder != null -> getNaturalWonderBackupImage(baseHexagon) + edgeImages
            else -> baseHexagon.apply {
                addAll(insertEdgesAfterBase(getTerrainImageLocations(terrainImages), edgeImages.toList()))
                if (resourceAndImprovementSequence.any())
                    addAll(getImprovementAndResourceImages(resourceAndImprovementSequence))
            }
        }
    }

    /** See https://yairm210.github.io/Unciv/Modders/Creating-a-custom-tileset/#edge-images
     * This caches the filenames of edges to be rendered, given that we have ourTerrains and the neighbor has neighborTerrains
     * Since terrains can change over time, if one of these assumptions is false we recalculate the edge tiles
     * */
    private class NeighborEdgeData(val neighbor: TileView, val direction: NeighborDirection?) {
        var ourTerrains: Set<String> = emptySet()
        var neighborTerrains: Set<String> = emptySet()
        var edgeFileNames: List<String> = emptyList()
    }

    // Only explored neighbors can have edge images computed - unexplored neighbors' terrain is unknown.
    // As more neighbors become explored, entries are added here rather than fixed once at construction.
    private val neighborEdgeDataByNeighbor = HashMap<TileView, NeighborEdgeData>()

    /** Edge image location -> the neighbour it borders, so its variant can be picked per edge (see [edgeVariantIndex]) */
    private val edgeNeighbors = HashMap<String, TileView>()

    private fun getEdgeTileLocations(): Sequence<String> =
        tileGroup.neighbors.asSequence().flatMap { neighbor ->
            val neighborEdgeData = neighborEdgeDataByNeighbor.getOrPut(neighbor) {
                val clockPosition = tileGroup.tileView.getNeighborClockPosition(neighbor)
                val direction = NeighborDirection.byClockPosition[clockPosition]
                NeighborEdgeData(neighbor, direction)
            }
            getMatchingEdges(neighborEdgeData).onEach { edgeNeighbors[it] = neighbor }
        }

    /** See https://yairm210.github.io/Unciv/Modders/Creating-a-custom-tileset/#edge-images */
    private fun getMatchingEdges(neighborEdgeData: NeighborEdgeData): List<String>{
        val tileView = tileGroup.tileView
        // If the terrain data is still up to date, used the cached filenames
        if (neighborEdgeData.ourTerrains == tileView.getCachedTerrainNameSet()
            && neighborEdgeData.neighborTerrains == neighborEdgeData.neighbor.getCachedTerrainNameSet())
                return neighborEdgeData.edgeFileNames

        if (neighborEdgeData.direction == null) return emptyList()
        val possibleEdgeImages = strings.edgeImagesByPosition[neighborEdgeData.direction] ?: return emptyList()

        // Required for performance - full matchesFilter is too expensive for something that needs to run every update()
        @Readonly
        fun matchesFilterMinimal(originTileView: TileView, filter: String): Boolean {
            if (originTileView.getCachedTerrainNameSet().contains(filter)) return true
            if (originTileView.getBaseTerrain().type.name == filter) return true
            return false
        }

        // Chain the filter{} and map{} with sequences to avoid creating intermediate list,
        //  but then resolve it to a proper list.
        val cachedSequence = possibleEdgeImages.asSequence().filter {
            if (!matchesFilterMinimal(tileView, it.originTileFilter)) return@filter false
            if (!matchesFilterMinimal(neighborEdgeData.neighbor, it.destinationTileFilter)) return@filter false
            return@filter true
        }.map { it.fileName }.toList()

        neighborEdgeData.ourTerrains = tileView.getCachedTerrainNameSet()
        neighborEdgeData.neighborTerrains = neighborEdgeData.neighbor.getCachedTerrainNameSet()
        neighborEdgeData.edgeFileNames = cachedSequence

        return cachedSequence
    }

    private fun updateTileImage(viewingCiv: CivView?) {
        val tileBaseImageLocations = getTileBaseImageLocations(viewingCiv)

        if (tileBaseImageLocations.size == tileImageIdentifiers.size) {
            if (tileBaseImageLocations.withIndex().all { (i, imageLocation) -> tileImageIdentifiers[i] == imageLocation })
                return // All image identifiers are the same as the current ones, no need to change anything
        }
        tileImageIdentifiers = tileBaseImageLocations

        // Record where old terrain images sit in TileMapLayer so new ones can be inserted at
        // the same position, preserving the isometric Z-order established at map construction.
        val mapInsertIdx = if (parentMapLayer != null && tileBaseImages.isNotEmpty())
            parentMapLayer!!.children.indexOf(tileBaseImages.first())
        else -1
        // In ownedActors, terrain images precede river images; new terrain replaces from index 0.
        val ownedInsertIdx = if (mapInsertIdx >= 0) 0 else -1

        for (image in tileBaseImages) removeOwnedActor(image)
        tileBaseImages.clear()
        imagesBehindUnits.clear()
        raisedImages.clear()
        val drawnAbove = strings.tileSetConfig.drawnAboveTerrain

        var nextMapIdx = mapInsertIdx
        var nextOwnedIdx = ownedInsertIdx

        for (baseLocation in tileBaseImageLocations) {
            // Here we check what actual tiles exist, and pick one - not at random, but based on the tile location,
            // so it stays consistent throughout the game
            if (!ImageGetter.imageExists(baseLocation)) continue

            val ownedLocation = when {
                tileGroup.tileView.owningCity() != null ->
                    strings.getOwnedTileImageLocation(baseLocation, tileGroup.tileView.getOwner()!!)
                tileGroup.tileView.decorativeTownImage != null
                        && baseLocation.substringAfterLast('/') == Constants.cityCenter
                        && ImageGetter.imageExists(tileGroup.tileView.decorativeTownImage!!) ->
                    tileGroup.tileView.decorativeTownImage!!
                else -> baseLocation
            }
            val locationToCheck = capitalOrTown(ownedLocation, tileGroup.tileView.getCity()?.isCapital() == true,
                ImageGetter::imageExists)

            val existingImages = ArrayList<String>()
            existingImages.add(locationToCheck)
            var i = 2
            while (true) {
                val tileVariant = locationToCheck + i
                if (ImageGetter.imageExists(tileVariant)) existingImages.add(tileVariant)
                else break
                i += 1
            }
            val position = tileGroup.tileView.position()
            val edgeNeighbor = edgeNeighbors[baseLocation]
            val variantIndex = if (edgeNeighbor != null) edgeVariantIndex(existingImages.size, position, edgeNeighbor.position())
                else pickVariantIndex(existingImages.size, position.x, position.y,
                    position.hashCode() + locationToCheck.hashCode(), strings.tileSetConfig.variantColoring)
            val finalLocation = existingImages[variantIndex]
            val image = ImageGetter.getImage(finalLocation)
            image.name = finalLocation // for debug mode reveal

            if (isDrawnAboveTerrain(baseLocation, drawnAbove)) {
                image.setHexagonSize(strings.tileSetConfig.tileScales[baseLocation.takeLastWhile { it != '/' }])
                raisedImages.add(image)
                continue
            }
            tileBaseImages.add(image)
            val tileView = tileGroup.tileView
            if (fadesBehindUnit(baseLocation, tileView.terrainFeatures, tileView.getViewableResource(viewingCiv)?.name))
                imagesBehindUnits.add(image)
            if (nextMapIdx >= 0) {
                // Insert at the recorded position to keep isometric Z-order intact.
                ownedActors.add(nextOwnedIdx++, image)
                parentMapLayer!!.addActorAt(nextMapIdx++, image)
            } else {
                addOwnedActor(image)
            }

            if (strings.tileSetConfig.tileScales.isNotEmpty()) {
                val scale = strings.tileSetConfig.tileScales[baseLocation.takeLastWhile { it != '/' }]
                image.setHexagonSize(scale)
            } else {
                image.setHexagonSize()
            }
        }
        tileGroup.layerAboveTerrain.show(raisedImages)
    }

    private fun updateTileColor(viewingCiv: CivView?) {
        val isViewable = isViewable(viewingCiv)
        val tileView = tileGroup.tileView
        val colorPillagedTile = isViewable && (tileView.improvementIsPillaged || tileView.roadIsPillaged) && !usePillagedImprovementImage(tileView)

        val baseTerrainColor = when {
            colorPillagedTile && strings.tileSetConfig.useColorAsBaseTerrain -> tileView.getBaseTerrain()
                .getColor().lerp(Color.BROWN, 0.6f)
            colorPillagedTile -> Color.WHITE.cpy().lerp(Color.BROWN, 0.6f)
            strings.tileSetConfig.useColorAsBaseTerrain && !isViewable -> tileView.getBaseTerrain()
                .getColor().lerp(strings.tileSetConfig.fogOfWarColor, 0.6f)
            strings.tileSetConfig.useColorAsBaseTerrain -> tileView.getBaseTerrain()
                .getColor()
            !isViewable -> Color.WHITE.cpy().lerp(strings.tileSetConfig.fogOfWarColor, 0.6f)
            else -> Color.WHITE.cpy()
        }

        val color = when {
            colorPillagedTile -> Color.WHITE.cpy().lerp(Color.RED.cpy(), 0.5f)
            !isViewable -> Color.WHITE.cpy()
                .lerp(strings.tileSetConfig.fogOfWarColor, 0.6f)
            else -> Color.WHITE.cpy()
        }

        for ((index, image) in tileBaseImages.withIndex())
            image.color = if (index == 0) baseTerrainColor else color
        for (image in raisedImages) image.color = color
        if (hasFadingUnit()) for (image in imagesBehindUnits) image.color.a = strings.tileSetConfig.fadeBehindUnits
    }

    private fun hasFadingUnit() = strings.tileSetConfig.fadeBehindUnits < 1f &&
        (tileGroup.tileView.militaryUnit != null || tileGroup.tileView.civilianUnit != null)

    private fun updateRivers(displayBottomRight: Boolean, displayBottom: Boolean, displayBottomLeft: Boolean) {
        bottomRightRiverImage = updateRiver(bottomRightRiverImage,displayBottomRight, strings.bottomRightRiver)
        bottomRiverImage = updateRiver(bottomRiverImage, displayBottom, strings.bottomRiver)
        bottomLeftRiverImage = updateRiver(bottomLeftRiverImage, displayBottomLeft, strings.bottomLeftRiver)
    }

    private fun updateRiver(currentImage: Image?, shouldDisplay: Boolean, imageName: String): Image? {
        if (!shouldDisplay) {
            currentImage?.let { removeOwnedActor(it) }
            return null
        } else {
            if (currentImage != null) return currentImage // already in place, no movement needed
            if (!ImageGetter.imageExists(imageName)) return null // Old "Default" tileset gets no rivers.
            val newImage = ImageGetter.getImage(imageName)
            newImage.setHexagonSize()
            addOwnedActor(newImage) // rivers always append after terrain images
            return newImage
        }
    }

    fun dim(brightness: Float) {
        invalidate() // we mutate colors in place; the next update() must reset them
        // Dimming with alpha looks weird with overlapping tiles— Can't just set group alpha.
        // Image.draw() doesn't inherit parent colour tints— Can't just set group colour.
        // Covering up with fogImage or adding another tileset image with variable alpha doesn't look good for all terrain shapes— Can't cover up group with image.
        // Directly setting child actor colors breaks Default tileset terrain colours— Need to interpolate between existing and background colour.
        //
        // Reapplying the colour with every update is fine, and doesn't cause the tiles to get darker with every click, because the colours are always reset in either TileGroup.updateTileColor() or the early exit by super.update()/TileGroup.update().
        // Mutating the Color() in-place seems dangerous, but GDX source already mutates even when Kotlin notation suggests it's replacing.
        for (image in tileBaseImages + raisedImages) {
            image.color.lerp(BaseScreen.clearColor, 1-brightness)
        }
    }

    // Everything doUpdate reads: own terrain/improvement/resource/owner/rivers, viewer-dependent visibility,
    // and the exploration state + terrain of neighbors (edge images)
    override fun getUpdateKey(viewingCiv: CivView?): Long {
        val tileView = tileGroup.tileView
        val settings = UncivGame.Current.settings
        var key = 1L
            .mix(viewingCiv?.civName)
            .mix(tileView.isForceVisible())
            .mix(isViewable(viewingCiv))
            .mix(settings.showPixelImprovements)
            .mix(tileView.baseTerrain)
            .mix(tileView.naturalWonder)
            .mix(tileView.terrainFeatures)
            .mix(tileView.getShownImprovement())
            .mix(tileView.decorativeTownImage)
            .mix(tileView.getViewableResource(if (tileView.isForceVisible()) null else viewingCiv)?.name)
            .mix(tileView.improvementIsPillaged)
            .mix(tileView.roadIsPillaged)
            .mix(tileView.getOwner()?.civName)
            .mix(tileView.owningCity() != null)
            .mix(tileView.getCity()?.isCapital() == true) // capitals have their own town image (capitalOrTown)
            .mix(tileView.hasBottomRightRiver).mix(tileView.hasBottomRiver).mix(tileView.hasBottomLeftRiver)
            .mix(hasFadingUnit()) // trees and resource fade behind a unit
        for (neighbor in tileGroup.neighbors) key = key.mix(neighbor.getCachedTerrainNameSet().hashCode())
        return key
    }

    override fun doUpdate(viewingCiv: CivView?) {
        updateTileImage(viewingCiv)
        updateRivers(tileGroup.tileView.hasBottomRightRiver, tileGroup.tileView.hasBottomRiver, tileGroup.tileView.hasBottomLeftRiver)
        updateTileColor(viewingCiv)
    }

    fun reset() {
        isVisible = false
        updateRivers(displayBottomRight = false, displayBottom = false, displayBottomLeft = false)
    }

    private fun getNaturalWonderBackupImage(baseHexagon: ArrayList<String>): ArrayList<String> =
            if (strings.tileSetConfig.useSummaryImages) baseHexagon.apply { add(strings.naturalWonder) }
            else baseHexagon.apply { add(strings.orFallback{ getTile(tileGroup.tileView.naturalWonder!!) }) }

}

data class EdgeTileImage(val fileName:String, val originTileFilter: String, val destinationTileFilter: String, val edgeType: NeighborDirection)
