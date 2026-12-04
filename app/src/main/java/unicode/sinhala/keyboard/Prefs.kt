package unicode.sinhala.keyboard

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

class Prefs(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    var layoutEnglish: Boolean
        get() = prefs.getBoolean("layout_english", true)
        set(value) = prefs.edit {putBoolean("layout_english", value)}

    var layoutWijesekara: Boolean
        get() = prefs.getBoolean("layout_wijesekara", false)
        set(value) = prefs.edit {putBoolean("layout_wijesekara", value)}

    var layoutSinglish: Boolean
        get() = prefs.getBoolean("layout_singlish", true)
        set(value) = prefs.edit {putBoolean("layout_singlish", value)}

    var automaticTheme: Boolean
        get() = prefs.getBoolean("automatic_theme", false)
        set(value) = prefs.edit {putBoolean("automatic_theme", value)}

    var darkTheme: Boolean
        get() = prefs.getString("keyboard_theme", "dark") != "light"
        set(value) = prefs.edit { putString("keyboard_theme", if (value) "dark" else "light") }

    var keyBorders: Boolean
        get() = prefs.getBoolean("key_borders", true)
        set(value) = prefs.edit {putBoolean("key_borders", value)}

    var sinhalaKeyLabels: Boolean
        get() = prefs.getBoolean("sinhala_key_labels", true)
        set(value) = prefs.edit {putBoolean("sinhala_key_labels", value)}

    var swipeToErase: Boolean
        get() = prefs.getBoolean("swipe_to_erase", true)
        set(value) = prefs.edit {putBoolean("swipe_to_erase", value)}

    var swipeToMoveCursor: Boolean
        get() = prefs.getBoolean("swipe_to_move_cursor", true)
        set(value) = prefs.edit {putBoolean("swipe_to_move_cursor", value)}

    var heightPercentage: Int
        get() = prefs.getInt("height_percentage", 100)
        set(value) = prefs.edit {putInt("height_percentage", value)}

    var textSize: Int
        get() = prefs.getInt("text_size", 28)
        set(value) = prefs.edit {putInt("text_size", value)}

    var vibration: Boolean
        get() = prefs.getBoolean("vibration", false)
        set(value) = prefs.edit {putBoolean("vibration", value)}

    var doubleSpacePeriod: Boolean
        get() = prefs.getBoolean("double_space_period", true)
        set(value) = prefs.edit {putBoolean("double_space_period", value)}

    var emojiQuickRowEnabled: Boolean
        get() = prefs.getBoolean("emoji_quick_row_enabled", true)
        set(value) = prefs.edit {putBoolean("emoji_quick_row_enabled", value)}

    fun getKeyboardLayout(): KeyboardLayout {
        return when {
            layoutEnglish -> KeyboardLayout.ENGLISH
            layoutSinglish -> KeyboardLayout.SINGLISH
            layoutWijesekara -> KeyboardLayout.WIJESEKARA
            else -> KeyboardLayout.ENGLISH
        }
    }

    companion object {
        fun getDoubleSpacePeriod(context: Context): Boolean {
            return context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
                .getBoolean("double_space_period", true)
        }

        fun getRowHeight(context: Context): Int {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            val percentage = prefs.getInt("height_percentage", 100)
            val baseDp = 50f
            val density = context.resources.displayMetrics.density
            val basePx = baseDp * density
            return (basePx * (percentage / 100f)).toInt()
        }

        fun getDarkTheme(context: Context): Boolean {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getString("keyboard_theme", "dark") != "light"
        }

        fun getAutomaticTheme(context: Context): Boolean {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getBoolean("automatic_theme", false)
        }

        fun getKeyBorders(context: Context): Boolean {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getBoolean("key_borders", true)
        }

        fun getEmojiQuickRowEnabled(context: Context): Boolean {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getBoolean("emoji_quick_row_enabled", true)
        }

        fun getEmojiQuickRowSize(context: Context): Int {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getInt("emoji_quick_row_size", 35).coerceIn(28, 48)
        }

        fun getEmojiPanelSize(context: Context): Int {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return normalizeEmojiPanelSize(prefs.getInt("emoji_panel_size", 30))
        }

        fun normalizeEmojiPanelSize(size: Int): Int = listOf(22, 26, 30)
            .minBy { kotlin.math.abs(it - size) }

        fun getDefaultEmojiTabType(context: Context): Int {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getInt("default_emoji_tab_type", 1).coerceIn(1, 2)
        }

        fun getSwipeToErase(context: Context): Boolean {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getBoolean("swipe_to_erase", true)
        }

        fun getSwipeToMoveCursor(context: Context): Boolean {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getBoolean("swipe_to_move_cursor", true)
        }

        fun getTextSize(context: Context): Int {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getInt("text_size", 28)
        }

        fun getKeyboardLayout(context: Context): KeyboardLayout {
            // Prefer the first enabled layout to maintain consistent cycling order
            val enabled = getEnabledLayouts(context)
            return enabled.firstOrNull() ?: KeyboardLayout.ENGLISH
        }

        // Persisted selected layout helpers
        fun getSelectedLayout(context: Context): KeyboardLayout {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            val selected = prefs.getString("selected_layout", null)
            val enabled = getEnabledLayouts(context)
            if (selected != null) {
                try {
                    val layout = KeyboardLayout.valueOf(selected)
                    if (enabled.contains(layout)) return layout
                } catch (t: Throwable) {
                    // ignore and fall back
                }
            }
            return enabled.firstOrNull() ?: KeyboardLayout.ENGLISH
        }

        fun setSelectedLayout(context: Context, layout: KeyboardLayout) {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            prefs.edit {putString("selected_layout", layout.name)}
        }

        fun getVibration(context: Context): Boolean {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            return prefs.getBoolean("vibration", false)
        }

        // New helper: return the list of enabled layouts in priority order
        fun getEnabledLayouts(context: Context): List<KeyboardLayout> {
            val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            val enabled = mutableListOf<KeyboardLayout>()
            if (prefs.getBoolean("layout_english", true)) enabled.add(KeyboardLayout.ENGLISH)
            if (prefs.getBoolean("layout_singlish", true)) enabled.add(KeyboardLayout.SINGLISH)
            if (prefs.getBoolean("layout_wijesekara", false)) enabled.add(KeyboardLayout.WIJESEKARA)
            // Ensure at least English is available
            if (enabled.isEmpty()) enabled.add(KeyboardLayout.ENGLISH)
            return enabled
        }
    }
}
