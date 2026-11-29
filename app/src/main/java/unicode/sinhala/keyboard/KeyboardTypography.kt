package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import unicode.sinhala.com.R

/** The regular key-label face used by Flashboard. */
object KeyboardTypography {
    fun regular(context: Context): Typeface =
        ResourcesCompat.getFont(context, R.font.google_sans_text_regular)
            ?: Typeface.create("sans-serif", Typeface.NORMAL)
}
