package unicode.sinhala.keyboard

/** Describes the text around the cursor that can be replaced by an accepted suggestion. */
internal data class SuggestionReplacementPlan(
    val deleteBefore: Int,
    val deleteAfter: Int,
    val isNextWordPrediction: Boolean
)

/** Keeps untouched text to the right of the cursor instead of deleting it as part of a word. */
internal object SuggestionReplacementPolicy {
    fun plan(before: String, after: String): SuggestionReplacementPlan? {
        val leftWord = before.takeLastWhile(::isWordCharacter)
        val rightWord = after.takeWhile(::isWordCharacter)
        val isNextWordPrediction = leftWord.isEmpty() &&
            (before.isEmpty() || before.last().isWhitespace())

        if (leftWord.isEmpty() && rightWord.isEmpty() && !isNextWordPrediction) return null

        return SuggestionReplacementPlan(
            deleteBefore = if (isNextWordPrediction) 0 else leftWord.length,
            // Whitespace at the cursor may be normalized; never delete a word after the cursor.
            deleteAfter = after.takeWhile(Char::isWhitespace).length,
            isNextWordPrediction = isNextWordPrediction
        )
    }

    private fun isWordCharacter(char: Char): Boolean {
        if (char.isLetter() || char == '\'' || char == '’') return true
        return when (Character.getType(char)) {
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt() -> true
            else -> false
        }
    }
}
