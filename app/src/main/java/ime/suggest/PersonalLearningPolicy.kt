package ime.suggest

import kotlin.math.ln
import kotlin.text.CharCategory

/** Shared bounded policies for the existing on-device personalized language model. */
internal object LearningPolicy {
    const val MIN_OBSERVATIONS_TO_SURFACE = 2

    fun isValidCompletedWord(value: String): Boolean =
        hasValidWordShape(value) && value.count(Char::isLetter) >= 2

    fun isValidContextWord(value: String): Boolean = hasValidWordShape(value)

    fun shouldSurfaceLearnedWord(count: Int): Boolean = count >= MIN_OBSERVATIONS_TO_SURFACE

    /** A capped frequency bonus plus a decaying short-term recency signal. */
    fun personalUsageBonus(count: Int, lastUsedAt: Long, now: Long): Double {
        if (count <= 0) return 0.0
        val frequency = (2.2 + ln(1.0 + count) * 1.8).coerceAtMost(9.0)
        val recency = if (lastUsedAt <= 0L) {
            0.5 // Keep legacy count-only snapshots useful after upgrade.
        } else {
            1.4 / (1.0 + ageDays(lastUsedAt, now) / 30.0)
        }
        return frequency + recency
    }

    /** Context influence requires repetition and fades gradually rather than dominating forever. */
    fun transitionBonus(count: Int, lastUsedAt: Long, now: Long, trigram: Boolean): Double {
        if (!shouldSurfaceLearnedWord(count)) return 0.0
        val frequency = if (trigram) 3.5 + ln(count.toDouble()) * 2.0
            else 2.5 + ln(count.toDouble()) * 1.6
        val recencyMultiplier = if (lastUsedAt <= 0L) {
            0.65 // Older stores did not persist transition timestamps.
        } else {
            0.4 + 0.6 / (1.0 + ageDays(lastUsedAt, now) / 30.0)
        }
        return (frequency * recencyMultiplier).coerceAtMost(if (trigram) 8.0 else 6.0)
    }

    /** Utility used to decide which bounded learned entries are least valuable to retain. */
    fun retentionScore(count: Int, lastUsedAt: Long, now: Long): Double {
        val frequency = ln(1.0 + count.coerceAtLeast(0)) * 2.0
        val recency = if (lastUsedAt > 0L) {
            2.5 / (1.0 + ageDays(lastUsedAt, now) / 30.0)
        } else {
            0.0
        }
        return frequency + recency
    }

    fun keysToEvict(
        counts: Map<String, Int>,
        lastUsedAt: Map<String, Long>,
        maxEntries: Int,
        now: Long
    ): List<String> {
        val excess = counts.size - maxEntries.coerceAtLeast(0)
        if (excess <= 0) return emptyList()
        return counts.keys.sortedWith(
            compareBy<String> { retentionScore(counts[it] ?: 0, lastUsedAt[it] ?: 0L, now) }
                .thenBy { lastUsedAt[it] ?: 0L }
                .thenBy { counts[it] ?: 0 }
                .thenBy { it }
        ).take(excess)
    }

    private fun hasValidWordShape(value: String): Boolean {
        if (value.codePointCount(0, value.length) !in 1..64 || value.firstOrNull()?.isLetter() != true) {
            return false
        }
        val last = value.lastOrNull() ?: return false
        if (!last.isLetter() && !isCombiningMark(last)) return false

        var letterCount = 0
        value.forEachIndexed { index, char ->
            when {
                char.isLetter() -> letterCount++
                isCombiningMark(char) -> if (letterCount == 0) return false
                char == '\'' || char == '’' -> {
                    if (index == 0 || index == value.lastIndex ||
                        !value[index - 1].isLetter() || !value[index + 1].isLetter()
                    ) return false
                }
                char == '\u200D' -> {
                    if (index == 0 || index == value.lastIndex ||
                        !isLetterOrMark(value[index - 1]) || !isLetterOrMark(value[index + 1])
                    ) return false
                }
                else -> return false
            }
        }
        return letterCount > 0
    }

    private fun isLetterOrMark(char: Char): Boolean = char.isLetter() || isCombiningMark(char)

    private fun isCombiningMark(char: Char): Boolean = when (char.category) {
        CharCategory.NON_SPACING_MARK,
        CharCategory.COMBINING_SPACING_MARK,
        CharCategory.ENCLOSING_MARK -> true
        else -> false
    }

    private fun ageDays(lastUsedAt: Long, now: Long): Double =
        (now - lastUsedAt).coerceAtLeast(0L) / 86_400_000.0
}
