package ime.imeui

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import unicode.sinhala.com.R

class TopBarController(
    private val suggestionContainer: View?,
    private val toolbarButtons: List<View>,
    private val darkTheme: Boolean = false,
    private val menuToggle: View? = null
) {

    private val chipClipboardSuggestion: TextView? = suggestionContainer?.findViewById(R.id.chip_clipboard_suggestion)
    private val dividers: List<View> = (suggestionContainer as? ViewGroup)?.let { root ->
        (0 until root.childCount).map { root.getChildAt(it) }.filter { it !is TextView }
    }.orEmpty()
    private var menuOpen = false

    private fun applyColors(tv: TextView?) {
        if (tv == null) return
        tv.setTextColor(if (darkTheme) Color.WHITE else Color.BLACK)
    }

    fun showNormal() {
        setSuggestionWeight(1f)
        chipClipboardSuggestion?.visibility = View.GONE
        suggestionContainer?.visibility = View.GONE
        setToolbarButtonsVisible(!menuOpen)
        setMenuToggleVisible(true)
        setDividersVisible(false)
    }

    fun setMenuOpen(open: Boolean) {
        menuOpen = open
        if (open) {
            chipClipboardSuggestion?.visibility = View.GONE
            suggestionContainer?.visibility = View.GONE
            setToolbarButtonsVisible(false)
            setMenuToggleVisible(true)
            setDividersVisible(false)
        } else {
            showNormal()
        }
    }

    private fun setToolbarButtonsVisible(visible: Boolean) {
        val visibility = if (visible) View.VISIBLE else View.GONE
        toolbarButtons.mapNotNull { it.parent as? View }
            .distinct()
            .forEach { it.visibility = visibility }
    }

    private fun setMenuToggleVisible(visible: Boolean) {
        (menuToggle?.parent as? View)?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun setDividersVisible(visible: Boolean) {
        val visibility = if (visible) View.VISIBLE else View.GONE
        dividers.forEach { it.visibility = visibility }
    }

    fun showClipboardSuggestion(text: String, onClick: (String) -> Boolean) {
        if (menuOpen || text.isBlank()) return
        // The copied-text chip temporarily occupies the complete toolbar area.
        setSuggestionWeight(7f)
        suggestionContainer?.visibility = View.VISIBLE
        setToolbarButtonsVisible(false)
        setMenuToggleVisible(false)
        setDividersVisible(false)

        chipClipboardSuggestion?.let { chip ->
            chip.text = chip.context.getString(R.string.clipboard_suggestion_paste, text.replace("\n", " "))
            chip.visibility = View.VISIBLE
            chip.setOnClickListener {
                if (onClick(text)) chip.visibility = View.GONE
            }
        }
    }

    fun hideClipboardSuggestion() {
        showNormal()
    }

    fun showSuggestions(suggestions: List<String>, suggestionTextViews: List<TextView>, onClick: (String) -> Unit) {
        if (menuOpen) return
        if (chipClipboardSuggestion?.visibility == View.VISIBLE) {
            if (suggestions.any { it.isNotEmpty() }) chipClipboardSuggestion?.visibility = View.GONE
            else return
        }

        setToolbarButtonsVisible(false)
        setMenuToggleVisible(false)
        setSuggestionWeight(7f)
        suggestionContainer?.visibility = View.VISIBLE
        setDividersVisible(true)
        for (i in 0 until 3) {
            val tv = suggestionTextViews.getOrNull(i)
            val text = suggestions.getOrNull(i).orEmpty()
            if (tv != null) {
                applyColors(tv)
                tv.text = text
                tv.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
                tv.setOnClickListener { if (text.isNotEmpty()) onClick(text) }
            }
        }
    }

    private fun setSuggestionWeight(weight: Float) {
        val view = suggestionContainer ?: return
        val params = view.layoutParams as? LinearLayout.LayoutParams ?: return
        if (params.weight != weight) {
            params.weight = weight
            view.layoutParams = params
        }
    }
}
