package unicode.sinhala.keyboard

/** Decorative wrappers used by the Stylish Decorations panel. */
object DecorationPresets {
    data class Preset(
        val label: String,
        val preview: String,
        val prefix: String,
        val suffix: String,
        val locked: Boolean = false
    )

    val all = listOf(
        Preset("Sparkles", "✦ Abc ✦", "✦ ", " ✦"),
        Preset("Stars", "★ Abc ★", "★ ", " ★"),
        Preset("Waves", "~ Abc ~", "~ ", " ~", locked = true),
        Preset("Hearts", "♡ Abc ♡", "♡ ", " ♡", locked = true),
        Preset("Flowers", "❀ Abc ❀", "❀ ", " ❀", locked = true),
        Preset("Cute", "(｡･ω･｡)ﾉ♡ Abc", "(｡･ω･｡)ﾉ♡ ", "", locked = true),
        Preset("Bows", "୨୧ Abc ୨୧", "୨୧ ", " ୨୧", locked = true),
        Preset("Clouds", "☁ Abc ☁", "☁ ", " ☁", locked = true),
        Preset("Music", "♫ Abc ♫", "♫ ", " ♫", locked = true),
        Preset("Crowns", "♛ Abc ♛", "♛ ", " ♛", locked = true),
        Preset("Brackets", "『Abc』", "『", "』", locked = true),
        Preset("Sparkle Heart", "⋆｡°✩ Abc", "⋆｡°✩ ", "", locked = true)
    )

    fun transform(text: String, index: Int): String {
        val preset = all.getOrNull(index) ?: return text
        return preset.prefix + text + preset.suffix
    }
}
