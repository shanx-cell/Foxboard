package unicode.sinhala.keyboard.clipboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.LinearLayout
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import unicode.sinhala.com.R

class ClipboardAdapter(
    private val onItemClick: (ClipboardItem) -> Unit,
    private val onItemLongClick: (ClipboardItem) -> Unit
) : RecyclerView.Adapter<ClipboardAdapter.ViewHolder>() {

    private val items = mutableListOf<ClipboardItem>()
    private var selectedId: String? = null

    fun submitList(newList: List<ClipboardItem>) {
        val oldItems = items.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldItems.size
            override fun getNewListSize() = newList.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldItems[oldItemPosition].id == newList[newItemPosition].id
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldItems[oldItemPosition] == newList[newItemPosition]
        })
        items.clear()
        items.addAll(newList)
        if (selectedId !in items.map { it.id }) selectedId = null
        diff.dispatchUpdatesTo(this)
    }

    fun clearSelection() {
        if (selectedId == null) return
        selectedId = null
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_clipboard_entry, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.bind(item)
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvText: TextView = itemView.findViewById(R.id.tv_clip_text)
        private val tvType: TextView = itemView.findViewById(R.id.tv_clip_type)
        private val actions: LinearLayout = itemView.findViewById(R.id.clip_actions)
        private val actionOne: TextView = itemView.findViewById(R.id.tv_clip_action_one)
        private val actionTwo: TextView = itemView.findViewById(R.id.tv_clip_action_two)

        fun bind(item: ClipboardItem) {
            tvText.text = item.text
            val isUrl = item.text.trim().startsWith("http://") || item.text.trim().startsWith("https://")
            val isPhone = item.text.trim().matches(Regex("[+0-9][0-9 ()-]{6,}"))
            val density = itemView.resources.displayMetrics.density
            fun dp(value: Int) = (value * density).toInt()
            tvType.visibility = if (isUrl || isPhone) View.VISIBLE else View.GONE
            tvType.text = when {
                isUrl -> "↗"
                isPhone -> "☎"
                else -> ""
            }
            actions.visibility = if (isUrl || isPhone) View.VISIBLE else View.GONE
            tvText.setPadding(
                dp(if (isUrl || isPhone) 42 else 12),
                dp(9),
                dp(if (isUrl || isPhone) 54 else 12),
                dp(9)
            )
            actionOne.text = if (isUrl) "↗" else "☎"
            actionTwo.visibility = if (isPhone) View.VISIBLE else View.GONE
            actionTwo.text = "✉"
            itemView.isSelected = selectedId == item.id
            itemView.setOnClickListener { onItemClick(item) }
            itemView.setOnLongClickListener {
                selectedId = item.id
                notifyDataSetChanged()
                onItemLongClick(item)
                true
            }
        }
    }
}
