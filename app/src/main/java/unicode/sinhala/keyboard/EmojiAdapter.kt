package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.Animation
import android.view.animation.ScaleAnimation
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

        data class Header(override val category: String) : Row()
        data class Emoji(val value: String, override val category: String) : Row()
    }

    private val sections = initialSections.toMutableList()
    private val rows = ArrayList<Row>().apply { addAll(flattenSections(sections)) }
    private var showingSearchResults = false
    private var skinTone = EmojiData.skinTone(context)
    private var emojiSize = Prefs.normalizeEmojiPanelSize(emojiSize)

    private fun applyEmojiSizing(textView: TextView) {
        val density = context.resources.displayMetrics.density
        val layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        layoutParams.topMargin = (3f * density).toInt()
        layoutParams.bottomMargin = (3f * density).toInt()
        textView.layoutParams = layoutParams
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, emojiSize.toFloat())
    }

    private fun createEmojiTextView(): TextView = TextView(context).apply {
        typeface = EmojiTypeface.get(context)
        applyEmojiSizing(this)
        gravity = Gravity.CENTER
        textAlignment = TextView.TEXT_ALIGNMENT_CENTER
        setTextColor(if (darkTheme) Color.WHITE else Color.BLACK)
        isFocusable = true
        isClickable = true
    }

    private fun createHeaderTextView(): TextView = TextView(context).apply {
        val density = context.resources.displayMetrics.density
        layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        gravity = Gravity.CENTER_VERTICAL
        setPadding((10f * density).toInt(), (5f * density).toInt(), (10f * density).toInt(), (5f * density).toInt())
        setTextColor(secondaryTextColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        isFocusable = false
        isClickable = false
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Header -> VIEW_TYPE_HEADER
        is Row.Emoji -> VIEW_TYPE_EMOJI
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
        VIEW_TYPE_HEADER -> HeaderViewHolder(createHeaderTextView())
        VIEW_TYPE_EMOJI -> EmojiViewHolder(createEmojiTextView())
        else -> error("Unknown emoji row type: $viewType")
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> (holder as HeaderViewHolder).textView.apply {
                text = categoryHeaderLabel(row.category)
                contentDescription = text
            }
            is Row.Emoji -> bindEmoji(holder as EmojiViewHolder, row.value)
        }
    }

    private fun bindEmoji(holder: EmojiViewHolder, rawEmoji: String) {
        applyEmojiSizing(holder.textView)
        val emoji = EmojiData.applySkinTone(rawEmoji, skinTone)
        holder.textView.text = emoji
        holder.textView.contentDescription = "Insert $emoji"
        holder.textView.setOnClickListener {
            holder.textView.clearAnimation()
            holder.textView.startAnimation(
                ScaleAnimation(
                    1f, 0.7f, 1f, 0.7f,
                    Animation.RELATIVE_TO_SELF, 0.5f,
                    Animation.RELATIVE_TO_SELF, 0.5f
                ).apply {
                    duration = 25L
                    repeatCount = 3
                    repeatMode = Animation.REVERSE
                }
            )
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

    fun categoryAtPosition(position: Int): String? = rows.getOrNull(position)?.category

    fun positionForCategory(category: String): Int = rows.indexOfFirst { it.category == category }

    fun isFullSpanPosition(position: Int): Boolean = rows.getOrNull(position) is Row.Header

    private fun flattenSections(values: List<EmojiCategorySection>): List<Row> = buildList {
        values.forEach { section ->
            add(Row.Header(section.category))
            section.emojis.forEach { add(Row.Emoji(it, section.category)) }
        }
    }

    private fun categoryHeaderLabel(category: String): String = when (category) {
        "Favorites" -> "FAVOURITE EMOJI"
        "Recent" -> "RECENTLY USAGE"
        "Smileys" -> "SMILEYS AND EMOTION"
        "People" -> "PEOPLE AND BODY"
        "Animals" -> "ANIMALS AND NATURE"
        "Food" -> "FOOD AND DRINK"
        "Travel" -> "TRAVEL AND PLACES"
        "Activities" -> "ACTIVITIES"
        "Objects" -> "OBJECTS"
        "Symbols" -> "SYMBOLS"
        "Flags" -> "FLAGS"
        "Weather" -> "SPECIAL 1"
        "Arrows" -> "SPECIAL 2"
        "Shapes" -> "SPECIAL 3"
        "Misc" -> "SPECIAL 4"
        else -> category.uppercase()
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
                    old is Row.Header && new is Row.Header -> old.category == new.category
                    old is Row.Emoji && new is Row.Emoji ->
                        old.category == new.category && old.value == new.value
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
        val newSize = Prefs.normalizeEmojiPanelSize(size)
        if (newSize == emojiSize) return
        emojiSize = newSize
        notifyDataSetChanged()
    }

    class EmojiViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val textView: TextView = itemView as TextView
    }

    private class HeaderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val textView: TextView = itemView as TextView
    }

    private companion object {
        const val VIEW_TYPE_HEADER = 0
        const val VIEW_TYPE_EMOJI = 1
        const val FAVORITE_MENU_ID = 100
        const val SKIN_TONE_HEADER_ID = 101
        const val SEARCH_CATEGORY = "Search Results"
    }
}
