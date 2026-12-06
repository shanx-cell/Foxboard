package unicode.sinhala.keyboard.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.isSystemInDarkTheme
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.net.toUri
import ime.suggest.PersonalDictionaryStore
import unicode.sinhala.com.BuildConfig
import unicode.sinhala.keyboard.DonateActivity
import unicode.sinhala.keyboard.EmojiData
import unicode.sinhala.keyboard.KeySoundCategory
import unicode.sinhala.keyboard.KeySoundSettings
import unicode.sinhala.keyboard.Prefs
import unicode.sinhala.keyboard.clipboard.ClipboardHistoryManager
import unicode.sinhala.keyboard.ui.components.ChoicePreference
import unicode.sinhala.keyboard.ui.components.EmojiStylePreference
import unicode.sinhala.keyboard.ui.components.PreferenceItem
import unicode.sinhala.keyboard.ui.components.SettingsGroup
import unicode.sinhala.keyboard.ui.components.SliderPreference
import unicode.sinhala.keyboard.ui.components.SwitchPreference
import unicode.sinhala.keyboard.ui.theme.SETTINGS_BLACK_MODE_KEY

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
    val blackMode = rememberBooleanPreference(
        context,
        SETTINGS_BLACK_MODE_KEY,
        isSystemInDarkTheme()
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = 26.dp)
    ) {
        Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 2.dp)) {
            Text(
                text = "Settings",
                color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Personalize your keyboard experience",
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 3.dp)
            )
        }

        SettingsGroup(title = "Appearance", icon = Icons.Outlined.Palette) {
            item {
                SwitchPreference(
                    title = "Black Mode",
                    summary = "Use a true-black appearance for the settings panel",
                    checked = blackMode.value,
                    onCheckedChange = { blackMode.value = it }
                )
            }
        }

        LanguagesSettingsSection(context)
        KeyboardSettingsSection(context)
        EmojiSettingsSection(context)
        KeyboardDimensionsSettingsSection(context)
        GesturesAndFeedbackSettingsSection(context)
        PredictionAndLearningSettingsSection(context)
        SmartClipboardSettingsSection(context)
        SupportAndAboutSettingsSection(context)
    }
}

@Composable
private fun LanguagesSettingsSection(context: Context) {
    val layoutEnglish = rememberBooleanPreference(context, "layout_english", true)
    val layoutWijesekara = rememberBooleanPreference(context, "layout_wijesekara", false)
    val layoutSinglish = rememberBooleanPreference(context, "layout_singlish", true)

    SettingsGroup(title = "Languages", icon = Icons.Outlined.Language) {
        item {
            SwitchPreference("English", checked = layoutEnglish.value) {
                layoutEnglish.value = it
            }
        }
        item {
            SwitchPreference("Wijesekara", checked = layoutWijesekara.value) {
                layoutWijesekara.value = it
            }
        }
        item {
            SwitchPreference("Singlish", checked = layoutSinglish.value) {
                layoutSinglish.value = it
            }
        }
    }
}

