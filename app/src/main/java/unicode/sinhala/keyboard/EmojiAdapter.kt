package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import unicode.sinhala.com.R

/** One category's contiguous part of the emoji picker list. */
data class EmojiCategorySection(
    val category: String,
    val emojis: List<String>,
    val emptyMessage: String? = null
)

class EmojiAdapter(
    private val context: Context,
    private val clickListener: KeyboardView.ClickListener,
    private val darkTheme: Boolean,
    initialSections: List<EmojiCategorySection>,
    emojiSize: Int,
    private val secondaryTextColor: Int,
    private val onFavoritesChanged: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    init {
        EmojiData.ensureLoaded(context)
    }

    private sealed class Row {
        abstract val category: String

        data class Boundary(override val category: String) : Row()
        data class Emoji(val value: String, override val category: String) : Row()
        data class Empty(override val category: String, val message: String) : Row()
    }

    private val sections = initialSections.toMutableList()
    private val rows = ArrayList<Row>().apply { addAll(flattenSections(sections)) }
    private var showingSearchResults = false
    private var skinTone = EmojiData.skinTone(context)
    private var emojiSize = emojiSize.coerceIn(24, 48)

    private fun applyEmojiSizing(textView: TextView) {
        val density = context.resources.displayMetrics.density
        val itemSize = (maxOf(48, (emojiSize * 1.18f).toInt()) * density).toInt()
        textView.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemSize)
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, emojiSize.toFloat())
    }

    private fun createEmojiTextView(): TextView = TextView(context).apply {
        typeface = EmojiTypeface.get(context)
        applyEmojiSizing(this)
        gravity = Gravity.CENTER
        textAlignment = TextView.TEXT_ALIGNMENT_CENTER
        includeFontPadding = false
        setTextColor(if (darkTheme) Color.WHITE else Color.BLACK)
        isFocusable = true
        isClickable = true
        val pressedState = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, pressedState, true) &&
            pressedState.resourceId != 0
        ) {
            setBackgroundResource(pressedState.resourceId)
        }
    }

    private fun createEmptyTextView(): TextView = TextView(context).apply {
        val density = context.resources.displayMetrics.density
        layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (48f * density).toInt()
        )
        gravity = Gravity.CENTER
        textAlignment = TextView.TEXT_ALIGNMENT_CENTER
        setPadding((16f * density).toInt(), 0, (16f * density).toInt(), 0)
        setTextColor(secondaryTextColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        isFocusable = false
        isClickable = false
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Boundary -> VIEW_TYPE_BOUNDARY
        is Row.Emoji -> VIEW_TYPE_EMOJI
        is Row.Empty -> VIEW_TYPE_EMPTY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
        VIEW_TYPE_BOUNDARY -> BoundaryViewHolder(View(context).apply {
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0)
        })
        VIEW_TYPE_EMOJI -> EmojiViewHolder(createEmojiTextView())
        VIEW_TYPE_EMPTY -> EmptyViewHolder(createEmptyTextView())
        else -> error("Unknown emoji row type: $viewType")
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Boundary -> Unit
            is Row.Emoji -> bindEmoji(holder as EmojiViewHolder, row.value)
            is Row.Empty -> (holder as EmptyViewHolder).textView.apply {
                text = row.message
                contentDescription = row.message
            }
        }
    }

    private fun bindEmoji(holder: EmojiViewHolder, rawEmoji: String) {
        applyEmojiSizing(holder.textView)
        val emoji = EmojiData.applySkinTone(rawEmoji, skinTone)
        holder.textView.text = emoji
        holder.textView.contentDescription = "Insert $emoji"
        holder.textView.setOnClickListener {
            // A short downward press makes the selected emoji feel like it drops and springs back.
            val dropDistance = 8f * context.resources.displayMetrics.density
            holder.textView.animate().cancel()
            holder.textView.scaleX = 1f
            holder.textView.scaleY = 1f
            holder.textView.translationY = 0f
            holder.textView.animate()
                .scaleX(0.82f)
                .scaleY(0.82f)
                .translationY(dropDistance)
                .setDuration(95L)
                .withEndAction {
                    holder.textView.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .setDuration(238L)
                        .setInterpolator(android.view.animation.OvershootInterpolator(1.25f))
                        .start()
                }
                .start()
            clickListener.emojiClick(emoji)
        }
        holder.textView.setOnLongClickListener {
            val choices = EmojiData.skinToneChoices(rawEmoji)
            val labels = listOf("Default tone", "Light", "Medium-light", "Medium", "Medium-dark", "Dark")
            val popup = PopupMenu(context, holder.textView)
            popup.menu.add(
                0,
                FAVORITE_MENU_ID,
                0,
                context.getString(
                    if (EmojiData.isFavorite(context, rawEmoji)) R.string.emoji_remove_from_favorites
                    else R.string.emoji_add_to_favorites
                )
            )
            if (choices.isNotEmpty()) {
                popup.menu.add(1, SKIN_TONE_HEADER_ID, 1, R.string.emoji_skin_tone_header).isEnabled = false
                popup.menu.setGroupCheckable(2, true, true)
                choices.forEachIndexed { index, tone ->
                    popup.menu.add(2, index, index + 2, labels.getOrElse(index) { "Tone $index" }).apply {
                        isCheckable = true
                        isChecked = tone == skinTone
                    }
                }
            }
            popup.setOnMenuItemClickListener { item ->
                when {
                    item.itemId == FAVORITE_MENU_ID -> {
                        EmojiData.toggleFavorite(context, rawEmoji)
                        onFavoritesChanged()
                        true
                    }
                    item.groupId == 2 -> {
                        skinTone = choices.getOrNull(item.itemId)
                            ?: return@setOnMenuItemClickListener false
                        EmojiData.setSkinTone(context, skinTone)
                        notifyDataSetChanged()
                        true
                    }
                    else -> false
                }
            }
            popup.show()
            true
        }
    }

    override fun getItemCount(): Int = rows.size

    /** Keeps every category in this adapter and updates only the requested section's data. */
    fun updateSection(category: String, newEmojis: List<String>, emptyMessage: String?) {
        val index = sections.indexOfFirst { it.category == category }
        if (index < 0) return
        sections[index] = sections[index].copy(emojis = newEmojis.toList(), emptyMessage = emptyMessage)
        if (!showingSearchResults) replaceRows(flattenSections(sections))
    }

    /** Updates all category sections while retaining the same RecyclerView adapter instance. */
    fun updateSections(newSections: List<EmojiCategorySection>) {
        sections.clear()
        sections.addAll(newSections)
        showingSearchResults = false
        replaceRows(flattenSections(sections))
    }

    fun showSearchResults(emojis: List<String>) {
        showingSearchResults = true
        replaceRows(emojis.map { Row.Emoji(it, SEARCH_CATEGORY) })
    }

    fun categoryAtPosition(position: Int): String? = rows.getOrNull(position)
        ?.takeUnless { it is Row.Boundary }
        ?.category

    fun positionForCategory(category: String): Int = rows.indexOfFirst {
        it.category == category && it !is Row.Boundary
    }

    fun isFullSpanPosition(position: Int): Boolean = when (rows.getOrNull(position)) {
        is Row.Boundary, is Row.Empty -> true
        else -> false
    }

    private fun flattenSections(values: List<EmojiCategorySection>): List<Row> = buildList {
        values.forEachIndexed { index, section ->
            if (index > 0) add(Row.Boundary(section.category))
            if (section.emojis.isEmpty()) {
                add(Row.Empty(section.category, section.emptyMessage ?: "No emoji available"))
            } else {
                section.emojis.forEach { add(Row.Emoji(it, section.category)) }
            }
        }
    }

    private fun replaceRows(newRows: List<Row>) {
        val oldRows = rows.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldRows.size
            override fun getNewListSize() = newRows.size

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val old = oldRows[oldItemPosition]
                val new = newRows[newItemPosition]
                return when {
                    old is Row.Boundary && new is Row.Boundary -> old.category == new.category
                    old is Row.Emoji && new is Row.Emoji ->
                        old.category == new.category && old.value == new.value
                    old is Row.Empty && new is Row.Empty -> old.category == new.category
                    else -> false
                }
            }

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                oldRows[oldItemPosition] == newRows[newItemPosition]
        }, false)
        rows.clear()
        rows.addAll(newRows)
        diff.dispatchUpdatesTo(this)
    }

    fun refreshStyle() {
        skinTone = EmojiData.skinTone(context)
        notifyDataSetChanged()
    }

    fun setEmojiSize(size: Int) {
        val newSize = size.coerceIn(24, 48)
        if (newSize == emojiSize) return
        emojiSize = newSize
        notifyDataSetChanged()
    }

    class EmojiViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val textView: TextView = itemView as TextView
    }

    private class BoundaryViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)

    private class EmptyViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val textView: TextView = itemView as TextView
    }

    private companion object {
        const val VIEW_TYPE_BOUNDARY = 0
        const val VIEW_TYPE_EMOJI = 1
        const val VIEW_TYPE_EMPTY = 2
        const val FAVORITE_MENU_ID = 100
        const val SKIN_TONE_HEADER_ID = 101
        const val SEARCH_CATEGORY = "Search Results"
    }
}
