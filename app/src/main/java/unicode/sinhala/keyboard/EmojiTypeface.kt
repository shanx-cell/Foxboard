package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Typeface
import java.io.File
import java.io.IOException
import org.brotli.dec.BrotliInputStream
import unicode.sinhala.com.BuildConfig

/** Shared typeface for emoji-only views; regular keyboard text keeps its existing typeface. */
internal object EmojiTypeface {
    private const val ASSET_PATH = "emoji/NotoColorEmoji.ttf.br"
    private const val CACHE_FILE_PREFIX = "NotoColorEmoji-"

    @Volatile
    private var cachedTypeface: Typeface? = null

    fun get(context: Context): Typeface {
        cachedTypeface?.let { return it }
        return synchronized(this) {
            cachedTypeface ?: Typeface.createFromFile(fontFile(context)).also {
                cachedTypeface = it
            }
        }
    }

    private fun fontFile(context: Context): File {
        val cache = context.applicationContext.cacheDir
        val font = File(cache, "$CACHE_FILE_PREFIX${BuildConfig.VERSION_CODE}.ttf")
        if (font.isFile && font.length() > 0L) return font

        val temporary = File(cache, "${font.name}.tmp")
        temporary.delete()
        try {
            context.applicationContext.assets.open(ASSET_PATH).use { compressed ->
                BrotliInputStream(compressed).use { decoded ->
                    temporary.outputStream().use { output -> decoded.copyTo(output) }
                }
            }
            if (font.exists() && !font.delete()) {
                throw IOException("Could not replace cached emoji font")
            }
            if (!temporary.renameTo(font)) {
                throw IOException("Could not finalize cached emoji font")
            }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
        return font
    }
}
