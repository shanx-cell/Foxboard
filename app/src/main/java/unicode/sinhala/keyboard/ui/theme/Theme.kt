package unicode.sinhala.keyboard.ui.theme

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

const val SETTINGS_BLACK_MODE_KEY = "settings_black_mode_enabled"

private val BlackColorScheme = darkColorScheme(
    primary = Color(0xFF55D3C7),
    onPrimary = Color(0xFF06211F),
    secondary = Color(0xFF78DED4),
    onSecondary = Color(0xFF082321),
    tertiary = Color(0xFFA6E9E1),
    background = Color(0xFF070B0C),
    onBackground = Color(0xFFEEF5F3),
    surface = Color(0xFF131A1B),
    onSurface = Color(0xFFEAF2F0),
    surfaceVariant = Color(0xFF202A2B),
    onSurfaceVariant = Color(0xFFA7B6B4),
    outline = Color(0xFF536260),
    outlineVariant = Color(0xFF2C3938),
    error = Color(0xFFFFB4AB)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF168D87),
    onPrimary = Color.White,
    secondary = Color(0xFF087F78),
    onSecondary = Color.White,
    tertiary = Color(0xFF43AFA5),
    background = Color(0xFFF4F8F7),
    onBackground = Color(0xFF1B2928),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B2928),
    surfaceVariant = Color(0xFFE9F1F0),
    onSurfaceVariant = Color(0xFF667876),
    outline = Color(0xFFC4D1CF),
    outlineVariant = Color(0xFFDFE8E6),
    error = Color(0xFFBA1A1A)
)

@Composable
fun UnicodeSinhalaTheme(
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDarkTheme = isSystemInDarkTheme()
    val preferences = remember(context) {
        context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    }
    var storedBlackMode by remember(preferences, systemDarkTheme) {
        mutableStateOf(preferences.getBoolean(SETTINGS_BLACK_MODE_KEY, systemDarkTheme))
    }

    DisposableEffect(preferences, systemDarkTheme) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
            if (key == SETTINGS_BLACK_MODE_KEY) {
                storedBlackMode = sharedPreferences.getBoolean(SETTINGS_BLACK_MODE_KEY, systemDarkTheme)
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val useDarkTheme = darkTheme ?: storedBlackMode
    val colorScheme = if (useDarkTheme) BlackColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !useDarkTheme
                isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
