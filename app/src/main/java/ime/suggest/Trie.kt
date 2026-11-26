package ime.suggest

import java.util.ArrayDeque

/** Reusable weighted trie for dictionary, personal-word, and learned-word lookup. */
class Trie {
    private class Node(var weight: Int = 0) {
        val children: MutableMap<Char, Node> = mutableMapOf()
        var isWord: Boolean = false
    }

    data class Correction(val word: String, val distance: Int)

    private val root = Node()

    /** Insert a word with an optional frequency weight. Repeated inserts add weight. */
    @Synchronized
    fun insert(word: String, weight: Int = 1) {
        if (word.isEmpty()) return
        var node = root
        for (char in word) node = node.children.getOrPut(char) { Node() }
        node.isWord = true
        node.weight += weight
    }

    @Synchronized
    fun contains(word: String): Boolean {
        if (word.isEmpty()) return false
        var node = root
        for (char in word) node = node.children[char] ?: return false
        return node.isWord
    }

    @Synchronized
    fun clear() {
        root.children.clear()
        root.isWord = false
        root.weight = 0
    }

    /** Preserve the original weighted, lexicographically tie-broken prefix-search interface. */
    @Synchronized
    fun prefixSearch(prefix: String, maxResults: Int = 10): List<Pair<String, Int>> {
        if (prefix.isEmpty() || maxResults <= 0) return emptyList()
        var node = root
        for (char in prefix) node = node.children[char] ?: return emptyList()
        val results = ArrayList<Pair<String, Int>>()
        val builder = StringBuilder(prefix)
        fun visit(current: Node) {
            if (current.isWord) results += builder.toString() to current.weight
            current.children.forEach { (char, child) ->
                builder.append(char)
                visit(child)
                builder.setLength(builder.length - 1)
            }
        }
        visit(node)
        return results.sortedWith(compareByDescending<Pair<String, Int>> { it.second }
            .thenBy { it.first }).take(maxResults)
    }

    /** Bounded prefix enumeration for low-latency keyboard suggestions. */
    @Synchronized
    fun getByPrefix(prefix: String, limit: Int): List<String> {
        if (limit <= 0) return emptyList()
        var start = root
        for (char in prefix) start = start.children[char] ?: return emptyList()
        val results = ArrayList<String>(limit)
        val queue = ArrayDeque<Pair<Node, String>>()
        queue.addLast(start to prefix)
        while (queue.isNotEmpty() && results.size < limit) {
            val (node, word) = queue.removeFirst()
            if (node.isWord) results += word
            node.children.forEach { (char, child) -> queue.addLast(child to (word + char)) }
        }
        return results
    }

    /** Damerau-style one-edit lookup for insertion, deletion, substitution, and transposition. */
    @Synchronized
    fun findWithinEditDistance(query: String, maxDistance: Int): List<Correction> {
        if (query.isEmpty() || maxDistance < 0) return emptyList()
        val results = ArrayList<Correction>()
        val firstRow = IntArray(query.length + 1) { it }

        fun visit(
            node: Node,
            prefix: String,
            previousRow: IntArray,
            beforePreviousRow: IntArray?,
            previousChar: Char?
        ) {
            if (node.isWord && previousRow[query.length] <= maxDistance) {
                results += Correction(prefix, previousRow[query.length])
            }
            node.children.forEach { (char, child) ->
                val row = IntArray(query.length + 1)
                row[0] = previousRow[0] + 1
                var minimum = row[0]
                for (index in query.indices) {
                    row[index + 1] = minOf(
                        row[index] + 1,
                        previousRow[index + 1] + 1,
                        previousRow[index] + if (query[index] == char) 0 else 1
                    )
                    if (index > 0 && beforePreviousRow != null &&
                        previousChar == query[index] && char == query[index - 1]
                    ) {
                        row[index + 1] = minOf(row[index + 1], beforePreviousRow[index - 1] + 1)
                    }
                    minimum = minOf(minimum, row[index + 1])
                }
                if (minimum <= maxDistance) visit(child, prefix + char, row, previousRow, char)
            }
        }

        visit(root, "", firstRow, null, null)
        return results
    }

    @Synchronized
    fun findGestureCandidates(path: String): List<Correction> =
        findWithinEditDistance(path, (path.length * 0.55f).toInt().coerceAtLeast(1))
}
