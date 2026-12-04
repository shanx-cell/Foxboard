package unicode.sinhala.keyboard.clipboard

import android.graphics.Color
import android.graphics.Typeface
import android.content.res.ColorStateList
import android.util.Patterns
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import unicode.sinhala.com.R

class ClipboardAdapter(
    private val onItemClick: (ClipboardItem) -> Unit,
    private val onItemLongClick: (ClipboardItem) -> Unit,
    private val darkTheme: Boolean
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private data class Row(val item: ClipboardItem? = null, val header: String? = null) {
        val key: String get() = item?.let { "item:${it.id}" } ?: "header:$header"
    }

    private val items = mutableListOf<ClipboardItem>()
    private var rows: List<Row> = emptyList()
    private var selectedId: String? = null
    private var showSections = false

    init {
        setHasStableIds(true)
    }

    fun submitList(
        newList: List<ClipboardItem>,
        sectionPinnedItems: Boolean = false,
        clearSelection: Boolean = false
    ) {
        val oldRows = rows
        items.clear()
        items.addAll(newList)
        showSections = sectionPinnedItems
        if (clearSelection) selectedId = null
        rows = buildRows()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldRows.size
            override fun getNewListSize() = rows.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldRows[oldItemPosition].key == rows[newItemPosition].key
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldRows[oldItemPosition] == rows[newItemPosition]
        })
        diff.dispatchUpdatesTo(this)
    }

    private fun buildRows(): List<Row> {
        selectedId?.let { id -> items.firstOrNull { it.id == id }?.let { return listOf(Row(item = it)) } }
        if (!showSections || items.none { it.isPinned }) return items.map { Row(item = it) }
        val pinned = items.filter { it.isPinned }
        val others = items.filterNot { it.isPinned }
        return buildList {
            if (pinned.isNotEmpty()) {
                add(Row(header = "Pinned"))
                pinned.forEach { add(Row(item = it)) }
            }
            if (others.isNotEmpty()) {
                add(Row(header = if (pinned.isNotEmpty()) "Others" else ""))
                others.forEach { add(Row(item = it)) }
            }
        }
    }

    fun clearSelection() {
        if (selectedId == null) return
        val oldRows = rows
        selectedId = null
        rows = buildRows()
        dispatchDiff(oldRows, rows)
    }

    private fun selectItem(item: ClipboardItem) {
        if (selectedId == item.id) return
        val oldRows = rows
        selectedId = item.id
        rows = buildRows()
        dispatchDiff(oldRows, rows)
    }

    private fun dispatchDiff(oldRows: List<Row>, newRows: List<Row>) {
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldRows.size
            override fun getNewListSize() = newRows.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldRows[oldItemPosition].key == newRows[newItemPosition].key
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldRows[oldItemPosition] == newRows[newItemPosition]
        })
        diff.dispatchUpdatesTo(this)
    }

    override fun getItemId(position: Int): Long = rows[position].key.hashCode().toLong()
    override fun getItemViewType(position: Int): Int = if (rows[position].item == null) TYPE_HEADER else TYPE_ITEM
    override fun getItemCount(): Int = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == TYPE_HEADER) {
            val header = TextView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(parent, 34))
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(parent, 8), 0, dp(parent, 8), 0)
                setTextColor(if (darkTheme) Color.WHITE else Color.rgb(32, 33, 36))
                textSize = 12f
            }
            return HeaderHolder(header)
        }
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_clipboard_entry, parent, false)
        return ItemHolder(view)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        (holder.itemView.layoutParams as? StaggeredGridLayoutManager.LayoutParams)?.isFullSpan =
            holder is HeaderHolder
        if (holder is HeaderHolder) holder.bind(row.header.orEmpty())
        else if (holder is ItemHolder) row.item?.let(holder::bind)
    }

    private fun dp(parent: ViewGroup, value: Int) =
        (value * parent.resources.displayMetrics.density).toInt()

    private inner class HeaderHolder(private val text: TextView) : RecyclerView.ViewHolder(text) {
        fun bind(label: String) {
            text.text = label
            if (label.isNotEmpty()) {
                text.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            text.visibility = if (label.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private inner class ItemHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvText: TextView = itemView.findViewById(R.id.tv_clip_text)
        private val tvType: ImageView = itemView.findViewById(R.id.tv_clip_type)
        private val actions: View = itemView.findViewById(R.id.clip_actions)
        private val actionOne: ImageView = itemView.findViewById(R.id.tv_clip_action_one)
        private val actionTwo: ImageView = itemView.findViewById(R.id.tv_clip_action_two)

        fun bind(item: ClipboardItem) {
            val displayText = item.text
            tvText.text = displayText
            if (!darkTheme) {
                val foreground = ColorStateList.valueOf(Color.rgb(32, 33, 36))
                tvText.setTextColor(Color.rgb(32, 33, 36))
                tvType.imageTintList = foreground
                actionOne.imageTintList = ColorStateList.valueOf(Color.WHITE)
                actionTwo.imageTintList = ColorStateList.valueOf(Color.WHITE)
            }
            val clipText = displayText.trim()
            val isUrl = Patterns.WEB_URL.matcher(clipText).matches()
            val isPhone = !isUrl && clipText.matches(Regex("[+0-9][0-9 ().-]{6,}"))
            val density = itemView.resources.displayMetrics.density
            fun dp(value: Int) = (value * density).toInt()
            tvType.visibility = if (isUrl || isPhone) View.VISIBLE else View.GONE
            if (isUrl || isPhone) {
                tvType.setImageResource(
                    if (isUrl) R.drawable.ic_clipboard_link else R.drawable.ic_clipboard_phone
                )
            }
            actions.visibility = if (isUrl || isPhone) View.VISIBLE else View.GONE
            val textLayout = tvText.layoutParams as FrameLayout.LayoutParams
            textLayout.gravity = if (isUrl || isPhone) {
                Gravity.TOP or Gravity.START
            } else {
                Gravity.CENTER_VERTICAL
            }
            tvText.layoutParams = textLayout
            tvText.setPadding(
                dp(if (isUrl || isPhone) 32 else 10), dp(10),
                dp(10), dp(if (isUrl || isPhone) 42 else 10)
            )
            actionOne.setImageResource(
                if (isUrl) R.drawable.ic_clipboard_open else R.drawable.ic_clipboard_phone
            )
            actionTwo.visibility = if (isPhone) View.VISIBLE else View.GONE
            actionTwo.setImageResource(R.drawable.ic_clipboard_message)
            itemView.isSelected = selectedId == item.id
            itemView.setOnClickListener { onItemClick(item) }
            itemView.setOnLongClickListener {
                selectItem(item)
                onItemLongClick(item)
                true
            }
        }
    }

    companion object {
        const val TYPE_HEADER = 0
        const val TYPE_ITEM = 1
    }
}
