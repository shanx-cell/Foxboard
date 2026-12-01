package unicode.sinhala.keyboard.clipboard

/** Commits the exact stored text while leaving the history item available until explicit deletion. */
internal fun commitClipboardItem(
    item: ClipboardItem,
    commitText: (String) -> Boolean
): Boolean = commitText(item.text)
