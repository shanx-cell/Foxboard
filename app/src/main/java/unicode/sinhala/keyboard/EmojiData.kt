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
    private const val PREF_KEY_FAVORITES = "favorite_emojis"
    private const val PREF_KEY_SKIN_TONE = "emoji_skin_tone"
    private const val PREF_KEY_STYLE = "emoji_style"

    @Volatile
    private var loaded = false
    private var allEntries: List<EmojiEntry> = emptyList()
    private var skinToneVariants: Map<String, Map<String, String>> = emptyMap()

    val categories = mutableListOf(
        "Recent", "Favorites", "Smileys", "People", "Animals", "Food", "Travel",
        "Activities", "Objects", "Symbols", "Flags", "Weather", "Arrows", "Shapes", "Misc"
    )
    val emojis = mutableMapOf<String, List<String>>()

    private val customCategoryTerms = mapOf(
        "Weather" to listOf("sun", "moon", "cloud", "rain", "snow", "lightning", "wind", "umbrella", "rainbow", "tornado", "fog", "hot", "cold"),
        "Arrows" to listOf("arrow", "up", "down", "left", "right", "return", "curve", "counterclockwise", "clockwise"),
        "Shapes" to listOf("circle", "square", "triangle", "diamond", "star", "heart", "plus", "minus", "cross", "cube", "box"),
        "Misc" to listOf("warning", "check", "flag", "sign", "symbol", "radioactive", "biohazard", "recycle", "pin", "dot")
    )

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
        skinToneVariants = buildSkinToneVariants(allEntries)
        categories.filter { it != "Recent" && it != "Favorites" }.forEach { category ->
            emojis[category] = if (category in customCategoryTerms) {
                customCategoryEntries(category).map { it.emoji }
            } else {
                allEntries.filter { it.category == category }.map { it.emoji }
            }
        }
        emojis["Recent"] = recentEmojis(context)
        emojis["Favorites"] = favoriteEmojis(context)
        loaded = true
    }

    fun entriesForCategory(context: Context, category: String): List<EmojiEntry> {
        ensureLoaded(context)
        return when (category) {
            "Recent" -> (recentEmojis(context) + frequentEntries(context).map { it.emoji }).distinct()
                .mapNotNull { value -> allEntries.firstOrNull { it.emoji == value } }
            "Favorites" -> favoriteEmojis(context)
                .mapNotNull { value -> allEntries.firstOrNull { it.emoji == value } }
            category in customCategoryTerms -> customCategoryEntries(category)
            else -> allEntries.filter { it.category == category }
        }
    }

    private fun customCategoryEntries(category: String): List<EmojiEntry> {
        val terms = customCategoryTerms[category].orEmpty()
        return allEntries.filter { entry ->
            val haystack = (entry.name + " " + entry.keywords.joinToString(" ")).lowercase()
            terms.any { haystack.contains(it) }
        }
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

    fun favoriteEmojis(context: Context): List<String> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(PREF_KEY_FAVORITES, "")!!.split("|").filter { it.isNotEmpty() }

    fun isFavorite(context: Context, emoji: String): Boolean = emoji in favoriteEmojis(context)

    /** Toggles a Unicode emoji sequence in the user's local favorites and returns its new state. */
    fun toggleFavorite(context: Context, emoji: String): Boolean {
        ensureLoaded(context)
        val favorites = favoriteEmojis(context).toMutableList()
        val isNowFavorite = if (emoji in favorites) {
            favorites.remove(emoji)
            false
        } else {
            favorites.add(0, emoji)
            true
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(PREF_KEY_FAVORITES, favorites.joinToString("|"))
        }
        emojis["Favorites"] = favorites
        return isNowFavorite
    }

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

    /** Available tone choices for a standalone emoji that has catalogue variants. */
    fun skinToneChoices(emoji: String): List<String> {
        val key = skinToneBaseKey(emoji)
        val variants = skinToneVariants[key] ?: return emptyList()
        return listOf("") + variants.keys.sortedBy { it.codePointAt(0) }
    }

    fun style(context: Context): EmojiStyle = runCatching {
        EmojiStyle.valueOf(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_KEY_STYLE, EmojiStyle.ANDROID.name)!!)
    }.getOrDefault(EmojiStyle.ANDROID)

    fun setStyle(context: Context, style: EmojiStyle) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {putString(PREF_KEY_STYLE, style.name)}
    }

    /** Applies a preferred tone only when the exact standalone sequence has a catalogue variant. */
    fun applySkinTone(emoji: String, tone: String): String {
        if (tone.isEmpty() || tone.codePointAtOrNull(0)?.let(::isSkinToneCodePoint) != true) return emoji
        if (emoji.contains('\u200D')) return emoji
        if (containsSkinTone(emoji)) return emoji
        return skinToneVariants[skinToneBaseKey(emoji)]?.get(tone) ?: emoji
    }

    private fun buildSkinToneVariants(entries: List<EmojiEntry>): Map<String, Map<String, String>> {
        val standaloneBases = entries.asSequence()
            .filter { !it.emoji.contains('\u200D') && !containsSkinTone(it.emoji) }
            .map { canonicalEmoji(it.emoji) }
            .toSet()
        val variants = mutableMapOf<String, MutableMap<String, String>>()
        for (entry in entries) {
            if (entry.emoji.contains('\u200D')) continue
            val tones = mutableListOf<String>()
            val base = StringBuilder()
            var index = 0
            while (index < entry.emoji.length) {
                val codePoint = entry.emoji.codePointAt(index)
                val value = String(Character.toChars(codePoint))
                if (isSkinToneCodePoint(codePoint)) tones += value else base.append(value)
                index += Character.charCount(codePoint)
            }
            if (tones.size != 1) continue
            val key = canonicalEmoji(base.toString())
            if (key in standaloneBases) variants.getOrPut(key) { mutableMapOf() }[tones.single()] = entry.emoji
        }
        return variants.mapValues { (_, value) -> value.toMap() }
    }

    private fun skinToneBaseKey(emoji: String): String {
        val base = StringBuilder()
        var index = 0
        while (index < emoji.length) {
            val codePoint = emoji.codePointAt(index)
            if (!isSkinToneCodePoint(codePoint)) base.appendCodePoint(codePoint)
            index += Character.charCount(codePoint)
        }
        return canonicalEmoji(base.toString())
    }

    private fun canonicalEmoji(value: String): String = value.replace("\uFE0F", "")

    private fun containsSkinTone(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            if (isSkinToneCodePoint(value.codePointAt(index))) return true
            index += Character.charCount(value.codePointAt(index))
        }
        return false
    }

    private fun isSkinToneCodePoint(codePoint: Int): Boolean = codePoint in 0x1F3FB..0x1F3FF

    private fun String.codePointAtOrNull(index: Int): Int? =
        if (index in indices) codePointAt(index) else null

    private fun JSONArray.toStringList(): List<String> = buildList(length()) { for (i in 0 until length()) add(getString(i)) }
}
