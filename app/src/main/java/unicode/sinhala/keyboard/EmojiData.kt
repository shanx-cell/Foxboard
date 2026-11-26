package unicode.sinhala.keyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.content.edit

/** Unicode RGI emoji catalogue loaded from assets/emoji/emoji_data.json. */
data class EmojiEntry(
    val emoji: String,
    val category: String,
    val name: String,
    val keywords: List<String>
)

enum class EmojiStyle(val label: String) {
    ANDROID("Android Emoji"),
    IPHONE("iPhone Emoji"),
    WHATSAPP("WhatsApp Emoji"),
    FACEBOOK("Facebook Emoji")
}

object EmojiData {
    private const val PREFS = "prefs"
    private const val PREF_KEY_RECENT = "recent_emojis"
    private const val PREF_KEY_FREQUENT = "frequent_emojis"
    private const val PREF_KEY_SKIN_TONE = "emoji_skin_tone"
    private const val PREF_KEY_STYLE = "emoji_style"

    @Volatile
    private var loaded = false
    private var allEntries: List<EmojiEntry> = emptyList()

    val categories = mutableListOf("Recent", "Smileys", "People", "Animals", "Food", "Travel", "Activities", "Objects", "Symbols", "Flags")
    val emojis = mutableMapOf<String, List<String>>()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        val json = context.assets.open("emoji/emoji_data.json").bufferedReader().use { it.readText() }
        val root = JSONObject(json)
        val entries = root.getJSONArray("items")
        allEntries = buildList(entries.length()) {
            for (i in 0 until entries.length()) {
                val item = entries.getJSONObject(i)
                val keywords = item.optJSONArray("keywords")?.toStringList() ?: emptyList()
                add(
                    EmojiEntry(
                        emoji = item.getString("emoji"),
                        category = item.getString("category"),
                        name = item.optString("name", "emoji"),
                        keywords = keywords
                    )
                )
            }
        }
        categories.filter { it != "Recent" }.forEach { category ->
            emojis[category] = allEntries.filter { it.category == category }.map { it.emoji }
        }
        emojis["Recent"] = recentEmojis(context)
        loaded = true
    }

    fun entriesForCategory(context: Context, category: String): List<EmojiEntry> {
        ensureLoaded(context)
        return if (category == "Recent") {
            (recentEmojis(context) + frequentEntries(context).map { it.emoji }).distinct()
                .mapNotNull { value -> allEntries.firstOrNull { it.emoji == value } }
        } else allEntries.filter { it.category == category }
    }

    fun search(context: Context, query: String): List<EmojiEntry> {
        ensureLoaded(context)
        val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (terms.isEmpty()) return emptyList()
        return allEntries.filter { entry ->
            val haystack = (entry.name + " " + entry.keywords.joinToString(" ")).lowercase()
            terms.all { haystack.contains(it) }
        }
    }

    fun loadRecentEmojis(context: Context) {
        ensureLoaded(context)
        emojis["Recent"] = recentEmojis(context)
    }

    fun recentEmojis(context: Context): List<String> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(PREF_KEY_RECENT, "")!!.split("|").filter { it.isNotEmpty() }

    fun frequentEmojis(context: Context): List<String> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(PREF_KEY_FREQUENT, "")!!.split("|").filter { it.isNotEmpty() }

    fun addRecentEmoji(context: Context, emoji: String) {
        ensureLoaded(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val recent = recentEmojis(context).toMutableList().apply {
            remove(emoji)
            add(0, emoji)
            while (size > 50) removeAt(lastIndex)
        }
        val oldCount = prefs.getInt("emoji_count_$emoji", 0) + 1
        prefs.edit {
                putString(PREF_KEY_RECENT, recent.joinToString("|"))
                .putInt("emoji_count_$emoji", oldCount)
            }
        emojis["Recent"] = recent
    }

    fun frequentEntries(context: Context): List<EmojiEntry> {
        ensureLoaded(context)
        return allEntries.sortedByDescending { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("emoji_count_${it.emoji}", 0) }
            .filter { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("emoji_count_${it.emoji}", 0) > 0 }
            .take(50)
    }

    fun clearRecent(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {remove(PREF_KEY_RECENT)}
        emojis["Recent"] = emptyList()
    }

    fun skinTone(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_KEY_SKIN_TONE, "") ?: ""

    fun setSkinTone(context: Context, tone: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {putString(PREF_KEY_SKIN_TONE, tone)}
    }

    fun style(context: Context): EmojiStyle = runCatching {
        EmojiStyle.valueOf(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_KEY_STYLE, EmojiStyle.ANDROID.name)!!)
    }.getOrDefault(EmojiStyle.ANDROID)

    fun setStyle(context: Context, style: EmojiStyle) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {putString(PREF_KEY_STYLE, style.name)}
    }

    /** Applies a preferred skin tone only to sequences that contain a supported human emoji. */
    fun applySkinTone(emoji: String, tone: String): String {
        var index = 0
        var containsSkinTone = false
        while (index < emoji.length) {
            val codePoint = emoji.codePointAt(index)
            if (codePoint in 0x1F3FB..0x1F3FF) {
                containsSkinTone = true
                break
            }
            index += Character.charCount(codePoint)
        }
        if (tone.isEmpty() || containsSkinTone) return emoji
        val supportedBases = setOf("👍", "👎", "👏", "🙏", "👋", "👌", "✌️", "🤝", "💪", "👩", "👨", "🧑", "👶", "🙋", "🤷", "🙌")
        return if (supportedBases.any { emoji.startsWith(it) }) emoji + tone else emoji
    }

    private fun JSONArray.toStringList(): List<String> = buildList(length()) { for (i in 0 until length()) add(getString(i)) }
}
