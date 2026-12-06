package unicode.sinhala.keyboard.clipboard

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class ClipboardHistoryParseResult(
    val items: List<ClipboardItem>,
    val needsSave: Boolean = false,
    val corruptDocument: Boolean = false
)

internal data class ClipboardHistoryAddResult(
    val items: List<ClipboardItem>,
    val addedItem: ClipboardItem?
)

internal fun parseClipboardHistory(json: String, now: Long, expirationHours: Int): ClipboardHistoryParseResult {
    val items = mutableListOf<ClipboardItem>()
    val seenIds = mutableSetOf<String>()
    var needsSave = false
    val expirationMs = expirationHours.coerceIn(0, 720) * 60 * 60 * 1000L

    try {
        val jsonArray = JSONArray(json)
        for (index in 0 until jsonArray.length()) {
            val obj = jsonArray.optJSONObject(index)
            if (obj == null) {
                needsSave = true
                continue
            }

            val text = obj.opt("text") as? String ?: ""
            if (text.isBlank()) {
                needsSave = true
                continue
            }

            var id = obj.opt("id") as? String ?: ""
            if (id.isBlank() || !seenIds.add(id)) {
                do {
                    id = UUID.randomUUID().toString()
                } while (!seenIds.add(id))
                needsSave = true
            }

            val rawTimestamp = obj.opt("timestamp")
            val timestampValue = (rawTimestamp as? Number)?.toLong()
            val timestamp = timestampValue?.takeIf { it > 0L } ?: now.also { needsSave = true }
            if (rawTimestamp !is Number) needsSave = true

            val rawPinned = obj.opt("isPinned")
            val isPinned = rawPinned as? Boolean ?: false
            if (rawPinned !is Boolean) needsSave = true

            val rawUseCount = obj.opt("useCount")
            val useCount = (rawUseCount as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
            if (rawUseCount != null && rawUseCount !is Number) needsSave = true
            val rawLastUsedAt = obj.opt("lastUsedAt")
            val lastUsedAt = (rawLastUsedAt as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
            if (rawLastUsedAt != null && rawLastUsedAt !is Number) needsSave = true

            if (!isPinned && expirationHours > 0 && now - timestamp > expirationMs) {
                needsSave = true
                continue
            }

            items += ClipboardItem(id, text, timestamp, isPinned, useCount, lastUsedAt)
        }
    } catch (_: Exception) {
        return ClipboardHistoryParseResult(emptyList(), corruptDocument = true)
    }

    return ClipboardHistoryParseResult(
        items.sortedWith(compareByDescending<ClipboardItem> { it.isPinned }.thenByDescending { it.timestamp }),
        needsSave
    )
}

internal fun addClipboardItem(
    existingItems: List<ClipboardItem>,
    text: String,
    timestamp: Long,
    maxUnpinnedItems: Int
): ClipboardHistoryAddResult {
    if (text.isBlank()) return ClipboardHistoryAddResult(existingItems, null)

    val items = existingItems.toMutableList()
    val duplicateIndex = items.indexOfFirst { it.text == text }
    val previous = items.getOrNull(duplicateIndex)
    val wasPinned = previous?.isPinned == true
    if (duplicateIndex >= 0) items.removeAt(duplicateIndex)

    val item = ClipboardItem(
        text = text,
        timestamp = timestamp,
        isPinned = wasPinned,
        useCount = previous?.useCount ?: 0,
        lastUsedAt = previous?.lastUsedAt ?: 0L
    )
    if (wasPinned) {
        items.add(0, item)
    } else {
        val firstUnpinned = items.indexOfFirst { !it.isPinned }
        items.add(if (firstUnpinned == -1) items.size else firstUnpinned, item)
    }

    val maxAllowed = maxUnpinnedItems.coerceAtLeast(0)
    var unpinnedCount = items.count { !it.isPinned }
    for (index in items.lastIndex downTo 0) {
        if (unpinnedCount <= maxAllowed) break
        if (!items[index].isPinned) {
            items.removeAt(index)
            unpinnedCount--
        }
    }

    return ClipboardHistoryAddResult(items, item)
}

internal fun markClipboardItemUsed(
    items: List<ClipboardItem>,
    id: String,
    usedAt: Long
): List<ClipboardItem> {
    val index = items.indexOfFirst { it.id == id }
    if (index == -1) return items
    return items.toMutableList().also { updated ->
        val item = updated[index]
        updated[index] = item.copy(
            useCount = item.useCount + 1,
            lastUsedAt = usedAt.coerceAtLeast(0L)
        )
    }
}

internal fun filterClipboardItems(items: List<ClipboardItem>, category: String): List<ClipboardItem> = when (category) {
    "Recent" -> items.sortedByDescending { it.timestamp }.take(10)
    "Recent Used" -> items.filter { it.useCount > 0 }.sortedByDescending { it.lastUsedAt }
    "Frequently Used" -> items.filter { it.useCount > 0 }
        .sortedWith(compareByDescending<ClipboardItem> { it.useCount }.thenByDescending { it.lastUsedAt })
    "Links" -> items.filter { CLIP_LINK_REGEX.containsMatchIn(it.text) }
    "Emails" -> items.filter { CLIP_EMAIL_REGEX.containsMatchIn(it.text) }
    "Phone Numbers" -> items.filter { item ->
        CLIP_PHONE_REGEX.findAll(item.text).any { match -> match.value.count(Char::isDigit) >= 7 }
    }
    "Pinned" -> items.filter { it.isPinned }
    else -> items
}

private val CLIP_LINK_REGEX = Regex(
    "(?i)(?:https?://|www\\.)[^\\s<>]+|(?<![@\\w])(?:[a-z0-9-]+\\.)+[a-z]{2,}(?:/[^\\s<>]*)?"
)
private val CLIP_EMAIL_REGEX = Regex("[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}", RegexOption.IGNORE_CASE)
private val CLIP_PHONE_REGEX = Regex("(?<!\\w)\\+?\\d[\\d\\s().-]{5,}\\d(?!\\w)")

internal fun toggleClipboardItemPin(items: List<ClipboardItem>, id: String): List<ClipboardItem> {
    val index = items.indexOfFirst { it.id == id }
    if (index == -1) return items
    return items.toMutableList().also { it[index] = it[index].copy(isPinned = !it[index].isPinned) }
}

internal fun deleteClipboardItemById(items: List<ClipboardItem>, id: String): List<ClipboardItem> {
    val index = items.indexOfFirst { it.id == id }
    if (index == -1) return items
    return items.toMutableList().also { it.removeAt(index) }
}

internal fun clearUnpinnedClipboardItems(items: List<ClipboardItem>): List<ClipboardItem> =
    items.filter { it.isPinned }

internal fun serializeClipboardHistory(items: List<ClipboardItem>): String {
    val jsonArray = JSONArray()
    for (item in items) {
        jsonArray.put(
            JSONObject()
                .put("id", item.id)
                .put("text", item.text)
                .put("timestamp", item.timestamp)
                .put("isPinned", item.isPinned)
                .put("useCount", item.useCount)
                .put("lastUsedAt", item.lastUsedAt)
        )
    }
    return jsonArray.toString()
}
