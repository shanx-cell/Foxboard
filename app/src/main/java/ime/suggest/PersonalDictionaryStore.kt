package ime.suggest

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Local-only personal vocabulary and a bounded, privacy-safe prediction model. */
class PersonalDictionaryStore(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var lastCompletionSignature: String? = null
    private var lastCompletionElapsedMillis = 0L

    @Synchronized
    fun getWords(): Set<String> = synchronized(prefs) {
        prefs.getStringSet(KEY_WORDS, emptySet()).orEmpty().toSet()
    }

    @Synchronized
    fun addWord(word: String): Boolean = synchronized(prefs) {
        val normalized = normalize(word)
        if (!isValidWord(normalized)) return@synchronized false
        val words = getWords().toMutableSet()
        words.add(normalized)
        prefs.edit { putStringSet(KEY_WORDS, words) }
        true
    }

    @Synchronized
    fun replaceWord(oldWord: String, newWord: String): Boolean = synchronized(prefs) {
        val oldNormalized = normalize(oldWord)
        val newNormalized = normalize(newWord)
        if (!isValidWord(newNormalized)) return@synchronized false
        val words = getWords().toMutableSet()
        words.remove(oldNormalized)
        words.add(newNormalized)
        prefs.edit { putStringSet(KEY_WORDS, words) }
        true
    }

    @Synchronized
    fun removeWord(word: String): Boolean = synchronized(prefs) {
        val words = getWords().toMutableSet()
        val removed = words.remove(normalize(word))
        if (removed) prefs.edit { putStringSet(KEY_WORDS, words) }
        removed
    }

    /** Increment local word and context counts; no typed text leaves app-private storage. */
    @Synchronized
    fun recordCompletedWord(word: String, previousWords: List<String>) {
        val normalizedWord = normalize(word)
        if (!LearningPolicy.isValidCompletedWord(normalizedWord)) return
        val context = previousWords.map(::normalize)
            .filter(LearningPolicy::isValidContextWord)
            .takeLast(2)
        val signature = context.joinToString(CONTEXT_SEPARATOR) + ENTRY_SEPARATOR + normalizedWord

        synchronized(prefs) {
            val elapsed = System.nanoTime() / 1_000_000L
            if (signature == lastCompletionSignature &&
                elapsed - lastCompletionElapsedMillis in 0L..DUPLICATE_COMPLETION_WINDOW_MS
            ) return

            val now = System.currentTimeMillis()
            val counts = readCounts(KEY_WORD_COUNTS).toMutableMap()
            counts[normalizedWord] = ((counts[normalizedWord] ?: 0) + 1).coerceAtMost(MAX_COUNT_PER_ITEM)
            val lastUsed = readLongCounts(KEY_WORD_LAST_USED).toMutableMap()
            lastUsed[normalizedWord] = now
            trimToCapacity(counts, lastUsed, MAX_LEARNED_WORDS, now)

            val transitions = readCounts(KEY_TRANSITIONS).toMutableMap()
            val transitionLastUsed = readLongCounts(KEY_TRANSITION_LAST_USED).toMutableMap()
            if (context.isNotEmpty()) {
                val key = incrementTransition(transitions, context.takeLast(1), normalizedWord)
                transitionLastUsed[key] = now
                if (context.size >= 2) {
                    val trigramKey = incrementTransition(transitions, context, normalizedWord)
                    transitionLastUsed[trigramKey] = now
                }
            }
            trimToCapacity(transitions, transitionLastUsed, MAX_TRANSITIONS, now)

            prefs.edit {
                putString(KEY_WORD_COUNTS, encodeJsonObject(counts))
                putString(KEY_WORD_LAST_USED, encodeJsonObject(lastUsed))
                putString(KEY_TRANSITIONS, encodeJsonObject(transitions))
                putString(KEY_TRANSITION_LAST_USED, encodeJsonObject(transitionLastUsed))
                putLong(KEY_LEARNING_VERSION, prefs.getLong(KEY_LEARNING_VERSION, 0L) + 1L)
            }
            lastCompletionSignature = signature
            lastCompletionElapsedMillis = elapsed
        }
    }

    @Synchronized
    fun getLearningSnapshot(): LearningSnapshot = synchronized(prefs) {
        LearningSnapshot(
            version = prefs.getLong(KEY_LEARNING_VERSION, 0L),
            wordCounts = readCounts(KEY_WORD_COUNTS),
            transitionCounts = readCounts(KEY_TRANSITIONS),
            lastUsedEpochMillis = readLongCounts(KEY_WORD_LAST_USED),
            transitionLastUsedEpochMillis = readLongCounts(KEY_TRANSITION_LAST_USED)
        )
    }

    @Synchronized
    fun getLearnedWords(): List<LearnedWord> {
        val snapshot = getLearningSnapshot()
        return snapshot.wordCounts.map { (word, count) ->
            LearnedWord(word, count, snapshot.lastUsedEpochMillis[word] ?: 0L)
        }.sortedWith(compareByDescending<LearnedWord> { it.count }.thenByDescending { it.lastUsedEpochMillis })
    }

    fun learningVersion(): Long = synchronized(prefs) {
        prefs.getLong(KEY_LEARNING_VERSION, 0L)
    }

    /** Clears learned frequencies and phrases, leaving manually added words untouched. */
    @Synchronized
    fun clearLearnedData() {
        synchronized(prefs) {
            prefs.edit {
                remove(KEY_WORD_COUNTS)
                remove(KEY_WORD_LAST_USED)
                remove(KEY_TRANSITIONS)
                remove(KEY_TRANSITION_LAST_USED)
                putLong(KEY_LEARNING_VERSION, prefs.getLong(KEY_LEARNING_VERSION, 0L) + 1L)
            }
            lastCompletionSignature = null
            lastCompletionElapsedMillis = 0L
        }
    }

    /** Removes a single inferred word and all learned transitions that mention it. */
    @Synchronized
    fun removeLearnedWord(word: String): Boolean = synchronized(prefs) {
        val normalized = normalize(word)
        val counts = readCounts(KEY_WORD_COUNTS).toMutableMap()
        val lastUsed = readLongCounts(KEY_WORD_LAST_USED).toMutableMap()
        val transitions = readCounts(KEY_TRANSITIONS).toMutableMap()
        val transitionLastUsed = readLongCounts(KEY_TRANSITION_LAST_USED).toMutableMap()
        val removed = counts.remove(normalized) != null
        val removedLastUsed = lastUsed.remove(normalized) != null
        val retainedTransitions = transitions.filterKeys { key ->
            val separator = key.lastIndexOf(ENTRY_SEPARATOR)
            if (separator < 0) true else {
                val target = key.substring(separator + 1)
                val contextWords = key.substring(0, separator).split(CONTEXT_SEPARATOR)
                target != normalized && normalized !in contextWords
            }
        }
        val retainedTransitionTimes = transitionLastUsed.filterKeys { it in retainedTransitions }
        if (!removed && !removedLastUsed && retainedTransitions.size == transitions.size) return@synchronized false
        prefs.edit {
            putString(KEY_WORD_COUNTS, encodeJsonObject(counts))
            putString(KEY_WORD_LAST_USED, encodeJsonObject(lastUsed))
            putString(KEY_TRANSITIONS, encodeJsonObject(retainedTransitions))
            putString(KEY_TRANSITION_LAST_USED, encodeJsonObject(retainedTransitionTimes))
            putLong(KEY_LEARNING_VERSION, prefs.getLong(KEY_LEARNING_VERSION, 0L) + 1L)
        }
        true
    }

    private fun incrementTransition(counts: MutableMap<String, Int>, context: List<String>, word: String): String {
        val key = context.joinToString(CONTEXT_SEPARATOR) + ENTRY_SEPARATOR + word
        counts[key] = ((counts[key] ?: 0) + 1).coerceAtMost(MAX_COUNT_PER_ITEM)
        return key
    }

    private fun trimToCapacity(
        counts: MutableMap<String, Int>,
        lastUsed: MutableMap<String, Long>,
        maxSize: Int,
        now: Long
    ) {
        LearningPolicy.keysToEvict(counts, lastUsed, maxSize, now).forEach { key ->
            counts.remove(key)
            lastUsed.remove(key)
        }
        lastUsed.keys.retainAll(counts.keys)
    }

    private fun readCounts(key: String): Map<String, Int> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return try {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val item = keys.next()
                    val count = json.optInt(item, 0)
                    if (count > 0) put(item, count)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun readLongCounts(key: String): Map<String, Long> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return try {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val item = keys.next()
                    val timestamp = json.optLong(item, 0L)
                    if (timestamp > 0L) put(item, timestamp)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun encodeJsonObject(values: Map<String, *>): String {
        val jsonValues = HashMap<Any?, Any?>(values.size)
        values.forEach { (key, value) -> jsonValues[key] = value }
        return JSONObject(jsonValues).toString()
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.trim().removePrefix("\uFEFF"), Normalizer.Form.NFC)
            .let { text -> if (text.all { it.code < 128 }) text.lowercase(Locale.ROOT) else text }

    private fun isValidWord(value: String): Boolean =
        value.length in 1..64 && value.none { it.isWhitespace() || it.isISOControl() }

    data class LearningSnapshot(
        val version: Long,
        val wordCounts: Map<String, Int>,
        val transitionCounts: Map<String, Int>,
        val lastUsedEpochMillis: Map<String, Long>,
        val transitionLastUsedEpochMillis: Map<String, Long> = emptyMap()
    )

    data class LearnedWord(val word: String, val count: Int, val lastUsedEpochMillis: Long)

    companion object {
        private const val PREFS_NAME = "personal_dictionary"
        private const val KEY_WORDS = "words"
        private const val KEY_WORD_COUNTS = "learned_word_counts_v1"
        private const val KEY_WORD_LAST_USED = "learned_word_last_used_v1"
        private const val KEY_TRANSITIONS = "learned_transitions_v1"
        private const val KEY_TRANSITION_LAST_USED = "learned_transition_last_used_v1"
        private const val KEY_LEARNING_VERSION = "learning_version"
        private const val MAX_LEARNED_WORDS = 4_000
        private const val MAX_TRANSITIONS = 6_000
        private const val MAX_COUNT_PER_ITEM = 10_000
        private const val DUPLICATE_COMPLETION_WINDOW_MS = 400L
        private const val CONTEXT_SEPARATOR = "\u0001"
        private const val ENTRY_SEPARATOR = "\u0002"
    }
}
