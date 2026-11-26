package unicode.sinhala.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardCapitalizationRulesTest {
    @Test
    fun numbersWithoutASpaceDoNotCapitalizeFollowingLetters() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123abc"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("4567"))
    }

    @Test
    fun numbersFollowedByOneOrMoreSpacesPrepareOneShotCapitalization() {
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("123 "))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("123  "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123 Abc"))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("123 ")) // backspace removed the capitalized letter
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123")) // backspace removed the separator
    }

    @Test
    fun symbolsRequireASeparatingSpaceBeforeCapitalization() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("@hello"))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("@ "))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("# "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("# apple"))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("##  "))
    }

    @Test
    fun mixedNumberAndSymbolRunNeedsSpaceEvenWhenItEndsWithSentencePunctuation() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize(".7&+?"))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize(".7&+? "))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize(".7&+?  "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize(".7&+? A"))
    }

    @Test
    fun sentenceEndingsCapitalizeWithOrWithoutASpace() {
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("Hello."))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("Hello. "))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("Hello!"))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("Hello?  "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("Hello, "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("Hello: "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("Hello; "))
    }

    @Test
    fun emptyFieldsAndLineBreaksStartCapitalizedSentences() {
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize(""))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("\n"))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("\r"))
    }
}
