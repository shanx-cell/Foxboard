package unicode.sinhala.keyboard

/** Text-style options shown in the keyboard toolbar. Every listed preset is available. */
object TextStylePresets {
    data class Preset(val label: String, val preview: String, val uppercaseBase: Int? = null, val lowercaseBase: Int? = null, val prefix: String = "", val suffix: String = "")

    val all = listOf(
        Preset("Bold", "𝐀𝐛𝐜", 0x1D400, 0x1D41A),
        Preset("Italic", "𝘈𝘣𝘤", 0x1D434, 0x1D44E),
        Preset("Bold Italic", "𝑨𝒃𝒄", 0x1D468, 0x1D482),
        Preset("Script", "𝒜𝒷𝒸", 0x1D49C, 0x1D4B6),
        Preset("Bold Script", "𝓐𝓫𝓬", 0x1D4D0, 0x1D4EA),
        Preset("Fraktur", "𝔄𝔟𝔠", 0x1D504, 0x1D51E),
        Preset("Double", "𝔸𝕓𝕔", 0x1D538, 0x1D552),
        Preset("Sans", "𝖠𝖻𝖼", 0x1D5A0, 0x1D5BA),
        Preset("Sans Bold", "𝗔𝗯𝗰", 0x1D5D4, 0x1D5EE),
        Preset("Sans Italic", "𝘈𝘣𝘤", 0x1D608, 0x1D622),
        Preset("Mono", "𝙰𝚋𝚌", 0x1D670, 0x1D68A),
        Preset("Circle", "Ⓐⓑⓒ"),
        Preset("Stars", "✦ A b c ✦", prefix = "✦ ", suffix = " ✦"),
        Preset("Floral", "❀ A b c ❀", prefix = "❀ ", suffix = " ❀"),
        Preset("Hearts", "♡ A b c ♡", prefix = "♡ ", suffix = " ♡")
    )

    fun transform(text: String, index: Int): String {
        val preset = all.getOrNull(index) ?: return text
        val converted = buildString {
            var offset = 0
            while (offset < text.length) {
                val cp = Character.codePointAt(text, offset)
                val mapped = mapCodePoint(cp, preset)
                append(String(Character.toChars(mapped)))
                offset += Character.charCount(cp)
            }
        }
        return preset.prefix + converted + preset.suffix
    }

    private fun mapCodePoint(cp: Int, preset: Preset): Int {
        val upper = preset.uppercaseBase
        val lower = preset.lowercaseBase
        if (upper != null && cp in 'A'.code..'Z'.code) return upper + cp - 'A'.code
        if (lower != null && cp in 'a'.code..'z'.code) return lower + cp - 'a'.code
        if (preset.label == "Circle") {
            if (cp in 'A'.code..'Z'.code) return 0x24B6 + cp - 'A'.code
            if (cp in 'a'.code..'z'.code) return 0x24D0 + cp - 'a'.code
        }
        return cp
    }
}
