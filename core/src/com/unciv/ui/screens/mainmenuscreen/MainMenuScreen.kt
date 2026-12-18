package com.unciv.ui.screens.mainmenuscreen

import com.unciv.ui.components.setInkFor
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.GUI
import com.unciv.UncivGame
import com.unciv.logic.GameInfo
import com.unciv.logic.GameStarter
import com.unciv.logic.HolidayDates
import com.unciv.logic.UncivShowableException
import com.unciv.logic.map.MapSize
import com.unciv.logic.map.TileMap
import com.unciv.logic.map.mapgenerator.MapGenerator
import com.unciv.models.metadata.BaseRuleset
import com.unciv.models.metadata.GameSetupInfo
import com.unciv.models.metadata.PinnedRuleset
import com.unciv.models.ruleset.Ruleset
import com.unciv.models.ruleset.RulesetCache
import com.unciv.models.tilesets.TileSetCache
import com.unciv.ui.audio.SoundPlayer
import com.unciv.ui.components.UncivTooltip.Companion.addTooltip
import com.unciv.ui.components.extensions.center
import com.unciv.ui.components.extensions.surroundWithCircle
import com.unciv.ui.components.extensions.surroundWithThinCircle
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.input.KeyShortcutDispatcherVeto
import com.unciv.ui.components.input.KeyboardBinding
import com.unciv.ui.components.input.keyShortcuts
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.input.onLongPress
import com.unciv.ui.components.tilegroups.TileGroupMap
import com.unciv.ui.components.tilegroups.TileSetStrings
import com.unciv.ui.components.widgets.AutoScrollPane
import com.unciv.ui.images.ButtonIcons
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.images.padTopDescent
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.ToastPopup
import com.unciv.ui.popups.closeAllPopups
import com.unciv.ui.popups.hasOpenPopups
import com.unciv.ui.popups.options.AboutTab
import com.unciv.ui.popups.popups
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.basescreen.RecreateOnResize
import com.unciv.ui.screens.mainmenuscreen.EasterEggRulesets.modifyForEasterEgg
import com.unciv.ui.screens.mapeditorscreen.EditorMapHolder
import com.unciv.ui.screens.mapeditorscreen.MapEditorScreen
import com.unciv.ui.screens.online.OnlineEntry
import com.unciv.ui.screens.modmanager.ModManagementScreen
import com.unciv.ui.screens.newgamescreen.NewGameScreen
import com.unciv.ui.screens.savescreens.LoadGameScreen
import com.unciv.ui.screens.savescreens.QuickSave
import com.unciv.ui.screens.worldscreen.BackgroundActor
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.ui.screens.worldscreen.mainmenu.WorldScreenMenuPopup
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread
import kotlinx.coroutines.Job
import yairm210.purity.annotations.Pure
import kotlin.random.Random
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min


/** @param startOffline open on the offline items ("Play offline"), e.g. when recreated on resize while they showed */
class MainMenuScreen(startOffline: Boolean = false): BaseScreen(), RecreateOnResize {
    private val backgroundStack = Stack()
    private val singleColumn = isCrampedPortrait()

    private val backgroundMapRuleset: Ruleset
    private var easterEggRuleset: Ruleset? = null  // Cache it so the next 'egg' can be found in Civilopedia

    private var backgroundMapGenerationJob: Job? = null
    private var backgroundMapExists = false
    /** Waits for the first background map: the game's start keeps its start screen up until the menu is complete */
    private var onFirstBackground: (() -> Unit)? = null

    /** Runs [action] on the drawing thread once the first background map is in place (at once when there is or will
     *  be none); that map then shows without fading in, as the start screen covered the wait */
    fun whenBackgroundReady(action: () -> Unit) {
        if (backgroundMapExists || backgroundMapGenerationJob == null) action()
        else onFirstBackground = action
    }

    private fun firstBackgroundDone() {
        val action = onFirstBackground ?: return
        onFirstBackground = null
        action()
    }

    /** Holds the buttons; "Play offline" swaps the main menu's for the offline ones over the same background map */
    private val menuScroll = AutoScrollPane(Table())
    /** Shown with the offline items: back arrow and title */
    private var offlineBar: Table? = null
    private val offlineShown get() = offlineBar != null
    /** The Civilopedia button, version label and community links: menu towns keep clear of them too */
    private val cornerActors = ArrayList<Actor>()

