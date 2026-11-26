package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

class EmojiAdapter(
    private val context: Context,
    private val clickListener: KeyboardView.ClickListener,
    private val darkTheme: Boolean,
    emojis: List<String>,
    private val textSize: Int
) : RecyclerView.Adapter<EmojiAdapter.EmojiViewHolder>() {

    private val items = ArrayList<String>(emojis)
    private var skinTone = EmojiData.skinTone(context)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EmojiViewHolder {
        val tv = TextView(context)
        val density = context.resources.displayMetrics.density
        val itemSize = (maxOf(38, (textSize * 1.18f).toInt()) * density).toInt()
        tv.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemSize)
        tv.gravity = Gravity.CENTER
        tv.textAlignment = TextView.TEXT_ALIGNMENT_CENTER
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, (textSize * 0.72f).coerceIn(22f, 28f))
        tv.includeFontPadding = false
        tv.setTextColor(if (darkTheme) Color.WHITE else Color.BLACK)
        tv.isFocusable = true
        tv.isClickable = true
        return EmojiViewHolder(tv)
    }

    override fun onBindViewHolder(holder: EmojiViewHolder, position: Int) {
        val rawEmoji = items[position]
        val emoji = EmojiData.applySkinTone(rawEmoji, skinTone)
        holder.textView.text = emoji
        holder.textView.contentDescription = "Insert ${emoji}"
        holder.textView.setOnClickListener {
            clickListener.emojiClick(emoji)
        }
        holder.textView.setOnLongClickListener {
            if (rawEmoji.any { it.code in 0x1F466..0x1F9FF }) {
                EmojiData.setSkinTone(context, nextTone(skinTone))
                skinTone = EmojiData.skinTone(context)
                notifyItemChanged(position)
                true
            } else false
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

    private fun nextTone(current: String): String = when (current) {
        "" -> "\uD83C\uDFFB"
        "\uD83C\uDFFB" -> "\uD83C\uDFFC"
        "\uD83C\uDFFC" -> "\uD83C\uDFFD"
        "\uD83C\uDFFD" -> "\uD83C\uDFFE"
        "\uD83C\uDFFE" -> "\uD83C\uDFFF"
        else -> ""
    }

    class EmojiViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val textView: TextView = itemView as TextView
    }
}
