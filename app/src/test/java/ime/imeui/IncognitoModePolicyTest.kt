package ime.imeui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncognitoModePolicyTest {
    @Test
    fun incognitoSuppressesSuggestionsWithoutAffectingNormalMode() {
        assertFalse(IncognitoModePolicy.canShowSuggestions(incognitoModeEnabled = true))
        assertTrue(IncognitoModePolicy.canShowSuggestions(incognitoModeEnabled = false))
    }

    @Test
    fun incognitoPreventsRememberingTypedWordsWithoutChangingNormalLearning() {
        assertFalse(IncognitoModePolicy.canRememberTypedWords(incognitoModeEnabled = true))
        assertTrue(IncognitoModePolicy.canRememberTypedWords(incognitoModeEnabled = false))
    }
}
