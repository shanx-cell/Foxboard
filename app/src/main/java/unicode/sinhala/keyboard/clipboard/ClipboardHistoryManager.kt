package unicode.sinhala.keyboard.clipboard

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.util.UUID
import androidx.core.content.edit

data class ClipboardItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val useCount: Int = 0,
    val lastUsedAt: Long = 0L
)

object ClipboardHistoryManager {

    private const val PREF_NAME = "fox_clipboard_prefs"
    private const val KEY_ITEMS = "clipboard_items_json"
    private const val KEY_RECYCLE_BIN = "clipboard_recycle_bin_json"
    private const val KEY_ENABLED = "clipboard_history_enabled"
    private const val KEY_EXPIRATION_HOURS = "clipboard_expiration_hours"
    private const val MAX_UNPINNED_ITEMS = 30
    // Clipboard entries remain until the user explicitly deletes or clears them.
    private const val DEFAULT_EXPIRATION_HOURS = 0
    private const val TAG = "ClipboardHistory"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    fun isEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_ENABLED, true)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit { putBoolean(KEY_ENABLED, enabled) }
        if (!enabled) {
            // Keep pinned clips while removing unpinned content for privacy.
            clearUnpinned(context)
        }
    }

    fun getExpirationHours(context: Context): Int =
        getPrefs(context).getInt(KEY_EXPIRATION_HOURS, DEFAULT_EXPIRATION_HOURS).coerceIn(0, 720)

    fun setExpirationHours(context: Context, hours: Int) {
        getPrefs(context).edit { putInt(KEY_EXPIRATION_HOURS, hours.coerceIn(0, 720)) }
        getItems(context) // prune expired unpinned items immediately
    }

    @Synchronized
    fun getItems(context: Context): List<ClipboardItem> {
        val json = getPrefs(context).getString(KEY_ITEMS, null) ?: return emptyList()
        val parsed = parseClipboardHistory(json, System.currentTimeMillis(), getExpirationHours(context))
        if (parsed.corruptDocument) {
            Log.e(TAG, "Failed to read clipboard history; clearing corrupt data")
            getPrefs(context).edit { remove(KEY_ITEMS) }
            return emptyList()
        }
        if (parsed.needsSave) {
            saveItemsInternal(context, parsed.items)
        }
        return parsed.items
    }

    @Synchronized
    fun addClip(context: Context, text: String): ClipboardItem? {
        if (!isEnabled(context)) return null

        // Preserve the exact copied value, including leading/trailing whitespace and newlines.
        val result = addClipboardItem(
            existingItems = getItems(context),
            text = text,
            timestamp = System.currentTimeMillis(),
            maxUnpinnedItems = MAX_UNPINNED_ITEMS
        )
        val newItem = result.addedItem ?: return null
        saveItemsInternal(context, result.items)
        return newItem
    }

    @Synchronized
    fun markUsed(context: Context, id: String) {
        val currentItems = getItems(context)
        val updatedItems = markClipboardItemUsed(currentItems, id, System.currentTimeMillis())
        if (updatedItems !== currentItems) saveItemsInternal(context, updatedItems)
    }

    @Synchronized
    fun togglePin(context: Context, id: String) {
        val currentItems = getItems(context)
        val updatedItems = toggleClipboardItemPin(currentItems, id)
        if (updatedItems !== currentItems) {
            saveItemsInternal(context, updatedItems)
        }
    }

    @Synchronized
    fun deleteItem(context: Context, id: String) {
        val currentItems = getItems(context)
        val deleted = currentItems.firstOrNull { it.id == id } ?: return
        saveItemsInternal(context, deleteClipboardItemById(currentItems, id))
        val recycleBin = getRecycleBin(context).filterNot { it.text == deleted.text } + deleted.copy(isPinned = false)
        saveRecycleBinInternal(context, recycleBin)
    }

    @Synchronized
    fun clearUnpinned(context: Context) {
        saveItemsInternal(context, clearUnpinnedClipboardItems(getItems(context)))
    }

    @Synchronized
    fun clearAll(context: Context) {
        val currentItems = getItems(context)
        if (currentItems.isEmpty()) return
        saveItemsInternal(context, emptyList())
        val recycleBin = getRecycleBin(context) + currentItems.map { it.copy(isPinned = false) }
        saveRecycleBinInternal(context, recycleBin.distinctBy { it.text })
    }

    /** Deleted clips remain recoverable until the user empties the recycle bin. */
    @Synchronized
    fun getRecycleBin(context: Context): List<ClipboardItem> {
        val json = getPrefs(context).getString(KEY_RECYCLE_BIN, null) ?: return emptyList()
        val parsed = parseClipboardHistory(json, System.currentTimeMillis(), 0)
        if (parsed.corruptDocument) {
            getPrefs(context).edit { remove(KEY_RECYCLE_BIN) }
            return emptyList()
        }
        if (parsed.needsSave) saveRecycleBinInternal(context, parsed.items)
        return parsed.items
    }

    @Synchronized
    fun restoreFromRecycleBin(context: Context, id: String): Boolean {
        val bin = getRecycleBin(context)
        val item = bin.firstOrNull { it.id == id } ?: return false
        val restored = addClipboardItem(getItems(context), item.text, System.currentTimeMillis(), MAX_UNPINNED_ITEMS)
        saveItemsInternal(context, restored.items)
        saveRecycleBinInternal(context, deleteClipboardItemById(bin, id))
        return true
    }

    @Synchronized
    fun clearRecycleBin(context: Context) {
        saveRecycleBinInternal(context, emptyList())
    }

    fun getLatestClipIfRecent(context: Context, maxAgeMs: Long = 60_000L): ClipboardItem? {
        val latest = getItems(context).maxByOrNull { it.timestamp } ?: return null
        val now = System.currentTimeMillis()
        if (now - latest.timestamp <= maxAgeMs) {
            return latest
        }
        return null
    }

    private fun saveItemsInternal(context: Context, items: List<ClipboardItem>) {
        getPrefs(context).edit { putString(KEY_ITEMS, serializeClipboardHistory(items)) }
    }

    private fun saveRecycleBinInternal(context: Context, items: List<ClipboardItem>) {
        getPrefs(context).edit { putString(KEY_RECYCLE_BIN, serializeClipboardHistory(items)) }
    }
}
