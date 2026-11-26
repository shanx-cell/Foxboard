package unicode.sinhala.keyboard.clipboard

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardHistoryManagerTest {

    @Test
    fun successfulPasteDeletesOnlyTheSelectedId() {
        val selected = ClipboardItem(id = "selected-id", text = "සිංහල\nEnglish 42!")
        val committed = mutableListOf<String>()
        val deletedIds = mutableListOf<String>()

        val pasted = commitClipboardItemAndDeleteOnSuccess(
            item = selected,
            commitText = { text -> committed += text; true },
            deleteItem = { id -> deletedIds.add(id) }
        )

        assertTrue(pasted)
        assertEquals(listOf(selected.text), committed)
        assertEquals(listOf(selected.id), deletedIds)
    }

    @Test
    fun failedPasteDoesNotDeleteAnything() {
        val selected = ClipboardItem(id = "selected-id", text = "clipboard value")
        val deletedIds = mutableListOf<String>()

        val pasted = commitClipboardItemAndDeleteOnSuccess(
            item = selected,
            commitText = { false },
            deleteItem = { id -> deletedIds.add(id) }
        )

        assertFalse(pasted)
        assertTrue(deletedIds.isEmpty())
    }

    @Test
    fun addAndPersistenceRoundTripPreserveWhitespaceAndMultilineText() {
        val source = "  සිංහල / English\nline two\t "
        val added = addClipboardItem(emptyList(), source, timestamp = 10L, maxUnpinnedItems = 30)
        val persisted = parseClipboardHistory(serializeClipboardHistory(added.items), now = 20L, expirationHours = 0)

        assertEquals(source, added.addedItem?.text)
        assertEquals(source, persisted.items.single().text)
    }

    @Test
    fun pinnedItemsSortFirstAndNewestItemsSortFirstWithinEachGroup() {
        val items = listOf(
            ClipboardItem(id = "un-pinned-old", text = "old", timestamp = 10L),
            ClipboardItem(id = "pinned-old", text = "pinned", timestamp = 5L, isPinned = true),
            ClipboardItem(id = "un-pinned-new", text = "new", timestamp = 20L),
            ClipboardItem(id = "pinned-new", text = "pinned newer", timestamp = 15L, isPinned = true)
        )

        val parsed = parseClipboardHistory(serializeClipboardHistory(items), now = 30L, expirationHours = 0)

        assertEquals(
            listOf("pinned-new", "pinned-old", "un-pinned-new", "un-pinned-old"),
            parsed.items.map { it.id }
        )
    }

    @Test
    fun addingBeyondCapacityRemovesOldestUnpinnedButKeepsPinsAndNewestItems() {
        val existing = listOf(
            ClipboardItem(id = "pinned", text = "pinned", timestamp = 5L, isPinned = true),
            ClipboardItem(id = "newer", text = "newer", timestamp = 20L),
            ClipboardItem(id = "oldest", text = "oldest", timestamp = 10L)
        )

        val result = addClipboardItem(existing, "newest", timestamp = 30L, maxUnpinnedItems = 2)

        assertEquals(listOf("pinned", "newest", "newer"), result.items.map { it.text })
    }

    @Test
    fun duplicateCopyRetainsPinAndExactIdDeletionKeepsSameTextEntry() {
        val pinned = ClipboardItem(id = "pinned-old", text = "same", timestamp = 10L, isPinned = true)
        val added = addClipboardItem(listOf(pinned), "same", timestamp = 20L, maxUnpinnedItems = 30)
        assertNotEquals(pinned.id, added.addedItem?.id)
        val addedItem = added.addedItem!!
        assertTrue(addedItem.isPinned)
        assertEquals(1, added.items.size)

        val separateCopy = ClipboardItem(id = "separate-id", text = "same", timestamp = 15L)
        val afterDelete = deleteClipboardItemById(listOf(addedItem, separateCopy), addedItem.id)

        assertEquals(listOf(separateCopy), afterDelete)
    }

    @Test
    fun pinCleanupAndExpirationProtectPinnedItemsButClearAllCanRemoveThem() {
        val now = 10_000_000L
        val history = listOf(
            ClipboardItem(id = "pinned", text = "pinned", timestamp = 1L, isPinned = true),
            ClipboardItem(id = "un-pinned", text = "expired", timestamp = 1L)
        )
        val expired = parseClipboardHistory(serializeClipboardHistory(history), now, expirationHours = 1)
        val afterClearUnpinned = clearUnpinnedClipboardItems(history)
        val afterExplicitClearAll = parseClipboardHistory(serializeClipboardHistory(emptyList()), now, expirationHours = 0)

        assertEquals(listOf("pinned"), expired.items.map { it.id })
        assertEquals(listOf("pinned"), afterClearUnpinned.map { it.id })
        assertTrue(afterExplicitClearAll.items.isEmpty())
    }

    @Test
    fun corruptRowsAndBlankOrDuplicateIdsAreRepairedWithoutLosingValidText() {
        val json = JSONArray()
            .put(itemJson("", "first", 30L))
            .put("not-an-object")
            .put(itemJson("duplicate-id", "second", 20L))
            .put(itemJson("duplicate-id", "third", 10L))
            .put(JSONObject().put("id", "blank-text-id").put("text", " \n ").put("timestamp", 5L))
        val parsed = parseClipboardHistory(json.toString(), now = 100L, expirationHours = 0)
        val reopened = parseClipboardHistory(serializeClipboardHistory(parsed.items), now = 100L, expirationHours = 0)

        assertTrue(parsed.needsSave)
        assertEquals(listOf("first", "second", "third"), parsed.items.sortedByDescending { it.timestamp }.map { it.text })
        assertTrue(parsed.items.all { it.id.isNotBlank() })
        assertEquals(parsed.items.size, parsed.items.map { it.id }.toSet().size)
        assertEquals(parsed.items.map { it.id }.toSet(), reopened.items.map { it.id }.toSet())
        assertEquals(3, reopened.items.size)
    }

    @Test
    fun pinToggleReturnsChangedItemAndDeleteDoesNotChangeOtherIds() {
        val original = listOf(
            ClipboardItem(id = "first", text = "A"),
            ClipboardItem(id = "second", text = "B")
        )
        val pinned = toggleClipboardItemPin(original, "second")
        val remaining = deleteClipboardItemById(pinned, "first")

        assertFalse(original[1].isPinned)
        assertTrue(pinned[1].isPinned)
        assertEquals(listOf("second"), remaining.map { it.id })
    }

    private fun itemJson(id: String, text: String, timestamp: Long) = JSONObject()
        .put("id", id)
        .put("text", text)
        .put("timestamp", timestamp)
        .put("isPinned", false)
}
