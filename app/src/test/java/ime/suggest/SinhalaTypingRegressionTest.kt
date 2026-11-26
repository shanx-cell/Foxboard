package ime.suggest

import org.junit.Assert.assertEquals
import org.junit.Test
import unicode.sinhala.keyboard.CHAR
import unicode.sinhala.keyboard.CharType
import unicode.sinhala.keyboard.Maps
import unicode.sinhala.keyboard.getCharType
import unicode.sinhala.keyboard.swaraSignMap

class SinhalaTypingRegressionTest {
    @Test
    fun frequencyOrderingUsesActualSinhalaCountsRatherThanFilePosition() {
        val sourceRows = mutableListOf(
            "කරන්න" to 233935.0,
            "අපේ" to 233962.0,
            "මේ" to 1067094.0
        )

        assertEquals(
            listOf("මේ", "අපේ", "කරන්න"),
            orderFrequencyEntries(sourceRows, english = false).map { it.first }
        )
    }

    @Test
    fun englishFrequencyRanksRemainAscending() {
        val sourceRows = mutableListOf("later" to 18.0, "the" to 0.0, "word" to 7.0)

        assertEquals(
            listOf("the", "word", "later"),
            orderFrequencyEntries(sourceRows, english = true).map { it.first }
        )
    }

    @Test
    fun commonSinglishLettersAndVowelSignsKeepTheirExistingMappings() {
        assertEquals(CHAR.AYANNA, Maps.singlishMap["a"])
        assertEquals(CHAR.AEYANNA, Maps.singlishMap["A"])
        assertEquals(CHAR.EYANNA, Maps.singlishMap["e"])
        assertEquals(CHAR.EEYANNA, Maps.singlishMap["E"])
        assertEquals(CHAR.ALPAPRAANA_KAYANNA, Maps.singlishMap["k"])

        assertEquals(CHAR.AELA_PILLA, swaraSignMap[CHAR.AAYANNA.code])
        assertEquals(CHAR.DIGA_AEDA_PILLA, swaraSignMap[CHAR.AEEYANNA.code])
        assertEquals(CharType.PILI, getCharType(CHAR.KOMBUVA.code))
    }

    @Test
    fun languageRoutingRecognizesSinhalaAndLatinWords() {
        assertEquals(LanguageDetector.Language.SINHALA, LanguageDetector.detectLanguage("සිංහල"))
        assertEquals(LanguageDetector.Language.ENGLISH, LanguageDetector.detectLanguage("keyboard"))
        assertEquals(LanguageDetector.Language.UNKNOWN, LanguageDetector.detectLanguage("123!?"))
    }
}
