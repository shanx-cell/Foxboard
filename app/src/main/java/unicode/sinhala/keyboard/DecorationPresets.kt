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
        Preset("Moon and stars", "Abc─⃞🌙⃘̬ٜٜٜ͠✨⃘̬͞⃝⭐》", "", "─⃞🌙⃘̬ٜٜٜ͠✨⃘̬͞⃝⭐》"),
        Preset("Flowers and butterfly", "Abc─⃞🌸⃘̬ٜٜٜ͠🍃⃘̬͞⃝🦋》", "", "─⃞🌸⃘̬ٜٜٜ͠🍃⃘̬͞⃝🦋》"),
        Preset("Butterfly sparkle", "⋆｡°✩ 🦋 Abc °˖ 🦋 ✩°｡⋆", "⋆｡°✩ 🦋 ˖°", "°˖ 🦋 ✩°｡⋆"),
        Preset("Honey and dove", "Abc─⃞🍯⃘̬ٜٜٜ͠🍬⃘̬͞⃝🕊️》", "", "─⃞🍯⃘̬ٜٜٜ͠🍬⃘̬͞⃝🕊️》"),
        Preset("Flower sparkle", "⋅⋆Abc•°❀", "⋅⋆", "•°❀"),
        Preset("Glitch", "҉ Abc ҉", "҉ ", " ҉"),
        Preset("Diamond stars", "Abc╾⃞◈⃘̬͞˚˚˚͠✦⃘̬͞⃝❖╼", "", "╾⃞◈⃘̬͞˚˚˚͠✦⃘̬͞⃝❖╼"),
        Preset("Sparkle frame", "✧･ﾟ: Abc :･ﾟ✧", "✧･ﾟ: ", " :･ﾟ✧"),
        Preset("Galaxy", "Abc╰⃝🌌⃘̬͠☾⃘̬͞⃝⭐✧", "", "╰⃝🌌⃘̬͠☾⃘̬͞⃝⭐✧"),
        Preset("Meteor", "Abc┊⃞🌠⃘̬͞☄⃘̬͠⃝✨❯", "", "┊⃞🌠⃘̬͞☄⃘̬͠⃝✨❯"),
        Preset("Moon crown", "〔☾ Abc ✦〕", "〔☾ ", " ✦〕"),
        Preset("Ornament", "༺Abc༻", "༺", "༻"),
        Preset("Flowers", "✿ Abc ❀", "✿ ", " ❀"),
        Preset("Random nature", "Abc─⃞🌙⃘̬ٜٜٜ͠✨⃘̬͞⃝🌌》", "", "─⃞🌙⃘̬ٜٜٜ͠✨⃘̬͞⃝🌌》")
    )

    fun transform(text: String, index: Int): String {
        val preset = all.getOrNull(index) ?: return text
        return preset.prefix + text + preset.suffix
    }
}
