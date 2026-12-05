package unicode.sinhala.keyboard.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import unicode.sinhala.com.BuildConfig
import unicode.sinhala.com.R
import unicode.sinhala.keyboard.DonateActivity
import unicode.sinhala.keyboard.EmojiData
import unicode.sinhala.keyboard.Prefs
import unicode.sinhala.keyboard.KeySoundCategory
import unicode.sinhala.keyboard.KeySoundSettings
import unicode.sinhala.keyboard.clipboard.ClipboardHistoryManager
import ime.suggest.PersonalDictionaryStore
import unicode.sinhala.keyboard.ui.components.EmojiStylePreference
import unicode.sinhala.keyboard.ui.components.ChoicePreference
import unicode.sinhala.keyboard.ui.components.PreferenceItem
import unicode.sinhala.keyboard.ui.components.SettingsCategory
import unicode.sinhala.keyboard.ui.components.SliderPreference
import unicode.sinhala.keyboard.ui.components.SwitchPreference
import androidx.core.content.edit
import androidx.core.net.toUri

private fun previewAvailableKeySounds(context: Context, volumePercent: Int) {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    val volume = KeySoundSettings.volumeScalar(volumePercent)
    if (volume <= 0f) return

    val effects = intArrayOf(
        AudioManager.FX_KEYPRESS_STANDARD,
        AudioManager.FX_KEYPRESS_SPACEBAR,
        AudioManager.FX_KEYPRESS_DELETE,
        AudioManager.FX_KEYPRESS_RETURN
    )
    val handler = Handler(Looper.getMainLooper())
    effects.forEachIndexed { index, effect ->
        handler.postDelayed({
            try {
                audioManager.playSoundEffect(effect, volume)
            } catch (_: Exception) { }
        }, index * 250L)
    }
}

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
    ) {
        SettingsCategory(title = "Languages")

        val layoutEnglish = rememberBooleanPreference(context, "layout_english", true)
        SwitchPreference(
            title = "English",
            checked = layoutEnglish.value,
            onCheckedChange = { layoutEnglish.value = it }
        )

        val layoutWijesekara = rememberBooleanPreference(context, "layout_wijesekara", false)
        SwitchPreference(
            title = stringResource(R.string.wijesekara),
            checked = layoutWijesekara.value,
            onCheckedChange = { layoutWijesekara.value = it }
        )

        val layoutSinglish = rememberBooleanPreference(context, "layout_singlish", true)
        SwitchPreference(
            title = stringResource(R.string.singlish),
            checked = layoutSinglish.value,
            onCheckedChange = { layoutSinglish.value = it }
        )

        SettingsCategory(title = "Keyboard")

        val prefs = remember { context.getSharedPreferences("prefs", Context.MODE_PRIVATE) }
        var keyboardTheme by remember { mutableStateOf(prefs.getString("keyboard_theme", "dark") ?: "dark") }
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
                if (key == "keyboard_theme") {
                    keyboardTheme = sharedPreferences.getString(key, "dark") ?: "dark"
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        var showThemePicker by remember { mutableStateOf(false) }
        PreferenceItem(
            title = "Keyboard Themes",
            summary = if (keyboardTheme == "light") "Light theme" else "Dark theme",
            onClick = { showThemePicker = true }
        )
        if (showThemePicker) {
            AlertDialog(
                onDismissRequest = { showThemePicker = false },
                title = { Text("Keyboard Themes") },
                text = {
                    Column {
                        listOf("dark" to "Dark", "light" to "Light").forEach { (value, label) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    keyboardTheme = value
                                    prefs.edit { putString("keyboard_theme", value) }
                                    showThemePicker = false
                                },
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                RadioButton(selected = keyboardTheme == value, onClick = {
                                    keyboardTheme = value
                                    prefs.edit { putString("keyboard_theme", value) }
                                    showThemePicker = false
                                })
                                Text(label)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showThemePicker = false }) { Text("Close") } }
            )
        }

        SettingsCategory(title = "Emoji")

        val quickEmojiRow = rememberBooleanPreference(context, "emoji_quick_row_enabled", true)
        SwitchPreference(
            title = "Emoji row above keys",
            summary = "Show quick-access emojis between the toolbar and keyboard, like Flashboard",
            checked = quickEmojiRow.value,
            onCheckedChange = { quickEmojiRow.value = it }
        )

        val emojiQuickRowSize = rememberIntPreference(context, "emoji_quick_row_size", 35)
        SliderPreference(
            title = "Emoji Row Size",
            value = emojiQuickRowSize.value,
            unit = " dp",
            range = 28f..48f,
            onValueChange = { emojiQuickRowSize.value = it }
        )

        val emojiPanelSize = rememberIntPreference(context, "emoji_panel_size", 30)
        val selectedEmojiPanelSize = Prefs.normalizeEmojiPanelSize(emojiPanelSize.value)
        ChoicePreference(
            title = "Emoji size",
            summary = "$selectedEmojiPanelSize sp",
            selectedValue = selectedEmojiPanelSize,
            options = listOf(22 to "Level 1 (22 sp)", 26 to "Level 2 (26 sp)", 30 to "Level 3 (30 sp)"),
            onSelected = { emojiPanelSize.value = it }
        )

        val defaultEmojiTab = rememberIntPreference(context, "default_emoji_tab_type", 1)
        val selectedDefaultEmojiTab = defaultEmojiTab.value.coerceIn(1, 2)
        ChoicePreference(
            title = "Default emoji tab",
            summary = if (selectedDefaultEmojiTab == 1) "Recent emoji tab" else "Favourite emoji tab",
            selectedValue = selectedDefaultEmojiTab,
            options = listOf(1 to "Recent emoji tab", 2 to "Favourite emoji tab"),
            onSelected = { defaultEmojiTab.value = it }
        )

        var emojiStyle by remember { mutableStateOf(EmojiData.style(context)) }
        EmojiStylePreference(
            selected = emojiStyle,
            onSelected = {
                emojiStyle = it
                EmojiData.setStyle(context, it)
            }
        )

        val numberRow = rememberBooleanPreference(context, "number_row_enabled", false)
        SwitchPreference(
            title = "Number Row (0–9)",
            summary = "Show 0–9 on a dedicated row above the letter keys",
            checked = numberRow.value,
            onCheckedChange = { numberRow.value = it }
        )

        val keyBorders = rememberBooleanPreference(context, "key_borders", true)
        SwitchPreference(
            title = "යතුරු මායිම්",
            checked = keyBorders.value,
            onCheckedChange = { keyBorders.value = it }
        )

        SettingsCategory(title = "Keyboard Dimensions")

        val heightPercentage = rememberIntPreference(context, "height_percentage", 100)
        SliderPreference(
            title = "Keyboard Height",
            value = heightPercentage.value,
            unit = "%",
            range = 80f..140f,
            onValueChange = { heightPercentage.value = it }
        )

        val textSize = rememberIntPreference(context, "text_size", 28)
        SliderPreference(
            title = "අකුරුවල ප්‍රමාණය (Text Size)",
            value = textSize.value,
            unit = " sp",
            range = 20f..40f,
            onValueChange = { textSize.value = it }
        )

        SettingsCategory(title = "Gestures & Feedback")

        val swipeToErase = rememberBooleanPreference(context, "swipe_to_erase", true)
        SwitchPreference(
            title = "Swipe Left on Backspace to Erase",
            summary = "Drag backspace key to delete text quickly",
            checked = swipeToErase.value,
            onCheckedChange = { swipeToErase.value = it }
        )

        val swipeToMoveCursor = rememberBooleanPreference(context, "swipe_to_move_cursor", true)
        SwitchPreference(
            title = "Swipe Spacebar to Move Cursor",
            summary = "Slide left/right on spacebar to navigate cursor",
            checked = swipeToMoveCursor.value,
            onCheckedChange = { swipeToMoveCursor.value = it }
        )

        val vibration = rememberBooleanPreference(context, "vibration", false)
        SwitchPreference(
            title = "Key Vibration Settings",
            summary = "Vibrate briefly on key presses",
            checked = vibration.value,
            onCheckedChange = { vibration.value = it }
        )

        val keySound = rememberBooleanPreference(
            context,
            KeySoundSettings.MASTER_ENABLED_KEY,
            KeySoundSettings.MASTER_ENABLED_DEFAULT
        )
        SwitchPreference(
            title = "Keypress Sound",
            summary = "Play the device's system keyboard click sound when keys are pressed",
            checked = keySound.value,
            onCheckedChange = { keySound.value = it }
        )

        val keySoundVolume = rememberIntPreference(context, KeySoundSettings.VOLUME_KEY, KeySoundSettings.DEFAULT_VOLUME)
        SliderPreference(
            title = "Keypress Sound Volume",
            value = keySoundVolume.value,
            unit = "%",
            range = 0f..100f,
            onValueChange = { keySoundVolume.value = it.coerceIn(0, 100) }
        )

        PreferenceItem(
            title = "Preview system key sounds",
            summary = "Hear the available standard, spacebar, backspace, and enter sounds",
            onClick = { previewAvailableKeySounds(context, keySoundVolume.value) }
        )

        SettingsCategory(title = "Key Sound Categories")
        KeySoundCategory.values().forEach { category ->
            val categoryEnabled = rememberBooleanPreference(
                context,
                category.preferenceKey,
                KeySoundSettings.CATEGORY_DEFAULT_ENABLED
            )
            SwitchPreference(
                title = category.title,
                checked = categoryEnabled.value,
                onCheckedChange = { categoryEnabled.value = it }
            )
        }

        val doubleSpacePeriod = rememberBooleanPreference(context, "double_space_period", true)
        SwitchPreference(
            title = "Double-space inserts period",
            summary = "Double-tap the space bar to type . and a space",
            checked = doubleSpacePeriod.value,
            onCheckedChange = { doubleSpacePeriod.value = it }
        )

        val smartAutocorrect = rememberBooleanPreference(context, "smart_autocorrect_enabled", false)
        SwitchPreference(
            title = "Smart Auto-correct",
            summary = "Automatically correct a word when you press Space",
            checked = smartAutocorrect.value,
            onCheckedChange = { smartAutocorrect.value = it }
        )

        SettingsCategory(title = "Prediction & Learning")

        val personalizedLearning = rememberBooleanPreference(context, "personalized_learning_enabled", true)
        SwitchPreference(
            title = "Personalized suggestions",
            summary = "Learn your frequently used words and phrases on this device only",
            checked = personalizedLearning.value,
            onCheckedChange = { personalizedLearning.value = it }
        )

        val personalDictionaryStore = remember { PersonalDictionaryStore(context) }
        var learnedWords by remember { mutableStateOf(personalDictionaryStore.getLearnedWords()) }
        var showManageLearnedWordsDialog by remember { mutableStateOf(false) }
        var showClearLearnedDataDialog by remember { mutableStateOf(false) }
        PreferenceItem(
            title = "Manage learned words",
            summary = "Review and remove words learned from your typing",
            onClick = { showManageLearnedWordsDialog = true }
        )
        if (showManageLearnedWordsDialog) {
            AlertDialog(
                onDismissRequest = { showManageLearnedWordsDialog = false },
                title = { Text("Manage learned words") },
                text = {
                    if (learnedWords.isEmpty()) {
                        Text("No learned words yet.")
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                            items(learnedWords, key = { it.word }) { learnedWord ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(learnedWord.word)
                                        Text("Used ${learnedWord.count} times")
                                    }
                                    TextButton(onClick = {
                                        if (personalDictionaryStore.removeLearnedWord(learnedWord.word)) {
                                            learnedWords = personalDictionaryStore.getLearnedWords()
                                        }
                                    }) { Text("Remove") }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showManageLearnedWordsDialog = false }) { Text("Close") }
                }
            )
        }
        PreferenceItem(
            title = "Clear learned prediction data",
            summary = "Delete locally learned word frequencies, phrases, and emoji preferences; keep custom dictionary words",
            onClick = { showClearLearnedDataDialog = true }
        )
        if (showClearLearnedDataDialog) {
            AlertDialog(
                onDismissRequest = { showClearLearnedDataDialog = false },
                title = { Text("Clear learned prediction data?") },
                text = { Text("This removes locally learned word, phrase, and emoji preference data. Words you added to the personal dictionary are kept.") },
                confirmButton = {
                    TextButton(onClick = {
                        personalDictionaryStore.clearLearnedData()
                        context.getSharedPreferences("emoji_suggestion_learning", android.content.Context.MODE_PRIVATE)
                            .edit().clear().apply()
                        learnedWords = emptyList()
                        showClearLearnedDataDialog = false
                        Toast.makeText(context, "Learned prediction data cleared", Toast.LENGTH_SHORT).show()
                    }) { Text("Clear data") }
                },
                dismissButton = {
                    TextButton(onClick = { showClearLearnedDataDialog = false }) { Text("Cancel") }
                }
            )
        }

        SettingsCategory(title = "Smart Clipboard")

        val clipboardSuggestions = rememberBooleanPreference(context, "clipboard_suggestions_enabled", true)
        SwitchPreference(
            title = "Clipboard suggestions",
            summary = "Show the latest copied text in the suggestion bar",
            checked = clipboardSuggestions.value,
            onCheckedChange = { clipboardSuggestions.value = it }
        )

        var isClipboardEnabled by remember {
            mutableStateOf(ClipboardHistoryManager.isEnabled(context))
        }
        SwitchPreference(
            title = "Clipboard History",
            summary = "Automatically save copied text locally",
            checked = isClipboardEnabled,
            onCheckedChange = { checked ->
                isClipboardEnabled = checked
                ClipboardHistoryManager.setEnabled(context, checked)
            }
        )

        PreferenceItem(
            title = "Clear Clipboard History",
            summary = "Delete all stored copied items",
            onClick = {
                ClipboardHistoryManager.clearAll(context)
                Toast.makeText(context, "Clipboard history cleared", Toast.LENGTH_SHORT).show()
            }
        )

        var showRecycleBin by remember { mutableStateOf(false) }
        var recycleBinItems by remember { mutableStateOf(ClipboardHistoryManager.getRecycleBin(context)) }
        PreferenceItem(
            title = "Clips Recycle Bin",
            summary = if (recycleBinItems.isEmpty()) "Empty" else "${recycleBinItems.size} deleted clip(s) available to restore",
            onClick = {
                recycleBinItems = ClipboardHistoryManager.getRecycleBin(context)
                showRecycleBin = true
            }
        )
        if (showRecycleBin) {
            AlertDialog(
                onDismissRequest = { showRecycleBin = false },
                title = { Text("Clips Recycle Bin") },
                text = {
                    if (recycleBinItems.isEmpty()) {
                        Text("Deleted clips will appear here until permanently removed.")
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                            items(recycleBinItems, key = { it.id }) { item ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = item.text,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 3
                                    )
                                    TextButton(onClick = {
                                        ClipboardHistoryManager.restoreFromRecycleBin(context, item.id)
                                        recycleBinItems = ClipboardHistoryManager.getRecycleBin(context)
                                        Toast.makeText(context, "Clip restored", Toast.LENGTH_SHORT).show()
                                    }) { Text("Restore") }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        ClipboardHistoryManager.clearRecycleBin(context)
                        recycleBinItems = emptyList()
                        Toast.makeText(context, "Recycle Bin emptied", Toast.LENGTH_SHORT).show()
                    }) { Text("Empty Bin") }
                },
                dismissButton = { TextButton(onClick = { showRecycleBin = false }) { Text("Close") } }
            )
        }

        var expirationHours by remember {
            mutableIntStateOf(ClipboardHistoryManager.getExpirationHours(context))
        }
        var showExpirationDialog by remember { mutableStateOf(false) }
        PreferenceItem(
            title = "Remove unpinned items after",
            summary = if (expirationHours == 0) "Never" else "$expirationHours hour(s)",
            onClick = { showExpirationDialog = true }
        )
        if (showExpirationDialog) {
            val options = listOf(1 to "1 hour", 6 to "6 hours", 24 to "24 hours", 168 to "7 days", 0 to "Never")
            AlertDialog(
                onDismissRequest = { showExpirationDialog = false },
                title = { Text("Remove unpinned items after") },
                text = {
                    Column {
                        options.forEach { (hours, label) ->
                            TextButton(
                                onClick = {
                                    expirationHours = hours
                                    ClipboardHistoryManager.setExpirationHours(context, hours)
                                    showExpirationDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (hours == expirationHours) "✓ $label" else label)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showExpirationDialog = false }) { Text("Close") } }
            )
        }

        SettingsCategory(title = "Support & About")

        PreferenceItem(
            title = "Buy Me a Coffee",
            summary = "Support development",
            onClick = {
                context.startActivity(Intent(context, DonateActivity::class.java))
            }
        )

        PreferenceItem(
            title = "Source Code",
            summary = "View on GitHub",
            onClick = {
                val intent = Intent(Intent.ACTION_VIEW, "https://github.com/xzunk/Foxkeyboard".toUri())
                context.startActivity(intent)
            }
        )

        PreferenceItem(
            title = "Version",
            summary = BuildConfig.VERSION_NAME
        )
    }
}

