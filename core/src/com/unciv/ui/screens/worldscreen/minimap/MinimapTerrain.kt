package com.unciv.ui.screens.worldscreen.minimap

import com.badlogic.gdx.graphics.Color

/**
 * The minimap's painted terrain (owner 2026-12-11 picked "seamless painted"): a skin that has Codex's painted hex for a
 * tile's terrain ([FOLDER]/<name>) draws it in place of today's tinted hexagon; ownership shows as the borders.
 */
object MinimapTerrain {
    const val FOLDER = "WorldScreen/Minimap/Terrain"
    /** Owner 2026-12-11 "atlas version": territory as a dotted line (this image, white, tinted in the owner's colour) */
    const val BORDER_DASH = "WorldScreen/Minimap/BorderDash"
    /** ...and the view box in the skin's colour of this name (the atlas's thin gold) */
    const val viewColourKey = "minimapView"

    fun viewColour(skinColors: Map<String, Color>): Color? = skinColors[viewColourKey]

    /** The paintings a skin may have, one per name */
    val PAINTED = listOf("Grassland", "Plains", "Desert", "Tundra", "Snow", "Coast", "Ocean", "Lake", "Hill", "Mountain",
        "Forest", "Jungle", "Marsh", "Ice", "Flood plains", "City")

    /** What grows or lies on the ground shows before the ground; a hill before its ground */
    private val featureOrder = listOf("Forest", "Jungle", "Marsh", "Ice", "Flood plains", "Hill")
    private val groundNames = mapOf("Lakes" to "Lake")

    /** The painting for a tile on [baseTerrain] with [features]; null when there is none (a mod's own ground) */
    fun imageFor(baseTerrain: String, features: List<String>, isCityCenter: Boolean): String? {
        if (isCityCenter) return "City"
        featureOrder.firstOrNull { it in features }?.let { return it }
        return (groundNames[baseTerrain] ?: baseTerrain).takeIf { it in PAINTED }
    }
}
