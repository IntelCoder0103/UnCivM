package com.unciv.ui.images

import com.badlogic.gdx.Application.ApplicationType
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.Texture.TextureFilter
import com.badlogic.gdx.graphics.g2d.*
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.json.json
import com.unciv.models.ruleset.PerpetualConstruction
import com.unciv.models.ruleset.Ruleset
import com.unciv.models.ruleset.nation.Nation
import com.unciv.models.ruleset.unit.BaseUnit
import com.unciv.models.skins.SkinCache
import com.unciv.models.tilesets.TileSetCache
import com.unciv.ui.components.NonTransformGroup
import com.unciv.ui.components.extensions.*
import com.unciv.ui.components.fonts.FontRulesetIcons
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.debug
import kotlinx.coroutines.runBlocking
import yairm210.purity.annotations.Readonly
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object ImageGetter {
    const val whiteDotLocation = "OtherIcons/whiteDot"
    const val circleLocation = "OtherIcons/Circle"
    val CHARCOAL = Color(0x111111FF)

    // We use texture atlases to minimize texture swapping - see https://yairm210.medium.com/the-libgdx-performance-guide-1d068a84e181
    lateinit var atlas: TextureAtlas
    private val atlases = HashMap<String, TextureAtlas>()
    var ruleset = Ruleset()

    // We then shove all the drawables into a hashmap, because the atlas specifically tells us
    //   that the search on it is inefficient
    private val textureRegionDrawables = HashMap<String, TextureRegionDrawable>()
    private val ninePatchDrawables = HashMap<String, NinePatchDrawable>()

    /** The base game's rarely shown atlases: at start only their image names are read, their pages load when one of
     *  their images is first wanted (owner 2026-12-14, "reduce CPU or RAM on legacy phones": about 22 MB).
     *  RealisticUnits and RealisticTerrain are the optional realistic unit set and tileset (owner 2026-12-15) */
    private val onDemandAtlases = setOf("AbsoluteUnits", "EasterEggs", "RealisticUnits", "RealisticTerrain")
    /** Image name -> the not yet loaded atlas holding it: its name in [atlases] and its file */
    private val waiting = HashMap<String, Pair<String, FileHandle>>()
    /** The thread the atlases are loaded on: only it can load a waiting one */
    private var glThread: Thread? = null

    fun getSpecificAtlas(name: String): TextureAtlas? = atlases[name]

    fun resetAtlases() {
        atlases.values.forEach { it.dispose() }
        atlases.clear()
    }

    fun reloadImages() = setNewRuleset(ruleset)

    /** Required every time the ruleset changes, in order to load mod-specific images */
    fun setNewRuleset(ruleset: Ruleset, ignoreIfModsAreEqual: Boolean = false) {
        if (ignoreIfModsAreEqual && ruleset.mods == ImageGetter.ruleset.mods)
            return
            
        ImageGetter.ruleset = ruleset
        textureRegionDrawables.clear()
        ninePatchDrawables.clear()
        waiting.clear()
        glThread = Thread.currentThread()

        val setFontFamilyJob = Concurrency.run {
            // Loading available fonts can take a long time
            // Specifically the "set font family" part can take 700ms on my computer (!)
            // But running it a second time is fast
            // SO since it's not GL stuff, we can run it parallel to the mod atlas init which has to be on the GL thread,
            // And by the time we reach BaseScreen.setSkin() -> Fonts.resetFont() it's super fast, saving us ~400-500ms on the GL thread!
            val settings = UncivGame.Current.settings
            Fonts.fontImplementation.setFontFamily(settings.fontFamilyData, settings.getFontSize())
        }

        // Load base
        FullColourIcons.load()
        loadModAtlases("", Gdx.files.internal(""))

        // These are from the mods
        val visualMods = UncivGame.Current.settings.visualMods + ruleset.mods
        for (mod in visualMods) {
            loadModAtlases(mod, UncivGame.Current.files.getModFolder(mod))
        }

        TileSetCache.assembleTileSetConfigs(ruleset.mods)
        SkinCache.assembleSkinConfigs(ruleset.mods)

        // Just in case, don't want to get into any "parallel font update" problems
        runBlocking { setFontFamilyJob.join() }
        BaseScreen.setSkin()
        FontRulesetIcons.addRulesetImages(ruleset)
    }

    /** The base atlases to load at start, one per frame so the start screen can draw between them: every [listed]
     *  one except the waiting ones ([onDemand]), but those of the chosen [tileSet] and [unitSet] are wanted at once */
    fun startupAtlasNames(listed: List<String>, onDemand: Set<String>, tileSet: String, unitSet: String?) =
        listed.filter { it !in onDemand || it.startsWith(tileSet) || (unitSet != null && it.startsWith(unitSet)) }

    /** [startupAtlasNames] for the base game's Atlases.json and the current settings */
    fun startupAtlasNames(): List<String> {
        val controlFile = Gdx.files.internal("Atlases.json")
        if (!controlFile.exists()) return emptyList()
        val listed = json().fromJson(Array<String>::class.java, controlFile).toList()
        val settings = UncivGame.Current.settings
        return startupAtlasNames(listed, onDemandAtlases, settings.tileSet, settings.unitSet)
    }

    /** Loads the base atlas [name] now, so the next [reloadImages] finds it ready; must run on the drawing thread */
    fun preloadAtlas(name: String) {
        if (atlases[name] != null) return
        val file = Gdx.files.internal("$name.atlas")
        if (!file.exists()) return
        try {
            debug("Preloading %s = %s", name, file.path())
            val atlas = TextureAtlas(file)
            if (Gdx.app.type == ApplicationType.WebGL)
                atlas.textures.forEach { it.setFilter(it.minFilter, TextureFilter.Linear) }
            atlases[name] = atlas
        } catch (_: Exception) {
            debug("Could not load file $file")
        }
    }

    /** Loads all atlas/texture files from a folder, as controlled by an Atlases.json */
    private fun loadModAtlases(mod: String, folder: FileHandle) {
        // See #4993 - you can't .list() on a jar file, so the ImagePacker leaves us the list of actual atlases.
        val controlFile = folder.child("Atlases.json")
        val fileNames = (if (controlFile.exists()) json().fromJson(Array<String>::class.java, controlFile)
            else emptyArray()).toMutableSet()
        if (mod.isNotEmpty()) fileNames += "game"  // Backwards compatibility - when packed by 4.9.15+ this is already in the control file
        for (fileName in fileNames) {
            val file = folder.child("$fileName.atlas")
            if (!file.exists()) continue
            val extraAtlas = if (mod.isEmpty()) fileName else if (fileName == "game") mod else "$mod/$fileName"
            if (mod.isEmpty() && fileName in onDemandAtlases && atlases[extraAtlas] == null) {
                for (region in TextureAtlas.TextureAtlasData(file, file.parent(), false).regions)
                    waiting[region.name] = extraAtlas to file
                continue
            }
            var tempAtlas = atlases[extraAtlas]  // fetch if cached
            if (tempAtlas == null) {
                try {
                    debug("Loading %s = %s", extraAtlas, file.path())
                    tempAtlas = TextureAtlas(file)  // load if not
                    if (Gdx.app.type == ApplicationType.WebGL)
                        tempAtlas.textures.forEach { it.setFilter(it.minFilter, TextureFilter.Linear) }
                    atlases[extraAtlas] = tempAtlas  // cache the freshly loaded
                } catch (ex: Exception) {
                    debug("Could not load file $file")
                    continue
                }
            }
            addRegions(mod, tempAtlas)
        }
    }

    /** Makes [atlas]'s images available by name; with [keepExisting] a name already taken (by a mod) stays as it is */
    private fun addRegions(mod: String, atlas: TextureAtlas, keepExisting: Boolean = false) {
        for (region in atlas.regions) {
            if (keepExisting && (region.name in textureRegionDrawables || region.name in ninePatchDrawables)) continue
            if (isSkinNinePatch(region)) {
                val ninePatch = atlas.createPatch(region.name)
                ninePatchDrawables[region.name] = NinePatchDrawable(ninePatch)
            } else {
                val drawable = if (TrimmedRegionDrawable.isTrimmed(region)) TrimmedRegionDrawable(region)
                    else TextureRegionDrawable(region)
                // the base game's redrawn full-colour icons ignore dark contrast tints; mods' own images don't
                textureRegionDrawables[region.name] =
                    if (FullColourIcons.appliesTo(mod, region.name)) FullColourDrawable(drawable, name = region.name) else drawable
            }
        }
    }

    /** Loads the waiting atlas holding [fileName] ([onDemandAtlases]) and gives its image; null when there is none,
     *  or when asked off the drawing thread, which cannot make textures */
    private fun loadWaiting(fileName: String?): TextureRegionDrawable? {
        val (name, file) = waiting[fileName ?: return null] ?: return null
        if (Thread.currentThread() !== glThread) {
            debug("%s is wanted off the drawing thread before its atlas %s is loaded", fileName, name)
            return null
        }
        debug("Loading on demand %s = %s", name, file.path())
        val atlas = TextureAtlas(file)
        atlases[name] = atlas
        waiting.values.removeAll { it.first == name }
        addRegions("", atlas, keepExisting = true)
        return textureRegionDrawables[fileName]
    }

    /**
     * Colors a multilayer image and returns it as a list of layers (Image).
     *
     * @param   baseFileName    The filename of the base image.
     *                              For example: TileSets/FantasyHex/Units/Warrior
     *
     * @param   colors          The list of colors, one per layer. No coloring is applied to layers
     *                              whose color is null.
     *
     * @return  The list of layers colored. The layers are sorted by NUMBER (see example below) order
     *              and colors are applied, one per layer, in the same order. If a color is null, no
     *              coloring is performed on such layer (it stays as it is). If there are less colors
     *              than layers, the last layers are not colored. Defaults to an empty list if there
     *              is no layer corresponding to baseFileName.
     *
     * Example:
     *      getLayeredImageColored("TileSets/FantasyHex/Units/Warrior", null, Color.GOLD, Color.RED)
     *
     *      All images in the atlas that match the pattern "TileSets/FantasyHex/Units/Warrior" or
     *      "TileSets/FantasyHex/Units/Warrior-NUMBER" are retrieved. NUMBER must start from 1 and
     *      be incremented by 1 per layer. If the n-th NUMBER is missing, the (n-1)-th layer is the
     *      last one retrieved:
     *      Given the layer names:
     *          - TileSets/FantasyHex/Units/Warrior
     *          - TileSets/FantasyHex/Units/Warrior-1
     *          - TileSets/FantasyHex/Units/Warrior-2
     *          - TileSets/FantasyHex/Units/Warrior-4
     *      Only the base layer and layers 1 and 2 are retrieved.
     *      The method returns then a list in which first layer has unmodified colors, the second is
     *      colored in GOLD and the third in RED.
     */
    fun getLayeredImageColored(baseFileName: String, vararg colors: Color?): ArrayList<Image> {
        if (!imageExists(baseFileName))
            return arrayListOf()

        val layerNames = mutableListOf(baseFileName)
        val layerList = arrayListOf<Image>()

        var number = 1
        while (imageExists("$baseFileName-$number")) {
            layerNames.add("$baseFileName-$number")
            ++number
        }

        for (i in layerNames.indices) {
            val image = getImage(layerNames[i])
            if (i < colors.size && colors[i] != null)
                image.color = colors[i]
            layerList.add(image)
        }

        return layerList
    }

    fun getWhiteDot() = getImage(whiteDotLocation).apply { setSize(1f) }
    /** A skin's image with nine-patch splits (`[name].9.png`); plain images in skin folders (e.g. a tiled paper)
     *  load as ordinary drawables instead of failing */
    fun isSkinNinePatch(region: TextureAtlas.AtlasRegion) =
        region.name.startsWith("Skins") && region.findValue("split") != null

        fun getWhiteDotDrawable() = textureRegionDrawables[whiteDotLocation]!!
    fun getDot(dotColor: Color) = getWhiteDot().apply { color = dotColor }

    /** Finds an image file under /ExtraImages/, including Mods (which can override builtin).
     *  Extension can be included or is guessed as png/jpg.
     *  @return `null` if no match found.
     */
    fun findExternalImage(name: String): FileHandle? {
        val folders = try { // For CI mod checker, we can't access "local" files
            // since Gdx files are not set up
            ruleset.mods.asSequence().map { UncivGame.Current.files.getLocalFile("mods/$it/ExtraImages") } +
                    sequenceOf(Gdx.files.internal("ExtraImages"))
        } catch (e: Exception) {
            debug("Error loading mods: $e")
            sequenceOf()
        }
        val extensions = sequenceOf("", ".png", ".jpg")
        return folders.flatMap { folder ->
            extensions.map { folder.child(name + it) }
        }.firstOrNull { it.exists() }
    }

    /** Loads an image on the fly, not too fast; its texture is shared with other images of the [file] and let go
     *  when none of them is on a stage ([ExternalImage]) */
    fun getExternalImage(file: FileHandle): Image = ExternalImage.of(file)

    /** Loads an image from (assets)/ExtraImages, from the jar if Unciv runs packaged.
     *  Cannot load ExtraImages from a Mod - use [findExternalImage] and the [getExternalImage](FileHandle) overload instead.
     */
    fun getExternalImage(fileName: String) =
        getExternalImage(Gdx.files.internal("ExtraImages/$fileName"))

    @Readonly @Suppress("purity") // only mutates the freshly-created Image it returns
    fun getImage(fileName: String?, tintColor: Color? = null): Image =
        ImageWithCustomSize(getDrawable(fileName)).apply { color = tintColor ?: Color.WHITE }

    @Readonly @Suppress("purity") // may load a waiting atlas, which changes no game state
    fun getDrawable(fileName: String?): TextureRegionDrawable =
        textureRegionDrawables[fileName] ?: loadWaiting(fileName) ?: textureRegionDrawables[whiteDotLocation]!!

    fun getDrawableOrNull(fileName: String?): TextureRegionDrawable? {
        if (fileName == null)
            return null
        return textureRegionDrawables[fileName] ?: loadWaiting(fileName)
    }

    /** @param scale draws the nine-patch's corners, minimum size and padding at this scale of the image's own
     *  (from the same texture); 1 = as packed. Never changes the cached drawable. */
    fun getNinePatch(fileName: String?, tintColor: Color? = null, scale: Float = 1f): NinePatchDrawable {
        var drawable = ninePatchDrawables[fileName] ?: NinePatchDrawable(NinePatch(textureRegionDrawables[whiteDotLocation]!!.region))

        if (fileName == null || ninePatchDrawables[fileName] == null) {
            drawable.minHeight = 0f
            drawable.minWidth = 0f
        } else if (scale != 1f) {
            drawable = scaledNinePatch(drawable, scale)
        }
        if (tintColor == null)
            return drawable
        return drawable.tint(tintColor)
    }

    /** A new drawable showing [drawable]'s nine-patch at [scale] */
    fun scaledNinePatch(drawable: NinePatchDrawable, scale: Float) =
        NinePatchDrawable(NinePatch(drawable.patch).apply { scale(scale, scale) })

    fun imageExists(fileName: String) = textureRegionDrawables.containsKey(fileName) || waiting.containsKey(fileName)
    fun ninePatchImageExists(fileName: String) = ninePatchDrawables.containsKey(fileName)

    @Readonly @Suppress("purity") // only mutates the freshly-created Image it returns
    fun getStatIcon(statName: String, size: Float = 20f): Image = getImage("StatIcons/$statName")
            .apply { setSize(size, size) }

    fun wonderImageExists(wonderName: String) = imageExists("WonderImages/$wonderName")
    fun getWonderImage(wonderName: String) = getImage("WonderImages/$wonderName")

    fun getNationIcon(nation: String) = getImage("NationIcons/$nation")
    fun getNationPortrait(nation: Nation, size: Float): Portrait = PortraitNation(nation.name, size)

    fun getRandomNationPortrait(size: Float): Portrait = PortraitNation(Constants.random, size)

    fun getUnitIcon(unit: BaseUnit, color: Color = CHARCOAL): Image =
        if (imageExists("UnitIcons/${unit.name}"))
            getImage("UnitIcons/${unit.name}").apply { this.color = color }
        else getImage("UnitTypeIcons/${unit.type}").apply { this.color = color }

    @Readonly @Suppress("purity") // only mutates the freshly-created Group it returns
    fun getConstructionPortrait(construction: String, size: Float): Group {
        if (ruleset.buildings.containsKey(construction)) {
            return PortraitBuilding(construction, size)
        }
        if (ruleset.units.containsKey(construction)) {
            return PortraitUnit(construction, size)
        }
        if (PerpetualConstruction.perpetualConstructionsMap.containsKey(construction))
            return getImage("OtherIcons/Convert$construction").toGroup(size)
        return getStatIcon(construction).surroundWithCircle(size).surroundWithThinCircle()
    }

    @Readonly
    fun getUniquePortrait(uniqueName: String, size: Float): Group = PortraitUnique(uniqueName, size)

    fun getPromotionPortrait(promotionName: String, size: Float = 30f): Group = PortraitPromotion(promotionName, size)

    @Readonly
    fun getResourcePortrait(resourceName: String, size: Float, amount: Int= 0): Group =
        PortraitResource(resourceName, size, amount)

    fun getTechIconPortrait(techName: String, circleSize: Float): Group = PortraitTech(techName, circleSize)

    @Readonly
    fun getImprovementPortrait(improvementName: String, size: Float = 20f, isPillaged: Boolean = false): Portrait =
        PortraitImprovement(improvementName, size, false, isPillaged)

    fun getUnitActionPortrait(actionName: String, size: Float = 20f): Portrait = PortraitUnitAction(actionName, size)

    fun getReligionIcon(iconName: String): Image { return getImage("ReligionIcons/$iconName") }
    fun getReligionPortrait(iconName: String, size: Float): Portrait {
        if (religionIconExists(iconName))
            return PortraitReligion(iconName, size)
        val typeName = ruleset.beliefs[iconName]?.type?.name
        if (typeName != null && religionIconExists(typeName))
            return PortraitReligion(typeName, size)
        return PortraitReligion(iconName, size)
    }

    fun religionIconExists(iconName: String) = imageExists("ReligionIcons/$iconName")

    /**
     * Gets the icon associated with the given Victory Type.
     *
     * @return The icon, or the Score icon as a fallback.
     */
    fun getVictoryTypeIcon(victoryType: String, size: Float, tint: Color = CHARCOAL): Image =
        if (imageExists("VictoryTypeIcons/$victoryType"))
            getImage("VictoryTypeIcons/$victoryType").apply { setSize(size, size) }
        else
            getImage("OtherIcons/Score").apply {
                setSize(size, size)
                this.color = tint
            }

    fun getCircleDrawable() = getDrawable(circleLocation)
    fun getCircle() = getImage(circleLocation)
    fun getCircle(color: Color = Color.WHITE, size: Float? = null) = getCircle().apply {
        setColor(color)
        if (size != null) setSize(size, size)
    }

    fun getTriangle() = getImage("OtherIcons/Triangle")

    @Readonly @Suppress("purity") // only mutates the freshly-created Actor it returns
    fun getRedCross(size: Float, alpha: Float): Actor {
        val redCross = getImage("OtherIcons/Close")
        redCross.setSize(size, size)
        redCross.color = Color.RED.cpy().apply { a = alpha }
        return redCross
    }

    fun getCrossedImage(image: Actor, iconSize: Float) = NonTransformGroup().apply {
            setSize(iconSize, iconSize)
            image.center(this)
            addActor(image)
            val cross = getRedCross(iconSize * 0.7f, 0.7f)
            cross.center(this)
            addActor(cross)
        }

    fun getArrowImage(align: Int = Align.right): Image {
        val image = getImage("OtherIcons/ArrowRight")
        image.setOrigin(Align.center)
        if (align == Align.left) image.rotation = 180f
        if (align == Align.bottom) image.rotation = -90f
        if (align == Align.top) image.rotation = 90f
        return image
    }

    fun getProgressBarVertical(
        width: Float,
        height: Float,
        percentComplete: Float,
        progressColor: Color,
        backgroundColor: Color,
        progressPadding: Float = 0f): ProgressBar {
        return ProgressBar(width, height, true)
                .setBackground(backgroundColor)
                .setProgress(progressColor, percentComplete, padding = progressPadding)
    }

    class ProgressBar(width: Float, height: Float, val vertical: Boolean = true) : NonTransformGroup() {

        var primaryPercentage: Float = 0f
        var secondaryPercentage: Float = 0f

        var label: Label? = null
        var background: Image? = null
        var secondaryProgress: Image? = null
        var primaryProgress: Image? = null

        init {
            setSize(width, height)
        }

        override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha)

        fun setLabel(color: Color, text: String, fontSize: Int = Constants.defaultFontSize) : ProgressBar {
            label = text.toLabel()
            label?.setAlignment(Align.center)
            label?.setFontColor(color)
            label?.setFontSize(fontSize)
            label?.toFront()
            label?.center(this)
            if (label != null)
                addActor(label)
            return this
        }

        fun setBackground(color: Color): ProgressBar {
            background = getWhiteDot()
            background?.color = color.cpy()
            background?.setSize(width, height) //clamp between 0 and 1
            background?.toBack()
            background?.center(this)
            if (background != null)
                addActor(background)
            return this
        }

        fun setSemiProgress(color: Color, percentage: Float, padding: Float = 0f): ProgressBar {
            secondaryPercentage = percentage
            secondaryProgress = getWhiteDot()
            secondaryProgress?.color = color.cpy()
            if (vertical)
                secondaryProgress?.setSize(width-padding*2, height *  max(min(percentage, 1f),0f))
            else
                secondaryProgress?.setSize(width *  max(min(percentage, 1f),0f), height-padding*2)
            if (secondaryProgress != null) {
                addActor(secondaryProgress)
                if (vertical)
                    secondaryProgress?.centerX(this)
                else
                    secondaryProgress?.centerY(this)
            }
            primaryProgress?.toFront()
            return this
        }

        fun setProgress(color: Color, percentage: Float, padding: Float = 0f): ProgressBar {
            primaryPercentage = percentage
            primaryProgress = getWhiteDot()
            primaryProgress?.color = color.cpy()
            if (vertical)
                primaryProgress?.setSize(width-padding*2, height *  max(min(percentage, 1f),0f))
            else
                primaryProgress?.setSize(width *  max(min(percentage, 1f),0f), height-padding*2)
            if (primaryProgress != null) {
                addActor(primaryProgress)
                if (vertical)
                    primaryProgress?.centerX(this)
                else
                    primaryProgress?.centerY(this)
            }
            return this
        }
    }

    fun getHealthBar(currentHealth: Float, maxHealth: Float, healthBarSize: Float, height: Float=5f): Table {
        val healthPercent = currentHealth / maxHealth
        val healthBar = Table()

        val healthPartOfBar = getWhiteDot()
        healthPartOfBar.color = when {
            healthPercent > 2 / 3f -> Color.GREEN
            healthPercent > 1 / 3f -> Color.ORANGE
            else -> Color.RED
        }
        healthBar.add(healthPartOfBar).size(healthBarSize * healthPercent, height)

        val emptyPartOfBar = getDot(CHARCOAL)
        healthBar.add(emptyPartOfBar).size(healthBarSize * (1 - healthPercent), height)

        healthBar.pad(1f)
        healthBar.pack()
        healthBar.background = BaseScreen.skinStrings.getUiBackground("General/HealthBar", tintColor = CHARCOAL)
        return healthBar
    }

    fun getLine(startX: Float, startY: Float, endX: Float, endY: Float, width: Float): Image {
        /** The simplest way to draw a line between 2 points seems to be:
         * A. Get a pixel dot, set its width to the required length (hypotenuse)
         * B. Set its rotational center, and set its rotation
         * C. Center it on the point where you want its center to be
         */

        // A
        val line = getWhiteDot()
        val deltaX = (startX - endX).toDouble()
        val deltaY = (startY - endY).toDouble()
        line.width = sqrt(deltaX * deltaX + deltaY * deltaY).toFloat()
        line.height = width // the width of the line, is the height of the

        // B
        line.setOrigin(Align.center)
        val radiansToDegrees = 180 / Math.PI
        line.rotation = (atan2(deltaY, deltaX) * radiansToDegrees).toFloat()

        // C
        line.x = (startX + endX) / 2 - line.width / 2
        line.y = (startY + endY) / 2 - line.height / 2

        return line
    }

    fun getSpecialistIcon(color: Color): Image {
        val specialist = getImage("StatIcons/Specialist")
        specialist.color = color
        return specialist
    }
    
    fun getAllImageNames(): Set<String> = if (waiting.isEmpty()) textureRegionDrawables.keys else textureRegionDrawables.keys + waiting.keys

    /** Gives skin [skin] every picture of skin [base] it has none of, under its own name (see [SkinConfig.baseSkin]) */
    fun borrowSkinImages(skin: String, base: String) {
        for ((name, source) in borrowedSkinImages(ninePatchDrawables.keys, skin, base))
            ninePatchDrawables[name] = ninePatchDrawables[source]!!
        for ((name, source) in borrowedSkinImages(textureRegionDrawables.keys, skin, base))
            textureRegionDrawables[name] = textureRegionDrawables[source]!!
    }

    /** {name under [skin]: name under [base]} for each of [base]'s pictures among [names] that [skin] has none of */
    fun borrowedSkinImages(names: Collection<String>, skin: String, base: String): Map<String, String> {
        val own = "Skins/$skin/"
        val from = "Skins/$base/"
        val have = names.toSet()
        return names.filter { it.startsWith(from) }.associateBy { own + it.removePrefix(from) }.filterKeys { it !in have }
    }

    fun getAvailableSkins() = ninePatchDrawables.keys.asSequence().map { it.split("/")[1] }.distinct()

    /** Determines available TileSets from the currently loaded Texture paths.
     *
     *  Note [TileSetCache] will not necessarily load all of them, e.g. if a Mod fails
     *  to provide a config json for a graphic with a Tileset path.
     *
     *  Intersect with [TileSetCache.getAvailableTilesets] for a more reliable answer
     */
    fun getAvailableTilesets() = getAllImageNames().asSequence()
        .filter { it.startsWith("TileSets") && !it.contains("/Units/") }
        .map { it.split("/")[1] }.distinct()

    fun getAvailableUnitsets() = getAllImageNames().asSequence()
        .filter { it.startsWith("TileSets") && it.contains("/Units/") }
        .map { it.split("/")[1] }
        .distinct()
}
