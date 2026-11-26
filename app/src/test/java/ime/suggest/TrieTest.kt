package ime.suggest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrieTest {
    @Test
    fun weightedPrefixSearchKeepsItsRankingContract() {
        val trie = Trie()
        trie.insert("cat", 1)
        trie.insert("car", 4)
        trie.insert("car", 2)

        assertEquals(listOf("car" to 6, "cat" to 1), trie.prefixSearch("ca", 2))
    }

    @Test
    fun boundedPrefixLookupReturnsOnlyMatchingWords() {
        val trie = Trie()
        listOf("he", "hello", "help", "world").forEach(trie::insert)

        assertEquals(setOf("he", "hello", "help"), trie.getByPrefix("he", 3).toSet())
        assertTrue(trie.getByPrefix("missing", 3).isEmpty())
        assertTrue(trie.getByPrefix("he", 0).isEmpty())
    }

    @Test
    fun fuzzyLookupFindsTranspositionInsertionAndSubstitution() {
        val trie = Trie()
        listOf("world", "word").forEach(trie::insert)

        val transposed = trie.findWithinEditDistance("wrold", 1).associateBy { it.word }
        assertEquals(1, transposed["world"]?.distance)
        assertFalse("word" in transposed)
        assertEquals(1, trie.findWithinEditDistance("worl", 1).first { it.word == "world" }.distance)
        assertEquals(1, trie.findWithinEditDistance("worlx", 1).first { it.word == "world" }.distance)
    }

    @Test
    fun trieSupportsSinhalaPrefixesAndClearsLearnedEntries() {
        val trie = Trie()
        val word = "සිංහල"
        trie.insert(word)

        assertTrue(trie.contains(word))
        assertEquals(listOf(word), trie.getByPrefix("සි", 3))

        trie.clear()
        assertFalse(trie.contains(word))
        assertTrue(trie.getByPrefix("සි", 3).isEmpty())
    }
}
