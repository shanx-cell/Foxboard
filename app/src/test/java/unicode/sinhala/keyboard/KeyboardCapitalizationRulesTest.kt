package unicode.sinhala.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardCapitalizationRulesTest {
    @Test
    fun firstLetterInFieldTurnsOffAutomaticShiftForTheNextLetter() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("A"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("a"))
    }

    @Test
    fun numbersWithoutASpaceDoNotCapitalizeFollowingLetters() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123abc"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("4567"))
    }

    @Test
    fun numbersFollowedBySpacesStayLowercase() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123 "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123  "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123 Abc"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123 ")) // after backspacing the letter
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("123")) // backspace removed the separator
    }

    @Test
    fun numbersAfterWordsDoNotAutomaticallyCapitalizeFollowingText() {
        listOf("hello5", "hello5 ", "hello 5 ", "hello 5  ", "hello 5 Test")
            .forEach { text ->
                assertFalse("Unexpected capitalization after: $text", KeyboardCapitalizationRules.shouldCapitalize(text))
            }
    }

    @Test
    fun leadingSymbolsStayLowercaseAfterSpaces() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("@hello"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("@ "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("# "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("# apple"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("##  "))
    }

    @Test
    fun mixedLeadingNumberAndSymbolRunStaysLowercaseAfterSpace() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize(".7&+?"))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize(".7&+? "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize(".7&+?  "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize(".7&+? A"))
    }

    @Test
    fun leadingPunctuationAndNumbersDoNotCapitalizeTheNextWord() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("."))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize(". "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("? "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize(", "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("1 "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("@ "))
    }

    @Test
    fun sentenceEndingsOtherThanPeriodCapitalizeWithOrWithoutASpace() {
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("Hello."))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("Hello. "))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("Hello!"))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("Hello?  "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("Hello, "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("Hello: "))
        assertFalse(KeyboardCapitalizationRules.shouldCapitalize("Hello; "))
    }

    @Test
    fun periodsNeverEnableAutoShiftInSentencesEmailsOrDomains() {
        listOf(
            ".",
            ". ",
            "hello.",
            "hello. ",
            "hello. world",
            "Shan@gmail.",
            "abc.",
            "gmail.",
            "example.co.",
            "example.co.uk"
        ).forEach { text ->
            assertFalse("Unexpected capitalization after: $text", KeyboardCapitalizationRules.shouldCapitalize(text))
        }
    }

    @Test
    fun emptyFieldsAndLineBreaksStartCapitalizedSentences() {
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize(""))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("\n"))
        assertTrue(KeyboardCapitalizationRules.shouldCapitalize("\r"))
    }
}
