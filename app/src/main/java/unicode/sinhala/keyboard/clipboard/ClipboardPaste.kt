package unicode.sinhala.keyboard.clipboard

/** Commits the exact stored text and consumes only that item's ID after a successful commit. */
internal fun commitClipboardItemAndDeleteOnSuccess(
    item: ClipboardItem,
    commitText: (String) -> Boolean,
    deleteItem: (String) -> Unit,
    onDeleteFailure: (Throwable) -> Unit = {}
): Boolean {
    if (!commitText(item.text)) return false

    try {
        deleteItem(item.id)
    } catch (error: Throwable) {
        // A successful editor commit cannot be rolled back; report storage failure separately.
        onDeleteFailure(error)
    }
    return true
}