    companion object {
        /** Top, left, bottom, right around a menu button's icon and label: a skin's framed plate (its ornaments,
         *  its height) brings its own (null), other skins today's */
        fun menuButtonPadding(framed: Boolean): FloatArray? = if (framed) null else floatArrayOf(15f, 30f, 15f, 30f)

        /** A skin's framed button art that is one whole picture (no `band`) is scaled to the button, ornaments and all
         *  (owner 2026-12-18: "all buttons have same ratio"): its padding (top, left, bottom, right) grows with the
         *  button by [scale], so the content keeps clear of the ornaments on the larger "Play online" */
        fun wholePicturePadding(pad: FloatArray, scale: Float): FloatArray = FloatArray(pad.size) { pad[it] * scale }

        const val mapFadeTime = 1.3f
        const val mapFirstFadeTime = 0.3f
        const val mapReplaceDelay = 20f
        /** How far a menu town picture reaches, in tiles: drawn 1.5x, and taller than wide */
        const val MENU_TOWN_REACH = 2f
        /** Inner size of the Civilopedia+Discord+Github buttons (effective size adds 2f for the thin circle) */
        const val buttonsSize = 60f
        /** Distance of the Civilopedia and Discord+Github buttons from the stage edges */
        const val buttonsPosFromEdge = 30f
    }

    /** Create one **Main Menu Button** including onClick/key binding
     *  @param text      The text to display on the button
     *  @param icon      The path of the icon to display on the button
     *  @param binding   keyboard binding
     *  @param function  Action to invoke when the button is activated
     */
    private fun getMenuButton(
        text: String,
        icon: String,
        binding: KeyboardBinding,
        large: Boolean = false,
        keepsBackgroundMap: Boolean = false,
        function: () -> Unit
    ): Table {
        val scale = if (large) MainMenuLayout.onlineScale else 1f
        val table = Table()
        menuButtonPadding(skinStrings.hasFramedArt("MainMenuScreen/MenuButton"))
            ?.let { (top, left, bottom, right) -> table.pad(top, left, bottom, right) }
        table.background = skinStrings.getUiBackground(
            "MainMenuScreen/MenuButton",
            skinStrings.roundedEdgeRectangleShape,
            skinStrings.skinConfig.baseColor
        )
        val wholePicture = skinStrings.hasFramedArt("MainMenuScreen/MenuButton") &&
            skinStrings.skinConfig.skinVariants["MainMenuScreen/MenuButton"]?.band == null
        if (wholePicture && scale != 1f) table.background.run {
            val (top, left, bottom, right) = wholePicturePadding(floatArrayOf(topHeight, leftWidth, bottomHeight, rightWidth), scale)
            table.pad(top, left, bottom, right)
        }
        // Owner 2026-12-09: a skin that gives these buttons an icon colour gets the plain symbol in it, no disc
        val plainColour = ButtonIcons.plainColour(skinStrings.skinConfig.skinVariants["MainMenuScreen/MenuButton"])
        val iconActor = if (plainColour == null) ButtonIcons.forButton(ImageGetter.getImage(icon))
            else ImageGetter.getImage(ButtonIcons.flatName(icon, ImageGetter::imageExists)).apply { color = plainColour }
        table.add(iconActor).size((if (plainColour == null) 50f else 40f) * scale).padRight(20f * scale)
        // The skin's label colour for these buttons (dark on a light skin button), else white as before
        val labelColour = skinStrings.getUIFontColor("MainMenuScreen/MenuButton") ?: Color.WHITE
        val fontSize = if (large) MainMenuLayout.onlineFontSize else MainMenuLayout.fontSize
        table.add(text.toLabel(fontColor = labelColour, fontSize = fontSize, alignment = Align.left)).expand().left()
            .minWidth(200f * scale)
            .padTopDescent()

        table.touchable = Touchable.enabled
        table.onActivation(binding = binding) {
            if (!keepsBackgroundMap) stopBackgroundMapGeneration()
            function()
        }

        table.pack()
        return table
    }

