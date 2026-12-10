package com.unciv.models.skins

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.unciv.UncivGame
import com.unciv.ui.components.BandedButtonDrawable
import com.unciv.ui.components.PaperPaneDrawable
import com.unciv.ui.images.ImageGetter

class SkinStrings(skin: String = UncivGame.Current.settings.skin) {
    private val skinLocation = "Skins/$skin/"
    val skinConfig = SkinCache[skin] ?: SkinConfig()
    private val fallbackSkinLocation = if (skinConfig.fallbackSkin != null) "Skins/${skinConfig.fallbackSkin}/" else null
    private val fallbackSkinConfig = SkinCache[skinConfig.fallbackSkin]

    // Default shapes must always end with "Shape" so the UiElementDocsWriter can identify them
    val roundedEdgeRectangleSmallShape = "roundedEdgeRectangle-small"
    val roundedTopEdgeRectangleSmallShape = "roundedTopEdgeRectangle-small"
    val roundedTopEdgeRectangleSmallBorderShape = "roundedTopEdgeRectangle-small-border"
    val roundedEdgeRectangleMidShape = "roundedEdgeRectangle-mid"
    val roundedEdgeRectangleMidBorderShape = "roundedEdgeRectangle-mid-border"
    val roundedEdgeRectangleShape = "roundedEdgeRectangle"
    val rectangleWithOutlineShape = "rectangleWithOutline"
    val selectBoxShape = "select-box"
    val selectBoxPressedShape = "select-box-pressed"
    val checkboxShape = "checkbox"
    val checkboxPressedShape = "checkbox-pressed"

    /**
     * Gets either a drawable which was defined inside skinConfig for the given path or the drawable
     * found at path itself or the default drawable to be applied as the background for an UI element.
     *
     * @param path      The path of the UI background in UpperCamelCase. Should be the location of the
     *                  UI element inside the UI tree e.g. WorldScreen/TopBar/StatsTable.
     *
     *                  If the UI element is used in multiple Screens start the path with General
     *                  e.g. General/Tooltip
     *
     *                  If the UI element has multiple states with different tints use a distinct
     *                  name for every state e.g.
     *                  - CityScreen/CityConstructionTable/QueueEntry
     *                  - CityScreen/CityConstructionTable/QueueEntrySelected
     *
     * @param default   The path to the background which should be used if path is not available.
     *                  Should be one of the predefined ones inside SkinStrings or null to get a
     *                  solid background.
     *
     * @param tintColor Default tint color if the UI Skin doesn't specify one. If both not specified,
     *                  the returned background will not be tinted. If the UI Skin specifies a
     *                  separate alpha value, it will be applied to a clone of either color.
     */
    fun getUiBackground(path: String, default: String? = null, tintColor: Color? = null): NinePatchDrawable {
        val locationForDefault = skinLocation + default
        val locationByName = skinLocation + path
        val skinVariant = skinConfig.skinVariants[path]
        val locationByConfigVariant = if (skinVariant?.image != null) skinLocation + skinVariant.image else null
        val tint = (skinVariant?.tint ?: skinConfig.defaultVariantTint ?: tintColor)?.run {
            if (skinVariant?.alpha == null) this
            else cpy().apply { a = skinVariant.alpha }
        }
        
        val location = when {
            locationByConfigVariant != null && ImageGetter.ninePatchImageExists(locationByConfigVariant) ->
                locationByConfigVariant
            ImageGetter.ninePatchImageExists(locationByName) ->
                locationByName
            default != null && ImageGetter.ninePatchImageExists(locationForDefault) ->
                locationForDefault
            else ->
                null
        }
        
        if (location != null) {
            val scale = ninePatchScaleFor(path)
            val image = { name: String -> ImageGetter.getDrawableOrNull(skinLocation + name)?.region }
            val frame = BandedButtonDrawable.decorate(ImageGetter.getNinePatch(location, tint, scale), skinVariant, image, scale)
            return PaperPaneDrawable.decorate(frame, skinVariant, image, scale)
        }

        val fallbackLocationForDefault = fallbackSkinLocation + default
        val fallbackLocationByName = fallbackSkinLocation + path
        val fallbackSkinVariant = fallbackSkinConfig?.skinVariants?.get(path)
        val fallbackLocationByConfigVariant = if (fallbackSkinVariant?.image != null)
            fallbackSkinLocation + fallbackSkinVariant.image 
        else 
            null
        val fallbackTint = (fallbackSkinVariant?.tint ?: tintColor)?.run {
            if (fallbackSkinVariant?.alpha == null) this
            else cpy().apply { a = fallbackSkinVariant.alpha }
        }

        val fallbackLocation = when {
            fallbackLocationByConfigVariant != null && ImageGetter.ninePatchImageExists(fallbackLocationByConfigVariant) ->
                fallbackLocationByConfigVariant
            ImageGetter.ninePatchImageExists(fallbackLocationByName) ->
                fallbackLocationByName
            default != null && ImageGetter.ninePatchImageExists(fallbackLocationForDefault) ->
                fallbackLocationForDefault
            else ->
                null
        }
        val fallbackScale = fallbackSkinVariant?.scale ?: fallbackSkinConfig?.ninePatchScale ?: 1f
        return ImageGetter.getNinePatch(fallbackLocation, fallbackTint, fallbackScale)
    }