@Composable
private fun KeyboardSettingsSection(context: Context) {
    val prefs = remember { context.getSharedPreferences("prefs", Context.MODE_PRIVATE) }
    var keyboardTheme by remember {
        mutableStateOf(prefs.getString("keyboard_theme", "dark") ?: "dark")
    }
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

    val numberRow = rememberBooleanPreference(context, "number_row_enabled", false)
    val keyBorders = rememberBooleanPreference(context, "key_borders", true)

    SettingsGroup(title = "Keyboard", icon = Icons.Outlined.Keyboard) {
        item {
            PreferenceItem(
                title = "Keyboard Themes",
                summary = if (keyboardTheme == "light") "Light theme" else "Dark theme",
                onClick = { showThemePicker = true }
            )
        }
        item {
            SwitchPreference(
                title = "Number Row (0–9)",
                summary = "Show 0–9 on a dedicated row above the letter keys",
                checked = numberRow.value,
                onCheckedChange = { numberRow.value = it }
            )
        }
        item {
            SwitchPreference(
                title = "Key borders",
                checked = keyBorders.value,
                onCheckedChange = { keyBorders.value = it }
            )
        }
    }

    if (showThemePicker) {
        AlertDialog(
            onDismissRequest = { showThemePicker = false },
            title = { Text("Keyboard Themes") },
            text = {
                Column {
                    listOf("dark" to "Dark", "light" to "Light").forEach { (value, label) ->
                        val selectTheme = {
                            keyboardTheme = value
                            prefs.edit { putString("keyboard_theme", value) }
                            showThemePicker = false
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = selectTheme)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = keyboardTheme == value, onClick = selectTheme)
                            Text(label, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showThemePicker = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun EmojiSettingsSection(context: Context) {
    val quickEmojiRow = rememberBooleanPreference(context, "emoji_quick_row_enabled", true)
    val emojiQuickRowSize = rememberIntPreference(context, "emoji_quick_row_size", 35)
    val emojiPanelSize = rememberIntPreference(context, "emoji_panel_size", 30)
    val selectedEmojiPanelSize = Prefs.normalizeEmojiPanelSize(emojiPanelSize.value)
    val defaultEmojiTab = rememberIntPreference(context, "default_emoji_tab_type", 1)
    val selectedDefaultEmojiTab = defaultEmojiTab.value.coerceIn(1, 2)
    var emojiStyle by remember { mutableStateOf(EmojiData.style(context)) }

    SettingsGroup(title = "Emoji", icon = Icons.Outlined.EmojiEmotions) {
        item {
            SwitchPreference(
                title = "Emoji row above keys",
                summary = "Show quick-access emojis between the toolbar and keyboard",
                checked = quickEmojiRow.value,
                onCheckedChange = { quickEmojiRow.value = it }
            )
        }
        item {
            SliderPreference(
                title = "Emoji row size",
                value = emojiQuickRowSize.value,
                unit = " dp",
                range = 28f..48f,
                onValueChange = { emojiQuickRowSize.value = it }
            )
        }
        item {
            SliderPreference(
                title = "Emoji panel size",
                value = selectedEmojiPanelSize,
                unit = " sp",
                range = 18f..48f,
                onValueChange = { emojiPanelSize.value = it }
            )
        }
        item {
            ChoicePreference(
                title = "Default emoji tab",
                summary = if (selectedDefaultEmojiTab == 1) "Recent emoji tab" else "Favourite emoji tab",
                selectedValue = selectedDefaultEmojiTab,
                options = listOf(1 to "Recent emoji tab", 2 to "Favourite emoji tab"),
                onSelected = { defaultEmojiTab.value = it }
            )
        }
        item {
            EmojiStylePreference(
                selected = emojiStyle,
                onSelected = {
                    emojiStyle = it
                    EmojiData.setStyle(context, it)
                }
            )
        }
    }
}

@Composable
private fun KeyboardDimensionsSettingsSection(context: Context) {
    val heightPercentage = rememberIntPreference(context, "height_percentage", 100)
    val textSize = rememberIntPreference(context, "text_size", 28)

    SettingsGroup(title = "Keyboard Dimensions", icon = Icons.Outlined.Straighten) {
        item {
            SliderPreference(
                title = "Keyboard height",
                value = heightPercentage.value,
                unit = "%",
                range = 80f..140f,
                onValueChange = { heightPercentage.value = it }
            )
        }
        item {
            SliderPreference(
                title = "Text size",
                value = textSize.value,
                unit = " sp",
                range = 20f..40f,
                onValueChange = { textSize.value = it }
            )
        }
    }
}

@Composable
private fun GesturesAndFeedbackSettingsSection(context: Context) {
    val swipeToErase = rememberBooleanPreference(context, "swipe_to_erase", true)
    val swipeToMoveCursor = rememberBooleanPreference(context, "swipe_to_move_cursor", true)
    val vibration = rememberBooleanPreference(context, "vibration", false)
    val keySound = rememberBooleanPreference(
        context,
        KeySoundSettings.MASTER_ENABLED_KEY,
        KeySoundSettings.MASTER_ENABLED_DEFAULT
    )
    val keySoundVolume = rememberIntPreference(
        context,
        KeySoundSettings.VOLUME_KEY,
        KeySoundSettings.DEFAULT_VOLUME
    )
    val doubleSpacePeriod = rememberBooleanPreference(context, "double_space_period", true)
    val smartAutocorrect = rememberBooleanPreference(context, "smart_autocorrect_enabled", false)

    SettingsGroup(title = "Gestures & Feedback", icon = Icons.Outlined.TouchApp) {
        item {
            SwitchPreference(
                title = "Swipe left on Backspace to erase",
                summary = "Drag the Backspace key to delete text quickly",
                checked = swipeToErase.value,
                onCheckedChange = { swipeToErase.value = it }
            )
        }
        item {
            SwitchPreference(
                title = "Swipe spacebar to move cursor",
                summary = "Slide left or right on the spacebar to move the cursor",
                checked = swipeToMoveCursor.value,
                onCheckedChange = { swipeToMoveCursor.value = it }
            )
        }
        item {
            SwitchPreference(
                title = "Key vibration",
                summary = "Vibrate briefly on key presses",
                checked = vibration.value,
                onCheckedChange = { vibration.value = it }
            )
        }
        item {
            SwitchPreference(
                title = "Keypress sound",
                summary = "Play the device's system keyboard click sound",
                checked = keySound.value,
                onCheckedChange = { keySound.value = it }
            )
        }
        item {
            SliderPreference(
                title = "Keypress sound volume",
                value = keySoundVolume.value,
                unit = "%",
                range = 0f..100f,
                onValueChange = { keySoundVolume.value = it.coerceIn(0, 100) }
            )
        }
        item {
            PreferenceItem(
                title = "Preview system key sounds",
                summary = "Hear standard, spacebar, Backspace, and Enter sounds",
                onClick = { previewAvailableKeySounds(context, keySoundVolume.value) }
            )
        }
        KeySoundCategory.values().forEach { category ->
            val categoryEnabled = rememberBooleanPreference(
                context,
                category.preferenceKey,
                KeySoundSettings.CATEGORY_DEFAULT_ENABLED
            )
            item {
                SwitchPreference(
                    title = category.title,
                    checked = categoryEnabled.value,
                    onCheckedChange = { categoryEnabled.value = it }
                )
            }
        }
        item {
            SwitchPreference(
                title = "Double-space inserts period",
                summary = "Double-tap the spacebar to type a period and a space",
                checked = doubleSpacePeriod.value,
                onCheckedChange = { doubleSpacePeriod.value = it }
            )
        }
        item {
            SwitchPreference(
                title = "Smart Auto-correct",
                summary = "Automatically correct a word when you press Space",
                checked = smartAutocorrect.value,
                onCheckedChange = { smartAutocorrect.value = it }
            )
        }
    }
}

@Composable
private fun PredictionAndLearningSettingsSection(context: Context) {
    val personalizedLearning = rememberBooleanPreference(context, "personalized_learning_enabled", true)
    val personalDictionaryStore = remember { PersonalDictionaryStore(context) }
    var learnedWords by remember { mutableStateOf(personalDictionaryStore.getLearnedWords()) }
    var showManageLearnedWordsDialog by remember { mutableStateOf(false) }
    var showClearLearnedDataDialog by remember { mutableStateOf(false) }

    SettingsGroup(title = "Prediction & Learning", icon = Icons.Outlined.AutoAwesome) {
        item {
            SwitchPreference(
                title = "Personalized suggestions",
                summary = "Learn frequently used words and phrases on this device only",
                checked = personalizedLearning.value,
                onCheckedChange = { personalizedLearning.value = it }
            )
        }
        item {
            PreferenceItem(
                title = "Manage learned words",
                summary = "Review and remove words learned from your typing",
                onClick = { showManageLearnedWordsDialog = true }
            )
        }
        item {
            PreferenceItem(
                title = "Clear learned prediction data",
                summary = "Delete locally learned frequencies, phrases, and emoji preferences; keep custom dictionary words",
                onClick = { showClearLearnedDataDialog = true }
            )
        }
    }

    if (showManageLearnedWordsDialog) {
        AlertDialog(
            onDismissRequest = { showManageLearnedWordsDialog = false },
            title = { Text("Manage learned words") },
            text = {
                if (learnedWords.isEmpty()) {
                    Text("No learned words yet.")
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(learnedWords, key = { it.word }) { learnedWord ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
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

    if (showClearLearnedDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearLearnedDataDialog = false },
            title = { Text("Clear learned prediction data?") },
            text = {
                Text("This removes locally learned word, phrase, and emoji preference data. Words you added to the personal dictionary are kept.")
            },
            confirmButton = {
                TextButton(onClick = {
                    personalDictionaryStore.clearLearnedData()
                    context.getSharedPreferences("emoji_suggestion_learning", Context.MODE_PRIVATE)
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
}

@Composable
private fun SmartClipboardSettingsSection(context: Context) {
    val clipboardSuggestions = rememberBooleanPreference(context, "clipboard_suggestions_enabled", true)
    var isClipboardEnabled by remember { mutableStateOf(ClipboardHistoryManager.isEnabled(context)) }
    var showRecycleBin by remember { mutableStateOf(false) }
    var recycleBinItems by remember { mutableStateOf(ClipboardHistoryManager.getRecycleBin(context)) }
    var expirationHours by remember { mutableIntStateOf(ClipboardHistoryManager.getExpirationHours(context)) }
    var showExpirationDialog by remember { mutableStateOf(false) }

    SettingsGroup(title = "Smart Clipboard", icon = Icons.Outlined.ContentPaste) {
        item {
            SwitchPreference(
                title = "Clipboard suggestions",
                summary = "Show the latest copied text in the suggestion bar",
                checked = clipboardSuggestions.value,
                onCheckedChange = { clipboardSuggestions.value = it }
            )
        }
        item {
            SwitchPreference(
                title = "Clipboard History",
                summary = "Automatically save copied text locally",
                checked = isClipboardEnabled,
                onCheckedChange = { checked ->
                    isClipboardEnabled = checked
                    ClipboardHistoryManager.setEnabled(context, checked)
                }
            )
        }
        item {
            PreferenceItem(
                title = "Clear Clipboard History",
                summary = "Delete all stored copied items",
                onClick = {
                    ClipboardHistoryManager.clearAll(context)
                    Toast.makeText(context, "Clipboard history cleared", Toast.LENGTH_SHORT).show()
                }
            )
        }
        item {
            PreferenceItem(
                title = "Clips Recycle Bin",
                summary = if (recycleBinItems.isEmpty()) "Empty" else "${recycleBinItems.size} deleted clip(s) available to restore",
                onClick = {
                    recycleBinItems = ClipboardHistoryManager.getRecycleBin(context)
                    showRecycleBin = true
                }
            )
        }
        item {
            PreferenceItem(
                title = "Remove unpinned items after",
                summary = if (expirationHours == 0) "Never" else "$expirationHours hour(s)",
                onClick = { showExpirationDialog = true }
            )
        }
    }

    if (showRecycleBin) {
        AlertDialog(
            onDismissRequest = { showRecycleBin = false },
            title = { Text("Clips Recycle Bin") },
            text = {
                if (recycleBinItems.isEmpty()) {
                    Text("Deleted clips will appear here until permanently removed.")
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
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
}

@Composable
private fun SupportAndAboutSettingsSection(context: Context) {
    SettingsGroup(title = "Support & About", icon = Icons.Outlined.Info) {
        item {
            PreferenceItem(
                title = "Buy Me a Coffee",
                summary = "Support development",
                onClick = { context.startActivity(Intent(context, DonateActivity::class.java)) }
            )
        }
        item {
            PreferenceItem(
                title = "Source Code",
                summary = "View on GitHub",
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, "https://github.com/xzunk/Foxkeyboard".toUri())
                    context.startActivity(intent)
                }
            )
        }
        item {
            PreferenceItem(title = "Version", summary = BuildConfig.VERSION_NAME)
        }
    }
}

@Composable
fun rememberBooleanPreference(context: Context, key: String, defaultValue: Boolean): MutableState<Boolean> {
    val prefs = remember { context.getSharedPreferences("prefs", Context.MODE_PRIVATE) }
    val state = remember { mutableStateOf(prefs.getBoolean(key, defaultValue)) }

    DisposableEffect(key) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, changedKey ->
            if (changedKey == key) {
                state.value = sharedPreferences.getBoolean(key, defaultValue)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    return remember(state) {
        object : MutableState<Boolean> {
            override var value: Boolean
                get() = state.value
                set(newValue) {
                    state.value = newValue
                    prefs.edit { putBoolean(key, newValue) }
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
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, changedKey ->
            if (changedKey == key) {
                state.intValue = sharedPreferences.getInt(key, defaultValue)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    return remember(state) {
        object : MutableState<Int> {
            override var value: Int
                get() = state.intValue
                set(newValue) {
                    state.intValue = newValue
                    prefs.edit { putInt(key, newValue) }
                }

            override fun component1() = value
            override fun component2(): (Int) -> Unit = { value = it }
        }
    }
}