    init {
        SoundPlayer.initializeForMainMenu()

        val background = skinStrings.getUiBackground("MainMenuScreen/Background", tintColor = clearColor)
        backgroundStack.add(BackgroundActor(background, Align.center))
        stage.addActor(backgroundStack)
        backgroundStack.setFillParent(true)

        // If we were in a mod, some of the resource images for the background map we're creating
        // will not exist unless we reset the ruleset and images
        val baseRuleset = RulesetCache.getVanillaRuleset()
        ImageGetter.setNewRuleset(baseRuleset)

        if (game.settings.enableEasterEggs && !PinnedRuleset.active) {
            val holiday = HolidayDates.getHolidayByDate()
            if (holiday != null)
                EasterEggFloatingArt(stage, holiday.name)
            val easterEggMod = EasterEggRulesets.getTodayEasterEggRuleset()
            if (easterEggMod != null)
                easterEggRuleset = RulesetCache.getComplexRuleset(baseRuleset, listOf(easterEggMod))
        }
        backgroundMapRuleset = easterEggRuleset ?: baseRuleset

        // This is an extreme safeguard - should an invalid settings.tileSet ever make it past the
        // guard in UncivGame.create, simply omit the background so the user can at least get to options
        // (let him crash when loading a game but avoid locking him out entirely)
        if (game.settings.tileSet in TileSetCache)
            startBackgroundMapGeneration()

        menuScroll.setFillParent(true)
        stage.addActor(menuScroll)
        if (startOffline) showOffline() else showMain()

        globalShortcuts.add(KeyboardBinding.QuitMainMenu) {
            if (hasOpenPopups()) {
                closeAllPopups()
                return@add
            }
            if (offlineShown) showMain()
            else game.popScreen()
        }

        val civilopediaButton = "?".toLabel(fontSize = 48)
            .apply { setAlignment(Align.center) }
            .surroundWithCircle(buttonsSize, color = skinStrings.skinConfig.baseColor)
            .apply { actor.y -= Fonts.getDescenderHeight(48) / 2 } // compensate font baseline
            .surroundWithThinCircle(Color.WHITE)
        civilopediaButton.touchable = Touchable.enabled
        // Passing the binding directly to onActivation gives you a size 26 tooltip...
        civilopediaButton.onActivation { openCivilopedia() }
        civilopediaButton.keyShortcuts.add(KeyboardBinding.Civilopedia)
        civilopediaButton.addTooltip(KeyboardBinding.Civilopedia, 30f)
        civilopediaButton.setPosition(buttonsPosFromEdge, buttonsPosFromEdge)
        stage.addActor(civilopediaButton)
        cornerActors.add(civilopediaButton)

        if (MainMenuLayout.showCommunityLinks) addCommunityLinks()

        val versionLabel = "{Version} ${UncivGame.VERSION.text}".toLabel()
        versionLabel.setAlignment(Align.center)
        val versionTable = Table()
        versionTable.background = skinStrings.getUiBackground("MainMenuScreen/Version",
            skinStrings.roundedEdgeRectangleShape, Color.DARK_GRAY.cpy().apply { a = 0.7f })
        versionTable.add(versionLabel)
        versionTable.setInkFor("MainMenuScreen/Version")
        versionTable.pack()
        versionTable.setPosition(stage.width / 2, 10f, Align.bottom)
        versionTable.touchable = Touchable.enabled
        versionTable.onClick {
            val popup = Popup(stage)
            popup.add(AboutTab.asTable()).row()
            popup.addCloseButton()
            popup.open()
        }
        stage.addActor(versionTable)
        cornerActors.add(versionTable)
    }

    /** The original project's Discord and GitHub, kept for skins of that project ([MainMenuLayout.showCommunityLinks]) */
    private fun addCommunityLinks() {
        val rightSideButtons = Table().apply { defaults().space(10f) }
        val discordButton = ImageGetter.getImage("OtherIcons/Discord")
            .surroundWithCircle(buttonsSize, color = skinStrings.skinConfig.baseColor)
            .surroundWithThinCircle(Color.WHITE)
            .onActivation { Gdx.net.openURI("https://discord.gg/bjrB4Xw") }
        rightSideButtons.add(discordButton)

        val githubButton = ImageGetter.getImage("OtherIcons/Github")
            .surroundWithCircle(buttonsSize, color = skinStrings.skinConfig.baseColor)
            .surroundWithThinCircle(Color.WHITE)
            .onActivation { Gdx.net.openURI(Constants.uncivRepoURL) }
        rightSideButtons.add(githubButton)

        rightSideButtons.pack()
        rightSideButtons.setPosition(stage.width - buttonsPosFromEdge, buttonsPosFromEdge, Align.bottomRight)
        stage.addActor(rightSideButtons)
        cornerActors.add(rightSideButtons)
    }

