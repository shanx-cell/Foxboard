package unicode.sinhala.keyboard

import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import unicode.sinhala.com.R
import unicode.sinhala.keyboard.Maps.keyLabelsLettersEnglish
import unicode.sinhala.keyboard.Maps.keyLabelsLettersEnglishShifted
import unicode.sinhala.keyboard.Maps.keyLabelsNumbers
import unicode.sinhala.keyboard.Maps.keyLabelsSpecialEnglish
import unicode.sinhala.keyboard.Maps.keyLabelsLettersWijesekara
import unicode.sinhala.keyboard.Maps.keyLabelsLettersWijesekaraShifted
import unicode.sinhala.keyboard.Maps.keyLabelsNumbersWijesekara
import unicode.sinhala.keyboard.Maps.keyLabelsSpecialWijesekaraSinhala
import unicode.sinhala.keyboard.Maps.keyLabelsSpecialWijesekaraSinhalaShifted
import unicode.sinhala.keyboard.Maps.singlishMap
import unicode.sinhala.keyboard.swaraSignMap
import unicode.sinhala.keyboard.Maps.symbolsMap
import unicode.sinhala.keyboard.Maps.symbolsMapShifted
import ime.suggest.SuggestionEngine
import ime.suggest.PersonalDictionaryStore
import ime.suggest.LanguageDetector
import ime.imeui.DebouncedInputHandler
import ime.imeui.IncognitoModePolicy
import ime.imeui.TopBarController
import ime.imeui.TextEditingUtils
import android.widget.TextView
import android.widget.Toast
import android.widget.EditText
import android.widget.LinearLayout
import androidx.compose.ui.semantics.text
import java.text.Normalizer
import java.util.Locale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import unicode.sinhala.keyboard.clipboard.ClipboardItem
import unicode.sinhala.keyboard.clipboard.ClipboardHistoryManager
import unicode.sinhala.keyboard.clipboard.commitClipboardItem
import androidx.core.content.edit
import androidx.core.content.ContextCompat
import androidx.core.net.toUri

