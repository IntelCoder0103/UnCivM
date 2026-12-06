package com.unciv.models.metadata

import com.unciv.UncivGame
import com.unciv.models.ruleset.RulesetCache
import com.unciv.models.ruleset.Tutorial
import com.unciv.testing.GdxTestRunner
import com.unciv.ui.components.input.KeyboardBinding
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Players of the pinned Vanilla ruleset should not read about religion or the other ruleset */
@RunWith(GdxTestRunner::class)
class NoReligionTest {
    private val words = Regex(
        """\b(gods?|goddess\w*|godly|godmode|relig\w*|faith\w*|prophet\w*|pantheons?|beliefs?|holy|missionar\w*|inquisit\w*""" +
            """|temples?|shrines?|monaster\w*|mosques?|piety|pious|theolog\w*|theocra\w*|divine|heavens?|pray\w*|heresy|deity|valhalla)\b""",
        RegexOption.IGNORE_CASE
    )

    @Before
    fun setUp() {
        RulesetCache.loadRulesets(noMods = true)
        UncivGame.Current = UncivGame()
        UncivGame.Current.settings = GameSettings()
        PinnedRuleset.active = true
    }

    @After
    fun tearDown() {
        PinnedRuleset.active = false
    }

    @Test
    fun tutorialsShownDoNotMentionReligion() {
        val ruleset = PinnedRuleset.defaultRuleset()
        val shown = ruleset.tutorials.values.filterNot { it.isHiddenFromCivilopedia(null, ruleset) }
        assertTrue(shown.size > 20)
        val found = shown.flatMap { tutorial ->
            (listOf(tutorial.name) + tutorial.steps.orEmpty() + tutorial.civilopediaText.map { it.text })
                .filter { words.containsMatchIn(it) }
                .map { "${tutorial.name}: ${it.take(100)}" }
        }
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun rulesDoNotMentionReligion() {
        val ruleset = PinnedRuleset.defaultRuleset()
        val found = ruleset.allRulesetObjects().toList()
            .filterNot { it is Tutorial }
            .flatMap { listOf(it.name) + it.uniques.orEmpty() + it.civilopediaText.map { line -> line.text } }
            .filter { words.containsMatchIn(it) }
            .distinct()
        assertEquals(listOf("Old Faithful", "Disable religion").filter { it in found }, found)
    }

    /** Reads every text of every nation, building and technology, whatever the field is called */
    @Test
    fun speechesAndQuotesDoNotMentionReligion() {
        val more = Regex(
            """\b(sacred|devils?|demons?|bless\w*|caliph\w*|muslim\w*|christian\w*|hindu\w*|buddh\w*|jain\w*|islam\w*|bible|biblical""" +
                """|testament|saints?|st\.|salvation|paradise|zeus|amun|ra|yama|ganesha|surya|kanaloa|loki|einherjar|inanna|olympos|kronos""" +
                """|pontifex|judgement|granth|infidels?|muhammad|abominations?|godlike|psalms|isaiah|deuteronomy|romans, 13)\b""",
            RegexOption.IGNORE_CASE
        )
        val ruleset = PinnedRuleset.defaultRuleset()
        val texts = (ruleset.nations.values + ruleset.buildings.values + ruleset.technologies.values + ruleset.policies.values +
            ruleset.terrains.values + ruleset.units.values + ruleset.quests.values + ruleset.ruinRewards.values + ruleset.eras.values)
            .flatMap { obj -> allTexts(obj).map { obj.name to it } }
        assertTrue("Only ${texts.size} texts found", texts.size > 1500)
        val found = texts
            .filter { (_, text) -> words.containsMatchIn(text) || more.containsMatchIn(text) }
            .filterNot { (_, text) -> text in kept }
            .map { (name, text) -> "$name: ${text.take(110)}" }
        assertEquals(emptyList<String>(), found)
    }

    /** Names the owner chose to keep: real places and people */
    private val kept = setOf("Old Faithful", "Saint Etienne", "Saint Petersburg", "St. Petersburg", "Saint-Etienne", "Prayaga")

    private fun allTexts(obj: Any): List<String> {
        val result = ArrayList<String>()
        var type: Class<*>? = obj.javaClass
        while (type != null && type != Any::class.java) {
            for (field in type.declaredFields) {
                if (java.lang.reflect.Modifier.isStatic(field.modifiers) || java.lang.reflect.Modifier.isTransient(field.modifiers)) continue
                if (!field.trySetAccessible()) continue
                when (val value = field.get(obj)) {
                    is String -> result += value
                    is Collection<*> -> result += value.filterIsInstance<String>()
                }
            }
            type = type.superclass
        }
        return result
    }

    @Test
    fun difficultiesQuestsAndCityStatesDoNotMentionReligion() {
        val ruleset = PinnedRuleset.defaultRuleset()
        val found = (ruleset.difficulties.keys + ruleset.cityStateTypes.keys + ruleset.quests.keys +
            ruleset.quests.values.map { it.description }).filter { words.containsMatchIn(it) }
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun visibleKeyBindingsDoNotMentionReligion() {
        val found = KeyboardBinding.entries.filter { !it.hidden && (words.containsMatchIn(it.label) || words.containsMatchIn(it.name)) }
        assertEquals(emptyList<KeyboardBinding>(), found)
        for (binding in listOf(
            KeyboardBinding.FoundReligion, KeyboardBinding.SpreadReligion, KeyboardBinding.RemoveHeresy, KeyboardBinding.EnhanceReligion,
            KeyboardBinding.ReligionDetail, KeyboardBinding.FaithFocus, KeyboardBinding.PediaBeliefs, KeyboardBinding.ModManager
        )) assertTrue("$binding should be hidden", binding.hidden)
    }

    @Test
    fun keyBindingsStayVisibleForOtherRulesets() {
        PinnedRuleset.active = false
        assertFalse(KeyboardBinding.FoundReligion.hidden)
        assertFalse(KeyboardBinding.ModManager.hidden)
    }

    @Test
    fun ordinaryKeyBindingsStayVisible() {
        assertFalse(KeyboardBinding.GoldFocus.hidden)
        assertFalse(KeyboardBinding.Options.hidden)
        assertTrue(KeyboardBinding.entries.count { !it.hidden } > 100)
    }
}