    private fun startBackgroundMapGeneration() {
        stopBackgroundMapGeneration()  // shouldn't be necessary as resize re-instantiates this class
        backgroundMapGenerationJob = Concurrency.run("ShowMapBackground") {
            // MapSize.Small has easily enough tiles to fill the entire background - unless the user sized their window to some extreme aspect ratio
            val mapWidth = stage.width / TileGroupMap.groupHorizontalAdvance
            val mapHeight = stage.height / TileGroupMap.groupSize
            @Pure fun Float.scaleCoord(scale: Float) = ceil(this * scale).toInt().coerceAtLeast(6)
            // These scale values are chosen so that a common 4:3 screen minus taskbar gives the same as MapSize.Small
            val backgroundMapSize = MapSize(mapWidth.scaleCoord(.77f), mapHeight.scaleCoord(1f))

            val newMap = MapGenerator(backgroundMapRuleset, this)
                .generateMap(MenuTowns.backgroundMapParameters(backgroundMapSize).apply {
                    modifyForEasterEgg()
                })

            launchOnGLThread { // for GL context
                ImageGetter.setNewRuleset(backgroundMapRuleset, ignoreIfModsAreEqual = true)
                val mapHolder = EditorMapHolder(
                    this@MainMenuScreen,
                    newMap
                ) {}
                // the scroll pane moves the map into place when it first draws: measure the tiles after that
                Concurrency.runOnGLThread("MenuTowns") { placeMenuTowns(newMap, mapHolder) }
                mapHolder.color = mapHolder.color.cpy()
                mapHolder.color.a = 0f
                backgroundStack.add(mapHolder)

                if (backgroundMapExists) {
                    mapHolder.addAction(Actions.sequence(
                        Actions.fadeIn(mapFadeTime),
                        Actions.run { backgroundStack.removeActorAt(1, false) }
                    ))
                } else {
                    backgroundMapExists = true
                    if (onFirstBackground != null) mapHolder.color.a = 1f
                    else mapHolder.addAction(Actions.fadeIn(mapFirstFadeTime))
                    firstBackgroundDone()
                }
            }
        }.apply {
            invokeOnCompletion {
                // a failed or stopped first map must not keep the start screen up
                Concurrency.runOnGLThread { firstBackgroundDone() }
                backgroundMapGenerationJob = null
                backgroundStack.addAction(Actions.sequence(
                    Actions.delay(mapReplaceDelay),
                    Actions.run { startBackgroundMapGeneration() }
                ))
            }
        }
    }

    /** Towns of random regions and eras on the menu map ([MenuTowns]), none under the buttons (owner 2026-12-17) */
    private fun placeMenuTowns(map: TileMap, mapHolder: EditorMapHolder) {
        val cityCenter = TileSetStrings().getTile(Constants.cityCenter)
        val covered = coveredAreas()
        val towns = MenuTowns.placeTowns(map, MenuTowns.townImages(ImageGetter.getAllImageNames(), cityCenter),
            ImageGetter::imageExists, Random.Default,
            allowed = { tile -> mapHolder.tileGroups[tile]?.let { MenuTowns.isClear(it.areaIn(mapHolder), covered, MENU_TOWN_REACH) } == true })
        if (towns.isNotEmpty()) mapHolder.updateTileGroups()
    }

    /** This actor's bounds in [ancestor]'s coordinates (the menu map fills the stage, so its own are the stage's) */
    private fun Actor.areaIn(ancestor: Actor): Rectangle {
        val a = localToActorCoordinates(ancestor, Vector2(0f, 0f))
        val b = localToActorCoordinates(ancestor, Vector2(width, height))
        return Rectangle(min(a.x, b.x), min(a.y, b.y), abs(b.x - a.x), abs(b.y - a.y))
    }

