package com.unciv.ui.images

import com.unciv.Constants

/**
 * Unit sets beside the default one (owner 2026-12-15: keep the painted units and the realistic ones, "make it
 * switchable from options"). A second set may hold only some units: the rest show the default set's pictures.
 */
object UnitSetImages {
    /** The unit sets to look in for a unit's picture, the chosen one first */
    fun setsToTry(unitSet: String?): List<String?> =
        if (unitSet == null || unitSet == Constants.defaultUnitset) listOf(unitSet)
        else listOf(unitSet, Constants.defaultUnitset)

    /** Where a unit set keeps its own portrait of a unit, used instead of UnitPortraits/<name> when it exists */
    fun portraitPath(unitSet: String?, unitName: String) = "TileSets/$unitSet/UnitPortraits/$unitName"

    /** Unit sets whose every unit is painted facing right (owner 2026-12-15: units face the way they moved, "so
     *  knowing the base facing direction is important"). Other sets' facing is unknown: they are never mirrored. */
    private val paintedFacingRight = setOf(Constants.defaultUnitset, "Realistic")

    /** Whether the unit picture at [imageLocation] (`TileSets/<set>/Units/<name>`) is drawn mirrored */
    fun mirrored(imageLocation: String, facingLeft: Boolean) =
        facingLeft && imageLocation.split('/').let { it.size > 2 && it[0] == "TileSets" && it[1] in paintedFacingRight }

    /** Where across its canvas (0 = left edge, 1 = right) a trimmed picture's visible part is centred: the mirror turns
     *  about it, so a unit stays on its side of the hex (military right, civilian left) */
    fun mirrorAxis(offsetX: Float, packedWidth: Int, originalWidth: Int) = (offsetX + packedWidth / 2f) / originalWidth

    /** How far to move a picture drawn with scaleX = -[scale] about [originX] so the point [centreX] (both in the
     *  picture's own units) lands where it does unmirrored */
    fun mirrorShift(centreX: Float, originX: Float, scale: Float) = 2 * scale * (centreX - originX)
}
