package com.unciv.ui.screens.mainmenuscreen

/** Owner 2026-12-10, after mock-ups: layout A2. Online is the main game, so the main menu has two doors - a larger
 *  "Play online" and "Play offline" - and Options; everything for offline play sits behind "Play offline". */
object MainMenuLayout {
    enum class Item { PlayOnline, PlayOffline, Options, Resume, Quickstart, NewGame, LoadGame, MapEditor, Mods }

    val mainItems = listOf(Item.PlayOnline, Item.PlayOffline, Item.Options)

    /** Behind "Play offline": Resume only with a saved offline game, Mods only when the ruleset is not pinned */
    fun offlineItems(hasAutosave: Boolean, showMods: Boolean): List<Item> = buildList {
        if (hasAutosave) add(Item.Resume)
        addAll(listOf(Item.Quickstart, Item.NewGame, Item.LoadGame, Item.MapEditor))
        if (showMods) add(Item.Mods)
    }

    /** Two columns, the left one filled first (it takes the odd item) */
    fun columns(items: List<Item>): Pair<List<Item>, List<Item>> {
        val left = (items.size + 1) / 2
        return items.take(left) to items.drop(left)
    }

    /** "Play online" is this much larger than the other plates, with a larger label */
    const val onlineScale = 1.3f
    const val fontSize = 30
    const val onlineFontSize = 40

    /** The original project's Discord and GitHub buttons are gone: this game's community is not theirs */
    const val showCommunityLinks = false
}
