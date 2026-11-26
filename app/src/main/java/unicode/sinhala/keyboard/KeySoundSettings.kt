package unicode.sinhala.keyboard

import android.media.AudioManager
import kotlin.math.pow

internal enum class KeySoundCategory(
    val preferenceKey: String,
    val title: String,
    val systemEffect: Int
) {
    ALPHABET("key_sound_alphabet_enabled", "Alphabet keys", AudioManager.FX_KEYPRESS_STANDARD),
    NUMBER("key_sound_number_enabled", "Number keys", AudioManager.FX_KEYPRESS_STANDARD),
    SYMBOL("key_sound_symbol_enabled", "Symbol keys", AudioManager.FX_KEYPRESS_STANDARD),
    SPACEBAR("key_sound_spacebar_enabled", "Spacebar", AudioManager.FX_KEYPRESS_SPACEBAR),
    ENTER("key_sound_enter_enabled", "Enter / Return", AudioManager.FX_KEYPRESS_RETURN),
    BACKSPACE("key_sound_backspace_enabled", "Backspace", AudioManager.FX_KEYPRESS_DELETE),
    SPECIAL("key_sound_special_enabled", "Other special keys", AudioManager.FX_KEYPRESS_STANDARD)
}

internal object KeySoundSettings {
    const val MASTER_ENABLED_KEY = "key_sound_enabled"
    const val MASTER_ENABLED_DEFAULT = true
    const val VOLUME_KEY = "key_sound_volume"
    const val DEFAULT_VOLUME = 60
    const val CATEGORY_DEFAULT_ENABLED = true

    /** Maps the user-facing percentage to a raw sound-effect gain on a logarithmic dB scale. */
    fun volumeScalar(percent: Int): Float {
        val clamped = percent.coerceIn(0, 100)
        if (clamped == 0) return 0f
        val minimumDb = -24.0
        val decibels = minimumDb + (clamped / 100.0) * -minimumDb
        return 10.0.pow(decibels / 20.0).toFloat()
    }
}
