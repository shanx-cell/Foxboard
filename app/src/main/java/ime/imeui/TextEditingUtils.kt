package ime.imeui

import android.os.Build
import android.view.inputmethod.InputConnection
import java.util.Locale

/** Text editing helpers that operate on UTF-16 ranges without splitting graphemes. */
object TextEditingUtils {

    fun previousGraphemeBoundary(text: String, end: Int = text.length): Int {
        val safeEnd = end.coerceIn(0, text.length)
        if (safeEnd == 0) return 0

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val iterator = android.icu.text.BreakIterator.getCharacterInstance(Locale.getDefault())
            iterator.setText(text)
            return iterator.preceding(safeEnd).takeIf { it >= 0 } ?: 0
        }

        var boundary = safeEnd
        do {
            boundary = text.offsetByCodePoints(boundary, -1)
            if (boundary == 0) return 0
            val codePoint = text.codePointAt(boundary)
            val type = Character.getType(codePoint)
            val isCombining = type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                codePoint == 0xFE0F ||
                codePoint in 0x1F3FB..0x1F3FF
            if (!isCombining) {
                val previous = text.codePointBefore(boundary)
                if (previous != 0x200D) return boundary
                boundary = text.offsetByCodePoints(boundary, -1)
            }
        } while (boundary > 0)
        return 0
    }

    fun nextGraphemeBoundary(text: String, start: Int = 0): Int {
        val safeStart = start.coerceIn(0, text.length)
        if (safeStart == text.length) return text.length

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val iterator = android.icu.text.BreakIterator.getCharacterInstance(Locale.getDefault())
            iterator.setText(text)
            return iterator.following(safeStart).takeIf { it >= 0 } ?: text.length
        }

        var boundary = text.offsetByCodePoints(safeStart, 1)
        while (boundary < text.length) {
            val codePoint = text.codePointAt(boundary)
            val type = Character.getType(codePoint)
            val isCombining = type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                codePoint == 0xFE0F ||
                codePoint in 0x1F3FB..0x1F3FF
            if (isCombining) {
                boundary = text.offsetByCodePoints(boundary, 1)
                continue
            }
            val previous = text.codePointBefore(boundary)
            if (previous == 0x200D) {
                boundary = text.offsetByCodePoints(boundary, 1)
                continue
            }
            break
        }
        return boundary.coerceAtMost(text.length)
    }

    fun previousWordBoundary(text: String): Int {
        var index = text.length
        while (index > 0) {
            val previous = previousGraphemeBoundary(text, index)
            val codePoint = text.codePointAt(previous)
            if (!Character.isWhitespace(codePoint)) {
                index = previous
                break
            }
            index = previous
        }

        while (index > 0) {
            val previous = previousGraphemeBoundary(text, index)
            val codePoint = text.codePointAt(previous)
            if (!isWordCodePoint(codePoint)) break
            index = previous
        }
        return index
    }

    fun isWordCodePoint(codePoint: Int): Boolean =
        Character.isLetterOrDigit(codePoint) ||
            Character.getType(codePoint) == Character.CONNECTOR_PUNCTUATION.toInt()

    fun deletePreviousGrapheme(inputConnection: InputConnection): Boolean {
        val before = inputConnection.getTextBeforeCursor(2048, 0)?.toString().orEmpty()
        if (before.isEmpty()) return false
        val start = previousGraphemeBoundary(before)
        return inputConnection.deleteSurroundingText(before.length - start, 0)
    }

    fun deletePreviousWord(inputConnection: InputConnection): Boolean {
        val before = inputConnection.getTextBeforeCursor(2048, 0)?.toString().orEmpty()
        if (before.isEmpty()) return false
        val start = previousWordBoundary(before)
        return inputConnection.deleteSurroundingText(before.length - start, 0)
    }

    private fun String.offsetByCodePoints(index: Int, count: Int): Int =
        Character.offsetByCodePoints(this, index, count)
}
