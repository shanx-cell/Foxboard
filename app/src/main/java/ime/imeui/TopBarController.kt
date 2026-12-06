package ime.imeui

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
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
    private val suggestionTextViews: List<TextView> = listOf(
        R.id.suggestion_1,
        R.id.suggestion_2,
        R.id.suggestion_3
    ).mapNotNull { id -> suggestionContainer?.findViewById(id) }
    private val emojiGroup: View? = suggestionContainer?.findViewById(R.id.emoji_suggestion_group)
    private val emojiTextViews: List<TextView> = listOf(
        R.id.emoji_suggestion_1, R.id.emoji_suggestion_2, R.id.emoji_suggestion_3
    ).mapNotNull { id -> suggestionContainer?.findViewById(id) }
    private val dividers: List<View> = (suggestionContainer as? ViewGroup)?.let { root ->
        (0 until root.childCount).map { root.getChildAt(it) }.filter { it !is TextView && it !is LinearLayout }
    }.orEmpty()
    private var menuOpen = false
    private var incognitoModeEnabled = false

    private fun applyColors(tv: TextView?) {
        if (tv == null) return
        tv.setTextColor(if (darkTheme) Color.WHITE else Color.BLACK)
    }

    fun showNormal() {
        setSuggestionLayout(compact = false)
        (suggestionContainer as? LinearLayout)?.gravity = Gravity.CENTER_VERTICAL
        chipClipboardSuggestion?.visibility = View.GONE
        emojiGroup?.visibility = View.GONE
        emojiTextViews.forEach { it.visibility = View.GONE }
        suggestionContainer?.visibility = View.GONE
        setToolbarButtonsVisible(!menuOpen)
        setMenuToggleVisible(true)
        setDividersVisible(false)
    }

    fun setIncognitoModeEnabled(enabled: Boolean) {
        incognitoModeEnabled = enabled
        if (enabled) {
            chipClipboardSuggestion?.visibility = View.GONE
            suggestionTextViews.forEach { it.visibility = View.GONE }
            emojiGroup?.visibility = View.GONE
            emojiTextViews.forEach { it.visibility = View.GONE }
            suggestionContainer?.visibility = View.GONE
            setToolbarButtonsVisible(true)
            // Keep all toolbar controls accessible while Incognito suppresses suggestions.
            setMenuToggleVisible(true)
            setDividersVisible(false)
        } else {
            showNormal()
        }
    }

    fun setMenuOpen(open: Boolean) {
        val changed = menuOpen != open
        menuOpen = open
        if (changed) animateMenuToggle(open)
        if (open) {
            chipClipboardSuggestion?.visibility = View.GONE
            suggestionContainer?.visibility = View.GONE
            setToolbarButtonsVisible(true)
            setMenuToggleVisible(true)
            setDividersVisible(false)
        } else {
            showNormal()
        }
    }

    private fun animateMenuToggle(open: Boolean) {
        val icon = menuToggle as? ImageView ?: return
        icon.animate().cancel()
        icon.alpha = 1f
        icon.rotation = 0f
        icon.animate()
            .alpha(0f)
            .rotation(if (open) 45f else -45f)
            .setDuration(110L)
            .withEndAction {
                if (menuOpen != open) return@withEndAction
                icon.setImageResource(if (open) R.drawable.ic_menu_close else R.drawable.ic_menu_grid)
                icon.contentDescription = icon.context.getString(
                    if (open) R.string.keyboard_a11y_close_menu else R.string.keyboard_a11y_menu_button
                )
                icon.rotation = if (open) -45f else 45f
                icon.animate().alpha(1f).rotation(0f).setDuration(150L).start()
            }
            .start()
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
        if (menuOpen || !IncognitoModePolicy.canShowSuggestions(incognitoModeEnabled) || text.isBlank()) return
        setSuggestionLayout(compact = false)
        (suggestionContainer as? LinearLayout)?.gravity = Gravity.CENTER
        suggestionTextViews.forEach { it.visibility = View.GONE }
        emojiGroup?.visibility = View.GONE
        emojiTextViews.forEach { it.visibility = View.GONE }
        suggestionContainer?.visibility = View.VISIBLE
        setToolbarButtonsVisible(false)
        setMenuToggleVisible(false)
        setDividersVisible(false)

        chipClipboardSuggestion?.let { chip ->
            chip.text = text.replace(Regex("\\s+"), " ").trim()
            chip.visibility = View.VISIBLE
            chip.animate().cancel()
            chip.alpha = 0f
            chip.scaleX = 0.96f
            chip.scaleY = 0.96f
            chip.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140L).start()
            chip.setOnClickListener {
                if (onClick(text)) chip.visibility = View.GONE
            }
        }
    }

    fun hideClipboardSuggestion() {
        showNormal()
    }

    fun dismissClipboardSuggestionIfVisible() {
        if (chipClipboardSuggestion?.visibility == View.VISIBLE) showNormal()
    }

    fun showSuggestions(
        suggestions: List<String>,
        suggestionTextViews: List<TextView>,
        emojiSuggestions: List<String> = emptyList(),
        onClick: (String) -> Unit,
        onEmojiClick: (String) -> Unit = {}
    ) {
        if (menuOpen || !IncognitoModePolicy.canShowSuggestions(incognitoModeEnabled)) return
        if (chipClipboardSuggestion?.visibility == View.VISIBLE) {
            if (suggestions.any { it.isNotEmpty() } || emojiSuggestions.any { it.isNotEmpty() }) chipClipboardSuggestion?.visibility = View.GONE
            else return
        }

        (suggestionContainer as? LinearLayout)?.gravity = Gravity.CENTER_VERTICAL
        setSuggestionLayout(compact = false, expandedWeight = 7f)
        setToolbarButtonsVisible(false)
        setMenuToggleVisible(false)
        suggestionContainer?.visibility = View.VISIBLE
        dividers.forEachIndexed { index, divider ->
            val left = suggestionTextViews.getOrNull(index)?.let { suggestions.getOrNull(index).orEmpty().isNotEmpty() } == true
            val right = suggestionTextViews.getOrNull(index + 1)?.let { suggestions.getOrNull(index + 1).orEmpty().isNotEmpty() } == true
            divider.visibility = if (left && right) View.VISIBLE else View.GONE
        }
        emojiTextViews.forEachIndexed { index, tv ->
            val emoji = emojiSuggestions.getOrNull(index).orEmpty()
            tv.text = emoji
            tv.contentDescription = if (emoji.isEmpty()) "" else "Suggested emoji $emoji"
            tv.visibility = if (emoji.isEmpty()) View.GONE else View.VISIBLE
            tv.setOnClickListener { if (emoji.isNotEmpty()) onEmojiClick(emoji) }
        }
        emojiGroup?.visibility = if (emojiSuggestions.isEmpty()) View.GONE else View.VISIBLE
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

    private fun setSuggestionLayout(compact: Boolean, expandedWeight: Float = 1f) {
        val view = suggestionContainer ?: return
        val params = view.layoutParams as? LinearLayout.LayoutParams ?: return
        val width = if (compact) ViewGroup.LayoutParams.WRAP_CONTENT else 0
        val weight = if (compact) 0f else expandedWeight
        if (params.width != width || params.weight != weight) {
            params.width = width
            params.weight = weight
            view.layoutParams = params
        }
    }
}
