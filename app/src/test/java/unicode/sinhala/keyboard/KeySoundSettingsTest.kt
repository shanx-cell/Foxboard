package unicode.sinhala.keyboard

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeySoundSettingsTest {
    @Test
    fun keyCategoriesUseAvailableAndroidSystemEffects() {
        assertEquals(AudioManager.FX_KEYPRESS_STANDARD, KeySoundCategory.ALPHABET.systemEffect)
        assertEquals(AudioManager.FX_KEYPRESS_STANDARD, KeySoundCategory.NUMBER.systemEffect)
        assertEquals(AudioManager.FX_KEYPRESS_STANDARD, KeySoundCategory.SYMBOL.systemEffect)
        assertEquals(AudioManager.FX_KEYPRESS_SPACEBAR, KeySoundCategory.SPACEBAR.systemEffect)
        assertEquals(AudioManager.FX_KEYPRESS_RETURN, KeySoundCategory.ENTER.systemEffect)
        assertEquals(AudioManager.FX_KEYPRESS_DELETE, KeySoundCategory.BACKSPACE.systemEffect)
        assertEquals(AudioManager.FX_KEYPRESS_STANDARD, KeySoundCategory.SPECIAL.systemEffect)
    }

    @Test
    fun categoryPreferencesAreUniqueAndEnabledByDefault() {
        val categories = KeySoundCategory.values()

        assertEquals(categories.size, categories.map { it.preferenceKey }.toSet().size)
        assertTrue(categories.all { KeySoundSettings.CATEGORY_DEFAULT_ENABLED })
    }

    @Test
    fun volumeScalarIsBoundedMonotonicAndMapsZeroToMute() {
        assertEquals(0f, KeySoundSettings.volumeScalar(-1), 0f)
        assertEquals(0f, KeySoundSettings.volumeScalar(0), 0f)
        assertTrue(KeySoundSettings.volumeScalar(25) > 0f)
        assertTrue(KeySoundSettings.volumeScalar(25) < KeySoundSettings.volumeScalar(50))
        assertTrue(KeySoundSettings.volumeScalar(50) < KeySoundSettings.volumeScalar(75))
        assertEquals(1f, KeySoundSettings.volumeScalar(100), 0f)
        assertEquals(1f, KeySoundSettings.volumeScalar(101), 0f)
    }
}