class InputMethodService : android.inputmethodservice.InputMethodService(),
    KeyboardView.ClickListener, KeyboardView.SwipeListener, LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private lateinit var keyboardView: KeyboardView
    private lateinit var keyboardLayout: KeyboardLayout
    private var activeKeyboardThemeIsDark: Boolean? = null
    private var systemAudioManager: AudioManager? = null
    private var keySoundEnabled = false
    private var keySoundVolume = 60
    private val keySoundCategoryEnabled = mutableMapOf<KeySoundCategory, Boolean>()

    private var caps = false
    private var capsLock = false
    private var manualShiftOverride: Boolean? = null
    private var lastShiftTapAt = 0L
    private var lastSpaceTapAt = 0L


    private var keyboardSymbolsActive = false
    private var keyboardSymbolsSecondPage = false
    /** Tracks whether the current 123 panel session has produced a number/symbol. */
    private var numpadInputSinceOpened = false

    private var mComposing = ""
    private var tComposing = ""


    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private var capitalizationRefreshJob: Job? = null


    private var userInvokedInputMethodPicker = false

    private var suggestionEngine: SuggestionEngine? = null
    private val personalDictionary by lazy { PersonalDictionaryStore(this) }
    private var debouncer: DebouncedInputHandler? = null
    private var topBarController: TopBarController? = null
    private var suggestionTextViews: List<TextView> = emptyList()
    private var suggestionsEnabled = true
    private var incognitoModeEnabled = false
    private var suggestionRequestId = 0L
    private var activeTextStyle: Int = -1
    private var activeDecoration: Int = -1
    private var editorSelectionMode = false

    private val featureResultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ImeFeatureResultActivity.ACTION_VOICE_RESULT -> {
                    val phrase = intent.getStringExtra(ImeFeatureResultActivity.EXTRA_VALUE).orEmpty().trim()
                    val connection = currentInputConnection
                    if (phrase.isNotEmpty() && connection != null) {
                        connection.commitText(phrase, 1)
                        requestSuggestionsForToken(connection.getTextBeforeCursor(80, 0)?.toString().orEmpty().takeLastWhile { !it.isWhitespace() })
                    }
                }
                ImeFeatureResultActivity.ACTION_GIF_RESULT -> {
                    val value = intent.getStringExtra(ImeFeatureResultActivity.EXTRA_URI)
                    if (value != null) commitSelectedGif(Uri.parse(value))
                }
                ImeFeatureResultActivity.ACTION_ERROR -> {
                    Toast.makeText(this@InputMethodService, intent.getStringExtra(ImeFeatureResultActivity.EXTRA_VALUE) ?: "Feature unavailable", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Lifecycle and SavedStateRegistry support
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        Log.d("IME", "onCreate called")
        suggestionEngine = SuggestionEngine(this)
        // Initialize engine asynchronously
        serviceScope.launch {
            suggestionEngine?.initializeIfNeeded()
            suggestionEngine?.replacePersonalWords(personalDictionary.getWords())
        }
        debouncer = DebouncedInputHandler(serviceScope, 700L)
        registerFeatureResultReceiver()

        val preferences = getSharedPreferences("prefs", MODE_PRIVATE)
        activeTextStyle = preferences.getInt("active_text_style", -1)
        activeDecoration = preferences.getInt("active_decoration", -1)
        keySoundEnabled = preferences.getBoolean(
            KeySoundSettings.MASTER_ENABLED_KEY,
            KeySoundSettings.MASTER_ENABLED_DEFAULT
        )
        keySoundVolume = preferences.getInt(KeySoundSettings.VOLUME_KEY, KeySoundSettings.DEFAULT_VOLUME).coerceIn(0, 100)
        KeySoundCategory.values().forEach { category ->
            keySoundCategoryEnabled[category] = preferences.getBoolean(
                category.preferenceKey,
                KeySoundSettings.CATEGORY_DEFAULT_ENABLED
            )
        }
        systemAudioManager = getSystemService(AUDIO_SERVICE) as? AudioManager
        // The emoji catalogue is not needed to render the first keyboard frame.
        // Parse it off the IME main thread so opening the keyboard is not blocked by JSON I/O.
        serviceScope.launch(Dispatchers.IO) {
            EmojiData.ensureLoaded(applicationContext)
        }
        preferences.registerOnSharedPreferenceChangeListener(emojiStyleListener)
        registerClipboardListener()
    }

    override fun onDestroy() {
        try { unregisterReceiver(featureResultReceiver) } catch (_: IllegalArgumentException) {}
        unregisterClipboardListener()
        getSharedPreferences("prefs", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(emojiStyleListener)
        systemAudioManager = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
        serviceJob.cancel()
        Log.d("IME", "onDestroy called")
    }

    override fun onWindowShown() {
        super.onWindowShown()
        window?.window?.setVolumeControlStream(AudioManager.STREAM_SYSTEM)
    }

    override fun onWindowHidden() {
        window?.window?.setVolumeControlStream(AudioManager.USE_DEFAULT_STREAM_TYPE)
        super.onWindowHidden()
    }

    private var clipboardManager: ClipboardManager? = null
    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        onClipboardChanged()
    }

    private val emojiStyleListener = SharedPreferences.OnSharedPreferenceChangeListener { preferences, key ->
        KeySoundCategory.values().firstOrNull { it.preferenceKey == key }?.let { category ->
            keySoundCategoryEnabled[category] = preferences.getBoolean(
                key,
                KeySoundSettings.CATEGORY_DEFAULT_ENABLED
            )
        }
        when (key) {
            KeySoundSettings.MASTER_ENABLED_KEY -> keySoundEnabled = preferences.getBoolean(
                key,
                KeySoundSettings.MASTER_ENABLED_DEFAULT
            )
            KeySoundSettings.VOLUME_KEY -> keySoundVolume = preferences.getInt(key, KeySoundSettings.DEFAULT_VOLUME).coerceIn(0, 100)
            "keyboard_theme" -> if (::keyboardView.isInitialized && activeKeyboardThemeIsDark != Prefs.getDarkTheme(this)) {
                rebuildKeyboardForTheme(if (::keyboardLayout.isInitialized) keyboardLayout else Prefs.getSelectedLayout(this))
            }
            "key_borders" -> if (::keyboardView.isInitialized) {
                rebuildKeyboardForTheme(if (::keyboardLayout.isInitialized) keyboardLayout else Prefs.getSelectedLayout(this))
            }
            "height_percentage", "text_size" -> if (::keyboardView.isInitialized) {
                keyboardView.updateDimensions(
                    Prefs.getRowHeight(this),
                    Prefs.getTextSize(this)
                )
                keyboardView.refreshNumberRow()
            }
            "emoji_style" -> if (::keyboardView.isInitialized) keyboardView.refreshEmojiStyle()
            "emoji_panel_size" -> if (::keyboardView.isInitialized) keyboardView.refreshEmojiSize()
            "emoji_quick_row_enabled" -> if (::keyboardView.isInitialized) keyboardView.refreshQuickEmojiRowVisibility()
            "emoji_quick_row_size" -> if (::keyboardView.isInitialized) keyboardView.refreshQuickEmojiRow()
            "clipboard_suggestions_enabled" -> if (::keyboardView.isInitialized) checkAndShowRecentClipboardChip()
        }
    }

    private fun registerClipboardListener() {
        if (clipboardManager == null) {
            clipboardManager = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        }
        try {
            clipboardManager?.addPrimaryClipChangedListener(clipChangedListener)
        } catch (e: Exception) {
            Log.e("IME", "Failed to add primary clip listener", e)
        }
    }

    private fun unregisterClipboardListener() {
        try {
            clipboardManager?.removePrimaryClipChangedListener(clipChangedListener)
        } catch (e: Exception) {
            Log.e("IME", "Failed to remove primary clip listener", e)
        }
    }

    private fun onClipboardChanged() {
        if (!ClipboardHistoryManager.isEnabled(this)) return
        val clipData = clipboardManager?.primaryClip ?: return
        if (clipData.itemCount > 0) {
            val text = clipData.getItemAt(0).coerceToText(this)?.toString()
            if (!text.isNullOrBlank()) {
                val newClip = ClipboardHistoryManager.addClip(this, text)
                if (newClip != null) {
                    clipboardSuggestionDismissed = false
                    showClipboardChip(newClip)
                }
            }
        }
    }

    private var clipboardSuggestionDismissed = false
    private var clipboardChipRequestId = 0L

    private fun dismissClipboardPreviewOnInput() {
        clipboardSuggestionDismissed = true
        clipboardChipRequestId++
        topBarController?.dismissClipboardSuggestionIfVisible()
    }

    private fun checkAndShowRecentClipboardChip() {
        val requestId = ++clipboardChipRequestId
        serviceScope.launch(Dispatchers.IO) {
            val enabled = getSharedPreferences("prefs", MODE_PRIVATE)
                .getBoolean("clipboard_suggestions_enabled", true)
            val recent = if (enabled) {
                ClipboardHistoryManager.getLatestClipIfRecent(this@InputMethodService, 60_000L)
            } else null
            withContext(Dispatchers.Main.immediate) {
                if (requestId != clipboardChipRequestId) return@withContext
                if (!enabled) {
                    topBarController?.hideClipboardSuggestion()
                } else if (recent != null) {
                    showClipboardChip(recent)
                } else {
                    topBarController?.showNormal()
                }
            }
        }
    }

    private fun showClipboardChip(item: ClipboardItem) {
        if (clipboardSuggestionDismissed) return
        if (!getSharedPreferences("prefs", MODE_PRIVATE)
                .getBoolean("clipboard_suggestions_enabled", true)
        ) return
        topBarController?.showClipboardSuggestion(item.text) {
            pasteClipboardItem(item)
        }
    }

    private var clipboardPasteInProgress = false

    private fun pasteClipboardItem(item: ClipboardItem): Boolean {
        if (clipboardPasteInProgress) return false
        val connection = currentInputConnection ?: return false
        clipboardPasteInProgress = true
        try {
            val pasted = commitClipboardItem(
                item = item,
                commitText = { text ->
                    try {
                        val accepted = connection.commitText(text, 1)
                        if (!accepted) {
                            Log.w("IME", "Editor returned false while pasting a selected Clipboard history item")
                        }
                        // Selecting a history row is an explicit paste action. Some editors
                        // return false despite processing the commit, so consume the selected
                        // item when the call completes without throwing.
                        true
                    } catch (error: Throwable) {
                        Log.e("IME", "Clipboard paste failed", error)
                        false
                    }
                }
            )
            if (!pasted) return false

            dismissClipboardPreviewOnInput()
            if (::keyboardView.isInitialized) {
                keyboardView.refreshClipboardList()
            }
            topBarController?.showNormal()
            return true
        } finally {
            clipboardPasteInProgress = false
        }
    }

    private fun commitWijesekaraChar(char: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""

        val composed = when (before + char) {
            "අැ" -> "ඇ"
            "අා" -> "ආ"
            "එ්" -> "ඒ"
            "එෙ" -> "ඓ"
            "ෙඑ" -> "ඓ"
            "ඔ්" -> "ඕ"
            "උ්" -> "ඌ"


            // Consonant + 'e' sign combinations


            else -> null
        }

        if (composed != null) {
            // If we have a composition, delete the previous character and commit the new one.
            ic.deleteSurroundingText(1, 0)
            ic.commitText(composed, 1)
        } else {
            // Otherwise, just commit the character the user typed.
            ic.commitText(char, 1)
        }
    }



    override fun onCreateInputView(): View {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        if (::keyboardView.isInitialized) return keyboardView

        try {
            keyboardView = KeyboardView(
                this,
                this,
                this,
                Prefs.getRowHeight(this),
                Prefs.getDarkTheme(this),
                Prefs.getKeyBorders(this),
                Prefs.getSwipeToErase(this),
                Prefs.getSwipeToMoveCursor(this),
                Prefs.getTextSize(this)
            )
            activeKeyboardThemeIsDark = Prefs.getDarkTheme(this)

            keyboardLayout = Prefs.getSelectedLayout(this)
            setKeyboardLayout(keyboardLayout)

            // Setup top bar controller with views from keyboardView and pass dark theme preference
            topBarController = TopBarController(
                keyboardView.suggestionContainerView,
                keyboardView.toolbarButtonViews,
                Prefs.getDarkTheme(this),
                keyboardView.toolbarExpandView
            )
            suggestionTextViews = keyboardView.getSuggestionTextViews()
            keyboardView.setIncognitoModeEnabled(incognitoModeEnabled)
            topBarController?.setIncognitoModeEnabled(incognitoModeEnabled)

            return keyboardView
        } catch (t: Throwable) {
            Log.e("IME", "Keyboard view creation failed, providing safe fallback view", t)

            // Provide a safe, minimal fallback view so IME does not crash.
            val fallback = View(this)
            try {
                // Attempt to set a sensible background color from theme attr if available, else default to white/black depending on night mode
                val typedValue = android.util.TypedValue()
                val theme = theme
                // First try app-specific fox_background (safe, non-colliding), then fall back to platform background attr
                var got = theme.resolveAttribute(R.attr.fox_background, typedValue, true)
                if (!got) {
                    try {
                        got = theme.resolveAttribute(android.R.attr.background, typedValue, true)
                    } catch (_: Exception) {
                        // some devices/themes might not expose android attr; ignore and fallback below
                        got = false
                    }
                }
                if (got) {
                    if (typedValue.resourceId != 0) {
                        fallback.setBackgroundResource(typedValue.resourceId)
                    } else {
                        try {
                            fallback.setBackgroundColor(typedValue.data)
                        } catch (e: Exception) {
                            fallback.setBackgroundColor(if (Prefs.getDarkTheme(this)) 0xFF263238.toInt() else 0xFFECEFF1.toInt())
                        }
                    }
                } else {
                    fallback.setBackgroundColor(if (Prefs.getDarkTheme(this)) 0xFF263238.toInt() else 0xFFECEFF1.toInt())
                }
            } catch (inner: Throwable) {
                Log.e("IME", "Failed to set fallback background", inner)
            }

            // Return fallback view to avoid crashing the IME.
            return fallback
        }
    }

    private fun rebuildKeyboardForTheme(layout: KeyboardLayout) {
        try {
            val dark = Prefs.getDarkTheme(this)
            keyboardView = KeyboardView(
                this,
                this,
                this,
                Prefs.getRowHeight(this),
                dark,
                Prefs.getKeyBorders(this),
                Prefs.getSwipeToErase(this),
                Prefs.getSwipeToMoveCursor(this),
                Prefs.getTextSize(this)
            )
            activeKeyboardThemeIsDark = dark
            keyboardLayout = layout
            setKeyboardLayout(layout)
            topBarController = TopBarController(
                keyboardView.suggestionContainerView,
                keyboardView.toolbarButtonViews,
                dark,
                keyboardView.toolbarExpandView
            )
            suggestionTextViews = keyboardView.getSuggestionTextViews()
            keyboardView.setIncognitoModeEnabled(incognitoModeEnabled)
            topBarController?.setIncognitoModeEnabled(incognitoModeEnabled)
            setInputView(keyboardView)
        } catch (error: Throwable) {
            Log.e("IME", "Could not apply selected keyboard theme", error)
        }
    }

     override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
         super.onStartInputView(info, restarting)
         lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
         Log.d("IME", "onStartInputView called restarting=$restarting info=")

         val desired = Prefs.getSelectedLayout(this)
         if (!::keyboardView.isInitialized) {
             onCreateInputView()
         }

        if (::keyboardView.isInitialized && activeKeyboardThemeIsDark != Prefs.getDarkTheme(this)) {
            rebuildKeyboardForTheme(desired)
        }


        if (userInvokedInputMethodPicker) {

            userInvokedInputMethodPicker = false
            Log.d("IME", "Skipping automatic keyboard layout change after input method picker")
        } else {
            setKeyboardLayout(desired, refreshKeyboard = false)
        }


        try {
            if (::keyboardView.isInitialized) {
                keyboardView.updateDimensions(
                    Prefs.getRowHeight(this),
                    Prefs.getTextSize(this)
                )
                keyboardView.refreshNumberRow()
                keyboardView.refreshEmojiStyle()
            }
            updateKeyboard()
        } catch (t: Throwable) {
            Log.e("IME", "updateKeyboard failed in onStartInputView", t)
        }

        if (isNumericInputType(info)) {
            keyboardView.toggleNumpadView(true)
        } else {
            keyboardView.toggleNumpadView(false)
        }

        // Start each new input field with the normal toolbar visible.
        topBarController?.showNormal()
        checkAndShowRecentClipboardChip()


        if (restarting || info == null || currentInputConnection == null) {
            resetKeyboardState()
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        Log.d("IME", "onStartInput called restarting=$restarting")

        resetSinglishCompositionState()
        // Keep the idle keyboard uppercase; typing the first character auto-unshifts it.
        caps = true
        capsLock = false
        manualShiftOverride = null
        lastShiftTapAt = 0L
        lastSpaceTapAt = 0L

        if (currentInputConnection == null && restarting) {
            resetKeyboardState()
        }


        try {
            updateKeyboard()
        } catch (t: Throwable) {
            Log.e("IME", "updateKeyboard failed in onStartInput", t)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        Log.d("IME", "onFinishInputView called finishingInput=$finishingInput")

        // Do not restore the 123/symbol page when the keyboard is opened again.
        keyboardSymbolsActive = false
        keyboardSymbolsSecondPage = false
        numpadInputSinceOpened = false

        if (finishingInput) {
            resetKeyboardState()
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(
            oldSelStart,
            oldSelEnd,
            newSelStart,
            newSelEnd,
            candidatesStart,
            candidatesEnd
        )
        if (::keyboardView.isInitialized) {
            if (newSelStart != newSelEnd) resetSinglishCompositionState()
            updateCapsForInputText()
            updateActionIcon(currentInputEditorInfo)
        }
    }


    private fun resetKeyboardState() {
        resetSinglishCompositionState()
        mComposing = ""
        tComposing = ""
        numpadInputSinceOpened = false
        caps = true
        capsLock = false
        manualShiftOverride = null
        lastShiftTapAt = 0L
        lastSpaceTapAt = 0L
    }

    override fun onEvaluateFullscreenMode(): Boolean {

        return false
    }

    // Helper to request suggestions for a token
    private fun requestSuggestionsForToken(token: String) {
        // Incognito and password fields must never surface typed text in the suggestion bar.
        if (!IncognitoModePolicy.canShowSuggestions(incognitoModeEnabled) ||
            !suggestionsEnabled || isInPasswordField()) {
            topBarController?.showNormal()
            return
        }
        // Do not auto-hide suggestions on idle - only hide on explicit actions (space/action)
        val requestId = ++suggestionRequestId
        debouncer?.onTyping(token, onTypingImmediate = { t ->
            serviceScope.launch {
                try {
                    val normalizedToken = Normalizer.normalize(t, Normalizer.Form.NFC)
                    val beforeText = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                    val currentWord = beforeText.takeLastWhile(::isWordCharacter)
                    val contextText = beforeText.dropLast(currentWord.length.coerceAtMost(beforeText.length))
                    val previousWords = extractWordTokens(contextText).takeLast(2)
                    val engine = suggestionEngine
                    val matches = engine?.suggestForBar(
                        normalizedToken,
                        previousWords,
                        3,
                        includePersonalization = shouldLearnPredictionData()
                    ).orEmpty().map(::formatSuggestionForKeyboardCase)
                    val emojis = engine?.suggestEmojis(normalizedToken, previousWords, 3).orEmpty()
                    if (requestId != suggestionRequestId) return@launch
                    if (matches.isNotEmpty() || emojis.isNotEmpty()) {
                        topBarController?.showSuggestions(
                            matches,
                            suggestionTextViews,
                            emojis,
                            onClick = ::onSuggestionClicked,
                            onEmojiClick = { emoji -> onEmojiSuggestionClicked(emoji, normalizedToken) }
                        )
                    } else {
                        topBarController?.showNormal()
                    }
                } catch (e: Exception) {
                    Log.w("IME", "Suggestion lookup failed; restoring normal toolbar", e)
                    topBarController?.showNormal()
                }
            }
        }, onIdle = null)
    }

    private fun formatSuggestionForKeyboardCase(suggestion: String): String {
        return if (caps) suggestion.uppercase(Locale.ROOT) else suggestion.lowercase(Locale.ROOT)
    }

    override fun letterOrSymbolClick(tag: String) {
        dismissClipboardPreviewOnInput()
        playKeypressSound(if (keyboardSymbolsActive) KeySoundCategory.SYMBOL else KeySoundCategory.ALPHABET)
        when {
            keyboardLayout == KeyboardLayout.SINGLISH && !keyboardSymbolsActive -> {
                singlishInput(tag)
            }

            keyboardLayout == KeyboardLayout.WIJESEKARA && !keyboardSymbolsActive -> {
                commitWijesekaraChar(tag)
            }

            else -> {
                val output = if (keyboardSymbolsActive || activeTextStyle < 0) {
                    tag
                } else {
                    TextStylePresets.transform(tag, activeTextStyle)
                }
                val decoratedOutput = if (keyboardSymbolsActive || activeDecoration < 0) {
                    output
                } else {
                    DecorationPresets.transform(output, activeDecoration)
                }
                currentInputConnection?.commitText(decoratedOutput, 1)
            }
        }

        if (keyboardSymbolsActive && tag.isNotEmpty()) {
            numpadInputSinceOpened = true
        }

        vibrate()

        try {
            val textBefore = currentInputConnection
                ?.getTextBeforeCursor(50, 0)
                ?.toString() ?: ""
            val token = textBefore.takeLastWhile { !it.isWhitespace() }
            requestSuggestionsForToken(token)
        } catch (_: Throwable) {}

        if (tag.any { it.isLetter() }) {
            consumeOneShotShift()
        } else {
            updateCapsForInputText()
            scheduleCapsRefresh()
        }
    }

    private fun consumeOneShotShift() {
        if (capsLock) return
        manualShiftOverride = null
        updateCapsForInputText()
        scheduleCapsRefresh()
    }

    /** Re-read cursor text after the editor has processed the preceding commitText call. */
    private fun scheduleCapsRefresh() {
        if (capsLock || !::keyboardView.isInitialized) return
        capitalizationRefreshJob?.cancel()
        capitalizationRefreshJob = serviceScope.launch {
            delay(24L)
            if (!capsLock) updateCapsForInputText()
        }
    }

    private fun updateCapsForInputText() {
        val ic = currentInputConnection ?: return
        val beforeCursor = ic.getTextBeforeCursor(2048, 0)?.toString().orEmpty()
        val afterCursor = ic.getTextAfterCursor(2048, 0)?.toString().orEmpty()
        val editorIsEmpty = beforeCursor.isEmpty() && afterCursor.isEmpty()
        if (editorIsEmpty) {
            // If the user erased everything, return from suggestions to toolbar buttons.
            topBarController?.showNormal()
        }
        if (!capsLock) {
            val desiredCaps = manualShiftOverride
                ?: KeyboardCapitalizationRules.shouldCapitalize(beforeCursor)
            if (caps != desiredCaps) {
                caps = desiredCaps
                updateKeyboard()
            }
        }
    }

    private fun isInPasswordField(): Boolean {
        val inputType = currentInputEditorInfo?.inputType ?: return false
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val textPassword = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        return (inputClass == InputType.TYPE_CLASS_TEXT && textPassword) ||
            (inputClass == InputType.TYPE_CLASS_NUMBER &&
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun shouldLearnPredictionData(): Boolean {
        val editorInfo = currentInputEditorInfo ?: return false
        val inputClass = editorInfo.inputType and InputType.TYPE_MASK_CLASS
        val variation = editorInfo.inputType and InputType.TYPE_MASK_VARIATION
        val sensitiveTextVariation = variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_URI
        val sensitiveField = isInPasswordField() || inputClass == InputType.TYPE_CLASS_NUMBER ||
            inputClass == InputType.TYPE_CLASS_PHONE ||
            (inputClass == InputType.TYPE_CLASS_TEXT && sensitiveTextVariation)
        val optedOutByEditor = editorInfo.imeOptions.and(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        return IncognitoModePolicy.canRememberTypedWords(incognitoModeEnabled) &&
            suggestionsEnabled && !sensitiveField && !optedOutByEditor &&
            getSharedPreferences("prefs", MODE_PRIVATE).getBoolean("personalized_learning_enabled", true)
    }

    private fun extractWordTokens(text: String): List<String> {
        val words = mutableListOf<String>()
        var start = -1
        for (index in text.indices) {
            if (isWordCharacter(text[index])) {
                if (start < 0) start = index
            } else if (start >= 0) {
                words += text.substring(start, index)
                start = -1
            }
        }
        if (start >= 0) words += text.substring(start)
        return words
    }

    private fun onEmojiSuggestionClicked(emoji: String, token: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(2, 0)?.toString().orEmpty()
        val needsLeadingSpace = before.lastOrNull()?.let { it.isLetterOrDigit() } == true
        val needsTrailingSpace = after.firstOrNull()?.let { it.isLetterOrDigit() } == true || after.isEmpty()
        val insertion = (if (needsLeadingSpace) " " else "") + emoji + (if (needsTrailingSpace) " " else "")
        if (ic.commitText(insertion, 1)) {
            if (shouldLearnPredictionData()) suggestionEngine?.recordEmojiSelection(emoji, token)
            topBarController?.showNormal()
        }
    }

    private fun onSuggestionClicked(suggestion: String) {
        val ic = currentInputConnection ?: return
        suggestionRequestId++
        debouncer?.cancel()
        val before = ic.getTextBeforeCursor(100, 0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(100, 0)?.toString() ?: ""
        val leftWord = before.takeLastWhile(::isWordCharacter)
        val rightWord = after.takeWhile(::isWordCharacter)
        val isNextWordPrediction = leftWord.isEmpty() && rightWord.isEmpty() &&
            (before.isEmpty() || before.last().isWhitespace())
        if (leftWord.isEmpty() && rightWord.isEmpty() && !isNextWordPrediction) return
        val previousWords = extractWordTokens(if (isNextWordPrediction) before else before.dropLast(leftWord.length)).takeLast(2)
        val selectedWord = suggestion.trim()
        if (selectedWord.isEmpty()) return
        val deleteBefore = if (isNextWordPrediction) 0 else leftWord.length
        val deleteAfter = rightWord.length + after.drop(rightWord.length).takeWhile { it.isWhitespace() }.length
        if (deleteBefore > 0 || deleteAfter > 0) {
            ic.deleteSurroundingText(deleteBefore, deleteAfter)
        }
        ic.commitText("$selectedWord ", 1)
        topBarController?.showNormal()

        // record acceptance
        val mayLearnAcceptedWord = shouldLearnPredictionData()
        serviceScope.launch {
            val lang = LanguageDetector.detectLanguage(selectedWord)
            if (mayLearnAcceptedWord) suggestionEngine?.recordAccepted(selectedWord, lang, previousWords)
        }
    }

    private fun isWordCharacter(char: Char): Boolean {
        if (char.isLetter() || char == '\'' || char == '’') return true
        return when (Character.getType(char)) {
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt() -> true
            else -> false
        }
    }

    private fun isWordTerminatingPunctuation(tag: String): Boolean =
        tag.length == 1 && tag[0] in ".,!?:;)]}»”"

    private var lastChar: CHAR? = null
    private var lastLetter: CHAR? = null
    private var positionFlag = ""
    private var positionAfterFlag = ""

    private fun resetSinglishCompositionState() {
        lastChar = null
        lastLetter = null
        positionFlag = ""
        positionAfterFlag = ""
    }

    private fun hasPositionChanged(ic: InputConnection): Boolean {
        val before = ic.getTextBeforeCursor(5, 0)?.toString() ?: return true
        val after = ic.getTextAfterCursor(5, 0)?.toString() ?: return true
        return before != positionFlag || after != positionAfterFlag
    }

    private fun rememberSinglishCursorContext(ic: InputConnection) {
        val before = ic.getTextBeforeCursor(5, 0)?.toString()
        val after = ic.getTextAfterCursor(5, 0)?.toString()
        if (before == null || after == null) {
            resetSinglishCompositionState()
            return
        }
        positionFlag = before
        positionAfterFlag = after
    }

    private fun singlishInput(input: String) {
        val ic = currentInputConnection ?: run {
            Log.w("IME", "currentInputConnection is null in singlishInput")
            resetSinglishCompositionState()
            return
        }
        var output = ""
        var erasePreviousChars = 0
        var mLastChar: CHAR? = null
        var mLastLetter: CHAR? = null
        var tLastChar: CHAR? = null
        var tLastLetter: CHAR? = null

        if (!hasPositionChanged(ic)) {
            mLastChar = lastChar
            mLastLetter = lastLetter
        }

        lastChar = null
        lastLetter = null

        var singlishChar: CHAR = getSinglishChars(input) ?: CHAR.EMPTY

        fun newLetter() {
            output = singlishChar.text
            if (singlishChar.type == CharType.WYANJANA) {
                output += CHAR.SIGN_AL_LAKUNA.text
                tLastChar = CHAR.SIGN_AL_LAKUNA
            }
        }

        if (mLastChar == null || mLastChar == CHAR.EMPTY) {
            if (input == "z" || input == "Z") tLastChar = CHAR.MARK_SANYAKA
            else newLetter()
        } else {
            when {
                input == "z" || input == "Z" -> tLastChar = CHAR.MARK_SANYAKA
                mLastChar.type == CharType.WYANJANA ->
                    when (singlishChar.code) {
                        CHAR.AYANNA.code -> output = CHAR.AELA_PILLA.text
                        CHAR.IYANNA.code -> output = CHAR.KOMBU_DEKA.text
                        CHAR.UYANNA.code -> output = CHAR.KOMBUVA_HAA_GAYANUKITTA.text
                        else -> newLetter()
                    }

                mLastChar.code == CHAR.SIGN_AL_LAKUNA.code -> {
                    when (singlishChar.code) {
                        CHAR.AYANNA.code -> {
                            erasePreviousChars = 1
                            tLastChar = mLastLetter
                        }

                        CHAR.RAYANNA.code -> {
                            output =
                                CHAR.ZERO_WIDTH_JOINER.text + CHAR.RAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                            tLastChar = CHAR.SIGN_AL_LAKUNA
                        }

                        CHAR.YAYANNA.code -> {
                            output =
                                CHAR.ZERO_WIDTH_JOINER.text + CHAR.YAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                            tLastChar = CHAR.SIGN_AL_LAKUNA
                        }

                        CHAR.HAYANNA.code -> {
                            if (mLastLetter != null) {
                                when (mLastLetter.code) {
                                    CHAR.ALPAPRAANA_TTAYANNA.code -> {
                                        output =
                                            CHAR.ALPAPRAANA_TAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.ALPAPRAANA_TAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.MAHAAPRAANA_TTAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_TAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_TAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_DDAYANNA.code -> {
                                        output =
                                            CHAR.ALPAPRAANA_DAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.ALPAPRAANA_DAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.MAHAAPRAANA_DDAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_DAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_DAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_KAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_KAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_KAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_GAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_GAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_GAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_CAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_CAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_CAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_JAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_JAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_JAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_TAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_TAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_TAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_DAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_DAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_DAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_PAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_PAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_PAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.ALPAPRAANA_BAYANNA.code -> {
                                        output =
                                            CHAR.MAHAAPRAANA_BAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MAHAAPRAANA_BAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.DANTAJA_SAYANNA.code -> {
                                        output =
                                            CHAR.TAALUJA_SAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.TAALUJA_SAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.SANYAKA_DDAYANNA.code -> {
                                        output =
                                            CHAR.SANYAKA_DAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.SANYAKA_DAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    CHAR.MUURDHAJA_SAYANNA.code -> {
                                        output =
                                            CHAR.MUURDHAJA_SAYANNA.text + CHAR.SIGN_AL_LAKUNA.text
                                        erasePreviousChars = 2
                                        tLastLetter = CHAR.MUURDHAJA_SAYANNA
                                        tLastChar = CHAR.SIGN_AL_LAKUNA
                                    }

                                    else -> newLetter()
                                }
                            } else newLetter()
                        }

                        else -> {
                            when (singlishChar.type) {
                                CharType.SWARA -> {
                                    if (mLastLetter != null) {
                                        if (singlishChar.code == CHAR.AYANNA.code)
                                            erasePreviousChars = 1
                                        else {
                                            swaraSignMap[singlishChar.code].let { sign ->
                                                if (sign != null) {
                                                    output += sign.text
                                                    tLastChar = sign
                                                    erasePreviousChars = 1
                                                } else output = singlishChar.text
                                            }
                                        }
                                    } else output = singlishChar.text
                                }

                                else -> newLetter()
                            }
                        }
                    }
                }

                mLastChar.type == CharType.PILI -> {
                    when {
                        mLastChar.code == CHAR.KETTI_AEDA_PILLA.code && singlishChar.code == CHAR.AYANNA.code -> {
                            output = CHAR.DIGA_AEDA_PILLA.text
                            erasePreviousChars = 1
                            tLastChar = CHAR.DIGA_AEDA_PILLA
                        }

                        mLastChar.code == CHAR.KETTI_IS_PILLA.code && singlishChar.code == CHAR.IYANNA.code -> {
                            output = CHAR.DIGA_IS_PILLA.text
                            erasePreviousChars = 1
                            tLastChar = CHAR.DIGA_IS_PILLA
                        }

                        mLastChar.code == CHAR.KETTI_PAA_PILLA.code && singlishChar.code == CHAR.UYANNA.code -> {
                            output = CHAR.DIGA_PAA_PILLA.text
                            erasePreviousChars = 1
                            tLastChar = CHAR.DIGA_PAA_PILLA
                        }

                        mLastChar.code == CHAR.GAETTA_PILLA.code && singlishChar.code == CHAR.IYANNA.code -> {
                            output = CHAR.DIGA_GAETTA_PILLA.text
                            erasePreviousChars = 1
                            tLastChar = CHAR.DIGA_GAETTA_PILLA
                        }

                        mLastChar.code == CHAR.KOMBUVA.code && singlishChar.code == CHAR.EYANNA.code -> {
                            output = CHAR.DIGA_KOMBUVA.text
                            erasePreviousChars = 1
                            tLastChar = CHAR.DIGA_KOMBUVA
                        }

                        mLastChar.code == CHAR.KOMBUVA_HAA_AELA_PILLA.code && singlishChar.code == CHAR.OYANNA.code -> {
                            output = CHAR.KOMBUVA_HAA_DIGA_AELA_PILLA.text
                            erasePreviousChars = 1
                            tLastChar = CHAR.KOMBUVA_HAA_DIGA_AELA_PILLA
                        }

                        else -> newLetter()
                    }
                }

                mLastChar.code == CHAR.MARK_SANYAKA.code -> {
                    when (singlishChar.code) {
                        CHAR.ALPAPRAANA_KAYANNA.code -> singlishChar = CHAR.TAALUJA_NAASIKYAYA
                        CHAR.ALPAPRAANA_GAYANNA.code -> singlishChar = CHAR.SANYAKA_GAYANNA
                        CHAR.ALPAPRAANA_JAYANNA.code -> singlishChar = CHAR.SANYAKA_JAYANNA
                        CHAR.ALPAPRAANA_DDAYANNA.code -> singlishChar = CHAR.SANYAKA_DDAYANNA
                        CHAR.ALPAPRAANA_BAYANNA.code -> singlishChar = CHAR.AMBA_BAYANNA
                        CHAR.HAYANNA.code -> singlishChar = CHAR.TAALUJA_SANYOOGA_NAAKSIKYAYA
                    }
                    newLetter()
                }

                else -> {
                    if (mLastLetter != null) {
                        when (mLastLetter) {
                            CHAR.AYANNA -> {
                                when (singlishChar.code) {
                                    CHAR.AYANNA.code -> {
                                        output = CHAR.AAYANNA.text
                                        erasePreviousChars = 1
                                        tLastLetter = CHAR.AAYANNA
                                    }

                                    CHAR.IYANNA.code -> {
                                        output = CHAR.AIYANNA.text
                                        erasePreviousChars = 1
                                        tLastLetter = CHAR.AIYANNA
                                    }

                                    CHAR.UYANNA.code -> {
                                        output = CHAR.AUYANNA.text
                                        erasePreviousChars = 1
                                        tLastLetter = CHAR.AUYANNA
                                    }

                                    else -> newLetter()
                                }
                            }

                            CHAR.AEYANNA -> {
                                if (singlishChar.code == CHAR.AYANNA.code) {
                                    output = CHAR.AEEYANNA.text
                                    erasePreviousChars = 1
                                    tLastLetter = CHAR.AEEYANNA
                                } else newLetter()
                            }

                            CHAR.IYANNA -> {
                                if (singlishChar.code == CHAR.IYANNA.code) {
                                    output = CHAR.IIYANNA.text
                                    erasePreviousChars = 1
                                    tLastLetter = CHAR.IIYANNA
                                } else newLetter()
                            }

                            CHAR.UYANNA -> {
                                if (singlishChar.code == CHAR.UYANNA.code) {
                                    output = CHAR.UUYANNA.text
                                    erasePreviousChars = 1
                                    tLastLetter = CHAR.UUYANNA
                                } else newLetter()
                            }

                            CHAR.IRUYANNA -> {
                                if (singlishChar.code == CHAR.IYANNA.code) {
                                    output = CHAR.IRUUYANNA.text
                                    erasePreviousChars = 1
                                    tLastLetter = CHAR.IRUUYANNA
                                } else newLetter()
                            }

                            CHAR.EYANNA -> {
                                if (singlishChar.code == CHAR.EYANNA.code) {
                                    output = CHAR.EEYANNA.text
                                    erasePreviousChars = 1
                                    tLastLetter = CHAR.EEYANNA
                                } else newLetter()
                            }

                            CHAR.OYANNA -> {
                                if (singlishChar.code == CHAR.OYANNA.code) {
                                    output = CHAR.OOYANNA.text
                                    erasePreviousChars = 1
                                    tLastLetter = CHAR.OOYANNA
                                } else newLetter()
                            }

                            else -> newLetter()
                        }
                    } else newLetter()
                }
            }
        }

        if (erasePreviousChars > 0) erasePrevious(erasePreviousChars)

        val committed = if (output.isEmpty()) true else try {
            ic.commitText(output, 1)
        } catch (t: Throwable) {
            Log.e("IME", "singlishInput commit failed", t)
            false
        }
        if (!committed) {
            resetSinglishCompositionState()
            return
        }

        lastChar = tLastChar ?: tLastLetter ?: singlishChar
        lastLetter = tLastLetter ?: singlishChar
        rememberSinglishCursorContext(ic)
    }

    private fun getSinglishChars(input: String): CHAR? = singlishMap[input]

    override fun textStyleClick(index: Int?) {
        activeTextStyle = index ?: -1
        getSharedPreferences("prefs", MODE_PRIVATE).edit {
                putInt("active_text_style", activeTextStyle)
            }
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotEmpty() && activeTextStyle >= 0) {
            ic.commitText(TextStylePresets.transform(selected, activeTextStyle), 1)
        }
        vibrate()
    }

    override fun decorationClick(index: Int?) {
        activeDecoration = index ?: -1
        getSharedPreferences("prefs", MODE_PRIVATE).edit {
            putInt("active_decoration", activeDecoration)
        }
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotEmpty() && activeDecoration >= 0) {
            ic.commitText(DecorationPresets.transform(selected, activeDecoration), 1)
        }
        vibrate()
    }

    override fun emojiClick(tag: String, recordRecent: Boolean) {
        playKeypressSound(KeySoundCategory.SPECIAL)
        val ic = currentInputConnection
        if (ic != null) {
            try {
                ic.commitText(tag, 1)
                if (recordRecent) {
                    EmojiData.addRecentEmoji(this, tag)
                    if (::keyboardView.isInitialized) keyboardView.refreshQuickEmojiRow()
                }
            } catch (t: Throwable) {
                Log.e("IME", "emoji commit failed", t)
            }
        } else {
            Log.w("IME", "currentInputConnection is null in emojiClick")
        }
        vibrate()
        updateCapsForInputText()
    }

    override fun numberClick(tag: String, literal: Boolean) {
        playKeypressSound(KeySoundCategory.NUMBER)
        if (::keyboardView.isInitialized && (keyboardView.isNumpadMode || keyboardSymbolsActive)) {
            numpadInputSinceOpened = true
        }
        val ic = currentInputConnection
        if (ic != null) {
            try {

                val toCommit = if (literal || (::keyboardView.isInitialized && keyboardView.isNumpadMode)) {
                    tag
                } else {
                    when (keyboardLayout) {
                        KeyboardLayout.WIJESEKARA -> Maps.keyLabelsNumbersWijesekara[tag] ?: tag
                        else -> tag
                    }
                }
                ic.commitText(toCommit, 1)
            } catch (t: Throwable) {
                Log.e("IME", "number commit failed", t)
            }
        } else {
            Log.w("IME", "currentInputConnection is null in numberClick")
        }
        vibrate()
        updateCapsForInputText()
    }


    private fun sendEnterKeyEvents(inputConnection: InputConnection) {
        val downTime = System.currentTimeMillis()
        inputConnection.sendKeyEvent(
            KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0)
        )
        inputConnection.sendKeyEvent(
            KeyEvent(downTime, downTime + 1, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0)
        )
    }

    override fun functionClick(type: Function, isRepeat: Boolean) {
        dismissClipboardPreviewOnInput()
        when (type) {
            Function.ACTION -> playKeypressSound(KeySoundCategory.ENTER)
            Function.BACKSPACE -> if (!isRepeat) playKeypressSound(KeySoundCategory.BACKSPACE)
            Function.SHIFT,
            Function.LANG,
            Function.IME,
            Function.HIDE_KEYBOARD,
            Function.PANEL,
            Function.NUMBER_PANEL,
            Function.ABC -> playKeypressSound(KeySoundCategory.SPECIAL)
            else -> Unit
        }
        val ic = currentInputConnection
        when (type) {
            Function.ACTION -> {
                if (ic != null) {
                    try {
                        val editorInfo = currentInputEditorInfo
                        val imeAction = editorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
                            ?: EditorInfo.IME_ACTION_NONE
                        val customActionId = editorInfo?.actionId?.takeIf { it != 0 }
                        when {
                            customActionId != null -> ic.performEditorAction(customActionId)
                            imeAction == EditorInfo.IME_ACTION_DONE -> ic.commitText("\n", 1)
                            imeAction != EditorInfo.IME_ACTION_NONE &&
                                imeAction != EditorInfo.IME_ACTION_UNSPECIFIED ->
                                ic.performEditorAction(imeAction)
                            else -> sendEnterKeyEvents(ic)
                        }
                        if (imeAction == EditorInfo.IME_ACTION_SEND) {
                            numpadInputSinceOpened = false
                            keyboardSymbolsActive = false
                            keyboardSymbolsSecondPage = false
                            if (::keyboardView.isInitialized && keyboardView.isNumpadMode) {
                                keyboardView.toggleNumpadView(false)
                            }
                            if (!capsLock) {
                                caps = true
                                manualShiftOverride = null
                            }
                            updateKeyboard()
                        }
                    } catch (t: Throwable) {
                        Log.e("IME", "performEditorAction/sendKeyEvent failed", t)
                    }
                } else {
                    Log.w("IME", "currentInputConnection is null in ACTION")
                }
                debouncer?.cancel()
            }

            Function.SHIFT -> {
                if (keyboardSymbolsActive) {
                    keyboardSymbolsSecondPage = !keyboardSymbolsSecondPage
                    updateKeyboard()
                } else {
                    val now = System.currentTimeMillis()
                    if (capsLock) {
                        // A single tap while locked returns to normal lowercase mode.
                        capsLock = false
                        caps = false
                        manualShiftOverride = false
                    } else if (now - lastShiftTapAt <= 350L) {
                        // Two quick taps enable Caps Lock; typed letters stay uppercase.
                        caps = true
                        capsLock = true
                        manualShiftOverride = null
                    } else {
                        // A single tap toggles one-shot Shift on/off. This lets
                        // users return to lowercase even at an auto-capitalized start.
                        caps = !caps
                        manualShiftOverride = caps
                    }
                    lastShiftTapAt = now
                    updateKeyboard()
                }
            }

            Function.LANG -> {
                try {
                    val enabled = Prefs.getEnabledLayouts(this)
                    val currentIndex = enabled.indexOf(keyboardLayout).let { if (it < 0) 0 else it }
                    val next = enabled[(currentIndex + 1) % enabled.size]
                    setKeyboardLayout(next)


                    mComposing = ""
                } catch (t: Throwable) {
                    Log.e("IME", "language switch failed", t)

                    setKeyboardLayout(if (keyboardLayout == KeyboardLayout.ENGLISH) Prefs.getKeyboardLayout(this) else KeyboardLayout.ENGLISH)
                }
            }

            Function.IME -> {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                if (imm != null) {
                    try {

                        userInvokedInputMethodPicker = true
                        imm.showInputMethodPicker()
                    } catch (t: Throwable) {
                        Log.e("IME", "showInputMethodPicker failed", t)
                        userInvokedInputMethodPicker = false
                    }
                } else {
                    Log.w("IME", "InputMethodManager is null in Function.IME")
                }
            }

            Function.HIDE_KEYBOARD -> {
                keyboardView.toggleFlashboard()
            }

            Function.BACKSPACE -> {
                if (ic != null) {
                    try {
                        if (ic.getSelectedText(0).isNullOrEmpty()) {
                            TextEditingUtils.deletePreviousGrapheme(ic)
                        } else {
                            ic.commitText("", 1)
                        }
                    } catch (t: Throwable) {
                        Log.e("IME", "BACKSPACE operation failed", t)
                    }
                } else {
                    Log.w("IME", "currentInputConnection is null in BACKSPACE")
                }


                lastChar = null
                resetSinglishCompositionState()
                mComposing = ""
                if (!keyboardView.isTextEditorVisible) resetEditorSelectionMode()
                updateCapsForInputText()
            }
            Function.EDIT_TOOLBAR -> {
                if (keyboardView.isTextEditorVisible) resetEditorSelectionMode()
                keyboardView.toggleTextEditor()
            }
            Function.CURSOR_LEFT -> moveLeft()
            Function.CURSOR_RIGHT -> moveRight()
            Function.CURSOR_UP -> moveVertically(KeyEvent.KEYCODE_DPAD_UP)
            Function.CURSOR_DOWN -> moveVertically(KeyEvent.KEYCODE_DPAD_DOWN)
            Function.CURSOR_LINE_START -> moveToLineBoundary(toEnd = false)
            Function.CURSOR_LINE_END -> moveToLineBoundary(toEnd = true)
            Function.SELECT_TOGGLE -> toggleEditorSelectionMode()
            Function.SELECT_WORD -> selectCurrentWord()
            Function.SELECT_ALL -> {
                performEditContextAction(android.R.id.selectAll)
                resetEditorSelectionMode()
            }
            Function.EDITOR_SELECT_ALL -> selectAllFromTextEditor()
            Function.COPY -> copySelectionToClipboardAndShow()
            Function.CUT -> cutSelectionToClipboard()
            Function.PASTE -> pasteFromClipboard()
            Function.UNDO -> if (Build.VERSION.SDK_INT >= 23) performEditContextAction(android.R.id.undo)
            Function.REDO -> if (Build.VERSION.SDK_INT >= 23) performEditContextAction(android.R.id.redo)
            Function.PANEL -> {
                if (keyboardView.isNumpadMode) {
                    keyboardView.toggleNumpadView(false)
                    keyboardSymbolsActive = true
                    keyboardSymbolsSecondPage = false
                    numpadInputSinceOpened = true
                    updateKeyboard()
                } else {
                    keyboardSymbolsActive = !keyboardSymbolsActive
                    if (!keyboardSymbolsActive) {
                        keyboardSymbolsSecondPage = false
                        numpadInputSinceOpened = false
                    }
                    updateKeyboard()
                }
            }
            Function.NUMBER_PANEL -> {
                if (!keyboardView.isNumpadMode) {
                    if (!keyboardSymbolsActive) {
                        keyboardSymbolsActive = true
                        keyboardSymbolsSecondPage = false
                        updateKeyboard()
                    }
                    numpadInputSinceOpened = false
                }
                keyboardView.toggleNumpadView(true)
            }
            Function.ABC -> {
                numpadInputSinceOpened = false
                keyboardView.toggleNumpadView(false)
                keyboardSymbolsActive = false
                keyboardSymbolsSecondPage = false
                updateKeyboard()
            }
        }
        vibrate()
    }

    override fun canDeleteText(): Boolean {
        val ic = currentInputConnection ?: return false
        return try {
            !ic.getSelectedText(0).isNullOrEmpty() ||
                !ic.getTextBeforeCursor(1, 0).isNullOrEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    override fun menuStateChanged(open: Boolean) {
        topBarController?.setMenuOpen(open)
    }

    override fun featureClick(feature: String) {
        when (feature) {
            "Clipboard" -> keyboardView.toggleClipboardView(true)
            "Text Editor" -> if (!keyboardView.isTextEditorVisible) keyboardView.toggleTextEditor()
            "Stylish Fonts" -> keyboardView.openTextStylePanel()
            "Stylish Decorations" -> keyboardView.openStylishDecorationsPanel()
            "Select All" -> functionClick(Function.SELECT_ALL)
            "Copy" -> functionClick(Function.COPY)
            "Cut" -> functionClick(Function.CUT)
            "Hide keyboard" -> functionClick(Function.HIDE_KEYBOARD)
            "Incognito Mode" -> {
                incognitoModeEnabled = !incognitoModeEnabled
                suggestionRequestId++
                debouncer?.cancel()
                if (::keyboardView.isInitialized) keyboardView.setIncognitoModeEnabled(incognitoModeEnabled)
                topBarController?.setIncognitoModeEnabled(incognitoModeEnabled)
                Toast.makeText(
                    this,
                    if (incognitoModeEnabled) "Incognito mode on" else "Incognito mode off",
                    Toast.LENGTH_SHORT
                ).show()
            }
            "Contact Us" -> {
                try {
                    startActivity(
                        Intent(Intent.ACTION_SENDTO, "mailto:fox@unicodesinhala.com".toUri())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (t: Throwable) {
                    Toast.makeText(this, "No email app is available", Toast.LENGTH_SHORT).show()
                }
            }
            "Settings" -> {
                try {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (t: Throwable) {
                    Log.e("IME", "Unable to open settings", t)
                }
            }
            "Smart Autocorrect" -> {
                val prefs = getSharedPreferences("prefs", MODE_PRIVATE)
                val enabled = !prefs.getBoolean("smart_autocorrect_enabled", false)
                prefs.edit { putBoolean("smart_autocorrect_enabled", enabled) }
                Toast.makeText(this, "Smart Autocorrect ${if (enabled) "on" else "off"}", Toast.LENGTH_SHORT).show()
            }
            "Personal Dictionary" -> showPersonalDictionary()
            "Voice Typing" -> launchFeatureResultActivity(ImeFeatureResultActivity.MODE_VOICE)
            "GIF & Stickers" -> launchFeatureResultActivity(ImeFeatureResultActivity.MODE_GIF)
            "Glide Typing" -> {
                val prefs = getSharedPreferences("prefs", MODE_PRIVATE)
                val enabled = !prefs.getBoolean("glide_typing_enabled", false)
                prefs.edit { putBoolean("glide_typing_enabled", enabled) }
                Toast.makeText(this, "Glide Typing ${if (enabled) "on" else "off"}", Toast.LENGTH_SHORT).show()
            }
            else -> Toast.makeText(this, "$feature is not available yet", Toast.LENGTH_SHORT).show()
        }
    }

    override fun glideTypingEnabled(): Boolean =
        getSharedPreferences("prefs", MODE_PRIVATE).getBoolean("glide_typing_enabled", false) &&
            keyboardLayout == KeyboardLayout.ENGLISH && !keyboardSymbolsActive

    override fun recognizeGlidePath(path: String): String? =
        suggestionEngine?.recognizeGesture(path, includePersonalization = shouldLearnPredictionData())

    override fun commitGlideWord(word: String) {
        val connection = currentInputConnection ?: return
        if (word.isBlank()) return
        dismissClipboardPreviewOnInput()
        connection.commitText(word, 1)
        requestSuggestionsForToken(word)
        consumeOneShotShift()
    }

    private fun showPersonalDictionary() {
        val words = personalDictionary.getWords().sorted()
        try {
            AlertDialog.Builder(this)
                .setTitle("Personal Dictionary")
                .setItems(words.toTypedArray()) { _, index -> showPersonalWordEditor(words[index]) }
                .setPositiveButton("Add word") { _, _ -> showPersonalWordEditor(null) }
                .setNegativeButton("Done", null)
                .show()
        } catch (error: Throwable) {
            Log.e("IME", "Could not show personal dictionary", error)
            Toast.makeText(this, "Could not open the dictionary editor", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPersonalWordEditor(existing: String?) {
        val editor = EditText(this).apply {
            hint = "Word"
            setSingleLine(true)
            setText(existing.orEmpty())
            setSelection(text.length)
            setPadding(28, 12, 28, 12)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(editor, LinearLayout.LayoutParams(-1, -2))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Add word" else "Edit word")
            .setView(content)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .apply { if (existing != null) setNeutralButton("Delete", null) }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newWord = editor.text.toString().trim()
                val saved = if (existing == null) personalDictionary.addWord(newWord)
                else personalDictionary.replaceWord(existing, newWord)
                if (!saved) {
                    editor.error = "Enter one word (up to 64 characters)"
                    return@setOnClickListener
                }
                refreshPersonalWords()
                dialog.dismiss()
                showPersonalDictionary()
            }
            if (existing != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                personalDictionary.removeWord(existing)
                refreshPersonalWords()
                dialog.dismiss()
                showPersonalDictionary()
            }
        }
        try {
            dialog.show()
        } catch (error: Throwable) {
            Log.e("IME", "Could not show personal word editor", error)
            Toast.makeText(this, "Could not open the word editor", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshPersonalWords() {
        suggestionEngine?.replacePersonalWords(personalDictionary.getWords())
    }

    private fun registerFeatureResultReceiver() {
        val filter = IntentFilter().apply {
            addAction(ImeFeatureResultActivity.ACTION_VOICE_RESULT)
            addAction(ImeFeatureResultActivity.ACTION_GIF_RESULT)
            addAction(ImeFeatureResultActivity.ACTION_ERROR)
        }
        ContextCompat.registerReceiver(
            this,
            featureResultReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun launchFeatureResultActivity(mode: String) {
        try {
            startActivity(Intent(this, ImeFeatureResultActivity::class.java)
                .putExtra(ImeFeatureResultActivity.EXTRA_MODE, mode)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (error: Throwable) {
            Log.e("IME", "Unable to launch $mode feature", error)
            Toast.makeText(this, "Could not open this feature", Toast.LENGTH_SHORT).show()
        }
    }

    private fun commitSelectedGif(uri: Uri) {
        val connection = currentInputConnection ?: run {
            Toast.makeText(this, "No active text field", Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
            Toast.makeText(this, "GIF insertion requires Android 7.1 or later", Toast.LENGTH_SHORT).show()
            return
        }
        val accepted = currentInputEditorInfo?.contentMimeTypes.orEmpty()
        if (accepted.none { it == "image/gif" || it == "image/*" || it == "*/*" }) {
            Toast.makeText(this, "This app does not accept GIF images from keyboards", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val content = InputContentInfo(uri, ClipDescription("Fox Keyboard GIF", arrayOf("image/gif")), null)
            val inserted = connection.commitContent(content, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, Bundle())
            if (!inserted) Toast.makeText(this, "The app declined this GIF", Toast.LENGTH_SHORT).show()
        } catch (error: Throwable) {
            Log.e("IME", "GIF content insertion failed", error)
            Toast.makeText(this, "Could not insert this GIF", Toast.LENGTH_SHORT).show()
        }
    }

    override fun clipboardItemClick(item: ClipboardItem) {
        if (!pasteClipboardItem(item)) return
        ClipboardHistoryManager.markUsed(this, item.id)
        if (::keyboardView.isInitialized) {
            keyboardView.toggleClipboardView(false)
        }
        topBarController?.showNormal()
    }

    override fun specialClick(tag: String) {
        dismissClipboardPreviewOnInput()
        val category = if (tag == " " || tag == "32" || tag == ". ") {
            KeySoundCategory.SPACEBAR
        } else {
            KeySoundCategory.SYMBOL
        }
        playKeypressSound(category)
        val commitsSpace = tag == " " || tag == "32" || tag == ". "
        if (keyboardSymbolsActive && tag.isNotEmpty() && tag != " " && tag != "32") {
            numpadInputSinceOpened = true
        }
        val shouldReturnToAlphabet = commitsSpace &&
            ::keyboardView.isInitialized &&
            numpadInputSinceOpened &&
            (keyboardView.isNumpadMode || keyboardSymbolsActive)

        if (::keyboardView.isInitialized && keyboardView.isNumpadMode && tag != " ") {
            numpadInputSinceOpened = true
        }

        val ic = currentInputConnection
        var completedWord: String? = null
        var completedWordContext: List<String> = emptyList()
        if (ic != null) {
            try {

                val toCommit = if (tag.isNotEmpty() && tag.all { it.isDigit() }) {
                    try {
                        val code = tag.toInt()
                        when (code) {
                            32 -> " "
                            else -> code.toChar().toString()
                        }
                    } catch (t: Throwable) {
                        tag
                    }
                } else tag

                if (tag == " " || tag == "32" || tag == ". " || isWordTerminatingPunctuation(tag)) {
                    val beforeText = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
                    val typedWord = beforeText.takeLastWhile(::isWordCharacter)
                    if (typedWord.isNotEmpty()) {
                        completedWordContext = extractWordTokens(beforeText.dropLast(typedWord.length)).takeLast(2)
                        completedWord = typedWord
                    }
                }

                val shouldTryAutoCorrect = (tag == " " || tag == ". ") &&
                    getSharedPreferences("prefs", MODE_PRIVATE).getBoolean("smart_autocorrect_enabled", false) &&
                    suggestionsEnabled && !isInPasswordField()
                val cursorHasWordContinuation = if (shouldTryAutoCorrect) {
                    try {
                        ic.getTextAfterCursor(1, 0)?.toString()?.firstOrNull()
                            ?.let(::isWordCharacter) ?: true
                    } catch (_: Throwable) {
                        true
                    }
                } else true
                // Do not autocorrect a partial left-hand fragment when editing inside a word.
                if (shouldTryAutoCorrect && !cursorHasWordContinuation) {
                    val beforeText = ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
                    val typedWord = beforeText.takeLastWhile(::isWordCharacter)
                    val correction = suggestionEngine?.suggestCorrection(
                        typedWord,
                        includePersonalization = shouldLearnPredictionData()
                    )
                    if (!correction.isNullOrBlank() && typedWord.isNotEmpty()) {
                        ic.deleteSurroundingText(typedWord.length, 0)
                        ic.commitText(correction, 1)
                        completedWord = correction
                    }
                }
                if (tag == ". ") {
                    val beforeCursor = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                    if (beforeCursor == " ") {
                        ic.deleteSurroundingText(1, 0)
                    }
                }
                if (tag == " ") {
                    val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
                    val now = System.currentTimeMillis()
                    if (before.endsWith(" ") && before.length == 2 &&
                        !before[0].isWhitespace() && now - lastSpaceTapAt <= 500L) {
                        ic.deleteSurroundingText(1, 0)
                        ic.commitText(". ", 1)
                        lastSpaceTapAt = 0L
                    } else {
                        ic.commitText(toCommit, 1)
                        lastSpaceTapAt = now
                    }
                } else {
                    ic.commitText(toCommit, 1)
                    lastSpaceTapAt = 0L
                }


            } catch (t: Throwable) {
                Log.e("IME", "specialClick commit failed", t)
            }
        } else {
            Log.w("IME", "currentInputConnection is null in specialClick")
        }
        vibrate()

        if (tag == " " || tag == "32" || tag == ". " || isWordTerminatingPunctuation(tag)) {
            resetSinglishCompositionState()
        }
        if (tag == " " || tag == "32" || tag == ". ") {

            debouncer?.cancel()
            suggestionRequestId++
            topBarController?.showNormal()
            if ((tag == " " || tag == "32" || tag == ". ") && suggestionsEnabled && !isInPasswordField()) {
                val wordToLearn = completedWord
                val contextToLearn = completedWordContext
                if (wordToLearn != null && shouldLearnPredictionData()) {
                    serviceScope.launch {
                        if (shouldLearnPredictionData()) {
                            suggestionEngine?.recordCompletedWord(wordToLearn, contextToLearn)
                        }
                    }
                }
            }
        }
        if (isWordTerminatingPunctuation(tag) && suggestionsEnabled && !isInPasswordField()) {
            val wordToLearn = completedWord
            val contextToLearn = completedWordContext
            if (wordToLearn != null && shouldLearnPredictionData()) {
                serviceScope.launch {
                    if (shouldLearnPredictionData()) {
                        suggestionEngine?.recordCompletedWord(wordToLearn, contextToLearn)
                    }
                }
            }
        }
        if (shouldReturnToAlphabet) {
            numpadInputSinceOpened = false
            keyboardView.toggleNumpadView(false)
            keyboardSymbolsActive = false
            keyboardSymbolsSecondPage = false
            updateKeyboard()
        }
        updateCapsForInputText()
        scheduleCapsRefresh()
    }

    override fun eraseDo() {
        val ic = currentInputConnection
        if (ic != null) {
            try {
                TextEditingUtils.deletePreviousGrapheme(ic)
            } catch (t: Throwable) {
                Log.e("IME", "eraseDo failed", t)
            }
        } else {
            Log.w("IME", "currentInputConnection is null in eraseDo")
        }
    }

    override fun eraseUndo() {

    }

    override fun eraseDone() {

    }

    override fun moveRight() = sendEditorKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT)

    override fun moveLeft() = sendEditorKeyDown(KeyEvent.KEYCODE_DPAD_LEFT)

    private fun sendEditorKeyDown(keyCode: Int) {
        resetSinglishCompositionState()
        try {
            currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        } catch (t: Throwable) {
            Log.e("IME", "Editor key $keyCode failed", t)
        }
    }

    private fun moveVertically(keyCode: Int) {
        sendEditorKeyDown(keyCode)
    }

    private fun moveToLineBoundary(toEnd: Boolean) {
        resetSinglishCompositionState()
        val ic = currentInputConnection ?: return
        try {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return
            val boundary = if (toEnd) extracted.text.length else 0
            ic.setSelection(boundary, boundary)
        } catch (t: Throwable) {
            Log.e("IME", "Document-boundary cursor movement failed", t)
        }
    }

    private fun toggleEditorSelectionMode() {
        val ic = currentInputConnection ?: return
        val action = if (editorSelectionMode) KeyEvent.ACTION_UP else KeyEvent.ACTION_DOWN
        try {
            ic.sendKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_SHIFT_LEFT))
            editorSelectionMode = !editorSelectionMode
            keyboardView.setEditorSelectionMode(editorSelectionMode)
            if (!editorSelectionMode) {
                val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
                if (extracted != null) {
                    ic.setSelection(extracted.selectionStart, extracted.selectionEnd)
                }
            }
        } catch (t: Throwable) {
            Log.e("IME", "Unable to toggle editor selection mode", t)
        }
    }

    private fun resetEditorSelectionMode() {
        if (editorSelectionMode) {
            try {
                currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT))
            } catch (t: Throwable) {
                Log.e("IME", "Unable to release editor selection mode", t)
            }
        }
        editorSelectionMode = false
        if (::keyboardView.isInitialized) keyboardView.setEditorSelectionMode(false)
    }

    private fun selectAllFromTextEditor() {
        val ic = currentInputConnection ?: return
        toggleEditorSelectionMode()
        try {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return
            val end = extracted.text.length
            val start = if (editorSelectionMode) 0 else end
            ic.setSelection(start, end)
        } catch (t: Throwable) {
            Log.e("IME", "Unable to select all text from editor panel", t)
        }
    }

    private fun performEditContextAction(actionId: Int) {
        try {
            currentInputConnection?.performContextMenuAction(actionId)
        } catch (t: Throwable) {
            Log.e("IME", "Edit action $actionId failed", t)
        }
    }

    private fun copySelectionToClipboardAndShow() {
        val ic = currentInputConnection ?: return
        val selectedText = try {
            ic.getSelectedText(0)
        } catch (t: Throwable) {
            Log.e("IME", "Unable to read selected text before copy", t)
            null
        }
        if (selectedText != null) {
            val text = selectedText.toString()
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            clipboard.setPrimaryClip(ClipData.newPlainText(text, text))
            if (text.isNotBlank()) {
                clipboardSuggestionDismissed = false
                showClipboardChip(ClipboardItem(text = text))
            }
        }
    }

    private fun cutSelectionToClipboard() {
        val ic = currentInputConnection ?: return
        try {
            val selectedText = ic.getSelectedText(0) ?: return
            val text = selectedText.toString()
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            clipboard.setPrimaryClip(ClipData.newPlainText(text, text))
            ic.commitText("", 1)
        } catch (t: Throwable) {
            Log.e("IME", "Unable to cut selected text", t)
        }
    }

    private fun pasteFromClipboard() {
        val ic = currentInputConnection ?: return
        try {
            val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).text?.toString() ?: return
            ic.commitText(text, 1)
            dismissClipboardPreviewOnInput()
        } catch (t: Throwable) {
            Log.e("IME", "Unable to paste clipboard text", t)
        }
    }

    private fun selectCurrentWord() {
        val ic = currentInputConnection ?: return
        try {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return
            val text = extracted.text.toString()
            val cursor = extracted.selectionEnd.coerceIn(0, text.length)
            var start = cursor
            while (start > 0) {
                val previous = TextEditingUtils.previousGraphemeBoundary(text, start)
                val codePoint = text.codePointAt(previous)
                if (!TextEditingUtils.isWordCodePoint(codePoint)) break
                start = previous
            }
            var end = cursor
            while (end < text.length) {
                val codePoint = text.codePointAt(end)
                if (!TextEditingUtils.isWordCodePoint(codePoint)) break
                end = TextEditingUtils.nextGraphemeBoundary(text, end)
            }
            if (start != end) ic.setSelection(start, end)
        } catch (t: Throwable) {
            Log.e("IME", "Word selection failed", t)
        }
    }

    private fun setKeyboardLayout(layout: KeyboardLayout, refreshKeyboard: Boolean = true) {
        resetSinglishCompositionState()
        keyboardLayout = layout


      try {
          Prefs.setSelectedLayout(this, layout)
        } catch (t: Throwable) {
            Log.e("IME", "Failed to persist selected keyboard layout", t)
       }

         when (layout) {
             KeyboardLayout.ENGLISH -> {
                 keyboardView.setLangIndicator("EN")
                 keyboardView.setLangIndicatorIcon(R.drawable.ic_lang_en)
                 if (refreshKeyboard) updateKeyboard()
             }
             KeyboardLayout.WIJESEKARA -> {
                 keyboardView.setLangIndicator("SI")
                 keyboardView.setLangIndicatorIcon(R.drawable.ic_lang_si)


                 if (refreshKeyboard) updateKeyboard()


             }
            KeyboardLayout.SINGLISH -> {
                // Singlish keeps the English key captions lowercase, even when
                // the previous layout was still showing shifted/capital keys.
                if (!capsLock) {
                    caps = false
                    manualShiftOverride = null
                }
                keyboardView.setLangIndicator("SI")
                 keyboardView.setLangIndicatorIcon(R.drawable.ic_lang_si)
                 if (refreshKeyboard) updateKeyboard()
             }
         }
     }

    private fun updateKeyboard() {
        if (!::keyboardView.isInitialized) return

        if (keyboardSymbolsActive) {
            try {
                val symMap = if (keyboardSymbolsSecondPage) symbolsMapShifted else symbolsMap
                val letters = mutableMapOf<String, String>()
                for (c in 'a'..'z') {
                    val key = c.toString()
                    letters[key] = symMap[key] ?: ""
                }
                keyboardView.setLetterKeys(letters)

                keyboardView.setNumberKeys(keyLabelsNumbers)
                keyboardView.setSpecialKeys(keyLabelsSpecialEnglish)
                keyboardView.setSecondaryLabels(emptyMap())
                keyboardView.setNumberSymbolsMode(true, keyboardSymbolsSecondPage, symMap["s1"])
                return
            } catch (t: Throwable) {
                Log.e("IME", "failed to render symbols keyboard", t)
            }
        }

        keyboardView.setNumberSymbolsMode(false, false, null)
        val keySet = if (caps) keyLabelsLettersEnglishShifted else keyLabelsLettersEnglish
        var secondaryLabels: Map<String, String>? = null

        when (keyboardLayout) {
            KeyboardLayout.ENGLISH -> {
                keyboardView.setLetterKeys(keySet)
                keyboardView.setNumberKeys(keyLabelsNumbers)
                keyboardView.setSpecialKeys(keyLabelsSpecialEnglish)
                keyboardView.setSecondaryLabels(null)
            }

            KeyboardLayout.WIJESEKARA -> {
                val sinhalaKeySet = if (caps) keyLabelsLettersWijesekaraShifted else keyLabelsLettersWijesekara
                keyboardView.setLetterKeys(sinhalaKeySet)
                keyboardView.setNumberKeys(keyLabelsNumbersWijesekara)
                val specialKeys = if (caps) keyLabelsSpecialWijesekaraSinhalaShifted else keyLabelsSpecialWijesekaraSinhala
                keyboardView.setSpecialKeys(specialKeys)
                keyboardView.setSecondaryLabels(null)


            }

            KeyboardLayout.SINGLISH -> {
                keyboardView.setLetterKeys(keySet)
                keyboardView.setNumberKeys(keyLabelsNumbers)
                keyboardView.setSpecialKeys(keyLabelsSpecialEnglish)


                val labels = mutableMapOf<String, String>()
                for (k in keySet.keys) {
                    val key = k.lowercase()

                    // Keep the Singlish Sinhala hint stable when caps changes;
                    // the hint should not disappear or change with the English key case.
                    val charMap = singlishMap[key]
                    if (charMap != null && charMap != CHAR.EMPTY) {
                        labels[k] = charMap.text
                    }
                }
                keyboardView.setSecondaryLabels(labels)
            }
        }

        keyboardView.buttonActionShift.setImageResource(R.drawable.ic_shift)
        keyboardView.setCapsLockIndicator(capsLock)


        updateActionIcon(currentInputEditorInfo)
    }

    private fun updateActionIcon(editorInfo: EditorInfo?) {
        if (!::keyboardView.isInitialized) return

        val imeAction = editorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
        val hasSearchQuery = if (imeAction == EditorInfo.IME_ACTION_SEARCH) {
            val beforeCursor = currentInputConnection?.getTextBeforeCursor(2048, 0)?.toString().orEmpty()
            val afterCursor = currentInputConnection?.getTextAfterCursor(2048, 0)?.toString().orEmpty()
            beforeCursor.isNotEmpty() || afterCursor.isNotEmpty()
        } else {
            true
        }
        val effectiveAction = if (imeAction == EditorInfo.IME_ACTION_SEARCH && !hasSearchQuery) {
            null
        } else {
            imeAction
        }
        val (iconRes, desc) = when (effectiveAction) {
            EditorInfo.IME_ACTION_GO -> Pair(R.drawable.ic_keyboard_return, "Go")
            EditorInfo.IME_ACTION_SEARCH -> Pair(R.drawable.ic_search, "Search")
            EditorInfo.IME_ACTION_SEND -> Pair(R.drawable.ic_send, "Send")
            EditorInfo.IME_ACTION_NEXT -> Pair(R.drawable.ic_keyboard_arrow_right, "Next")
            EditorInfo.IME_ACTION_DONE -> Pair(R.drawable.ic_check, "Done")
            else -> Pair(R.drawable.ic_keyboard_return, "Enter")
        }

        try {
            keyboardView.buttonActionAction.setImageResource(iconRes)
            keyboardView.buttonActionAction.contentDescription = desc
            keyboardView.numpadActionView.setImageResource(iconRes)
            keyboardView.numpadActionView.contentDescription = desc
        } catch (t: Throwable) {
            Log.e("IME", "Failed to set action icon resource", t)
        }
    }

    private fun isNumericInputType(info: EditorInfo?): Boolean {
        if (info == null) return false
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        return inputClass == InputType.TYPE_CLASS_NUMBER ||
               inputClass == InputType.TYPE_CLASS_PHONE ||
               inputClass == InputType.TYPE_CLASS_DATETIME
    }

    /** Uses the system/OEM effect mapped to a key category without per-press audio resource setup. */
    private fun playKeypressSound(category: KeySoundCategory) {
        if (!keySoundEnabled || keySoundVolume == 0 || keySoundCategoryEnabled[category] != true) return
        try {
            systemAudioManager?.playSoundEffect(
                category.systemEffect,
                KeySoundSettings.volumeScalar(keySoundVolume)
            )
        } catch (error: Throwable) {
            Log.w("IME", "System key-click sound could not be played", error)
        }
    }

    private fun vibrate() {
        if (!Prefs.getVibration(this)) return

        try {
            if (::keyboardView.isInitialized) {
                keyboardView.performHapticFeedback(
                    HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                )
            }
        } catch (_: Throwable) { }

        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as? Vibrator
            }

            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(15)
                }
            }
        } catch (t: Throwable) {
            Log.e("IME", "vibrate failed", t)
        }
    }




    private fun erasePrevious(count: Int = 1) {
        val ic = currentInputConnection ?: return


        fun deleteUnits(units: Int) {
            try {
                ic.deleteSurroundingText(units, 0)
            } catch (t: Throwable) {
                Log.e("IME", "deleteSurroundingText failed in erasePrevious", t)
            }
        }

        if (count == 1) {

            val before = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
            if (before.length >= 2) {
                val ch = before[before.length - 2]
                if (Character.isHighSurrogate(ch) || Character.isLowSurrogate(ch)) {
                    deleteUnits(2)
                } else {
                    deleteUnits(1)
                }
            } else {
                deleteUnits(1)
            }
        } else {
            deleteUnits(count)
        }


        try {
            val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
            if (before == CHAR.ZERO_WIDTH_JOINER.text) {

                deleteUnits(1)

                erasePrevious(1)
            }
        } catch (t: Throwable) {
            Log.e("IME", "post-delete ZWJ check failed", t)
        }
    }
}
