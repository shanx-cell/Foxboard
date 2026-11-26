package ime.suggest

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalDictionaryStoreTest {
    @Test
    fun learnedDataPersistsAcrossStoreInstancesAndClearPreservesManualWords() {
        val preferences = InMemoryPreferences()
        val context = TestContext(preferences)
        val store = PersonalDictionaryStore(context)

        assertTrue(store.addWord("Nimal"))
        store.recordCompletedWord("මැණිකේ", listOf("අද"))
        store.recordCompletedWord("මැණිකේ", listOf("හෙට"))

        val persisted = PersonalDictionaryStore(context).getLearningSnapshot()
        assertEquals(2, persisted.wordCounts["මැණිකේ"])
        assertTrue(persisted.transitionCounts.isNotEmpty())

        store.clearLearnedData()

        val cleared = PersonalDictionaryStore(context).getLearningSnapshot()
        assertTrue(cleared.wordCounts.isEmpty())
        assertTrue(cleared.transitionCounts.isEmpty())
        assertTrue(store.getWords().contains("nimal"))
    }

    @Test
    fun removingLearnedWordAlsoRemovesTransitionsThatUseIt() {
        val context = TestContext(InMemoryPreferences())
        val store = PersonalDictionaryStore(context)
        store.recordCompletedWord("මැණිකේ", listOf("අද"))
        store.recordCompletedWord("මැණිකේ", listOf("හෙට"))
        store.recordCompletedWord("ගම", listOf("මැණිකේ", "අද"))
        store.recordCompletedWord("ගම", listOf("මැණිකේ", "හෙට"))

        assertTrue(store.removeLearnedWord("මැණිකේ"))
        val remaining = store.getLearningSnapshot()
        assertFalse("මැණිකේ" in remaining.wordCounts)
        assertTrue(remaining.transitionCounts.keys.none { it.contains("මැණිකේ") })
        assertTrue(remaining.wordCounts.containsKey("ගම"))
    }

    private class TestContext(private val preferences: SharedPreferences) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = preferences
    }

    private class InMemoryPreferences : SharedPreferences {
        private val values = LinkedHashMap<String, Any?>()
        private val listeners = LinkedHashSet<SharedPreferences.OnSharedPreferenceChangeListener>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as? Set<String>)?.toMutableSet() ?: defValues?.toMutableSet()
        override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = values.containsKey(key)
        override fun edit(): SharedPreferences.Editor = MemoryEditor()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners += listener
        }
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners -= listener
        }

        private inner class MemoryEditor : SharedPreferences.Editor {
            private val puts = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = put(key, value)
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor =
                put(key, values?.toSet())
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = put(key, value)
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = put(key, value)
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = put(key, value)
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = put(key, value)
            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) {
                    puts.remove(key)
                    removals += key
                }
                return this
            }
            override fun clear(): SharedPreferences.Editor {
                clearRequested = true
                return this
            }
            override fun commit(): Boolean {
                applyChanges()
                return true
            }
            override fun apply() = applyChanges()

            private fun put(key: String?, value: Any?): SharedPreferences.Editor {
                if (key != null) {
                    removals -= key
                    puts[key] = value
                }
                return this
            }

            private fun applyChanges() {
                if (clearRequested) values.clear()
                removals.forEach(values::remove)
                values.putAll(puts)
                (removals + puts.keys).forEach { key ->
                    listeners.forEach { it.onSharedPreferenceChanged(this@InMemoryPreferences, key) }
                }
            }
        }
    }
}