    /** The scale at which this skin draws the nine-patch for [path]: the element's own `scale`, else the skin's
     *  `ninePatchScale`, else 1 */
    fun ninePatchScaleFor(path: String): Float =
        skinConfig.skinVariants[path]?.scale ?: skinConfig.ninePatchScale ?: 1f

    /** This skin's own image for [path] (its config `image`, else the image named [path]), scaled and tinted only by
     *  its own config entry - never a default shape or the fallback skin's. null when the skin has none. */
    fun getUiStateImage(path: String): NinePatchDrawable? {
        val skinVariant = skinConfig.skinVariants[path]
        val location = listOfNotNull(skinVariant?.image?.let { skinLocation + it }, skinLocation + path)
            .firstOrNull { ImageGetter.ninePatchImageExists(it) } ?: return null
        val tint = skinVariant?.tint?.let { if (skinVariant.alpha == null) it else it.cpy().apply { a = skinVariant.alpha } }
        val scale = ninePatchScaleFor(path)
        return BandedButtonDrawable.decorate(ImageGetter.getNinePatch(location, tint, scale), skinVariant,
            { ImageGetter.getDrawableOrNull(skinLocation + it)?.region }, scale)
    }

    /** Location of this skin's own plain image (not a nine-patch) for [path], e.g. `General/CloseButton`; null if none */
    fun getUiImageLocation(path: String): String? = (skinLocation + path).takeIf { ImageGetter.imageExists(it) }

    /** The ink for text on [path]'s background if the skin makes it paper (light, like Modern's sand), else null */
    fun getInkColor(path: String): Color? = skinConfig.skinVariants[path]?.inkColor

    /** The colour of the skin's paper, which inked text must read on */
    val paperColor: Color get() = skinConfig.paperColor ?: defaultPaperColor

    private val defaultPaperColor = Color.valueOf("e6d5b0ff")

    fun getUIColor(path: String, default: Color? = null) =
            skinConfig.skinVariants[path]?.tint
                ?: default
                ?: skinConfig.clearColor

    
    fun getUIFontColor(path: String) = skinConfig.skinVariants[path]?.foregroundColor
    
    fun getUIIconColor(path: String) = 
        skinConfig.skinVariants[path]?.iconColor ?: skinConfig.skinVariants[path]?.foregroundColor


    /** Whether this skin's own art for [path] is the whole framed panel (its config sets `frame`): then code adds no
     *  border, padding or inner layer of its own */
    fun hasFramedArt(path: String): Boolean = isFramed(skinConfig.skinVariants[path], getUiStateImage(path) != null)

    companion object {
        /** A skin's art replaces the code's border and padding only when it has the image and declares `frame` */
        fun isFramed(variant: SkinConfig.SkinElement?, hasImage: Boolean): Boolean = hasImage && variant?.frame == true
    }
}