@Composable
fun rememberBooleanPreference(context: Context, key: String, defaultValue: Boolean): MutableState<Boolean> {
    val prefs = remember { context.getSharedPreferences("prefs", Context.MODE_PRIVATE) }
    val state = remember { mutableStateOf(prefs.getBoolean(key, defaultValue)) }

    DisposableEffect(key) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, k ->
            if (k == key) {
                state.value = sharedPreferences.getBoolean(key, defaultValue)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return remember(state) {
        object : MutableState<Boolean> {
            override var value: Boolean
                get() = state.value
                set(newValue) {
                    state.value = newValue
                    prefs.edit {putBoolean(key, newValue)}
                }

            override fun component1() = value
            override fun component2(): (Boolean) -> Unit = { value = it }
        }
    }
}

@Composable
fun rememberIntPreference(context: Context, key: String, defaultValue: Int): MutableState<Int> {
    val prefs = remember { context.getSharedPreferences("prefs", Context.MODE_PRIVATE) }
    val state = remember { mutableIntStateOf(prefs.getInt(key, defaultValue)) }

    DisposableEffect(key) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, k ->
            if (k == key) {
                state.intValue = sharedPreferences.getInt(key, defaultValue)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return remember(state) {
        object : MutableState<Int> {
            override var value: Int
                get() = state.intValue
                set(newValue) {
                    state.intValue = newValue
                    prefs.edit {putInt(key, newValue)}
                }

            override fun component1() = value
            override fun component2(): (Int) -> Unit = { value = it }
        }
    }
}
