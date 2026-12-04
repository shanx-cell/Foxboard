package unicode.sinhala.keyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.content.edit

/** Emoji picker record carrying a glyph, category, display name, and search keywords. */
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
    private var referenceEmojiEntries: Map<String, List<EmojiEntry>> = emptyMap()

    val categories = mutableListOf(
        "Recent", "Favorites", "Smileys", "People", "Animals", "Food", "Travel",
        "Activities", "Objects", "Symbols", "Flags", "Weather", "Arrows", "Shapes", "Misc"
    )
    val emojis = mutableMapOf<String, List<String>>()

    /** Category names in Foxboard mapped to the corresponding reference APK CLDR groups. */
    private val referenceEmojiGroups = linkedMapOf(
        "Smileys" to "Smileys & Emotion",
        "People" to "People & Body",
        "Animals" to "Animals & Nature",
        "Food" to "Food & Drink",
        "Travel" to "Travel & Places",
        "Activities" to "Activities",
        "Objects" to "Objects",
        "Symbols" to "Symbols",
        "Flags" to "Flags"
    )

    /**
     * The four trailing categories mirror the reference APK's SPECIAL 1–4 lists.
     * Keep these code points in source order (including the APK's repeated glyphs).
     */
    private val referenceSpecialCodePoints: Map<String, List<Int>> = linkedMapOf(
        // APK SPECIAL 1 (sun tab): Unicode symbols U+2600..U+27BF, with U+2710 omitted.
        "Weather" to buildList {
            addAll(9728..9999)
            addAll(10001..10175)
        },
        // APK SPECIAL 2 (arrow tab).
        "Arrows" to buildList {
            addAll(8592..8700)
            addAll(listOf(87001, 87002, 87003))
            addAll(10224..10238)
            addAll(10496..10627)
        },
        // APK SPECIAL 3 (box tab): geometric shapes first, then box-drawing glyphs.
        "Shapes" to buildList {
            addAll(9632..9727)
            addAll(9472..9631)
        },
        // APK SPECIAL 4 (stylish tab). Duplicates and the irregular order are intentional.
        "Misc" to buildList {
            addAll(
                listOf(
                    43457, 43458, 1217, 3898, 3899, 9772, 3858, 4048, 6106, 3846,
                    20065, 9117, 9117, 9120, 9120, 10999, 11000, 3572, 9876, 9874,
                    9955, 65391, 64354, 12484, 12483, 22247, 12665, 8400, 8401,
                    8403, 8404, 8405, 8406, 8407, 8408, 8409, 8410, 8411, 8412,
                    8413, 8414, 8415, 8416, 8417, 8418, 8419, 8420, 8421, 8422,
                    8423, 8424, 8425, 8426, 8427, 8428, 8429, 8430, 8431, 8432,
                    220, 5127, 5142, 5141, 5173, 5221, 5318, 5270, 5190, 5192,
                    5147, 5325, 5326, 5327, 5344, 5348, 5349, 5352, 5353, 8129,
                    8173, 8174, 9057, 9058, 9059, 9060, 9061, 9064, 9065, 9286,
                    12338, 12340, 12320, 13018, 13025, 13022, 13019, 1111
                )
            )
            addAll(688..847)
            addAll(848..855)
            addAll(848..871)
            addAll(872..879)
            addAll(872..879)
            addAll(1425..1427)
            addAll(1428..1479)
            addAll(1488..1514)
            addAll(1520..1524)
        }
    )

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        val json = context.assets.open("emoji/emoji_data.json").bufferedReader().use { it.readText() }
        val root = JSONObject(json)
        val entries = root.getJSONArray("items")
        val catalogueEntries = buildList(entries.length()) {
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
        val catalogueByEmoji = catalogueEntries.associateBy { it.emoji }
        referenceEmojiEntries = loadReferenceEmojiEntries(context, catalogueByEmoji)
        val referenceSpecialEntries = referenceSpecialCodePoints.flatMap { (category, codePoints) ->
            codePoints.map { codePoint ->
                val glyph = String(Character.toChars(codePoint))
                EmojiEntry(
                    emoji = glyph,
                    category = category,
                    name = "U+${codePoint.toString(16).uppercase()}",
                    keywords = listOf(glyph, category.lowercase())
                )
            }
        }
        allEntries = (
            catalogueEntries + referenceEmojiEntries.values.flatten() + referenceSpecialEntries
        ).distinctBy { it.emoji }
        skinToneVariants = buildSkinToneVariants(allEntries)
        categories.filter { it != "Recent" && it != "Favorites" }.forEach { category ->
            emojis[category] = if (category in referenceSpecialCodePoints) {
                customCategoryEntries(category).map { it.emoji }
            } else if (category in referenceEmojiGroups) {
                referenceEmojiEntries[category].orEmpty().map { it.emoji }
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
            in referenceSpecialCodePoints -> customCategoryEntries(category)
            in referenceEmojiGroups -> referenceEmojiEntries[category].orEmpty()
            else -> allEntries.filter { it.category == category }
        }
    }

    /** Reads the APK's CLDR-ordered, fully-qualified emoji entries and mirrors its filters. */
    private fun loadReferenceEmojiEntries(
        context: Context,
        catalogueByEmoji: Map<String, EmojiEntry>
    ): Map<String, List<EmojiEntry>> {
        val categoryByGroup = referenceEmojiGroups.entries.associate { (category, group) -> group to category }
        val groupedEntries = referenceEmojiGroups.keys.associateWith { mutableListOf<EmojiEntry>() }.toMutableMap()
        var currentGroup: String? = null

        context.assets.open("emoji/emoji-test.txt").bufferedReader().useLines { lines ->
            lines.forEach { line ->
                if (line.startsWith("# group:")) {
                    currentGroup = line.substringAfter("# group:").trim()
                    return@forEach
                }
                val group = currentGroup ?: return@forEach
                val category = categoryByGroup[group] ?: return@forEach
                if (line.isBlank() || line.startsWith("#")) return@forEach
                val semicolon = line.indexOf(';')
                if (semicolon < 0) return@forEach
                val status = line.substring(semicolon + 1).substringBefore('#').trim()
                if (status != "fully-qualified" || "skin tone" in line) return@forEach

                val codePoints = line.substring(0, semicolon).trim().split(Regex("\\s+"))
                val emoji = codePoints.joinToString("") { value ->
                    String(Character.toChars(value.toInt(16)))
                }
                val fallbackName = codePoints.joinToString("+") { value ->
                    "U+${value.toInt(16).toString(16).uppercase()}"
                }
                val entry = catalogueByEmoji[emoji]?.copy(category = category) ?: EmojiEntry(
                    emoji = emoji,
                    category = category,
                    name = fallbackName,
                    keywords = listOf(emoji, category.lowercase())
                )
                groupedEntries.getValue(category).add(entry)
            }
        }
        return groupedEntries.mapValues { (_, entries) -> entries.toList() }
    }

    private fun customCategoryEntries(category: String): List<EmojiEntry> =
        referenceSpecialCodePoints[category].orEmpty().map { codePoint ->
            val glyph = String(Character.toChars(codePoint))
            EmojiEntry(
                emoji = glyph,
                category = category,
                name = "U+${codePoint.toString(16).uppercase()}",
                keywords = listOf(glyph, category.lowercase())
            )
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
