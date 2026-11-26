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

            if (!isPinned && expirationHours > 0 && now - timestamp > expirationMs) {
                needsSave = true
                continue
            }

            items += ClipboardItem(id, text, timestamp, isPinned)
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
    val wasPinned = duplicateIndex >= 0 && items[duplicateIndex].isPinned
    if (duplicateIndex >= 0) items.removeAt(duplicateIndex)

    val item = ClipboardItem(text = text, timestamp = timestamp, isPinned = wasPinned)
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
        )
    }
    return jsonArray.toString()
}
