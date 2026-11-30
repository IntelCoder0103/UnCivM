package com.unciv.models.metadata

import com.unciv.json.json
import com.unciv.logic.GameInfo

/**
 *  Objects of the [pinned ruleset][PinnedRuleset] that got a new name, so games saved with the old names can still be played.
 *
 *  A name can sit in many places of a saved game (techs, queues, progress, policies, quests, trades...),
 *  so the whole game is converted as text, once: converted and new games carry [CONTENT_VERSION].
 */
object RenamedObjects {
    const val CONTENT_VERSION = 1

    val names = mapOf(
        "Theology" to "Drama and Poetry",
        "Temple" to "Amphitheater",
        "Monastery" to "Guildhall",
        "Mud Pyramid Mosque" to "Mudbrick Hall",
        "Temple of Artemis" to "Petra",
        "Statue of Zeus" to "Terracotta Army",
        "Sistine Chapel" to "Alhambra",
        "Cristo Redentor" to "CN Tower",
        "Piety" to "Heritage",
        "Piety Complete" to "Heritage Complete",
        "Organized Religion" to "Public Festivals",
        "Mandate Of Heaven" to "Royal Mandate",
        "Theocracy" to "Public Works",
        "Reformation" to "Renewal",
        "Free Religion" to "Cultural Freedom",
        "Secularism" to "Academia",
        "Deity" to "Legendary",
    )

    /** An old name as a complete string, or as a parameter inside a longer one */
    private val oldNames = Regex(names.keys.joinToString("|", "([\"\\[])(", ")([\"\\]])") { Regex.escape(it) })

    fun newName(name: String) = if (PinnedRuleset.active) names[name] ?: name else name

    /** @return [game], or a copy of it with the new names - must be used before [GameInfo.setTransients] */
    fun convert(game: GameInfo): GameInfo {
        if (!PinnedRuleset.active || game.contentVersion >= CONTENT_VERSION) return game
        if (!PinnedRuleset.isAllowed(game.gameParameters.baseRuleset, game.gameParameters.mods)) return game  // will be refused
        val text = json().toJson(game)
        val converted = oldNames.replace(text) { it.groupValues[1] + names[it.groupValues[2]] + it.groupValues[3] }
        val result = if (converted == text) game else json().fromJson(GameInfo::class.java, converted)
        result.contentVersion = CONTENT_VERSION
        return result
    }
}
