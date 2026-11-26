package unicode.sinhala.keyboard

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import unicode.sinhala.com.BuildConfig
import unicode.sinhala.keyboard.ui.MainScreen
import unicode.sinhala.keyboard.ui.theme.UnicodeSinhalaTheme

class MainActivity : AppCompatActivity() {

    private lateinit var inputMethodManager: InputMethodManager
    private var isKeyboardEnabled by mutableStateOf(false)
    private var isKeyboardSelected by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)

        super.onCreate(savedInstanceState)

        inputMethodManager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager

        updateUIState()

        setContent {
            UnicodeSinhalaTheme {
                MainScreen(
                    isKeyboardEnabled = isKeyboardEnabled,
                    isKeyboardSelected = isKeyboardSelected,
                    onEnableKeyboard = {
                        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    },
                    onSelectKeyboard = {
                        inputMethodManager.showInputMethodPicker()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateUIState()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            updateUIState()
        }
    }

    private fun updateUIState() {
        isKeyboardEnabled = checkIfKeyboardEnabled()
        isKeyboardSelected = checkIfKeyboardSelected()
    }

    private fun checkIfKeyboardEnabled(): Boolean {
        val packageLocal = BuildConfig.APPLICATION_ID
        for (inputMethodInfo in inputMethodManager.enabledInputMethodList) {
            if (inputMethodInfo.packageName == packageLocal) {
                return true
            }
        }
        return false
    }

    private fun checkIfKeyboardSelected(): Boolean {
        val defaultIME = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return defaultIME != null && defaultIME.contains(BuildConfig.APPLICATION_ID)
    }

}
