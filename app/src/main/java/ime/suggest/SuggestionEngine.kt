package ime.suggest

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import kotlin.math.ln

internal fun orderFrequencyEntries(
    entries: MutableList<Pair<String, Double>>,
    english: Boolean
): List<Pair<String, Double>> {
    entries.sortWith(
        if (english) compareBy { it.second }
        else compareByDescending { it.second }
    )
    return entries
}

/**
 * Offline bilingual prediction engine. It combines the full existing dictionaries with
 * corpus-frequency indexes and a bounded, on-device user language model.
 */
class SuggestionEngine(private val context: Context) {
    private val initialized = AtomicBoolean(false)
    private val initializeMutex = Mutex()
    private val englishTrie = Trie()
    private val sinhalaTrie = Trie()
    private val emojiSuggestions = LinkedHashMap<String, List<String>>()
    @Volatile private var personalTrie = Trie()
    private val englishFrequency = RankedVocabulary()
    private val sinhalaFrequency = RankedVocabulary()
    private val personalDictionary = PersonalDictionaryStore(context.applicationContext)
    private val emojiLearning = context.applicationContext.getSharedPreferences("emoji_suggestion_learning", Context.MODE_PRIVATE)

    @Volatile private var learningIndex = LearningIndexSnapshot(
        version = Long.MIN_VALUE,
        wordCounts = emptyMap(),
        transitionCounts = emptyMap(),
        lastUsedEpochMillis = emptyMap(),
        transitionLastUsedEpochMillis = emptyMap(),
        trie = Trie()
    )

    private data class LearningIndexSnapshot(
        val version: Long,
        val wordCounts: Map<String, Int>,
        val transitionCounts: Map<String, Int>,
        val lastUsedEpochMillis: Map<String, Long>,
        val transitionLastUsedEpochMillis: Map<String, Long>,
        val trie: Trie
    )

    companion object {
        private const val TAG = "SuggestionEngine"
        private const val ENGLISH_FILE = "english.json"
        private const val SINHALA_FILE = "sinhala.json"
        private const val ENGLISH_FREQUENCY_FILE = "english_frequency.tsv.gz"
        private const val SINHALA_FREQUENCY_FILE = "sinhala_frequency.tsv.gz"
        // Emoji suggestion keywords are intentionally English-only. The Sinhala asset is
        // retained for other uses, but is not loaded into the emoji predictor.
        private val EMOJI_SUGGESTIONS_FILES = listOf("emojisuggest/en-LK.txt")
        private const val PREFIX_CANDIDATE_LIMIT = 128
        private const val FUZZY_PENALTY = 3.5
    }

    suspend fun initializeIfNeeded() {
        if (initialized.get()) return
        initializeMutex.withLock {
            if (initialized.get()) return
            withContext(Dispatchers.IO) {
                val englishLoaded = loadDictionary(ENGLISH_FILE, englishTrie)
                val sinhalaLoaded = loadDictionary(SINHALA_FILE, sinhalaTrie)
                val englishRanked = loadFrequencyIndex(ENGLISH_FREQUENCY_FILE, englishFrequency, english = true)
                val sinhalaRanked = loadFrequencyIndex(SINHALA_FREQUENCY_FILE, sinhalaFrequency, english = false)
                loadEmojiSuggestions()
                replacePersonalWords(personalDictionary.getWords())
                refreshLearningData(force = true)
                initialized.set(true)
                Log.i(TAG, "Offline engine ready: $englishLoaded English + $englishRanked ranked, $sinhalaLoaded Sinhala + $sinhalaRanked ranked words")
            }
        }
    }

