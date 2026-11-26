package ime.suggest

/** Lightweight Unicode-aware language routing for Sinhala, English, and mixed tokens. */
object LanguageDetector {
    enum class Language { ENGLISH, SINHALA, UNKNOWN }

    fun detectLanguage(text: String): Language {
        if (text.isEmpty()) return Language.UNKNOWN
        var sinhalaLetters = 0
        var latinLetters = 0
        var lastStrongLanguage = Language.UNKNOWN
        for (ch in text) {
            when {
                ch.code in 0x0D80..0x0DFF && ch.isLetter() -> {
                    sinhalaLetters++
                    lastStrongLanguage = Language.SINHALA
                }
                ch in 'A'..'Z' || ch in 'a'..'z' -> {
                    latinLetters++
                    lastStrongLanguage = Language.ENGLISH
                }
            }
        }
        return when {
            sinhalaLetters > latinLetters -> Language.SINHALA
            latinLetters > sinhalaLetters -> Language.ENGLISH
            lastStrongLanguage != Language.UNKNOWN -> lastStrongLanguage
            else -> Language.UNKNOWN
        }
    }
}
