package unicode.sinhala.keyboard

/** Decorative wrappers used by the Stylish Decorations panel. */
object DecorationPresets {
    data class Preset(
        val label: String,
        val preview: String,
        val prefix: String,
        val suffix: String
    )

    val all = listOf(
        Preset("Sparkles", "✦ Abc ✦", "✦ ", " ✦"),
        Preset("Stars", "★ Abc ★", "★ ", " ★"),
        Preset("Waves", "~ Abc ~", "~ ", " ~"),
        Preset("Hearts", "♡ Abc ♡", "♡ ", " ♡"),
        Preset("Flowers", "❀ Abc ❀", "❀ ", " ❀"),
        Preset("Cute", "(｡･ω･｡)ﾉ♡ Abc", "(｡･ω･｡)ﾉ♡ ", ""),
        Preset("Bows", "୨୧ Abc ୨୧", "୨୧ ", " ୨୧"),
        Preset("Clouds", "☁ Abc ☁", "☁ ", " ☁"),
        Preset("Music", "♫ Abc ♫", "♫ ", " ♫"),
        Preset("Crowns", "♛ Abc ♛", "♛ ", " ♛"),
        Preset("Brackets", "『Abc』", "『", "』"),
        Preset("Sparkle Heart", "⋆｡°✩ Abc", "⋆｡°✩ ", ""),
        Preset("Moonlight", "☾ Abc ✨", "☾ ", " ✨"),
        Preset("Petals", "✿ Abc ❀", "✿ ", " ❀")
    )

    fun transform(text: String, index: Int): String {
        val preset = all.getOrNull(index) ?: return text
        return preset.prefix + text + preset.suffix
    }
}
