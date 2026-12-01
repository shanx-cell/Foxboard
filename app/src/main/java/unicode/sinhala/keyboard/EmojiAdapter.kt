package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.PopupMenu
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import unicode.sinhala.com.R

class EmojiAdapter(
    private val context: Context,
    private val clickListener: KeyboardView.ClickListener,
    private val darkTheme: Boolean,
    emojis: List<String>,
    emojiSize: Int,
    private val onFavoritesChanged: () -> Unit
) : RecyclerView.Adapter<EmojiAdapter.EmojiViewHolder>() {

    init {
        EmojiData.ensureLoaded(context)
    }

    private val items = ArrayList<String>(emojis)
    private var skinTone = EmojiData.skinTone(context)
    private var emojiSize = emojiSize.coerceIn(24, 48)

    private fun applyEmojiSizing(textView: TextView) {
        val density = context.resources.displayMetrics.density
        val itemSize = (maxOf(48, (emojiSize * 1.18f).toInt()) * density).toInt()
        textView.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemSize)
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, emojiSize.toFloat())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EmojiViewHolder {
        val tv = TextView(context)
        tv.typeface = EmojiTypeface.get(context)
        applyEmojiSizing(tv)
        tv.gravity = Gravity.CENTER
        tv.textAlignment = TextView.TEXT_ALIGNMENT_CENTER
        tv.includeFontPadding = false
        tv.setTextColor(if (darkTheme) Color.WHITE else Color.BLACK)
        tv.isFocusable = true
        tv.isClickable = true
        val pressedState = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, pressedState, true) &&
            pressedState.resourceId != 0
        ) {
            tv.setBackgroundResource(pressedState.resourceId)
        }
        return EmojiViewHolder(tv)
    }

    override fun onBindViewHolder(holder: EmojiViewHolder, position: Int) {
        applyEmojiSizing(holder.textView)
        val rawEmoji = items[position]
        val emoji = EmojiData.applySkinTone(rawEmoji, skinTone)
        holder.textView.text = emoji
        holder.textView.contentDescription = "Insert ${emoji}"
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
            popup.menu.add(0, FAVORITE_MENU_ID, 0, context.getString(
                if (EmojiData.isFavorite(context, rawEmoji)) R.string.emoji_remove_from_favorites
                else R.string.emoji_add_to_favorites
            ))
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
                        skinTone = choices.getOrNull(item.itemId) ?: return@setOnMenuItemClickListener false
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

    override fun getItemCount(): Int = items.size

    fun updateEmojis(newEmojis: List<String>) {
        val oldItems = items.toList()
        val newItems = newEmojis.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldItems.size
            override fun getNewListSize() = newItems.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldItems[oldItemPosition] == newItems[newItemPosition]
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldItems[oldItemPosition] == newItems[newItemPosition]
        })
        items.clear()
        items.addAll(newItems)
        diff.dispatchUpdatesTo(this)
    }

    fun refreshStyle() {
        skinTone = EmojiData.skinTone(context)
        if (items.isNotEmpty()) notifyItemRangeChanged(0, items.size)
    }

    fun setEmojiSize(size: Int) {
        val newSize = size.coerceIn(24, 48)
        if (newSize == emojiSize) return
        emojiSize = newSize
        if (items.isNotEmpty()) notifyItemRangeChanged(0, items.size)
    }
    class EmojiViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val textView: TextView = itemView as TextView
    }

    private companion object {
        const val FAVORITE_MENU_ID = 100
        const val SKIN_TONE_HEADER_ID = 101
    }
}