    private fun loadDictionary(file: String, trie: Trie): Int {
        var loaded = 0
        try {
            context.assets.open(file).bufferedReader(Charsets.UTF_8).use { reader ->
                val json = org.json.JSONArray(reader.readText())
                for (i in 0 until json.length()) {
                    val word = normalizeWord(json.optString(i))
                    if (word.isNotEmpty() && word.any(Char::isLetter)) {
                        trie.insert(word)
                        loaded++
                    }
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to load $file", error)
        }
        return loaded
    }

    private fun loadEmojiSuggestions(): Int {
        var loaded = 0
        emojiSuggestions.clear()
        EMOJI_SUGGESTIONS_FILES.forEach { file ->
            try {
                context.assets.open(file).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach lineLoop@{ line ->
                        val separator = line.indexOf(' ')
                        if (separator <= 0) return@lineLoop
                        val emoji = line.substring(0, separator).trim()
                        val keywords = line.substring(separator + 1)
                            .split(',')
                            .map(::normalizeWord)
                            .filter(String::isNotEmpty)
                        if (emoji.isNotEmpty() && keywords.isNotEmpty()) {
                            emojiSuggestions[emoji] = (emojiSuggestions[emoji].orEmpty() + keywords).distinct()
                            loaded++
                        }
                    }
                }
            } catch (error: Exception) {
                Log.w(TAG, "Unable to load $file", error)
            }
        }
        return loaded
    }

    private fun loadFrequencyIndex(file: String, index: RankedVocabulary, english: Boolean): Int {
        val priorities = ArrayList<Pair<String, Double>>()
        try {
            GZIPInputStream(context.assets.open(file)).bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    val split = line.lastIndexOf('\t')
                    if (split <= 0) return@forEach
                    val word = normalizeWord(line.substring(0, split))
                    val rawRankOrCount = line.substring(split + 1).toDoubleOrNull() ?: return@forEach
                    if (word.isEmpty() || word.any { !it.isLetter() && it != '\u200D' }) return@forEach
                    priorities += word to rawRankOrCount
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to load frequency resource $file", error)
        }
        val orderedEntries = orderFrequencyEntries(priorities, english)
        orderedEntries.forEachIndexed { rank, (word, _) -> index.add(word, rank.toDouble()) }
        return orderedEntries.size
    }

    /** Prefix completion remains available through this compatibility entry point. */
    suspend fun suggest(prefix: String, limit: Int = 5): List<String> =
        suggestForBar(prefix, emptyList(), limit)

    /** Returns exactly the best available completions/next words, capped to the visible bar size. */
    suspend fun suggestForBar(
        token: String,
        previousWords: List<String> = emptyList(),
        limit: Int = 3,
        includePersonalization: Boolean = true
    ): List<String> {
        if (!initialized.get()) initializeIfNeeded()
        if (limit <= 0) return emptyList()
        if (includePersonalization) refreshLearningData()
        val learning = learningIndex
        val personal = personalTrie
        val now = System.currentTimeMillis()
        val query = normalizeWord(token)
        val contextWords = previousWords.map(::normalizeWord).filter(String::isNotEmpty).takeLast(2)
        val language = if (query.isNotEmpty()) LanguageDetector.detectLanguage(query)
            else contextWords.lastOrNull()?.let(LanguageDetector::detectLanguage) ?: LanguageDetector.Language.ENGLISH
        val exactKnownWord = query.takeIf {
            it.codePointCount(0, it.length) >= 2 && isKnownWord(it, includePersonalization, learning, personal)
        }

        val candidates = LinkedHashSet<String>()
        exactKnownWord?.let(candidates::add)
        if (query.isEmpty()) {
            if (includePersonalization) addContextCandidates(contextWords, candidates, learning)
            addGlobalCandidates(language, candidates, limit * 24)
            if (includePersonalization) {
                learning.wordCounts.entries.asSequence()
                    .filter { LearningPolicy.shouldSurfaceLearnedWord(it.value) }
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> {
                        LearningPolicy.personalUsageBonus(it.value, learning.lastUsedEpochMillis[it.key] ?: 0L, now)
                    }.thenBy { it.key })
                    .take(limit * 24)
                    .forEach { candidates.add(it.key) }
            }
        } else {
            if (language != LanguageDetector.Language.SINHALA || containsLatin(query)) {
                englishFrequency.byPrefix(query, PREFIX_CANDIDATE_LIMIT).forEach(candidates::add)
                englishTrie.getByPrefix(query, PREFIX_CANDIDATE_LIMIT).forEach(candidates::add)
            }
            if (language != LanguageDetector.Language.ENGLISH || containsSinhala(query)) {
                sinhalaFrequency.byPrefix(query, PREFIX_CANDIDATE_LIMIT).forEach(candidates::add)
                sinhalaTrie.getByPrefix(query, PREFIX_CANDIDATE_LIMIT).forEach(candidates::add)
            }
            personal.getByPrefix(query, PREFIX_CANDIDATE_LIMIT).forEach(candidates::add)
            if (includePersonalization) {
                learning.trie.prefixSearch(query, PREFIX_CANDIDATE_LIMIT).forEach { candidates.add(it.first) }
            }
        }

        val scored = candidates.asSequence()
            .map(::normalizeWord)
            .filter { it.isNotEmpty() }
            .filter { query.isNotEmpty() || it !in contextWords }
            .distinct()
            .map { word -> word to score(word, contextWords, includePersonalization, learning, personal, now) }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }
                .thenBy { it.first.length }
                .thenBy { it.first })
            .map { it.first }
            .toMutableList()

        if (query.isNotEmpty() && exactKnownWord == null && query.codePointCount(0, query.length) >= 3 && scored.size < limit) {
            correctionCandidates(query, language, includePersonalization, learning, personal).asSequence()
                .filter { !it.equals(query, ignoreCase = true) }
                .distinct()
                .map { it to score(it, contextWords, includePersonalization, learning, personal, now) - FUZZY_PENALTY }
                .sortedWith(compareByDescending<Pair<String, Double>> { it.second }
                    .thenBy { it.first.length }
                    .thenBy { it.first })
                .map { it.first }
                .forEach { candidate -> if (scored.size < limit && candidate !in scored) scored += candidate }
        }
        val visible = scored.take(limit).toMutableList()
        if (exactKnownWord != null && exactKnownWord !in visible) {
            if (visible.size >= limit) visible.removeAt(visible.lastIndex)
            visible.add(0, exactKnownWord)
        }
        return visible.take(limit)
    }

    /** Separate emoji channel: never displaces or reduces the three normal word suggestions. */
    fun suggestEmojis(token: String, previousWords: List<String> = emptyList(), limit: Int = 3): List<String> {
        if (!initialized.get() || limit <= 0) return emptyList()
        val query = normalizeWord(token)
        val context = previousWords.map(::normalizeWord).filter(String::isNotEmpty).takeLast(2)
        if (query.isEmpty() && context.isEmpty()) return emptyList()
        val terms = listOf(query) + context.asReversed()
        val matches = emojiSuggestions.entries.mapNotNull { (emoji, keywords) ->
            val matchedTerm = terms.firstOrNull { term ->
                if (term.isEmpty()) false
                else keywords.any { keyword ->
                    keyword == term || (term.length >= 2 && keyword.startsWith(term)) ||
                        (term.length >= 3 && term.startsWith(keyword))
                }
            } ?: return@mapNotNull null
            val exactMatch = keywords.any { it == matchedTerm }
            val personal = emojiLearning.getInt(emojiLearningKey(matchedTerm, emoji), 0)
            val score = (if (matchedTerm == query) 100 else 65) + (if (exactMatch) 20 else 0) + personal.coerceAtMost(30)
            emoji to score
        }
        return matches.sortedWith(compareByDescending<Pair<String, Int>> { it.second }
            .thenBy { emojiSuggestions.keys.indexOf(it.first) })
            .map { it.first }.distinct().take(limit)
    }

    /** Stores only an emoji and its matched local keyword, never the surrounding typed text. */
    fun recordEmojiSelection(emoji: String, token: String) {
        val query = normalizeWord(token)
        if (query.isEmpty() || emoji !in emojiSuggestions) return
        val key = emojiLearningKey(query, emoji)
        emojiLearning.edit().putInt(key, (emojiLearning.getInt(key, 0) + 1).coerceAtMost(100)).apply()
    }

    fun clearEmojiLearning() = emojiLearning.edit().clear().apply()

    private fun emojiLearningKey(term: String, emoji: String) = "${term}_$emoji"

    /** Suggests a correction only when the frequency-ranked winner is clearly stronger. */
    fun suggestCorrection(token: String, includePersonalization: Boolean = true): String? {
        val query = normalizeWord(token)
        if (query.codePointCount(0, query.length) < 3 || query.any { !it.isLetter() }) return null
        if (includePersonalization) refreshLearningData()
        val learning = learningIndex
        val personal = personalTrie
        if (isKnownWord(query, includePersonalization, learning, personal)) return null
        val language = LanguageDetector.detectLanguage(query)
        val now = System.currentTimeMillis()
        val candidates = correctionCandidates(query, language, includePersonalization, learning, personal)
            .filter { !it.equals(query, ignoreCase = true) }
            .distinct()
            .map { it to score(it, emptyList(), includePersonalization, learning, personal, now) }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
        if (candidates.isEmpty()) return null
        if (candidates.size > 1 && candidates[0].second - candidates[1].second < 0.55) return null
        val correction = candidates.first().first
        return applyInputCase(correction, token)
    }

    fun recognizeGesture(path: String, includePersonalization: Boolean = true): String? {
        val cleaned = normalizeWord(path.filter(Char::isLetter))
        if (cleaned.length < 3) return null
        if (includePersonalization) refreshLearningData()
        val learning = learningIndex
        val personal = personalTrie
        val language = LanguageDetector.detectLanguage(cleaned)
        val candidates = mutableListOf<Trie.Correction>()
        if (language != LanguageDetector.Language.SINHALA || containsLatin(cleaned)) {
            candidates += englishTrie.findGestureCandidates(cleaned)
        }
        if (language != LanguageDetector.Language.ENGLISH || containsSinhala(cleaned)) {
            candidates += sinhalaTrie.findGestureCandidates(cleaned)
        }
        candidates += personal.findGestureCandidates(cleaned)
        if (includePersonalization) candidates += learning.trie.findGestureCandidates(cleaned)
        val now = System.currentTimeMillis()
        val best = candidates.distinctBy { it.word }
            .minWithOrNull(compareBy<Trie.Correction> { it.distance }
                .thenByDescending { score(it.word, emptyList(), includePersonalization, learning, personal, now) })?.word ?: return null
        return applyInputCase(best, path)
    }

    fun replacePersonalWords(words: Collection<String>) {
        val replacement = Trie()
        words.asSequence().map(::normalizeWord).filter(String::isNotEmpty).distinct().forEach(replacement::insert)
        personalTrie = replacement
    }

    /** Records a completed or accepted word and its one-/two-word context locally. */
    suspend fun recordCompletedWord(word: String, previousWords: List<String> = emptyList()) {
        val normalized = normalizeWord(word)
        if (!LearningPolicy.isValidCompletedWord(normalized)) return
        val context = previousWords.map(::normalizeWord)
            .filter(LearningPolicy::isValidContextWord)
            .takeLast(2)
        withContext(Dispatchers.IO) {
            personalDictionary.recordCompletedWord(normalized, context)
            refreshLearningData(force = true)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun recordAccepted(word: String, lang: LanguageDetector.Language, previousWords: List<String> = emptyList()) {
        recordCompletedWord(word, previousWords)
    }

    fun clearLearnedData() {
        personalDictionary.clearLearnedData()
        refreshLearningData(force = true)
    }

    private fun correctionCandidates(
        query: String,
        language: LanguageDetector.Language,
        includePersonalization: Boolean,
        learning: LearningIndexSnapshot,
        personal: Trie
    ): List<String> {
        val results = LinkedHashSet<String>()
        if (language != LanguageDetector.Language.SINHALA || containsLatin(query)) {
            englishTrie.findWithinEditDistance(query.lowercase(Locale.ROOT), 1).forEach { results += it.word }
            englishFrequency.oneEditCandidates(query.lowercase(Locale.ROOT)).forEach(results::add)
        }
        if (language != LanguageDetector.Language.ENGLISH || containsSinhala(query)) {
            sinhalaTrie.findWithinEditDistance(query, 1).forEach { results += it.word }
            sinhalaFrequency.oneEditCandidates(query).forEach(results::add)
        }
        personal.findWithinEditDistance(query, 1).forEach { results += it.word }
        if (includePersonalization) learning.trie.findWithinEditDistance(query, 1).forEach { results += it.word }
        return results.toList()
    }

    private fun score(
        word: String,
        context: List<String>,
        includePersonalization: Boolean,
        learning: LearningIndexSnapshot,
        personal: Trie,
        now: Long
    ): Double {
        val normalized = normalizeWord(word)
        val base = when {
            containsSinhala(normalized) -> sinhalaFrequency.score(normalized)
            else -> englishFrequency.score(normalized)
        } ?: -5.5 - normalized.codePointCount(0, normalized.length) * 0.025
        val learnedCount = if (includePersonalization) learning.wordCounts[normalized] ?: 0 else 0
        val learned = if (includePersonalization) {
            LearningPolicy.personalUsageBonus(
                learnedCount,
                learning.lastUsedEpochMillis[normalized] ?: 0L,
                now
            )
        } else 0.0
        val contextBonus = if (includePersonalization) contextScore(normalized, context, learning, now) else 0.0
        val personalBonus = if (personal.contains(normalized)) 2.5 else 0.0
        return base + learned + contextBonus + personalBonus
    }

    private fun contextScore(word: String, context: List<String>, learning: LearningIndexSnapshot, now: Long): Double {
        if (context.isEmpty()) return 0.0
        val oneWordKey = "${context.last()}\u0002$word"
        val twoWordKey = if (context.size >= 2) "${context[context.lastIndex - 1]}\u0001${context.last()}\u0002$word" else null
        val bigram = learning.transitionCounts[oneWordKey] ?: 0
        val trigram = twoWordKey?.let { learning.transitionCounts[it] } ?: 0
        val bigramBonus = LearningPolicy.transitionBonus(
            bigram,
            learning.transitionLastUsedEpochMillis[oneWordKey] ?: 0L,
            now,
            trigram = false
        )
        val trigramBonus = twoWordKey?.let { key ->
            LearningPolicy.transitionBonus(
                trigram,
                learning.transitionLastUsedEpochMillis[key] ?: 0L,
                now,
                trigram = true
            )
        } ?: 0.0
        return (bigramBonus + trigramBonus).coerceAtMost(14.0)
    }

    private fun addContextCandidates(
        context: List<String>,
        output: MutableSet<String>,
        learning: LearningIndexSnapshot
    ) {
        if (context.isEmpty()) return
        val last = context.last()
        val oneWordPrefix = "$last\u0002"
        val twoWordPrefix = if (context.size >= 2) "${context[context.lastIndex - 1]}\u0001$last\u0002" else null
        learning.transitionCounts.forEach { (key, count) ->
            if (!LearningPolicy.shouldSurfaceLearnedWord(count)) return@forEach
            if (twoWordPrefix != null && key.startsWith(twoWordPrefix)) {
                output += key.substring(twoWordPrefix.length)
            }
            if (key.startsWith(oneWordPrefix)) output += key.substring(oneWordPrefix.length)
        }
    }

    private fun addGlobalCandidates(language: LanguageDetector.Language, output: MutableSet<String>, limit: Int) {
        val index = if (language == LanguageDetector.Language.SINHALA) sinhalaFrequency else englishFrequency
        index.topWords(limit).forEach(output::add)
    }

    private fun refreshLearningData(force: Boolean = false) {
        val currentVersion = personalDictionary.learningVersion()
        if (!force && currentVersion == learningIndex.version) return
        synchronized(this) {
            val newestVersion = personalDictionary.learningVersion()
            if (!force && newestVersion == learningIndex.version) return
            val snapshot = personalDictionary.getLearningSnapshot()
            val trie = Trie()
            snapshot.wordCounts.forEach { (word, count) ->
                if (LearningPolicy.shouldSurfaceLearnedWord(count)) trie.insert(word, count)
            }
            learningIndex = LearningIndexSnapshot(
                version = snapshot.version,
                wordCounts = snapshot.wordCounts,
                transitionCounts = snapshot.transitionCounts,
                lastUsedEpochMillis = snapshot.lastUsedEpochMillis,
                transitionLastUsedEpochMillis = snapshot.transitionLastUsedEpochMillis,
                trie = trie
            )
        }
    }

    private fun normalizeWord(value: String): String {
        val cleaned = Normalizer.normalize(value.trim().removePrefix("\uFEFF"), Normalizer.Form.NFC)
        return if (cleaned.all { it.code < 128 }) cleaned.lowercase(Locale.ROOT) else cleaned
    }

    private fun isKnownWord(
        word: String,
        includePersonalization: Boolean,
        learning: LearningIndexSnapshot,
        personal: Trie
    ): Boolean =
        englishTrie.contains(word) || sinhalaTrie.contains(word) ||
            englishFrequency.score(word) != null || sinhalaFrequency.score(word) != null ||
            personal.contains(word) || (includePersonalization && learning.trie.contains(word))

    private fun containsSinhala(value: String): Boolean = value.any { it.code in 0x0D80..0x0DFF }
    private fun containsLatin(value: String): Boolean = value.any { it in 'A'..'Z' || it in 'a'..'z' }

    private fun applyInputCase(word: String, input: String): String = when {
        input.isNotEmpty() && input.all { !it.isLetter() || it.isUpperCase() } -> word.uppercase(Locale.ROOT)
        input.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        else -> word
    }

    /** Compatibility value type retained for callers of the original engine API. */
    data class Correction(val word: String, val distance: Int)

    /** Prefix-aware frequency buckets. Only one- and two-character indexes are retained. */
    private class RankedVocabulary {
        private data class Entry(val word: String, val score: Double)
        private val byFirstCharacter = HashMap<Char, MutableList<Entry>>()
        private val byFirstPair = HashMap<String, MutableList<Entry>>()
        private val entries = ArrayList<Entry>()
        private val entriesByWord = HashMap<String, Entry>()

        fun add(word: String, rank: Double) {
            val score = 12.0 - ln(rank + 1.0) * 1.35
            val entry = Entry(word, score)
            entries += entry
            entriesByWord[word] = entry
            if (word.isNotEmpty()) byFirstCharacter.getOrPut(word[0]) { ArrayList() }.add(entry)
            if (word.length >= 2) byFirstPair.getOrPut(word.substring(0, 2)) { ArrayList() }.add(entry)
        }

        fun score(word: String): Double? = entriesByWord[word]?.score

        fun topWords(limit: Int): List<String> = entries.asSequence().take(limit).map { it.word }.toList()

        fun byPrefix(prefix: String, limit: Int): List<String> {
            if (prefix.isEmpty() || limit <= 0) return emptyList()
            val bucket = if (prefix.length == 1) byFirstCharacter[prefix[0]]
                else byFirstPair[prefix.substring(0, 2)]
            return bucket.orEmpty().asSequence()
                .filter { it.word.startsWith(prefix) }
                .take(limit)
                .map { it.word }
                .toList()
        }

        /** Fast exact checks over one-edit variants, including adjacent transposition. */
        fun oneEditCandidates(query: String): List<String> {
            if (query.isEmpty()) return emptyList()
            val result = LinkedHashSet<String>()
            val chars = query.toCharArray()
            for (i in chars.indices) {
                result += query.removeRange(i, i + 1).takeIf { it != query && it in entriesByWord } ?: ""
                val alphabet = if (containsSinhala(query)) SINHALA_ALPHABET else ENGLISH_ALPHABET
                for (replacement in alphabet) {
                    if (replacement == chars[i]) continue
                    val candidate = String(chars.copyOf().also { it[i] = replacement })
                    if (candidate in entriesByWord) result += candidate
                }
                if (i + 1 < chars.size && chars[i] != chars[i + 1]) {
                    val transposed = chars.copyOf()
                    val temp = transposed[i]
                    transposed[i] = transposed[i + 1]
                    transposed[i + 1] = temp
                    val candidate = String(transposed)
                    if (candidate in entriesByWord) result += candidate
                }
            }
            val alphabet = if (containsSinhala(query)) SINHALA_ALPHABET else ENGLISH_ALPHABET
            for (i in 0..chars.size) {
                for (inserted in alphabet) {
                    val candidate = buildString(query.length + 1) {
                        append(query, 0, i)
                        append(inserted)
                        append(query, i, query.length)
                    }
                    if (candidate in entriesByWord) result += candidate
                }
            }
            return result.filter(String::isNotEmpty)
        }

        private fun containsSinhala(value: String) = value.any { it.code in 0x0D80..0x0DFF }

        companion object {
            private val ENGLISH_ALPHABET = ('a'..'z').toList()
            private val SINHALA_ALPHABET = (0x0D80..0x0DFF).map(Int::toChar).filter(Char::isLetter)
        }
    }
}