    /** Stage areas covered by the menu's buttons, its offline bar and the corner buttons */
    private fun coveredAreas(): List<Rectangle> {
        val actors = ArrayList<Actor>(cornerActors)
        offlineBar?.let { actors.add(it) }
        val areas = actors.filter { it.stage != null }.mapTo(ArrayList()) { it.areaIn(stage.root) }
        // One block around all menu buttons (towns peeking out of the gaps between them looked cut); the table
        // holding them is stretched over the whole screen, so the buttons themselves are measured
        val buttons = ArrayList<Rectangle>()
        fun addButtons(actor: Actor) {
            if (actor is Table && actor.background != null) buttons.add(actor.areaIn(stage.root))
            else if (actor is Group) for (child in actor.children) addButtons(child)
        }
        menuScroll.actor?.let { addButtons(it) }
        if (buttons.isNotEmpty()) areas.add(buttons.reduce { all, next -> Rectangle(all).merge(next) })
        return areas
    }

    private fun stopBackgroundMapGeneration() {
        backgroundStack.clearActions()
        val currentJob = backgroundMapGenerationJob
            ?: return
        backgroundMapGenerationJob = null
        if (currentJob.isCancelled) return
        currentJob.cancel()
    }

    private fun resumeGame() {
        if (GUI.isWorldLoaded()) {
            val currentTileSet = GUI.getMap().currentTileSetStrings
            val currentGameSetting = GUI.getSettings()
            if (currentTileSet.tileSetName != currentGameSetting.tileSet ||
                    currentTileSet.unitSetName != currentGameSetting.unitSet) {
                game.removeScreensOfType(WorldScreen::class)
                QuickSave.autoLoadGame(this)
            } else {
                GUI.resetToWorldScreen()
                GUI.getWorldScreen().popups.filterIsInstance<WorldScreenMenuPopup>().forEach(Popup::close)
            }
        } else {
            QuickSave.autoLoadGame(this)
        }
    }

    private fun quickstartNewGame() {
        ToastPopup(Constants.working, this)
        val errorText = "Cannot start game with the default new game parameters!"
        Concurrency.run("QuickStart") {
            val newGame: GameInfo
            // Can fail when starting the game...
            try {
                val gameInfo = GameSetupInfo.fromSettings("Chieftain")
                if (gameInfo.gameParameters.victoryTypes.isEmpty()) {
                    val ruleSet = RulesetCache.getComplexRuleset(gameInfo.gameParameters)
                    gameInfo.gameParameters.victoryTypes.addAll(ruleSet.selectableVictories().map { it.name })
                }
                newGame = GameStarter.startNewGame(gameInfo)

            } catch (notAPlayer: UncivShowableException) {
                val (message) = LoadGameScreen.getLoadExceptionMessage(notAPlayer)
                launchOnGLThread { ToastPopup(message, this@MainMenuScreen) }
                return@run
            } catch (_: Exception) {
                launchOnGLThread { ToastPopup(errorText, this@MainMenuScreen) }
                return@run
            }

            // ...or when loading the game
            try {
                game.loadGame(newGame)
            } catch (_: OutOfMemoryError) {
                launchOnGLThread {
                    ToastPopup("Not enough memory on phone to load game!", this@MainMenuScreen)
                }
            } catch (notAPlayer: UncivShowableException) {
                val (message) = LoadGameScreen.getLoadExceptionMessage(notAPlayer)
                launchOnGLThread {
                    ToastPopup(message, this@MainMenuScreen)
                }
            } catch (_: Exception) {
                launchOnGLThread {
                    ToastPopup(errorText, this@MainMenuScreen)
                }
            }
        }
    }

    override fun getCivilopediaRuleset(): Ruleset {
        if (easterEggRuleset != null) return easterEggRuleset!!
        if (PinnedRuleset.active) return PinnedRuleset.defaultRuleset()
        val rulesetParameters = game.settings.lastGameSetup?.gameParameters
        if (rulesetParameters != null) return RulesetCache.getComplexRuleset(rulesetParameters)
        return RulesetCache[BaseRuleset.Civ_V_GnK.fullName]
            ?: throw IllegalStateException("No ruleset found")
    }

    override fun openCivilopedia(link: String) {
        stopBackgroundMapGeneration()
        val ruleset = getCivilopediaRuleset()
        UncivGame.Current.translations.translationActiveMods = ruleset.mods
        ImageGetter.setNewRuleset(ruleset)
        setSkin()
        openCivilopedia(ruleset, link = link)
    }

    override fun recreate(): BaseScreen {
        stopBackgroundMapGeneration()
        return MainMenuScreen(startOffline = offlineShown)
    }

