package unicode.sinhala.keyboard

/** Pure text-context rules used to select automatic one-shot Shift state. */
internal object KeyboardCapitalizationRules {
    fun shouldCapitalize(textBeforeCursor: String): Boolean {
        if (textBeforeCursor.isEmpty()) return true
        if (textBeforeCursor.endsWith('\n') || textBeforeCursor.endsWith('\r')) return true

        val trimmed = textBeforeCursor.trimEnd()
        if (trimmed.isEmpty()) return true

        val previousCharacter = trimmed.last()
        val hasSeparatingSpace = textBeforeCursor.lastOrNull()?.isWhitespace() == true

        // A leading number or symbol (for example "1 ", "@ ", or "? ") is not
        // a sentence boundary. Keep the next word lowercase in these cases.
        if (trimmed.none { it.isLetter() } &&
            (previousCharacter.isDigit() ||
                (!previousCharacter.isLetterOrDigit() && !previousCharacter.isWhitespace()))
        ) {
            return false
        }

        // A period is ambiguous in email addresses and domains, so it must
        // never enable automatic Shift, even when followed by whitespace.
        if (previousCharacter == '.') return false

        if (previousCharacter in sentenceEndings) {
            val tokenBeforeEnding = trimmed.dropLast(1).takeLastWhile { !it.isWhitespace() }
            val hasNumberOrOperator = tokenBeforeEnding.any { character ->
                character.isDigit() ||
                    (character.isCapitalizingSymbol() && character !in sentenceEndings)
            }
            return hasSeparatingSpace || !hasNumberOrOperator
        }

        // A number after a word and space is still a continuation, not a sentence boundary.
        if (hasSeparatingSpace && previousCharacter.isCapitalizingSymbol()) {
            return true
        }

        return false
    }

    private fun Char.isCapitalizingSymbol(): Boolean =
        !isLetterOrDigit() && !isWhitespace() && this !in nonSentencePunctuation

    private val sentenceEndings = setOf('!', '?')
    private val nonSentencePunctuation = setOf('.', ',', ':', ';', ')', ']', '}', '»', '”')
}
