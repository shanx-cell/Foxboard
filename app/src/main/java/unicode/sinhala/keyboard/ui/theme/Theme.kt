package unicode.sinhala.keyboard.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = Blue,
    secondary = Yellow,
    tertiary = Light2,
    background = Night1,
    surface = Night2,
    onPrimary = Light1,
    onSecondary = Night1,
    onTertiary = Night1,
    onBackground = Light1,
    onSurface = Light1,
)

private val LightColorScheme = lightColorScheme(
    primary = Blue,
    secondary = Yellow,
    tertiary = Light2,
    background = GboardBgLight,
    surface = GboardKeyLight,
    onPrimary = Light1,
    onSecondary = Night1,
    onTertiary = Night1,
    onBackground = Night1,
    onSurface = Night1,
)

@Composable
fun UnicodeSinhalaTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = DarkColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.primary.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