    private fun button(item: MainMenuLayout.Item): Table = when (item) {
        MainMenuLayout.Item.PlayOnline -> getMenuButton("Play online", "OtherIcons/Multiplayer",
            KeyboardBinding.Multiplayer, large = true) {
            if (game.supportsOnlineMultiplayer) OnlineEntry.open(this)
            else ToastPopup("Online play is unavailable in the browser preview.", this)
        }
        MainMenuLayout.Item.PlayOffline -> getMenuButton("Play offline", "OtherIcons/Offline", KeyboardBinding.None,
            keepsBackgroundMap = true) { showOffline() }
        MainMenuLayout.Item.Options -> getMenuButton("Options", "OtherIcons/Options", KeyboardBinding.MainMenuOptions)
            { openOptionsPopup() }.apply { onLongPress { openOptionsPopup(withDebug = true) } }
        MainMenuLayout.Item.Resume -> getMenuButton("Resume", "OtherIcons/Resume", KeyboardBinding.Resume)
            { resumeGame() }
        MainMenuLayout.Item.Quickstart -> getMenuButton("Quickstart", "OtherIcons/Quickstart", KeyboardBinding.Quickstart)
            { quickstartNewGame() }
        MainMenuLayout.Item.NewGame -> getMenuButton("Start new game", "OtherIcons/New", KeyboardBinding.StartNewGame)
            { game.pushScreen { NewGameScreen() } }
        MainMenuLayout.Item.LoadGame -> getMenuButton("Load game", "OtherIcons/Load", KeyboardBinding.MainMenuLoad)
            { game.pushScreen { LoadGameScreen() } }
        MainMenuLayout.Item.MapEditor -> getMenuButton("Map editor", "OtherIcons/MapEditor", KeyboardBinding.MapEditor)
            { game.pushScreen { MapEditorScreen() } }
        MainMenuLayout.Item.Mods -> getMenuButton("Mods", "OtherIcons/Mods", KeyboardBinding.ModManager)
            { game.pushScreen { ModManagementScreen() } }
    }

    private fun setMenu(table: Table) {
        table.pack()
        menuScroll.actor = table
        menuScroll.layout()
        table.center(menuScroll)
    }

    /** Layout A2: a larger "Play online", then "Play offline" and Options */
    private fun showMain() {
        offlineBar?.remove()
        offlineBar = null
        val (online, others) = MainMenuLayout.mainItems.map { button(it) }.let { it.first() to it.drop(1) }
        val width = others.maxOf { it.prefWidth }
        val height = others.maxOf { it.prefHeight }
        val column = Table().apply { defaults().pad(10f) }
        column.add(online).size(width * MainMenuLayout.onlineScale, height * MainMenuLayout.onlineScale).row()
        for (button in others) column.add(button).size(width, height).row()
        setMenu(column)
    }

    /** What "Play offline" opens: the offline items in two columns (one when cramped), a bar with a way back */
    private fun showOffline() {
        val items = MainMenuLayout.offlineItems(game.files.autosaves.autosaveExists(), showMods = !PinnedRuleset.active)
        val (left, right) = if (singleColumn) items to emptyList() else MainMenuLayout.columns(items)
        val table = Table().apply { defaults().pad(10f).top() }
        for (column in listOf(left, right).filter { it.isNotEmpty() })
            table.add(Table().apply {
                defaults().pad(10f).fillX()
                for (item in column) add(button(item)).row()
            })
        setMenu(table)

        if (offlineBar != null) return
        val bar = Table()
        bar.background = ImageGetter.getWhiteDotDrawable().tint(Color(0.08f, 0.08f, 0.09f, 0.85f))
        val back = ImageGetter.getImage("OtherIcons/BackArrow").apply { color = Color.WHITE }
        back.onActivation { showMain() }
        bar.add(back).size(36f).pad(14f, 24f, 14f, 0f)
        bar.add("Play offline".toLabel(fontSize = MainMenuLayout.fontSize)).expandX().center()
        bar.add().size(36f).padRight(24f)   // balances the arrow, so the title is centred on the screen
        bar.setSize(stage.width, 64f)
        bar.setPosition(0f, stage.height, Align.topLeft)
        stage.addActor(bar)
        offlineBar = bar
    }

    override fun resume() {
        startBackgroundMapGeneration()
    }

    // We contain a map...
    override fun getShortcutDispatcherVetoer() = KeyShortcutDispatcherVeto.createTileGroupMapDispatcherVetoer()
}
