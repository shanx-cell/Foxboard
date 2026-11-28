package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Typeface

/** Shared typeface for emoji-only views; regular keyboard text keeps its existing typeface. */
internal object EmojiTypeface {
    private const val ASSET_PATH = "emoji/NotoColorEmoji.ttf"

    @Volatile
    private var cachedTypeface: Typeface? = null

    fun get(context: Context): Typeface {
        cachedTypeface?.let { return it }
        return synchronized(this) {
            cachedTypeface ?: Typeface.createFromAsset(
                context.applicationContext.assets,
                ASSET_PATH
            ).also { cachedTypeface = it }
        }
    }
}
