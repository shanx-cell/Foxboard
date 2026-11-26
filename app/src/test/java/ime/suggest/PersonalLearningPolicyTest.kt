package ime.suggest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalLearningPolicyTest {
    @Test
    fun acceptsSinhalaEnglishNamesAndMixedScriptWordsButRejectsIncompleteTokens() {
        assertTrue(LearningPolicy.isValidCompletedWord("hello"))
        assertTrue(LearningPolicy.isValidCompletedWord("Nimal"))
        assertTrue(LearningPolicy.isValidCompletedWord("මැණිකේ"))
        assertTrue(LearningPolicy.isValidCompletedWord("Foxසිංහල"))
        assertTrue(LearningPolicy.isValidCompletedWord("won't"))
        assertFalse(LearningPolicy.isValidCompletedWord("x"))
        assertFalse(LearningPolicy.isValidCompletedWord("12345"))
        assertFalse(LearningPolicy.isValidCompletedWord("word!"))
        assertFalse(LearningPolicy.isValidCompletedWord(""))
    }

    @Test
    fun learnedWordsAndTransitionsRequireRepeatedEvidence() {
        assertFalse(LearningPolicy.shouldSurfaceLearnedWord(0))
        assertFalse(LearningPolicy.shouldSurfaceLearnedWord(1))
        assertTrue(LearningPolicy.shouldSurfaceLearnedWord(2))

        val now = 1_800_000_000_000L
        assertEquals(0.0, LearningPolicy.transitionBonus(1, now, now, trigram = false), 0.0)
        assertTrue(LearningPolicy.transitionBonus(2, now, now, trigram = false) > 0.0)
        assertTrue(LearningPolicy.transitionBonus(2, now, now, trigram = true) > 0.0)
    }

    @Test
    fun personalRankingUsesRecencyAndHasAFixedUpperBound() {
        val now = 1_800_000_000_000L
        val recent = LearningPolicy.personalUsageBonus(count = 8, lastUsedAt = now, now = now)
        val old = LearningPolicy.personalUsageBonus(count = 8, lastUsedAt = now - 365L * 86_400_000L, now = now)
        val maximum = LearningPolicy.personalUsageBonus(count = Int.MAX_VALUE, lastUsedAt = now, now = now)

        assertTrue(recent > old)
        assertEquals(0.0, LearningPolicy.personalUsageBonus(0, now, now), 0.0)
        assertTrue(maximum <= 10.4)
    }

    @Test
    fun recentTransitionsOutrankOldTransitionsAndBothRemainBounded() {
        val now = 1_800_000_000_000L
        val recent = LearningPolicy.transitionBonus(100, now, now, trigram = true)
        val old = LearningPolicy.transitionBonus(100, now - 365L * 86_400_000L, now, trigram = true)

        assertTrue(recent > old)
        assertTrue(recent <= 8.0)
        assertTrue(LearningPolicy.transitionBonus(100, now, now, trigram = false) <= 6.0)
    }

    @Test
    fun retentionUsesBothFrequencyAndRecencyToEvictLowValueEntries() {
        val now = 1_800_000_000_000L
        val counts = linkedMapOf("rare" to 1, "frequent-old" to 100, "recent" to 2)
        val lastUsed = mapOf(
            "rare" to now - 365L * 86_400_000L,
            "frequent-old" to now - 90L * 86_400_000L,
            "recent" to now
        )

        assertEquals(listOf("rare"), LearningPolicy.keysToEvict(counts, lastUsed, maxEntries = 2, now = now))
        assertTrue(LearningPolicy.keysToEvict(counts, lastUsed, maxEntries = 3, now = now).isEmpty())
    }
}
