package com.unciv.models.skins

import com.badlogic.gdx.graphics.Color
import com.unciv.Constants

class SkinConfig(initialCapacity: Int) {
    var baseColor: Color = Color(0x004085bf)
    var clearColor: Color = Color(0x000033ff)
    var defaultVariantTint: Color? = null
    var fallbackSkin: String? = Constants.defaultFallbackSkin
    /** The skin this one is built on: every setting and picture of it that this skin does not set or ship itself
     *  (see [inheritFrom], [com.unciv.ui.images.ImageGetter.borrowedSkinImages]). The Realistic skin is Modern with
     *  its own main menu (owner 2026-12-18) */
    var baseSkin: String? = null
    var skinVariants: HashMap<String, SkinElement> = HashMap(initialCapacity)
    /** Scale at which this skin's nine-patch images are drawn (corners, minimum size and padding). null = 1 */
    var ninePatchScale: Float? = null
    /** Font file in the game's assets (e.g. `fonts/X.ttf`), used while the player's font setting is the default */
    var font: String? = null
    /** Font file in the game's assets for headings, used while the player's font setting is the default */
    var titleFont: String? = null
    /** The colour of this skin's parchment, which text on parchment surfaces (see [SkinElement.inkColor]) must read on */
    var paperColor: Color? = null
    /** This skin's own shared colours, replacing Skin.json's of the same name (e.g. `color`, `highlight`, `pressed`,
     *  `disabled`, `selection`), which code reads for small buttons, slider -/+ buttons and separators */
    var skinColors: HashMap<String, Color> = HashMap()

    constructor() : this(16)  // = HashMap.DEFAULT_INITIAL_CAPACITY which is private

    /** Skin element, read from UI SKin json
     *
     *  **Immutable** */
    class SkinElement {
        val image: String? = null
        val tint: Color? = null
        val alpha: Float? = null
        val foregroundColor: Color? = null
        val iconColor: Color? = null
        /** Overrides [SkinConfig.ninePatchScale] for this element */
        val scale: Float? = null
        /** Marks this element's background as parchment: text drawn on it is turned into this ink */
        val inkColor: Color? = null
        /** Image (in this skin's folder) tiled inside the element's frame, e.g. parchment */
        val paper: String? = null
        /** Image stretched over the inside of the frame, e.g. aged edges */
        val vignette: String? = null
        /** Image drawn as the frame instead of its nine-patch, at the same size and border widths: its corners as
         *  they are, its edges repeated along each side (never stretched), e.g. a torn paper edge. The nine-patch
         *  still sets padding and minimum size */
        val edges: String? = null
        /** Prefix of the header/footer images `<prefix>GlyphBand`, `<prefix>Seal` and `<prefix>Corner` */
        val ornament: String? = null
        /** The image is the whole panel, frame and padding included: code adds no border, padding or inner layer of
         *  its own. Only for the panels that check it (see [SkinStrings.hasFramedArt]); a skin must opt in, so mod
         *  skins that already ship an image for such a slot keep their layout */
        val frame: Boolean? = null
        /** Image (in this skin's folder) tiled across the middle of a button, between its frame's ends, in place of
         *  the frame's stretched middle - see [com.unciv.ui.components.BandedButtonDrawable] */
        val band: String? = null
        /** Tile the [band] at its own width and cut the last tile off, instead of fitting whole tiles: for wide bands */
        val bandCrop: Boolean? = null
    }

    fun clone() = SkinConfig(skinVariants.size).also { it.updateConfig(this) }

    /** This skin as built on [base]: a copy of [base] with this skin's own [skinVariants] and [skinColors] and every
     *  optional setting it gives ([ninePatchScale], [font], [titleFont], [paperColor], [defaultVariantTint]) on top.
     *  The colours every config has ([baseColor], [clearColor]) and [fallbackSkin] stay [base]'s. Neither is changed */
    fun inheritFrom(base: SkinConfig): SkinConfig = base.clone().also { skin ->
        ninePatchScale?.let { skin.ninePatchScale = it }
        font?.let { skin.font = it }
        titleFont?.let { skin.titleFont = it }
        paperColor?.let { skin.paperColor = it.cpy() }
        defaultVariantTint?.let { skin.defaultVariantTint = it.cpy() }
        skin.skinVariants.putAll(skinVariants)
        for ((name, colour) in skinColors) skin.skinColors[name] = colour.cpy()
        skin.baseSkin = baseSkin
    }

    /** 'Merges' [other] into **`this`**
     *
     *  [baseColor], [clearColor], and [defaultVariantTint] are overwritten with clones from [other].
     *  [fallbackSkin] is overwritten with [other]'s value.
     *  [ninePatchScale], [font], [titleFont] and [paperColor] are overwritten only where [other] sets them.
     *  [skinColors] [other] sets are copied in, one by one.
     *  [skinVariants] with the same key are copied and overwritten, new [skinVariants] are added. */
    fun updateConfig(other: SkinConfig) {
        baseColor = other.baseColor.cpy()
        clearColor = other.clearColor.cpy()
        defaultVariantTint = other.defaultVariantTint?.cpy()
        fallbackSkin = other.fallbackSkin
        baseSkin = other.baseSkin
        other.ninePatchScale?.let { ninePatchScale = it }
        other.font?.let { font = it }
        other.titleFont?.let { titleFont = it }
        other.paperColor?.let { paperColor = it.cpy() }
        skinVariants.putAll(other.skinVariants)
        for ((name, colour) in other.skinColors) skinColors[name] = colour.cpy()
    }
}
