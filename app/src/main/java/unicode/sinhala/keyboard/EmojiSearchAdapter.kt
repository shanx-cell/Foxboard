package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Compact horizontal results used by the dedicated emoji-search screen. */
class EmojiSearchAdapter(
    private val context: Context,
    private val clickListener: KeyboardView.ClickListener,
    private val darkTheme: Boolean
) : RecyclerView.Adapter<EmojiSearchAdapter.ResultViewHolder>() {

    private var emojis: List<String> = emptyList()

    fun submitEmojis(values: List<String>) {
        emojis = values.toList()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ResultViewHolder {
        val density = context.resources.displayMetrics.density
        val textView = TextView(context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                marginStart = (2f * density).toInt()
                marginEnd = (2f * density).toInt()
            }
            setPadding((5f * density).toInt(), 0, (5f * density).toInt(), 0)
            typeface = EmojiTypeface.get(context)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            setTextColor(if (darkTheme) Color.WHITE else Color.BLACK)
            isFocusable = true
            isClickable = true
        }
        return ResultViewHolder(textView)
    }

    override fun onBindViewHolder(holder: ResultViewHolder, position: Int) {
        val rawEmoji = emojis[position]
        val emoji = EmojiData.applySkinTone(rawEmoji, EmojiData.skinTone(context))
        holder.textView.text = emoji
        holder.textView.contentDescription = "Insert $emoji"
        holder.textView.setOnClickListener { clickListener.emojiClick(emoji) }
    }

    override fun getItemCount(): Int = emojis.size

    class ResultViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)
}
