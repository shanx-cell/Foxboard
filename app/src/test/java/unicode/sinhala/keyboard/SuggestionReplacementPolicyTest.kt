package unicode.sinhala.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionReplacementPolicyTest {
    @Test
    fun typedPrefixBeforeCursorIsReplacedWithoutDeletingTheWordAfterIt() {
        val before = "Ow bm ehema b"
        val after = "karamu"
        val plan = SuggestionReplacementPolicy.plan(before, after)

        assertNotNull(plan)
        assertEquals(1, plan!!.deleteBefore)
        assertEquals(0, plan.deleteAfter)
        assertFalse(plan.isNextWordPrediction)
        val result = before.dropLast(plan.deleteBefore) + "button " + after.drop(plan.deleteAfter)
        assertEquals("Ow bm ehema button karamu", result)
    }

    @Test
    fun completedWordAtEndOfInputIsStillReplacedNormally() {
        val plan = SuggestionReplacementPolicy.plan("Ow bm ehema karamu", "")

        assertNotNull(plan)
        assertEquals("karamu".length, plan!!.deleteBefore)
        assertEquals(0, plan.deleteAfter)
        assertFalse(plan.isNextWordPrediction)
    }

    @Test
    fun nextWordPredictionAtCursorPreservesExistingWordAfterCursor() {
        val plan = SuggestionReplacementPolicy.plan("Ow bm ehema ", "karamu")

        assertNotNull(plan)
        assertEquals(0, plan!!.deleteBefore)
        assertEquals(0, plan.deleteAfter)
        assertTrue(plan.isNextWordPrediction)
    }

    @Test
    fun selectionOnlyNormalizesSpacesAndKeepsFollowingWords() {
        val plan = SuggestionReplacementPolicy.plan("hello typo", "   next word")

        assertNotNull(plan)
        assertEquals("typo".length, plan!!.deleteBefore)
        assertEquals(3, plan.deleteAfter)
        assertFalse(plan.isNextWordPrediction)
    }

    @Test
    fun unrelatedContextWithoutAWordDoesNotAcceptSuggestion() {
        assertNull(SuggestionReplacementPolicy.plan("hello,", "!"))
    }
}
