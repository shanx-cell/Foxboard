package unicode.sinhala.keyboard

import android.annotation.SuppressLint
import android.graphics.drawable.RippleDrawable
import android.widget.GridLayout
import android.graphics.drawable.GradientDrawable
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.os.SystemClock
import android.view.animation.DecelerateInterpolator
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textview.MaterialTextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import unicode.sinhala.com.R
import unicode.sinhala.com.databinding.KeyboardLayoutBinding
import unicode.sinhala.keyboard.clipboard.ClipboardAdapter
import unicode.sinhala.keyboard.clipboard.ClipboardHistoryManager
import unicode.sinhala.keyboard.clipboard.ClipboardItem
import unicode.sinhala.keyboard.clipboard.filterClipboardItems
import kotlin.math.max
import kotlin.math.min
import androidx.core.graphics.drawable.toDrawable
import android.view.inputmethod.EditorInfo

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class KeyboardView(
    context: Context,
    private val clickListener: ClickListener,
    private val swipeListener: SwipeListener,
    private var rowHeight: Int,
    private val darkTheme: Boolean,
    keyBorders: Boolean,
    private val swipeToErase: Boolean,
    private val swipeToMoveCursor: Boolean,
    private var textSize: Int
) : LinearLayout(context) {

    private var numberRowView: View? = null
    private var numberRowConfiguredEnabled: Boolean? = null
    private var numberRowConfiguredHeight: Int? = null
    private var numberRowConfiguredTextSize: Int? = null
    private var keyboardThemeContext: Context? = null
    private val editorControlRepeatHandler = Handler(Looper.getMainLooper())

    private val primaryTextColor: Int
        get() = if (darkTheme) Color.WHITE else Color.rgb(32, 33, 36)
    private val secondaryTextColor: Int
        get() = if (darkTheme) Color.LTGRAY else Color.rgb(95, 99, 104)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun animateSelectedTile(view: View) {
        view.animate().cancel()
        view.scaleX = 0.96f
        view.scaleY = 0.96f
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(120L)
            .start()
    }

    private fun applyThemeIconTints() {
        val themedContext = keyboardThemeContext ?: context
        val foreground = TypedValue()
        val foregroundColor = if (
            themedContext.theme.resolveAttribute(R.attr.foreground, foreground, true)
        ) foreground.data else primaryTextColor
        val tint = ColorStateList.valueOf(foregroundColor)
        listOf(
            binding.backspace,
            binding.btnEmoji,
            binding.emojiView.btnEmojiPanelStickers,
            binding.toolbarTextTools,
            binding.btnClipboard,
            binding.toolbarFont,
            binding.toolbarEdit,
            binding.toolbarExpand
        ).forEach { it.imageTintList = tint }

        if (!darkTheme) {
            listOf(
                binding.clipboardView.btnClearAll,
                binding.clipboardView.btnCloseClipboard,
                binding.clipboardView.btnClipboardFilter,
                binding.clipboardView.btnClipboardShot,
                binding.clipboardView.btnClipboardSettings,
                binding.textEditorPanel.editorBack,
                binding.textEditorPanel.editorDelete,
                binding.root.findViewById<ImageView>(R.id.stylish_decorations_back),
                binding.root.findViewById<ImageView>(R.id.btn_back_text_styles_left),
                binding.root.findViewById<ImageView>(R.id.btn_close_text_styles)
            ).forEach { it.imageTintList = tint }

            binding.clipboardView.tvClipboardSelectedText.backgroundTintList =
                ColorStateList.valueOf(Color.rgb(241, 243, 244))
            val actionBackground = ColorStateList.valueOf(Color.argb(30, 0, 0, 0))
            listOf(
                binding.clipboardView.btnClipboardPin,
                binding.clipboardView.btnClipboardDelete
            ).forEach { button ->
                button.iconTint = tint
                button.backgroundTintList = actionBackground
            }
        }
    }

    fun refreshNumberRow() = setupNumberRow()

    private fun setupNumberRow() {
        val themedContext = keyboardThemeContext ?: context
        val numberClickHandler = clickListener
        val enabled = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getBoolean("number_row_enabled", false)
        if (numberRowView != null &&
            numberRowConfiguredEnabled == enabled &&
            numberRowConfiguredHeight == rowHeight &&
            numberRowConfiguredTextSize == textSize
        ) return
        val keyboardRows = binding.keyboardRows
        val frame = keyboardRows.parent as? FrameLayout ?: return
        numberRowView?.let(frame::removeView)
        val numberRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding((2 * resources.displayMetrics.density).toInt(), 0,
                (2 * resources.displayMetrics.density).toInt(), 0)
            visibility = if (enabled) View.VISIBLE else View.GONE
        }
        val density = resources.displayMetrics.density
        val keyHeight = rowHeight
        for (digit in 1..9) {
            val key = KeyboardButton(themedContext, null).apply {
                text = digit.toString()
                tag = digit.toString()
                gravity = Gravity.CENTER
                setTextColor(primaryTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize.toFloat())
                background = AppCompatResources.getDrawable(themedContext, R.drawable.key_background_normal)
                clickListener = { numberClickHandler.numberClick(it, literal = true) }
                showPreviewBeforeClick = true
                previewEnabled = true
                layoutParams = LinearLayout.LayoutParams(0, keyHeight, 1f).apply {
                    setMargins((2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt())
                }
            }
            numberRow.addView(key)
        }
        val zero = KeyboardButton(themedContext, null).apply {
            text = "0"
            tag = "0"
            gravity = Gravity.CENTER
            setTextColor(primaryTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize.toFloat())
            background = AppCompatResources.getDrawable(themedContext, R.drawable.key_background_normal)
            clickListener = { numberClickHandler.numberClick(it, literal = true) }
            showPreviewBeforeClick = true
            previewEnabled = true
            layoutParams = LinearLayout.LayoutParams(0, keyHeight, 1f).apply {
                setMargins((2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt())
            }
        }
        numberRow.addView(zero)
        numberRowView = numberRow
        frame.addView(numberRow, 0, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, keyHeight, Gravity.TOP
        ))
        val rowParams = keyboardRows.layoutParams as FrameLayout.LayoutParams
        rowParams.topMargin = if (enabled) keyHeight else 0
        keyboardRows.layoutParams = rowParams
        numberRowConfiguredEnabled = enabled
        numberRowConfiguredHeight = rowHeight
        numberRowConfiguredTextSize = textSize
    }

    private fun setKeyboardRowsVisible(visible: Boolean) {
        binding.keyboardRows.visibility = if (visible) VISIBLE else GONE
        numberRowView?.visibility = if (visible && numberRowConfiguredEnabled == true) VISIBLE else GONE
    }

    private fun resetPanelView(view: View) {
        view.animate().cancel()
        view.visibility = GONE
        view.alpha = 1f
        view.translationX = 0f
        view.translationY = 0f
    }

    private fun restoreMainKeyboard() {
        if (!::binding.isInitialized) return
        stylishPanelAnimationToken++
        emojiPanelAnimationToken++
        listOf(
            binding.featurePanel.root,
            binding.textStylePanel,
            binding.editToolbar.root,
            binding.root.findViewById<View>(R.id.stylish_decorations_panel),
            binding.emojiView.root,
            binding.clipboardView.root,
            binding.numpadView.root,
            binding.calculatorView.root,
            binding.textEditorPanel.root
        ).forEach(::resetPanelView)
        isNumpadMode = false
        featureMenuOpen = false
        applyFeatureMenuState(false)
        binding.topBar.visibility = VISIBLE
        binding.btnEmoji.setImageResource(R.drawable.ic_emoji)
        binding.btnClipboard.setImageResource(R.drawable.ic_clipboard)
        clickListener.menuStateChanged(false)
        setKeyboardRowsVisible(true)
        setEmojiQuickAccessVisible(true)
    }

    fun resetPanelsForKeyboardResume() {
        restoreMainKeyboard()
    }

    override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP &&
            ::binding.isInitialized
        ) {
            if (binding.textEditorPanel.root.isVisible) {
                toggleTextEditor()
                return true
            }
            if (binding.root.findViewById<View>(R.id.stylish_decorations_panel).isVisible) {
                closeStylishDecorationsPanel()
                return true
            }
            if (binding.calculatorView.root.isVisible || binding.emojiView.root.isVisible) {
                if (binding.calculatorView.root.isVisible) toggleCalculatorView(false)
                else toggleEmojiView(false)
                return true
            }
        }
        return super.dispatchKeyEventPreIme(event)
    }

    interface ClickListener {
        fun letterOrSymbolClick(tag: String)
        fun emojiClick(tag: String, recordRecent: Boolean = true)
        fun numberClick(tag: String, literal: Boolean = false)
        fun functionClick(type: Function, isRepeat: Boolean = false)
        fun canDeleteText(): Boolean
        fun featureClick(feature: String)
        fun textStyleClick(index: Int?)
        fun decorationClick(index: Int?)
        fun specialClick(tag: String)
        fun clipboardItemClick(item: ClipboardItem)
        fun menuStateChanged(open: Boolean)
        fun glideTypingEnabled(): Boolean
        fun recognizeGlidePath(path: String): String?
        fun commitGlideWord(word: String)
    }

    interface SwipeListener {
        fun eraseDo()
        fun eraseUndo()
        fun eraseDone()
        fun moveRight()
        fun moveLeft()
    }

    private var lastBackspaceDownTime = 0L
    private var lastSpaceTapTime = 0L

    var keyboardVisible = false

    private lateinit var binding: KeyboardLayoutBinding
    private lateinit var emojiAdapter: EmojiAdapter
    private lateinit var emojiSearchAdapter: EmojiSearchAdapter
    private lateinit var emojiGridLayoutManager: GridLayoutManager
    private var emojiSearchModeActive = false
    private var clipboardAdapter: ClipboardAdapter? = null
    private var selectedClipboardItem: ClipboardItem? = null
    private var showPinnedClipboardOnly = false
    private val clipboardCategories = listOf(
        "All", "Recent", "Recent Used", "Frequently Used", "Links", "Emails", "Phone Numbers", "Pinned"
    )
    private var selectedClipboardCategory = "All"
    private var clipboardSearchQuery = ""
    private var flashboardCollapsed = false
    private var flashboardVisibilitySnapshot: List<Pair<View, Int>>? = null
    private var keyboardBackgroundBeforeFlashboard: android.graphics.drawable.Drawable? = null
    private var emojiQuickAccessRequestedVisible = true
    private var selectedEmojiCategory = "Recent"
    private var calculatorExpression = ""
    private var featureMenuOpen = false
    private var incognitoModeEnabled = false
    private var incognitoModeTile: MaterialCardView? = null
    private var incognitoModeIcon: ImageView? = null
    private var incognitoModeDefaultTileColor = Color.TRANSPARENT
    private var incognitoModeDefaultForeground = Color.TRANSPARENT
    private var stylishPanelAnimationToken = 0
    private var emojiPanelAnimationToken = 0
    private var emojiBottomBarAnimationToken = 0
    private var emojiBottomBarRequestedVisible = true
    private val glidePath = StringBuilder()
    private var glideTracking = false
    private var glideActive = false
    private var glideStartX = 0f
    private var glideStartY = 0f
    private var glideLastKey = ""

    private val glideTouchListener = OnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                glideTracking = clickListener.glideTypingEnabled()
                glideActive = false
                glidePath.clear()
                glideLastKey = ""
                glideStartX = event.rawX
                glideStartY = event.rawY
                if (glideTracking) appendGlideKeyAt(event.rawX, event.rawY)
                false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!glideTracking) false else {
                    val dx = event.rawX - glideStartX
                    val dy = event.rawY - glideStartY
                    val threshold = 18f * resources.displayMetrics.density
                    if (!glideActive && dx * dx + dy * dy > threshold * threshold) {
                        glideActive = true
                    }
                    if (glideActive) appendGlideKeyAt(event.rawX, event.rawY)
                    glideActive
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!glideTracking || !glideActive) {
                    glideTracking = false
                    false
                } else {
                    appendGlideKeyAt(event.rawX, event.rawY)
                    val word = clickListener.recognizeGlidePath(glidePath.toString())
                    if (word != null) clickListener.commitGlideWord(word)
                    else if (glideLastKey.isNotEmpty()) clickListener.letterOrSymbolClick(glideLastKey)
                    glideTracking = false
                    glideActive = false
                    true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                glideTracking = false
                glideActive = false
                glidePath.clear()
                glideLastKey = ""
                false
            }
            else -> glideActive
        }
    }

    private fun appendGlideKeyAt(rawX: Float, rawY: Float) {
        val keys = listOf(
            binding.lA, binding.lB, binding.lC, binding.lD, binding.lE, binding.lF, binding.lG,
            binding.lH, binding.lI, binding.lJ, binding.lK, binding.lL, binding.lM, binding.lN,
            binding.lO, binding.lP, binding.lQ, binding.lR, binding.lS, binding.lT, binding.lU,
            binding.lV, binding.lW, binding.lX, binding.lY, binding.lZ
        )
        val target = keys.minByOrNull { key ->
            val location = IntArray(2)
            key.getLocationOnScreen(location)
            val dx = rawX - (location[0] + key.width / 2f)
            val dy = rawY - (location[1] + key.height / 2f)
            dx * dx + dy * dy
        } ?: return
        val label = (target.tag as? String)?.takeIf { it.length == 1 && it[0].isLetter() }
            ?: target.text?.toString()?.takeIf { it.length == 1 && it[0].isLetter() }
            ?: return
        glideLastKey = label
        if (!glidePath.endsWith(label, ignoreCase = true)) glidePath.append(label.lowercase())
    }

    /** The seven fixed toolbar controls shown above the emoji strip. */
    private val toolbarButtons by lazy {
        listOf<View>(
            binding.toolbarLanguage,
            binding.btnEmoji,
            binding.toolbarTextTools,
            binding.btnClipboard,
            binding.toolbarFont,
            binding.toolbarEdit,
            binding.toolbarExpand
        )
    }

    private data class FeatureShortcut(
        val title: String,
        val iconResource: Int
    )

    val viewBlank1: View get() = binding.blank1
    val viewBlank2: View get() = binding.blank2
    val buttonColon: KeyboardButton get() = binding.colonWijesekara
    val buttonActionShift: ImageView get() = binding.shiftIcon

    fun setCapsLockIndicator(locked: Boolean) {
        binding.shiftLockIndicator.visibility = if (locked) VISIBLE else GONE
    }

    val buttonSpecialComma: KeyboardButton get() = binding.comma
    val buttonSpecialCommaWijesekara: KeyboardButton get() = binding.commaWijesekara
    val buttonActionAction: ImageView get() = binding.action

    private val backspaceScope = CoroutineScope(Dispatchers.Main.immediate)
    private var backspaceRepeaterJob: Job? = null

    private fun startBackspaceRepeater() {
        backspaceRepeaterJob?.cancel()
        backspaceRepeaterJob = backspaceScope.launch {
            delay(140L)
            while (isActive) {
                clickListener.functionClick(Function.BACKSPACE, isRepeat = true)
                val heldFor = SystemClock.uptimeMillis() - lastBackspaceDownTime
                delay(
                    when {
                        heldFor > 1800L -> 20L
                        heldFor > 950L -> 32L
                        heldFor > 400L -> 48L
                        else -> 65L
                    }
                )
            }
        }
    }

    private fun stopBackspaceRepeater() {
        backspaceRepeaterJob?.cancel()
        backspaceRepeaterJob = null
    }

    private var swipeStepStartX: Float = 0F
    private val swipeStepDistance: Float = resources.displayMetrics.widthPixels / 15f
    private var startIgnoreSwipe = false
    private var currentSwipeActionType = SwipeActionType.NONE

    private enum class SwipeActionType { ERASE, MOVE_CURSOR, NONE }

    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean {
        if (swipeToErase || swipeToMoveCursor) {
            if (ev != null && ev.pointerCount > 1) startIgnoreSwipe = true
            when (ev?.action) {
                MotionEvent.ACTION_DOWN -> {
                    currentSwipeActionType = SwipeActionType.NONE
                    swipeStepStartX = ev.x
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!startIgnoreSwipe) {
                        val distanceFromDownX: Float = swipeStepStartX - ev.x

                        if (swipeToErase && ev.y < rowHeight * 4 && distanceFromDownX > swipeStepDistance)
                            currentSwipeActionType = SwipeActionType.ERASE
                        else if (swipeToMoveCursor && ev.y >= rowHeight * 4 && (distanceFromDownX > swipeStepDistance || distanceFromDownX < -swipeStepDistance))
                            currentSwipeActionType = SwipeActionType.MOVE_CURSOR

                        return currentSwipeActionType != SwipeActionType.NONE
                    }
                }

                MotionEvent.ACTION_UP -> if (ev.pointerCount == 1) startIgnoreSwipe = false
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean {
        when (event?.action) {
            MotionEvent.ACTION_MOVE -> {
                val swipeDistance = swipeStepStartX - event.x
                if (swipeDistance > swipeStepDistance) {
                    when (currentSwipeActionType) {
                        SwipeActionType.ERASE -> swipeListener.eraseDo()
                        SwipeActionType.MOVE_CURSOR -> swipeListener.moveLeft()
                        SwipeActionType.NONE -> {}
                    }
                    swipeStepStartX = event.x
                    return true // Swipe handled
                } else if (swipeDistance < -swipeStepDistance) {
                    when (currentSwipeActionType) {
                        SwipeActionType.ERASE -> swipeListener.eraseUndo()
                        SwipeActionType.MOVE_CURSOR -> swipeListener.moveRight()
                        SwipeActionType.NONE -> {}
                    }
                    swipeStepStartX = event.x
                    return true // Swipe handled
                }

            }

            MotionEvent.ACTION_UP -> {
                if (currentSwipeActionType != SwipeActionType.NONE) {
                    swipeListener.eraseDone()
                    if (event.pointerCount == 1) startIgnoreSwipe = false
                    return true // Consume the ACTION_UP that ends a swipe
                }

            }
        }

        return false
    }

    init {
        val style = when {
            !darkTheme && keyBorders -> R.style.Light
            !darkTheme && !keyBorders -> R.style.LightNoBorder
            darkTheme && !keyBorders -> R.style.NightNoBorder
            else -> R.style.Night
        }

        val contextThemeWrapper = ContextThemeWrapper(context, style)
        keyboardThemeContext = contextThemeWrapper

        try {
            binding =
                KeyboardLayoutBinding.inflate(LayoutInflater.from(contextThemeWrapper), this, true)
        } catch (t: Throwable) {
            Log.e("KeyboardView", "Themed inflation failed, falling back to default inflater", t)
            try {

                val root =
                    LayoutInflater.from(context).inflate(R.layout.keyboard_layout, this, true)
                binding = KeyboardLayoutBinding.bind(root)
            } catch (fallbackT: Throwable) {

                Log.e(
                    "KeyboardView",
                    "FATAL: Default inflation also failed. The layout XML is likely invalid.",
                    fallbackT
                )
                throw RuntimeException("Failed to inflate keyboard layout.", fallbackT)
            }
        }

        applyThemeIconTints()

        try {
            keyboardBackgroundBeforeFlashboard = binding.root.background
            setupNumberRow()
            binding.panel.setText(R.string.keyboard_panel_123)
            binding.keyRow1.layoutParams.height = rowHeight
            binding.keyRow2.layoutParams.height = rowHeight
            binding.keyRow3.layoutParams.height = rowHeight
            binding.keyRow4.layoutParams.height = rowHeight
            binding.keyRow5.layoutParams.height = rowHeight

            for (row in binding.keyboardRows.children)
                if (row is LinearLayout)
                    for (button in row.children)
                        if (button is KeyboardButton)
                            button.textSize = textSize.toFloat()

            binding.panel.textSize = min(textSize.toFloat(), 16f)
            binding.panel.isSingleLine = true

            // Calculate padding to keep the delete icon sized with the text.
            val density = resources.displayMetrics.density
            // Use fitCenter to allow the delete icon to scale UP if padding is small.
            binding.emojiView.btnEmojiDelete.scaleType = ImageView.ScaleType.FIT_CENTER

            // Target icon size based on text size (roughly matching text height)
            val targetIconSize = textSize * density

            val padding = max(0, ((rowHeight - targetIconSize) / 2).toInt())

            binding.emojiView.btnEmojiDelete.setPadding(padding, padding, padding, padding)


            listOf(
                binding.lA, binding.lB, binding.lC, binding.lD, binding.lE, binding.lF,
                binding.lG, binding.lH, binding.lI, binding.lJ, binding.lK, binding.lL,
                binding.lM, binding.lN, binding.lO, binding.lP, binding.lQ, binding.lR,
                binding.lS, binding.lT, binding.lU, binding.lV, binding.lW, binding.lX,
                binding.lY, binding.lZ
            ).forEach {
                it.setAllCaps(false)
                it.repeatsWhileHeld = true
                it.background = AppCompatResources.getDrawable(
                    contextThemeWrapper,
                    if (darkTheme) R.drawable.key_background_emphasis
                    else R.drawable.key_background_normal
                )
            }

            listOf(
                binding.lQ, binding.lW, binding.lE, binding.lR, binding.lT,
                binding.lY, binding.lU, binding.lI, binding.lO, binding.lP,
                binding.lA, binding.lS, binding.lD, binding.lF, binding.lG,
                binding.lH, binding.lJ, binding.lK, binding.lL,
                binding.lZ, binding.lX, binding.lC, binding.lV, binding.lB,
                binding.lN, binding.lM
            ).forEach { key ->
                key.longPressClickListener = { value ->
                    if (value.all { it.isDigit() }) clickListener.numberClick(value)
                    else clickListener.specialClick(value)
                }
            }
            binding.n0.clickListener = { clickListener.numberClick(it) }
            binding.n1.clickListener = { clickListener.numberClick(it) }
            binding.n2.clickListener = { clickListener.numberClick(it) }
            binding.n3.clickListener = { clickListener.numberClick(it) }
            binding.n4.clickListener = { clickListener.numberClick(it) }
            binding.n5.clickListener = { clickListener.numberClick(it) }
            binding.n6.clickListener = { clickListener.numberClick(it) }
            binding.n7.clickListener = { clickListener.numberClick(it) }
            binding.n8.clickListener = { clickListener.numberClick(it) }
            binding.n9.clickListener = { clickListener.numberClick(it) }

            binding.lA.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lB.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lC.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lD.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lE.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lF.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lG.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lH.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lI.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lJ.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lK.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lL.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lM.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lN.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lO.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lP.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lQ.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lR.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lS.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lT.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lU.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lV.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lW.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lX.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lY.clickListener = { clickListener.letterOrSymbolClick(it) }
            binding.lZ.clickListener = { clickListener.letterOrSymbolClick(it) }

            listOf(
                binding.lA, binding.lB, binding.lC, binding.lD, binding.lE, binding.lF, binding.lG,
                binding.lH, binding.lI, binding.lJ, binding.lK, binding.lL, binding.lM, binding.lN,
                binding.lO, binding.lP, binding.lQ, binding.lR, binding.lS, binding.lT, binding.lU,
                binding.lV, binding.lW, binding.lX, binding.lY, binding.lZ
            ).forEach {
                it.setGestureTouchObserver(glideTouchListener) { clickListener.glideTypingEnabled() }
            }

            binding.symbol1.clickListener = { clickListener.functionClick(Function.NUMBER_PANEL) }

            binding.colonWijesekara.clickListener = { clickListener.specialClick(it) }

            binding.comma.clickListener = { clickListener.specialClick(it) }
            binding.commaWijesekara.clickListener = { clickListener.specialClick(it) }
            binding.dot.clickListener = { clickListener.specialClick(it) }
            binding.comma.longPressDelayMs = 800L
            binding.comma.longPressAction = { toggleEmojiView(true) }
            binding.commaWijesekara.longPressDelayMs = 800L
            binding.commaWijesekara.longPressAction = { toggleEmojiView(true) }
            binding.dot.longPressAction = { toggleCalculatorView(true) }
            binding.dot.previewEnabled = false
            binding.dot.pressedBackgroundOverride = AppCompatResources.getDrawable(
                contextThemeWrapper,
                R.drawable.key_background_emphasis_pressed
            )


            if (binding.space.tag == null || binding.space.tag.toString().isEmpty()) {
                binding.space.tag = " "
            }
            binding.space.setOnClickListener { v ->
                val tagStr = (v.tag as? String)?.takeIf { it.isNotEmpty() } ?: " "
                val now = SystemClock.uptimeMillis()
                val isDoubleTap = now - lastSpaceTapTime <= 350L
                if (Prefs.getDoubleSpacePeriod(context) && isDoubleTap) {
                    clickListener.specialClick(". ")
                } else {
                    clickListener.specialClick(tagStr)
                }
                lastSpaceTapTime = now
            }
            binding.space.setOnLongClickListener {
                clickListener.functionClick(Function.IME)
                true
            }

            binding.lang.setOnClickListener { clickListener.functionClick(Function.LANG) }
            binding.toolbarLanguage.setOnClickListener { clickListener.functionClick(Function.LANG) }
            binding.toolbarTextTools.setOnClickListener { openStylishDecorationsPanel() }
            binding.btnBackTextStylesLeft.setOnClickListener { hideTextStylePanel() }
            binding.btnCloseTextStyles.setOnClickListener { openStylishDecorationsPanel() }
            buildTextStyleOptions()
            buildFeatureShortcuts()
            setupStylishDecorationsPanel()
            binding.toolbarFont.setOnClickListener { toggleTextStylePanel() }
            binding.toolbarEdit.setOnClickListener { clickListener.functionClick(Function.EDIT_TOOLBAR) }
            binding.toolbarExpand.setOnClickListener { toggleFeaturePanel() }
            binding.toolbarExpand.setOnLongClickListener {
                toggleFeaturePanel()
                true
            }
            binding.flashboardPill.setOnClickListener { restoreFromFlashboard() }
            binding.textEditorPanel.root.layoutParams.height = rowHeight * 6
            binding.textEditorPanel.editorBack.setOnClickListener { clickListener.functionClick(Function.EDIT_TOOLBAR) }
            setRepeatingEditorControl(binding.textEditorPanel.editorCursorLeft) { clickListener.functionClick(Function.CURSOR_LEFT) }
            setRepeatingEditorControl(binding.textEditorPanel.editorCursorRight) { clickListener.functionClick(Function.CURSOR_RIGHT) }
            setRepeatingEditorControl(binding.textEditorPanel.editorCursorUp) { clickListener.functionClick(Function.CURSOR_UP) }
            setRepeatingEditorControl(binding.textEditorPanel.editorCursorDown) { clickListener.functionClick(Function.CURSOR_DOWN) }
            binding.textEditorPanel.editorSelect.setOnClickListener { clickListener.functionClick(Function.SELECT_TOGGLE) }
            binding.textEditorPanel.editorCut.setOnClickListener { clickListener.functionClick(Function.CUT) }
            binding.textEditorPanel.editorCopy.setOnClickListener { clickListener.functionClick(Function.COPY) }
            binding.textEditorPanel.editorPaste.setOnClickListener { clickListener.functionClick(Function.PASTE) }
            binding.textEditorPanel.editorSelectAll.setOnClickListener { clickListener.functionClick(Function.EDITOR_SELECT_ALL) }
            binding.textEditorPanel.editorLineStart.setOnClickListener { clickListener.functionClick(Function.CURSOR_LINE_START) }
            binding.textEditorPanel.editorLineEnd.setOnClickListener { clickListener.functionClick(Function.CURSOR_LINE_END) }
            setRepeatingEditorControl(binding.textEditorPanel.editorDelete) { clickListener.functionClick(Function.BACKSPACE) }
            binding.editToolbar.editCursorLeft.setOnClickListener { clickListener.functionClick(Function.CURSOR_LEFT) }
            binding.editToolbar.editCursorRight.setOnClickListener { clickListener.functionClick(Function.CURSOR_RIGHT) }
            binding.editToolbar.editSelectWord.setOnClickListener { clickListener.functionClick(Function.SELECT_WORD) }
            binding.editToolbar.editSelectAll.setOnClickListener { clickListener.functionClick(Function.SELECT_ALL) }
            binding.editToolbar.editCopy.setOnClickListener { clickListener.functionClick(Function.COPY) }
            binding.editToolbar.editCut.setOnClickListener { clickListener.functionClick(Function.CUT) }
            binding.editToolbar.editPaste.setOnClickListener { clickListener.functionClick(Function.PASTE) }
            binding.editToolbar.editUndo.setOnClickListener { clickListener.functionClick(Function.UNDO) }
            binding.editToolbar.editRedo.setOnClickListener { clickListener.functionClick(Function.REDO) }
            binding.panel.clickListener = { clickListener.functionClick(Function.PANEL) }
            binding.panel.showPreviewBeforeClick = true
            binding.panel.deferClickUntilTouchUp = true
            binding.panel.previewEnabled = false

            val panelBaseBackground = binding.panel.background
            val panelPressedBackground = AppCompatResources.getDrawable(
                contextThemeWrapper,
                R.drawable.key_background_pressed
            )
            binding.panel.setGestureTouchObserver(View.OnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> view.background = panelPressedBackground
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.background = panelBaseBackground
                }
                false
            })

            val fastTouchListener = View.OnTouchListener { v, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        when (v.id) {
                            R.id.action -> clickListener.functionClick(Function.ACTION)
                        }
                        true
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        true
                    }

                    else -> false
                }
            }

            binding.shift.setOnClickListener { clickListener.functionClick(Function.SHIFT) }
            binding.shift.setOnTouchListener { view, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> view.setBackgroundResource(R.drawable.key_background_pressed)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.setBackgroundColor(Color.TRANSPARENT)
                }
                false
            }
            binding.action.setOnTouchListener(fastTouchListener)

            val backspaceTouchListener = View.OnTouchListener { v, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        if (clickListener.canDeleteText()) {
                            v.background = AppCompatResources.getDrawable(
                                contextThemeWrapper,
                                R.drawable.key_background_pressed
                            )
                        } else {
                            v.background = android.graphics.Color.TRANSPARENT.toDrawable()
                        }
                        clickListener.functionClick(Function.BACKSPACE)
                        lastBackspaceDownTime = SystemClock.uptimeMillis()
                        v.performClick()
                        startBackspaceRepeater()
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.background = android.graphics.Color.TRANSPARENT.toDrawable()
                        stopBackspaceRepeater()
                    }
                }
                true
            }

            val mainBackspaceBaseBackground = binding.backspace.background
            var mainBackspaceTouchActive = false
            val mainBackspaceTouchListener = View.OnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        mainBackspaceTouchActive = true
                        v.isPressed = true
                        v.background = AppCompatResources.getDrawable(
                            contextThemeWrapper,
                            R.drawable.key_background_pressed
                        )
                        clickListener.functionClick(Function.BACKSPACE)
                        lastBackspaceDownTime = SystemClock.uptimeMillis()
                        v.performClick()
                        startBackspaceRepeater()
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        mainBackspaceTouchActive = false
                        v.isPressed = false
                        v.background = mainBackspaceBaseBackground
                        stopBackspaceRepeater()
                        true
                    }
                    else -> mainBackspaceTouchActive
                }
            }
            binding.backspace.setOnTouchListener(mainBackspaceTouchListener)
            binding.emojiView.btnEmojiDelete.setOnTouchListener(backspaceTouchListener)

            // Emoji Logic
            setPanelHeight(binding.emojiView.root, keyboardReplacementHeight())
            binding.emojiView.emojiBottomBar.layoutParams.height = rowHeight

            val emojiCategories = binding.emojiView.emojiCategories
            val emojiGrid = binding.emojiView.emojiGrid

            EmojiData.ensureLoaded(context)
            val initialEmojiSections = buildEmojiSections()
            val localEmojiAdapter = EmojiAdapter(
                contextThemeWrapper,
                clickListener,
                darkTheme,
                initialEmojiSections,
                Prefs.getEmojiPanelSize(context),
                secondaryTextColor,
                onFavoritesChanged = {
                    if (::emojiAdapter.isInitialized) {
                        val favorites = EmojiData.entriesForCategory(context, "Favorites").map { it.emoji }
                        emojiAdapter.updateSection(
                            "Favorites",
                            favorites,
                            if (favorites.isEmpty()) "No emoji available" else null
                        )
                    }
                }
            )
            emojiAdapter = localEmojiAdapter
            emojiSearchAdapter = EmojiSearchAdapter(contextThemeWrapper, clickListener, darkTheme)
            val emojiSize = Prefs.getEmojiPanelSize(context)
            val emojiColumns = emojiGridColumnCount(emojiSize)
            val emojiLayoutManager = GridLayoutManager(context, emojiColumns)
            emojiLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (localEmojiAdapter.isFullSpanPosition(position)) emojiLayoutManager.spanCount else 1
            }
            emojiLayoutManager.spanSizeLookup.isSpanIndexCacheEnabled = true
            emojiLayoutManager.spanSizeLookup.isSpanGroupIndexCacheEnabled = true
            emojiGridLayoutManager = emojiLayoutManager
            emojiGrid.layoutManager = emojiLayoutManager
            emojiGrid.itemAnimator = null
            emojiGrid.adapter = localEmojiAdapter
            renderEmojiEmptyState(false)

            var activeEmojiCategoryForUi: String? = null
            fun updateActiveEmojiCategory(category: String) {
                if (category !in EmojiData.categories || activeEmojiCategoryForUi == category) return

                val previousView = emojiCategories.children.firstOrNull {
                    it.tag == activeEmojiCategoryForUi
                } as? ImageView
                previousView?.apply {
                    background = null
                    isSelected = false
                    animate().cancel()
                    scaleX = 1f
                    scaleY = 1f
                    imageTintList = ColorStateList.valueOf(primaryTextColor)
                }

                val selectedView = emojiCategories.children.firstOrNull { it.tag == category } as? ImageView
                activeEmojiCategoryForUi = category
                selectedEmojiCategory = category
                if (selectedView != null) {
                    selectedView.background = AppCompatResources.getDrawable(
                        contextThemeWrapper,
                        R.drawable.bg_emoji_category_selected
                    )
                    selectedView.isSelected = true
                    selectedView.animate().cancel()
                    selectedView.scaleX = 1f
                    selectedView.scaleY = 1f
                    selectedView.imageTintList = ColorStateList.valueOf(Color.WHITE)
                    emojiCategories.post { centerEmojiCategoryInRail(selectedView) }
                }
            }

            fun syncCategoryToVisibleContent() {
                if (binding.emojiView.emojiSearch.text.isNotBlank()) return
                val layoutManager = emojiGrid.layoutManager as? GridLayoutManager ?: return
                val firstVisible = layoutManager.findFirstVisibleItemPosition()
                localEmojiAdapter.categoryAtPosition(firstVisible)?.let { updateActiveEmojiCategory(it) }
            }

            val categoryClickListener = OnClickListener { v ->
                val category = v.tag as String
                if (binding.emojiView.emojiSearch.text.isNotBlank()) {
                    binding.emojiView.emojiSearch.setText("")
                }
                val targetPosition = localEmojiAdapter.positionForCategory(category)
                if (targetPosition >= 0) {
                    (emojiGrid.layoutManager as? GridLayoutManager)
                        ?.scrollToPositionWithOffset(targetPosition, 0)
                    updateActiveEmojiCategory(category)
                }
                emojiCategories.post { centerEmojiCategoryInRail(v) }
            }

            emojiGrid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    syncCategoryToVisibleContent()
                    if (!emojiSearchModeActive && binding.emojiView.root.isVisible) {
                        when {
                            dy > 0 -> animateEmojiBottomBarVisibility(false)
                            dy < 0 -> animateEmojiBottomBarVisibility(true)
                        }
                    }
                }

                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) syncCategoryToVisibleContent()
                }
            })

            binding.emojiView.emojiSearchShell.setOnClickListener {
                binding.emojiView.emojiSearch.requestFocus()
                binding.emojiView.emojiSearch.setSelection(binding.emojiView.emojiSearch.length())
                binding.emojiView.emojiSearch.post {
                    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                        ?.showSoftInput(binding.emojiView.emojiSearch, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            binding.emojiView.emojiSearch.setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                    event?.keyCode == KeyEvent.KEYCODE_ENTER
                ) {
                    submitEmojiSearch()
                    true
                } else {
                    false
                }
            }

            val categoryIcons = mapOf(
                "Recent" to R.drawable.ref_category_recent,
                "Favorites" to R.drawable.ref_category_favorites,
                "Smileys" to R.drawable.ref_category_smileys,
                "People" to R.drawable.ref_category_people,
                "Animals" to R.drawable.ref_category_animals,
                "Food" to R.drawable.ref_category_food,
                "Travel" to R.drawable.ref_category_travel,
                "Activities" to R.drawable.ref_category_activities,
                "Objects" to R.drawable.ref_category_objects,
                "Symbols" to R.drawable.ref_category_symbols,
                "Flags" to R.drawable.ref_category_flags,
                "Weather" to R.drawable.ref_category_weather,
                "Arrows" to R.drawable.ref_category_arrows,
                "Shapes" to R.drawable.ref_category_shapes,
                "Misc" to R.drawable.ref_category_misc
            )
            val categoryDensity = resources.displayMetrics.density
            for (category in EmojiData.categories) {
                val categoryView = ImageView(contextThemeWrapper).apply {
                    setImageResource(categoryIcons[category] ?: R.drawable.ic_emoji_smile)
                    imageTintList = ColorStateList.valueOf(primaryTextColor)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setPadding((9 * categoryDensity).toInt(), (9 * categoryDensity).toInt(), (9 * categoryDensity).toInt(), (9 * categoryDensity).toInt())
                    contentDescription = category
                    isFocusable = true
                    isClickable = true
                    tag = category
                    setOnClickListener(categoryClickListener)
                }
                val categorySize = (36f * categoryDensity).toInt()
                val lp = LayoutParams(categorySize, categorySize)
                categoryView.layoutParams = lp
                emojiCategories.addView(categoryView)
            }

            // The first visible section and active category are Recent by default.
            updateActiveEmojiCategory("Recent")
            refreshQuickEmojiRow()

            binding.btnEmoji.setOnClickListener {
                toggleEmojiView(!binding.emojiView.root.isVisible)
            }
            binding.emojiView.btnAbc.setOnClickListener { toggleEmojiView(false) }
            binding.emojiView.btnEmojiCategorySearch.setOnClickListener {
                enterEmojiSearch()
            }
            binding.emojiView.btnEmojiSearchBack.setOnClickListener {
                exitEmojiSearchMode()
                toggleEmojiView(false)
            }
            binding.emojiView.btnEmojiSearchSubmit.setOnClickListener { submitEmojiSearch() }
            binding.emojiView.btnEmojiKeyboard.setOnClickListener { toggleEmojiView(false) }
            binding.emojiView.btnEmojiPanelEmojis.setOnClickListener {
                animateEmojiBottomTab(binding.emojiView.btnEmojiPanelEmojis)
                binding.emojiView.emojiSearch.setText("")
                emojiCategories.children.firstOrNull { it.tag == "Recent" }?.performClick()
            }
            binding.emojiView.btnEmojiPanelStickers.setOnClickListener {
                animateEmojiBottomTab(binding.emojiView.btnEmojiPanelStickers)
                clickListener.featureClick("GIF & Stickers")
            }
            binding.emojiView.btnEmojiDelete.setOnTouchListener(backspaceTouchListener)

            // Clipboard Logic
            binding.clipboardView.root.layoutParams.height = rowHeight * 5

            val localClipboardAdapter = ClipboardAdapter(
                onItemClick = { item ->
                    clickListener.clipboardItemClick(item)
                },
                onItemLongClick = { item ->
                    selectedClipboardItem = item
                    binding.clipboardView.tvClipboardSelectedText.text = item.text
                    binding.clipboardView.clipboardRecycler.visibility = GONE
                    binding.clipboardView.tvEmptyClipboard.visibility = GONE
                    binding.clipboardView.btnClipboardPin.setIconResource(
                        if (item.isPinned) R.drawable.ic_clip_push_unpin else R.drawable.ic_clip_push_pin
                    )
                    binding.clipboardView.btnClipboardPin.contentDescription =
                        if (item.isPinned) "Unpin clip" else "Pin clip"
                    val rail = binding.clipboardView.clipboardActionRail
                    rail.animate().cancel()
                    rail.alpha = 1f
                    rail.translationX = 0f
                    rail.visibility = VISIBLE
                    rail.bringToFront()
                },
                darkTheme = darkTheme
            )
            clipboardAdapter = localClipboardAdapter

            binding.clipboardView.clipboardRecycler.setHasFixedSize(true)
            binding.clipboardView.clipboardRecycler.layoutManager =
                StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
            binding.clipboardView.clipboardRecycler.adapter = localClipboardAdapter
            renderClipboardCategories()

            binding.btnClipboard.setOnClickListener { toggleClipboardView(binding.clipboardView.root.visibility != VISIBLE) }
            binding.clipboardView.btnCloseClipboard.setOnClickListener { toggleClipboardView(false) }
            binding.clipboardView.btnClipboardFilter.setOnClickListener {
                val categoryRow = binding.clipboardView.clipboardCategoryScroll
                val showCategories = categoryRow.visibility != VISIBLE
                categoryRow.visibility = if (showCategories) VISIBLE else GONE
                binding.clipboardView.btnClipboardFilter.isSelected = showCategories
                binding.clipboardView.btnClipboardFilter.contentDescription =
                    if (showCategories) "Hide clip categories" else "Show clip categories"
                if (showCategories) renderClipboardCategories()
            }
            binding.clipboardView.btnClipboardShot.setOnClickListener {
                clipboardSearchQuery = ""
                refreshClipboardList()
            }
            binding.clipboardView.btnClipboardSettings.setOnClickListener {
                clickListener.featureClick("Settings")
            }
            binding.clipboardView.btnClipboardPin.setOnClickListener {
                selectedClipboardItem?.let {
                    ClipboardHistoryManager.togglePin(context, it.id)
                    selectedClipboardItem = null
                    binding.clipboardView.clipboardActionRail.visibility = GONE
                    refreshClipboardList()
                }
            }
            binding.clipboardView.btnClipboardDelete.setOnClickListener {
                selectedClipboardItem?.let {
                    ClipboardHistoryManager.deleteItem(context, it.id)
                    selectedClipboardItem = null
                    binding.clipboardView.clipboardActionRail.visibility = GONE
                    refreshClipboardList()
                }
            }

            binding.clipboardView.switchClipboardToggle.setOnCheckedChangeListener { _, isChecked ->
                ClipboardHistoryManager.setEnabled(context, isChecked)
                refreshClipboardList()
            }

            binding.clipboardView.btnClearAll.setOnClickListener {
                ClipboardHistoryManager.clearAll(context)
                refreshClipboardList()
            }

            // Numpad Setup
            binding.numpadView.root.layoutParams.height = rowHeight * 5

            val numButtons = listOf(
                binding.numpadView.num1, binding.numpadView.num2, binding.numpadView.num3,
                binding.numpadView.num4, binding.numpadView.num5, binding.numpadView.num6,
                binding.numpadView.num7, binding.numpadView.num8, binding.numpadView.num9,
                binding.numpadView.num0
            )
            val numpadEmphasisTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

            for (btn in numButtons) {
                btn.clickListener = { tag ->
                    clickListener.numberClick(tag)
                }
                btn.background = AppCompatResources.getDrawable(
                    contextThemeWrapper,
                    R.drawable.key_background_emphasis
                )
                btn.typeface = numpadEmphasisTypeface
            }

            val numericSymbolButtons = listOf(
                binding.numpadView.numPlus, binding.numpadView.numMinus,
                binding.numpadView.numMultiply, binding.numpadView.numDivide,
                binding.numpadView.numPercent,
                binding.numpadView.numEquals, binding.numpadView.numComma,
                binding.numpadView.numDot
            )
            for (btn in numericSymbolButtons) {
                btn.clickListener = { tag -> clickListener.specialClick(tag) }
                btn.background = AppCompatResources.getDrawable(
                    contextThemeWrapper,
                    R.drawable.key_background_emphasis
                )
                btn.typeface = numpadEmphasisTypeface
            }
            val operatorButtons = listOf(
                binding.numpadView.numPlus, binding.numpadView.numMinus,
                binding.numpadView.numMultiply, binding.numpadView.numDivide
            )
            for (btn in operatorButtons) {
                btn.background = null
            }
            binding.numpadView.numSymbolToggle.typeface = numpadEmphasisTypeface
            binding.numpadView.numSymbolToggle.background = AppCompatResources.getDrawable(
                contextThemeWrapper,
                R.drawable.key_background_emphasis
            )
            binding.numpadView.numAbc.typeface =
                KeyboardTypography.regular(context)
            binding.numpadView.numAbc.textSize = (textSize * 0.72f).coerceIn(16f, 20f)
            binding.numpadView.numAbc.clickListener = {
                clickListener.functionClick(Function.ABC)
            }
            binding.numpadView.numAbc.previewEnabled = false
            binding.numpadView.numAbc.showPreviewBeforeClick = false
            binding.numpadView.numAbc.deferClickUntilTouchUp = true
            binding.numpadView.numAbc.preservePreviewOnDetach = true
            binding.numpadView.numAbc.pressedBackgroundOverride = AppCompatResources.getDrawable(
                contextThemeWrapper,
                R.drawable.key_background_pressed
            )
            binding.numpadView.numSymbolToggle.clickListener = {
                clickListener.functionClick(Function.PANEL)
            }

            applyNumpadTheme()

            binding.numpadView.numBackspace.setOnTouchListener(backspaceTouchListener)
            binding.numpadView.numAction.setOnClickListener { clickListener.functionClick(Function.ACTION) }
            binding.numpadView.numExtraAction.setOnClickListener { clickListener.specialClick(" ") }

            setupCalculator()
        } catch (t: Throwable) {
            Log.e("KeyboardView", "Error during KeyboardView init configuration", t)
            throw t
        }

        // Programmatic creation of suggestion TextViews removed - relies on XML include.
    }

    override fun onDetachedFromWindow() {
        stopBackspaceRepeater()
        backspaceScope.cancel()
        super.onDetachedFromWindow()
    }

    private fun buildTextStyleOptions(animateChosen: Boolean = false) {
        val grid = binding.textStyleGrid
        grid.removeAllViews()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val activeStyle = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getInt("active_text_style", -1)
        val activeTileColor = if (darkTheme) Color.WHITE else Color.rgb(218, 220, 224)
        val inactiveTileColor = if (darkTheme) {
            Color.argb(51, 255, 255, 255)
        } else {
            Color.rgb(241, 243, 244)
        }
        TextStylePresets.all.forEachIndexed { index, preset ->
            val active = if (index == 0) activeStyle < 0 else activeStyle == index
            val tile = FrameLayout(context).apply {
                contentDescription = if (index == 0) "Default text style" else "${preset.label} text style"
                isClickable = true
                isFocusable = true
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 100f * density
                    setColor(if (active) activeTileColor else inactiveTileColor)
                }
                val selectable = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                foreground = selectable.getDrawable(0)
                selectable.recycle()
                setOnTouchListener { view, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> view.animate().cancel().also {
                            view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70L).start()
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate()
                            .scaleX(1f).scaleY(1f).setDuration(120L).start()
                    }
                    false
                }
                setOnClickListener {
                    clickListener.textStyleClick(if (index == 0) null else index)
                    buildTextStyleOptions(animateChosen = true)
                }
            }
            tile.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_stylish_font_check)
                visibility = if (active) VISIBLE else GONE
            }, FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER_VERTICAL).apply {
                marginStart = dp(8)
            })
            tile.addView(TextView(context).apply {
                text = preset.preview
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(
                    when {
                        darkTheme && active -> Color.rgb(117, 117, 117)
                        darkTheme -> Color.WHITE
                        else -> primaryTextColor
                    }
                )
                setPadding(dp(if (index == 0) 24 else 8), 0, dp(8), 0)
            }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                height = (38 * density).toInt()
                setMargins((4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
            }
            grid.addView(tile, params)
            if (animateChosen && active) animateSelectedTile(tile)
        }
    }

    private fun buildFeatureShortcuts() {
        val shortcuts = listOf(
            FeatureShortcut("Contact Us", R.drawable.apk_menu_icon_chat),
            FeatureShortcut("Media Explorer", R.drawable.apk_menu_icon_image),
            FeatureShortcut("Dictionary", R.drawable.apk_menu_icon_dictionary),
            FeatureShortcut("Stylish Name Generator", R.drawable.apk_menu_icon_stylish_name_generator),
            FeatureShortcut("AI (Beta)", R.drawable.apk_menu_icon_ai),
            FeatureShortcut("Incognito Mode", R.drawable.apk_menu_icon_incognito),
            FeatureShortcut("Sticker", R.drawable.apk_menu_icon_sticker),
            FeatureShortcut("Text Stickers", R.drawable.apk_menu_icon_text_stickers),
            FeatureShortcut("Clipboard", R.drawable.apk_menu_icon_clipboard),
            FeatureShortcut("Text Editor", R.drawable.apk_menu_icon_text_editor),
            FeatureShortcut("Emoji", R.drawable.apk_menu_icon_emoji_emotions),
            FeatureShortcut("Translator", R.drawable.apk_menu_icon_translate),
            FeatureShortcut("Stylish Fonts", R.drawable.apk_menu_icon_stylish_font),
            FeatureShortcut("Stylish Decoration", R.drawable.apk_menu_icon_stylish_decoration),
            FeatureShortcut("Voice Typing", R.drawable.apk_menu_icon_mic),
            FeatureShortcut("Unicode Converter", R.drawable.apk_menu_ic_unicode_converter),
            FeatureShortcut("Signature", R.drawable.apk_menu_ic_signature),
            FeatureShortcut("Quick Text", R.drawable.apk_menu_icon_flash),
            FeatureShortcut("Paste", R.drawable.apk_menu_icon_paste),
            FeatureShortcut("Select All", R.drawable.apk_menu_icon_select_all),
            FeatureShortcut("Copy", R.drawable.apk_menu_icon_content_copy),
            FeatureShortcut("Cut", R.drawable.apk_menu_icon_cut),
            FeatureShortcut("Settings", R.drawable.apk_menu_icon_settings)
        )
        val grid = binding.featurePanel.featureItems
        grid.removeAllViews()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val tileColor = if (darkTheme) Color.rgb(54, 52, 59) else Color.rgb(241, 243, 244)
        val itemForeground = primaryTextColor
        shortcuts.forEach { shortcut ->
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(10), dp(10), dp(10), dp(10))
            }
            val themedContext = keyboardThemeContext ?: context
            val tile = MaterialCardView(themedContext).apply {
                radius = dp(24).toFloat()
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(ColorStateList.valueOf(tileColor))
                rippleColor = ColorStateList.valueOf(
                    if (darkTheme) Color.WHITE else Color.argb(36, 0, 0, 0)
                )
                isClickable = true
                isFocusable = true
                contentDescription = shortcut.title
                setOnClickListener {
                    when (shortcut.title) {
                        "Contact Us" -> clickListener.featureClick("Contact Us")
                        "Media Explorer" -> clickListener.featureClick("Media Explorer")
                        "Dictionary" -> clickListener.featureClick("Personal Dictionary")
                        "Incognito Mode" -> clickListener.featureClick("Incognito Mode")
                        "Sticker" -> clickListener.featureClick("GIF & Stickers")
                        "Clipboard" -> clickListener.featureClick("Clipboard")
                        "Text Editor" -> clickListener.functionClick(Function.EDIT_TOOLBAR)
                        "Emoji" -> toggleEmojiView(true)
                        "Stylish Fonts" -> openTextStylePanel()
                        "Stylish Decoration" -> openStylishDecorationsPanel()
                        "Voice Typing" -> clickListener.featureClick("Voice Typing")
                        "Paste" -> clickListener.functionClick(Function.PASTE)
                        "Select All" -> clickListener.functionClick(Function.SELECT_ALL)
                        "Copy" -> clickListener.functionClick(Function.COPY)
                        "Cut" -> clickListener.functionClick(Function.CUT)
                        "Settings" -> clickListener.featureClick("Settings")
                        else -> clickListener.featureClick(shortcut.title)
                    }
                }
            }
            if (shortcut.title == "Incognito Mode") {
                incognitoModeTile = tile
                incognitoModeDefaultTileColor = tileColor
                incognitoModeDefaultForeground = itemForeground
                updateIncognitoModeTile()
            }
            val icon = ImageView(themedContext).apply {
                setImageResource(shortcut.iconResource)
                imageTintList = ColorStateList.valueOf(itemForeground)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
            if (shortcut.title == "Incognito Mode") {
                incognitoModeIcon = icon
                updateIncognitoModeTile()
            }
            tile.addView(icon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            item.addView(tile, LinearLayout.LayoutParams(dp(48), dp(48)))
            item.addView(MaterialTextView(themedContext).apply {
                text = shortcut.title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setTextColor(itemForeground)
                includeFontPadding = true
                letterSpacing = 0f
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.MARQUEE
                isSelected = true
                val apkLineHeightPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    44f,
                    resources.displayMetrics
                ).toInt()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    setLineHeight(apkLineHeightPx)
                } else {
                    val naturalLineHeight = paint.fontMetricsInt.let { it.bottom - it.top }
                    setLineSpacing((apkLineHeightPx - naturalLineHeight).coerceAtLeast(0).toFloat(), 1f)
                }
            }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(5)
            })
            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                height = LayoutParams.WRAP_CONTENT
            }
            grid.addView(item, params)
        }
    }

    private fun setupStylishDecorationsPanel() {
        val panel = binding.root.findViewById<LinearLayout>(R.id.stylish_decorations_panel)
        val grid = binding.root.findViewById<GridLayout>(R.id.stylish_decorations_grid)
        val back = binding.root.findViewById<ImageView>(R.id.stylish_decorations_back)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val decorationTileColor = if (darkTheme) Color.rgb(45, 45, 45) else Color.rgb(241, 243, 244)

        back.setOnClickListener { closeStylishDecorationsPanel() }

        grid.removeAllViews()
        val itemCount = DecorationPresets.all.size + 1
        for (gridIndex in 0 until itemCount) {
            val presetIndex = gridIndex - 1
            val preset = DecorationPresets.all.getOrNull(presetIndex)
            val isDisable = gridIndex == 0
            val tile = FrameLayout(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(22).toFloat()
                    setColor(decorationTileColor)
                }
                tag = if (isDisable) -1 else presetIndex
                contentDescription = if (isDisable) "Disable stylish decorations" else preset?.label
                isClickable = true
                isFocusable = true
                setOnTouchListener { view, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> view.animate().cancel().also {
                            view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70L).start()
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate()
                            .scaleX(1f).scaleY(1f).setDuration(120L).start()
                    }
                    false
                }
                setOnClickListener {
                    clickListener.decorationClick(if (isDisable) null else presetIndex)
                    refreshStylishDecorationSelection(grid, animateChosen = true)
                }
            }
            tile.addView(TextView(context).apply {
                tag = "decoration_preview"
                text = if (isDisable) "Disable" else preset?.preview.orEmpty()
                gravity = Gravity.CENTER
                setTextColor(primaryTextColor)
                textSize = if (isDisable) 12f else 11f
                if (isDisable) setTypeface(typeface, Typeface.BOLD)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(4), 0, dp(4), 0)
            }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            tile.addView(ImageView(context).apply {
                tag = "decoration_selection_check"
                setImageResource(R.drawable.ic_stylish_font_check)
                visibility = GONE
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(2)
                marginEnd = dp(2)
            })
            val params = GridLayout.LayoutParams(
                GridLayout.spec(gridIndex / 3, 1f),
                GridLayout.spec(gridIndex % 3, 1f)
            ).apply {
                width = 0
                height = dp(36)
                setMargins(dp(3), dp(4), dp(3), dp(4))
            }
            grid.addView(tile, params)
        }
        refreshStylishDecorationSelection(grid)
    }

    private fun refreshStylishDecorationSelection(grid: GridLayout, animateChosen: Boolean = false) {
        val activeDecoration = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getInt("active_decoration", -1)
            .takeIf { it == -1 || it in DecorationPresets.all.indices } ?: -1
        val activeTileColor = if (darkTheme) Color.WHITE else Color.rgb(218, 220, 224)
        val decorationTileColor = if (darkTheme) Color.rgb(45, 45, 45) else Color.rgb(241, 243, 244)
        val activeTextColor = if (darkTheme) Color.rgb(117, 117, 117) else primaryTextColor
        for (childIndex in 0 until grid.childCount) {
            val tile = grid.getChildAt(childIndex) as? FrameLayout ?: continue
            val decorationIndex = tile.tag as? Int ?: continue
            val active = decorationIndex == activeDecoration
            val backgroundColor = if (active) activeTileColor else decorationTileColor
            (tile.background as? GradientDrawable)?.setColor(backgroundColor)
            tile.isSelected = active
            if (animateChosen && active) animateSelectedTile(tile)
            tile.findViewWithTag<TextView>("decoration_preview")?.apply {
                setTextColor(if (active) activeTextColor else primaryTextColor)
                setPadding(dp(4), 0, dp(if (active) 20 else 4), 0)
            }
            tile.findViewWithTag<ImageView>("decoration_selection_check")?.visibility =
                if (active) VISIBLE else GONE
        }
    }

    fun openStylishDecorationsPanel() {
        val decorationsPanel = binding.root.findViewById<View>(R.id.stylish_decorations_panel)
        if (decorationsPanel.visibility == VISIBLE) return
        setPanelHeight(decorationsPanel, keyboardReplacementHeight())
        binding.topBar.visibility = GONE
        clickListener.menuStateChanged(false)
        binding.textStylePanel.visibility = GONE
        binding.featurePanel.root.visibility = GONE
        binding.emojiView.root.visibility = GONE
        binding.clipboardView.root.visibility = GONE
        binding.numpadView.root.visibility = GONE
        binding.editToolbar.root.visibility = GONE
        binding.textEditorPanel.root.visibility = GONE
        binding.emojiQuickAccess.visibility = GONE
        setKeyboardRowsVisible(false)
        animatePanelInFromRight(decorationsPanel)
    }

    private fun closeStylishDecorationsPanel() {
        val panel = binding.root.findViewById<View>(R.id.stylish_decorations_panel)
        if (panel.visibility != VISIBLE) return
        val animationToken = ++stylishPanelAnimationToken
        panel.animate().cancel()
        panel.animate()
            .alpha(0f)
            .translationX(-width.toFloat().coerceAtLeast(resources.displayMetrics.widthPixels.toFloat()) * 0.18f)
            .setDuration(140L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (animationToken == stylishPanelAnimationToken) {
                    panel.visibility = GONE
                    panel.alpha = 1f
                    panel.translationX = 0f
                    binding.topBar.visibility = VISIBLE
                    restoreMainKeyboard()
                }
            }
            .start()
    }

    private fun hideTextStylePanel() {
        binding.textStylePanel.visibility = GONE
        binding.topBar.visibility = VISIBLE
        binding.textStylePanel.alpha = 1f
        binding.textStylePanel.translationX = 0f
        setEmojiQuickAccessVisible(true)
        setKeyboardRowsVisible(true)
    }

    private fun animatePanelInFromRight(panel: View) {
        panel.animate().cancel()
        panel.visibility = VISIBLE
        panel.alpha = 0f
        panel.translationX = width.toFloat().coerceAtLeast(resources.displayMetrics.widthPixels.toFloat())
        panel.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(300L)
            .setInterpolator(DecelerateInterpolator(1.5f))
            .start()
    }

    private fun toggleTextStylePanel() {
        val show = binding.textStylePanel.visibility != VISIBLE
        if (show) setPanelHeight(binding.textStylePanel, keyboardReplacementHeight())
        binding.emojiView.root.visibility = GONE
        binding.clipboardView.root.visibility = GONE
        binding.numpadView.root.visibility = GONE
        binding.editToolbar.root.visibility = GONE
        binding.featurePanel.root.visibility = GONE
        binding.textEditorPanel.root.visibility = GONE
        binding.topBar.visibility = if (show) GONE else VISIBLE
        if (show) clickListener.menuStateChanged(false)
        setEmojiQuickAccessVisible(!show)
        setKeyboardRowsVisible(!show)
        if (show) {
            buildTextStyleOptions()
            animatePanelInFromRight(binding.textStylePanel)
        } else {
            binding.textStylePanel.visibility = GONE
            binding.textStylePanel.alpha = 1f
            binding.textStylePanel.translationX = 0f
        }
    }

    private fun toggleFeaturePanel() {
        val show = binding.featurePanel.root.visibility != VISIBLE
        if (show) {
            val toolbarHeight = binding.topBar.height.takeIf { it > 0 }
                ?: (46 * resources.displayMetrics.density).toInt()
            // Rebuild on open so the menu cannot retain an empty/stale GridLayout after
            // another panel has been shown, and keep enough height for the shortcut tiles.
            buildFeatureShortcuts()
            binding.featurePanel.featureItems.visibility = VISIBLE
            val availableHeight = (keyboardReplacementHeight() - toolbarHeight)
                .coerceAtLeast((rowHeight * 4).coerceAtLeast(220))
            setPanelHeight(binding.featurePanel.root, availableHeight)
        }
        binding.textStylePanel.visibility = GONE
        binding.editToolbar.root.visibility = GONE
        binding.textEditorPanel.root.visibility = GONE
        binding.emojiView.root.visibility = GONE
        binding.clipboardView.root.visibility = GONE
        binding.numpadView.root.visibility = GONE
        binding.topBar.visibility = VISIBLE
        binding.featurePanel.root.visibility = if (show) VISIBLE else GONE
        if (show) binding.featurePanel.root.bringToFront()
        featureMenuOpen = show
        applyFeatureMenuState(show)
        clickListener.menuStateChanged(show)
        if (show) {
            setEmojiQuickAccessVisible(false)
            setKeyboardRowsVisible(false)
        } else {
            restoreMainKeyboard()
        }
        if (show) {
            animatePanelInFromRight(binding.featurePanel.root)
        } else {
            binding.featurePanel.root.alpha = 1f
            binding.featurePanel.root.translationX = 0f
        }
    }

    private fun applyFeatureMenuState(open: Boolean) {
        toolbarButtonViews.forEach { it.visibility = VISIBLE }
        binding.toolbarExpand.visibility = VISIBLE
        if (open) binding.suggestionContainer.root.visibility = GONE
    }

    val isFeatureMenuOpen: Boolean get() = featureMenuOpen

    fun setIncognitoModeEnabled(enabled: Boolean) {
        incognitoModeEnabled = enabled
        updateIncognitoModeTile()
    }

    private fun updateIncognitoModeTile() {
        val tile = incognitoModeTile ?: return
        val active = incognitoModeEnabled
        tile.isSelected = active
        tile.contentDescription = if (active) "Incognito Mode, on" else "Incognito Mode"
        tile.setCardBackgroundColor(
            ColorStateList.valueOf(
                if (active) Color.rgb(18, 63, 207) else incognitoModeDefaultTileColor
            )
        )
        tile.strokeWidth = if (active) dp(1).coerceAtLeast(1) else 0
        tile.strokeColor = Color.rgb(47, 101, 255)
        incognitoModeIcon?.imageTintList = ColorStateList.valueOf(
            if (active) Color.WHITE else incognitoModeDefaultForeground
        )
    }

    fun openTextStylePanel() {
        if (binding.textStylePanel.visibility != VISIBLE) toggleTextStylePanel()
    }

    private fun buildEmojiSections(): List<EmojiCategorySection> = EmojiData.categories.map { category ->
        val emojis = EmojiData.entriesForCategory(context, category).map { it.emoji }
        EmojiCategorySection(
            category = category,
            emojis = emojis,
            emptyMessage = if (emojis.isEmpty()) {
                if (category == "Recent") "No recent emoji yet" else "No emoji available"
            } else {
                null
            }
        )
    }

    private fun emojiGridColumnCount(emojiSize: Int): Int {
        val metrics = resources.displayMetrics
        val cellWidthPx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            emojiSize.toFloat(),
            metrics
        ) + 20f
        return (metrics.widthPixels / cellWidthPx).toInt().coerceAtLeast(1)
    }

    private fun preferredInitialEmojiCategory(): String {
        val available = buildEmojiSections().associate { it.category to it.emojis.isNotEmpty() }
        val hasRecent = available["Recent"] == true
        val hasFavorites = available["Favorites"] == true
        return if (Prefs.getDefaultEmojiTabType(context) == 2) {
            when {
                hasFavorites -> "Favorites"
                hasRecent -> "Recent"
                else -> "Smileys"
            }
        } else if (hasRecent) {
            "Recent"
        } else {
            "Smileys"
        }
    }

    /** Rebuilds the compact emoji strip from persisted recent emojis plus the emoji catalogue. */
    fun refreshQuickEmojiRow() {
        if (!::binding.isInitialized) return
        val row = binding.emojiQuickRow
        row.removeAllViews()
        val recent = EmojiData.recentEmojis(context) + EmojiData.frequentEntries(context).map { it.emoji }
        val fallback = EmojiData.emojis["Smileys"].orEmpty()
        val items = (recent + fallback).distinct().take(20)
        val emojiSizeDp = Prefs.getEmojiQuickRowSize(context)
        val density = resources.displayMetrics.density
        val itemSizePx = (emojiSizeDp * density).toInt()
        items.forEach { emoji ->
            val item = TextView(context).apply {
                text = emoji
                typeface = EmojiTypeface.get(context)
                textSize = (emojiSizeDp * 0.75f).coerceIn(20f, 36f)
                gravity = Gravity.CENTER
                setTextColor(primaryTextColor)
                setPadding(3, 0, 3, 0)
                contentDescription = "Insert $emoji"
                setOnClickListener {
                    clickListener.emojiClick(emoji, recordRecent = false)
                }
            }
            val params = LayoutParams(itemSizePx, LayoutParams.MATCH_PARENT)
            params.marginStart = (2 * density).toInt()
            params.marginEnd = (2 * density).toInt()
            row.addView(item, params)
        }
        applyEmojiQuickRowVisibility()
        if (::emojiAdapter.isInitialized) {
            val entries = EmojiData.entriesForCategory(context, "Recent").map { it.emoji }
            emojiAdapter.updateSection(
                "Recent",
                entries,
                if (entries.isEmpty()) "No recent emoji yet" else null
            )
        }
    }

    private fun renderEmojiEmptyState(
        empty: Boolean,
        searching: Boolean = false,
        searchLanding: Boolean = false
    ) {
        if (!::binding.isInitialized) return
        binding.emojiView.emojiGrid.visibility = if (empty) GONE else VISIBLE
        binding.emojiView.emojiEmptyState.visibility = if (empty) VISIBLE else GONE
        if (empty) {
            binding.emojiView.emojiEmptyState.text = when {
                searching -> "No emoji found"
                searchLanding -> context.getString(R.string.emoji_search_empty_recent)
                selectedEmojiCategory == "Recent" -> "No recent emoji yet"
                else -> "No emoji available"
            }
        }
    }

    private fun centerEmojiCategoryInRail(categoryView: View) {
        if (!::binding.isInitialized) return
        val rail = binding.emojiView.emojiCategoriesScroll
        val targetX = (categoryView.left - (rail.width - categoryView.width) / 2)
            .coerceIn(0, (binding.emojiView.emojiCategories.width - rail.width).coerceAtLeast(0))
        rail.smoothScrollTo(targetX, 0)
    }

    private fun animateEmojiBottomTab(selected: View) {
        if (!::binding.isInitialized) return
        val tabs = listOf(
            binding.emojiView.btnEmojiPanelEmojis,
            binding.emojiView.btnEmojiPanelStickers
        )
        tabs.forEach { tab ->
            tab.animate().cancel()
            val active = tab === selected
            tab.background = if (active) {
                AppCompatResources.getDrawable(context, R.drawable.bg_toolbar_circle)
            } else {
                null
            }
            tab.scaleX = if (active) 0.88f else 1f
            tab.scaleY = if (active) 0.88f else 1f
            tab.animate()
                .scaleX(if (active) 1.08f else 1f)
                .scaleY(if (active) 1.08f else 1f)
                .setDuration(if (active) 150L else 120L)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.1f))
                .withEndAction {
                    if (active) tab.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
                }
                .start()
        }
    }

    private fun setEmojiQuickAccessVisible(visible: Boolean) {
        emojiQuickAccessRequestedVisible = visible
        applyEmojiQuickRowVisibility()
    }

    private fun applyEmojiQuickRowVisibility() {
        if (!::binding.isInitialized) return
        if (flashboardCollapsed) {
            binding.emojiQuickAccess.visibility = GONE
            return
        }
        val shouldShow = emojiQuickAccessRequestedVisible && Prefs.getEmojiQuickRowEnabled(context)
        binding.emojiQuickAccess.visibility = if (shouldShow) VISIBLE else GONE
    }

    private fun keyboardReplacementHeight(): Int {
        val numberRowEnabled = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getBoolean("number_row_enabled", false)
        val rowsHeight = rowHeight * (4 + if (numberRowEnabled) 1 else 0)
        val toolbarHeight = binding.topBar.height.takeIf { it > 0 }
            ?: (46 * resources.displayMetrics.density).toInt()
        val emojiHeight = if (Prefs.getEmojiQuickRowEnabled(context)) {
            binding.emojiQuickAccess.layoutParams?.height?.takeIf { it > 0 }
                ?: (48 * resources.displayMetrics.density).toInt()
        } else {
            0
        }
        return rowsHeight + emojiHeight + toolbarHeight
    }

    private fun setPanelHeight(view: View, height: Int) {
        val params = view.layoutParams ?: return
        if (params.height != height) {
            params.height = height
            view.layoutParams = params
        }
    }

    fun refreshQuickEmojiRowVisibility() {
        if (!::binding.isInitialized || flashboardCollapsed) return
        applyEmojiQuickRowVisibility()
    }

    fun refreshEmojiStyle() {
        if (!::binding.isInitialized) return
        emojiAdapter.refreshStyle()
        refreshQuickEmojiRow()
    }

    fun refreshEmojiSize() {
        if (!::binding.isInitialized || !::emojiAdapter.isInitialized) return
        val emojiSize = Prefs.getEmojiPanelSize(context)
        emojiAdapter.setEmojiSize(emojiSize)
        (binding.emojiView.emojiGrid.layoutManager as? GridLayoutManager)?.spanCount =
            emojiGridColumnCount(emojiSize)
    }

    fun setLetterKeys(keySet: Map<String, String>) {
        binding.lA.text = keySet["a"]
        binding.lB.text = keySet["b"]
        binding.lC.text = keySet["c"]
        binding.lD.text = keySet["d"]
        binding.lE.text = keySet["e"]
        binding.lF.text = keySet["f"]
        binding.lG.text = keySet["g"]
        binding.lH.text = keySet["h"]
        binding.lI.text = keySet["i"]
        binding.lJ.text = keySet["j"]
        binding.lK.text = keySet["k"]
        binding.lL.text = keySet["l"]
        binding.lM.text = keySet["m"]
        binding.lN.text = keySet["n"]
        binding.lO.text = keySet["o"]
        binding.lP.text = keySet["p"]
        binding.lQ.text = keySet["q"]
        binding.lR.text = keySet["r"]
        binding.lS.text = keySet["s"]
        binding.lT.text = keySet["t"]
        binding.lU.text = keySet["u"]
        binding.lV.text = keySet["v"]
        binding.lW.text = keySet["w"]
        binding.lX.text = keySet["x"]
        binding.lY.text = keySet["y"]
        binding.lZ.text = keySet["z"]
    }

    fun setSecondaryLabels(secondaryLabels: Map<String, String>?) {
        val labels = secondaryLabels ?: mapOf(
            "q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5",
            "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0",
            "a" to "@", "s" to "#", "d" to "\$", "f" to "%", "g" to "&",
            "h" to "*", "j" to "-", "k" to "=", "l" to "(",
            "z" to ")", "x" to "!", "c" to "\"", "v" to "'", "b" to ":",
            "n" to ";", "m" to "/"
        )
        binding.lQ.setSecondaryLabel(labels["q"])
        binding.lW.setSecondaryLabel(labels["w"])
        binding.lE.setSecondaryLabel(labels["e"])
        binding.lR.setSecondaryLabel(labels["r"])
        binding.lT.setSecondaryLabel(labels["t"])
        binding.lY.setSecondaryLabel(labels["y"])
        binding.lU.setSecondaryLabel(labels["u"])
        binding.lI.setSecondaryLabel(labels["i"])
        binding.lO.setSecondaryLabel(labels["o"])
        binding.lP.setSecondaryLabel(labels["p"])
        val showDefaultSymbolHints = secondaryLabels != null
        binding.lA.setSecondaryLabel(labels["a"], showDefaultSymbolHints)
        binding.lS.setSecondaryLabel(labels["s"], showDefaultSymbolHints)

        binding.lB.setSecondaryLabel(labels["b"], showDefaultSymbolHints)
        binding.lC.setSecondaryLabel(labels["c"], showDefaultSymbolHints)
        binding.lD.setSecondaryLabel(labels["d"], showDefaultSymbolHints)
        binding.lE.setSecondaryLabel(labels["e"])
        binding.lF.setSecondaryLabel(labels["f"], showDefaultSymbolHints)
        binding.lG.setSecondaryLabel(labels["g"], showDefaultSymbolHints)
        binding.lH.setSecondaryLabel(labels["h"], showDefaultSymbolHints)
        binding.lI.setSecondaryLabel(labels["i"])
        binding.lJ.setSecondaryLabel(labels["j"], showDefaultSymbolHints)
        binding.lK.setSecondaryLabel(labels["k"], showDefaultSymbolHints)
        binding.lL.setSecondaryLabel(labels["l"], showDefaultSymbolHints)
        binding.lM.setSecondaryLabel(labels["m"], showDefaultSymbolHints)
        binding.lN.setSecondaryLabel(labels["n"], showDefaultSymbolHints)
        binding.lO.setSecondaryLabel(labels["o"])
        binding.lP.setSecondaryLabel(labels["p"])
        binding.lQ.setSecondaryLabel(labels["q"])
        binding.lR.setSecondaryLabel(labels["r"])
        binding.lS.setSecondaryLabel(labels["s"], showDefaultSymbolHints)
        binding.lT.setSecondaryLabel(labels["t"])
        binding.lU.setSecondaryLabel(labels["u"])
        binding.lV.setSecondaryLabel(labels["v"], showDefaultSymbolHints)
        binding.lW.setSecondaryLabel(labels["w"])
        binding.lX.setSecondaryLabel(labels["x"], showDefaultSymbolHints)
        binding.lY.setSecondaryLabel(labels["y"])
        binding.lZ.setSecondaryLabel(labels["z"], showDefaultSymbolHints)

        val letterKeys = listOf(
            binding.lQ, binding.lW, binding.lE, binding.lR, binding.lT,
            binding.lY, binding.lU, binding.lI, binding.lO, binding.lP,
            binding.lA, binding.lS, binding.lD, binding.lF, binding.lG,
            binding.lH, binding.lJ, binding.lK, binding.lL,
            binding.lZ, binding.lX, binding.lC, binding.lV, binding.lB,
            binding.lN, binding.lM
        )
        val density = resources.displayMetrics.density
        val horizontalInset = 8f * density
        val verticalInset = 6f * density
        letterKeys.forEach {
            // Keep every secondary glyph inside its key with a consistent, slightly higher placement.
            it.setSecondaryLabelMetrics(
                rightPadding = horizontalInset,
                topPadding = verticalInset,
                sizeScale = 0.38f
            )
        }
    }

    fun setNumberSymbolsMode(active: Boolean, secondPage: Boolean, finalHomeRowSymbol: String?) {
        if (!::binding.isInitialized) return
        binding.panel.text = if (active) {
            context.getString(R.string.ui_abc_dacf5c)
        } else {
            context.getString(R.string.keyboard_text_123_40bd001)
        }
        binding.lang.visibility = if (active) GONE else VISIBLE
        binding.symbol1.visibility = if (active) VISIBLE else GONE
        binding.symbol1.text = "12\n34"
        binding.symbol1.textSize = 12f
        binding.symbol1.gravity = Gravity.CENTER
        binding.symbol1.textAlignment = View.TEXT_ALIGNMENT_CENTER
        binding.symbol1.includeFontPadding = false
        binding.symbol1.contentDescription = if (active) "Open numeric keypad" else null
        binding.blank1.visibility = if (active) GONE else VISIBLE
        binding.blank2.visibility = if (active) GONE else VISIBLE
        binding.colonWijesekara.visibility = if (active) VISIBLE else GONE
        finalHomeRowSymbol?.let {
            binding.colonWijesekara.text = it
            binding.colonWijesekara.tag = it
        }
        if (active && secondPage) {
            binding.comma.text = "<"
            binding.comma.tag = "<"
            binding.dot.text = ">"
            binding.dot.tag = ">"
        } else {
            binding.comma.text = ","
            binding.comma.tag = "44"
            binding.dot.text = "."
            binding.dot.tag = "46"
        }
        binding.shift.contentDescription = if (active) {
            "Switch symbol page"
        } else {
            context.getString(R.string.keyboard_a11y_shift_469d5b1)
        }
        binding.shiftIcon.visibility = if (active) GONE else VISIBLE
        binding.shiftSymbolsLabel.visibility = if (active) VISIBLE else GONE
        // Keep the symbol-page switch label at the same regular weight as the other key labels.
        binding.shiftSymbolsLabel.typeface = KeyboardTypography.regular(context)
        if (active) binding.shiftSymbolsLabel.text = if (secondPage) "?123" else "=/<"
    }

    fun setNumberKeys(keyLabels: Map<String, String>) {
        binding.n1.text = keyLabels["1"]
        binding.n2.text = keyLabels["2"]
        binding.n3.text = keyLabels["3"]
        binding.n4.text = keyLabels["4"]
        binding.n5.text = keyLabels["5"]
        binding.n6.text = keyLabels["6"]
        binding.n7.text = keyLabels["7"]
        binding.n8.text = keyLabels["8"]
        binding.n9.text = keyLabels["9"]
        binding.n0.text = keyLabels["0"]
    }

    fun setSpecialKeys(keyLabels: Map<String, String>) {
        keyLabels[";"]?.let { binding.colonWijesekara.text = it }
        keyLabels[","]?.let { binding.commaWijesekara.text = it }
        keyLabels["."]?.let { binding.dot.text = it }
    }

    fun setLangIndicator(text: String) {
        // Video-style circular language button: English starts as "En" and
        // Sinhala layouts are shown with the Sinhala label "සිං".
        binding.toolbarLanguage.text = when (text.uppercase()) {
            "SI", "SINHALA" -> "සිං"
            else -> "En"
        }
        binding.toolbarLanguage.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        binding.toolbarLanguage.contentDescription = if (text.equals("SI", ignoreCase = true)) {
            "Sinhala language"
        } else {
            "English language"
        }
    }

    fun setLangIndicatorIcon(iconResId: Int) {
        binding.lang.setImageResource(iconResId)
    }

    fun updateDimensions(newRowHeight: Int, newTextSize: Int) {
        if (!::binding.isInitialized) return
        if (rowHeight == newRowHeight && textSize == newTextSize) return
        this.rowHeight = newRowHeight
        this.textSize = newTextSize

        binding.keyRow1.layoutParams.height = newRowHeight
        binding.keyRow2.layoutParams.height = newRowHeight
        binding.keyRow3.layoutParams.height = newRowHeight
        binding.keyRow4.layoutParams.height = newRowHeight
        binding.keyRow5.layoutParams.height = newRowHeight

        binding.keyRow1.requestLayout()
        binding.keyRow2.requestLayout()
        binding.keyRow3.requestLayout()
        binding.keyRow4.requestLayout()
        binding.keyRow5.requestLayout()

        for (row in binding.keyboardRows.children) {
            if (row is LinearLayout) {
                for (button in row.children) {
                    if (button is KeyboardButton) {
                        button.textSize = newTextSize.toFloat()
                        button.requestLayout()
                        button.invalidate()
                    }
                }
            }
        }
        binding.panel.textSize = min(newTextSize.toFloat(), 16f)

        val density = resources.displayMetrics.density
        val targetIconSize = newTextSize * density
        val padding = max(0, ((newRowHeight - targetIconSize) / 2).toInt())
        binding.emojiView.btnEmojiDelete.setPadding(padding, padding, padding, padding)

        setPanelHeight(binding.emojiView.root, keyboardReplacementHeight())
        binding.emojiView.emojiSearch.textSize = (newTextSize * 0.42f).coerceIn(13f, 18f)
        binding.emojiView.emojiBottomBar.layoutParams.height = newRowHeight
        binding.clipboardView.root.layoutParams.height = newRowHeight * 5
        binding.numpadView.root.layoutParams.height = newRowHeight * 5
        binding.textEditorPanel.root.layoutParams.height = newRowHeight * 6

        for (row in binding.numpadView.numpadRoot.children) {
            if (row is LinearLayout) {
                for (button in row.children) {
                    if (button is KeyboardButton) {
                        button.textSize = if (button === binding.numpadView.numAbc) {
                            (newTextSize * 0.72f).coerceIn(16f, 20f)
                        } else {
                            (newTextSize * 0.9f).coerceIn(18f, 32f)
                        }
                        button.requestLayout()
                        button.invalidate()
                    }
                }
            }
        }

        refreshQuickEmojiRow()
        binding.keyboardRows.requestLayout()
        binding.root.requestLayout()
        requestLayout()
        invalidate()
    }

    var isNumpadMode = false
        private set

    fun refreshClipboardList() {
        if (!::binding.isInitialized) return
        selectedClipboardItem = null
        binding.clipboardView.clipboardActionRail.visibility = GONE
        val isEnabled = ClipboardHistoryManager.isEnabled(context)
        binding.clipboardView.switchClipboardToggle.isChecked = isEnabled
        val allItems = ClipboardHistoryManager.getItems(context)
        val category = if (showPinnedClipboardOnly) "Pinned" else selectedClipboardCategory
        val items = filterClipboardItems(allItems, category).filter { item ->
            clipboardSearchQuery.isBlank() || item.text.contains(clipboardSearchQuery, ignoreCase = true)
        }

        if (items.isEmpty() || !isEnabled) {
            clipboardAdapter?.submitList(emptyList(), clearSelection = true)
            binding.clipboardView.tvEmptyClipboard.visibility = VISIBLE
            binding.clipboardView.tvEmptyClipboard.text = if (!isEnabled) {
                "Clipboard history is paused."
            } else if (clipboardSearchQuery.isNotBlank()) {
                "No clips found"
            } else {
                when (category) {
                    "Recent" -> "No recent clips"
                    "Recent Used" -> "No recently used clips"
                    "Frequently Used" -> "No frequently used clips"
                    "Links" -> "No links"
                    "Emails" -> "No emails"
                    "Phone Numbers" -> "No phone numbers"
                    "Pinned" -> "No pinned clips"
                    else -> "Copied text will show up here"
                }
            }
            binding.clipboardView.clipboardRecycler.visibility = GONE
        } else {
            binding.clipboardView.tvEmptyClipboard.visibility = GONE
            binding.clipboardView.clipboardRecycler.visibility = VISIBLE
            clipboardAdapter?.submitList(
                items,
                sectionPinnedItems = category == "All",
                clearSelection = true
            )
        }
    }

    private fun renderClipboardCategories() {
        if (!::binding.isInitialized) return
        val row = binding.clipboardView.clipboardCategories
        row.removeAllViews()
        var selectedChip: TextView? = null

        clipboardCategories.forEach { category ->
            val selected = category == selectedClipboardCategory
            val chip = TextView(context).apply {
                text = if (selected) "✓ $category" else category
                textSize = 12f
                setAllCaps(false)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setTextColor(if (selected) Color.WHITE else primaryTextColor)
                contentDescription = if (selected) "$category, selected" else category
                val fillColor = when {
                    selected -> Color.rgb(103, 80, 164)
                    darkTheme -> Color.rgb(54, 54, 58)
                    else -> Color.rgb(242, 243, 247)
                }
                val strokeColor = if (selected) {
                    Color.rgb(103, 80, 164)
                } else if (darkTheme) {
                    Color.rgb(90, 90, 96)
                } else {
                    Color.rgb(224, 225, 230)
                }
                val chipBackground = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18).toFloat()
                    setColor(fillColor)
                    setStroke(dp(1).coerceAtLeast(1), strokeColor)
                }
                background = RippleDrawable(
                    ColorStateList.valueOf(Color.argb(36, 103, 80, 164)),
                    chipBackground,
                    null
                )
                setOnClickListener {
                    selectedClipboardCategory = category
                    showPinnedClipboardOnly = category == "Pinned"
                    renderClipboardCategories()
                    refreshClipboardList()
                }
            }
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34)
            ).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            row.addView(chip, params)
            if (selected) selectedChip = chip
        }

        selectedChip?.let { chip ->
            binding.clipboardView.clipboardCategoryScroll.post {
                val scroll = binding.clipboardView.clipboardCategoryScroll
                val maxScroll = (row.width - scroll.width).coerceAtLeast(0)
                val target = (chip.left - (scroll.width - chip.width) / 2).coerceIn(0, maxScroll)
                scroll.smoothScrollTo(target, 0)
            }
        }
    }

    private fun showClipboardSearchDialog() {
        val input = EditText(context).apply {
            hint = "Search clips"
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setText(clipboardSearchQuery)
            setSelection(text.length)
        }
        AlertDialog.Builder(context)
            .setTitle("Search clips")
            .setView(input)
            .setPositiveButton("Search") { _, _ ->
                clipboardSearchQuery = input.text?.toString()?.trim().orEmpty()
                refreshClipboardList()
            }
            .setNeutralButton("Clear") { _, _ ->
                clipboardSearchQuery = ""
                refreshClipboardList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setupCalculator() {
        binding.calculatorView.root.layoutParams.height = rowHeight * 5
        val buttons = listOf(
            binding.calculatorView.calculator0,
            binding.calculatorView.calculator1,
            binding.calculatorView.calculator2,
            binding.calculatorView.calculator3,
            binding.calculatorView.calculator4,
            binding.calculatorView.calculator5,
            binding.calculatorView.calculator6,
            binding.calculatorView.calculator7,
            binding.calculatorView.calculator8,
            binding.calculatorView.calculator9,
            binding.calculatorView.calculatorDot,
            binding.calculatorView.calculatorDivide,
            binding.calculatorView.calculatorMultiply,
            binding.calculatorView.calculatorPlus,
            binding.calculatorView.calculatorMinus,
            binding.calculatorView.calculatorEquals
        )
        buttons.forEach { button ->
            button.textSize = textSize.toFloat()
            button.previewEnabled = true
            button.showPreviewBeforeClick = false
            button.background = AppCompatResources.getDrawable(
                keyboardThemeContext ?: context,
                R.drawable.bg_calculator_key
            )
            button.clickListener = { value -> onCalculatorInput(value) }
        }
        listOf(
            binding.calculatorView.calculatorDivide,
            binding.calculatorView.calculatorMultiply,
            binding.calculatorView.calculatorMinus,
            binding.calculatorView.calculatorPlus
        ).forEach { it.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        binding.calculatorView.calculatorEquals.typeface =
            Typeface.create("sans-serif-black", Typeface.NORMAL)
        binding.calculatorView.calculatorClear.background =
            AppCompatResources.getDrawable(keyboardThemeContext ?: context, R.drawable.bg_calculator_key)
        binding.calculatorView.calculatorBackspace.background =
            AppCompatResources.getDrawable(keyboardThemeContext ?: context, R.drawable.bg_calculator_key)
        binding.calculatorView.calculatorClear.setOnClickListener {
            calculatorExpression = ""
            updateCalculatorDisplay()
        }
        binding.calculatorView.calculatorBackspace.setOnClickListener {
            if (calculatorExpression.isNotEmpty()) calculatorExpression = calculatorExpression.dropLast(1)
            updateCalculatorDisplay()
        }
        binding.calculatorView.calculatorClose.setOnClickListener { toggleCalculatorView(false) }
        updateCalculatorDisplay()
    }

    private fun onCalculatorInput(rawValue: String) {
        val value = when (rawValue) {
            "÷" -> "/"
            "×" -> "*"
            "−" -> "-"
            else -> rawValue
        }
        if (value == "=") {
            evaluateCalculatorExpression()?.let { result ->
                calculatorExpression = result
                clickListener.specialClick(result)
            }
        } else if (value in listOf("+", "-", "*", "/")) {
            if (calculatorExpression.isEmpty()) {
                if (value == "-") calculatorExpression = value
            } else if (calculatorExpression.last() in "+-*/") {
                calculatorExpression = calculatorExpression.dropLast(1) + value
            } else {
                calculatorExpression += value
            }
        } else if (value == ".") {
            val currentNumber = calculatorExpression.takeLastWhile { it.isDigit() || it == '.' }
            if (!currentNumber.contains('.')) calculatorExpression += if (currentNumber.isEmpty()) "0." else "."
        } else if (value.all { it.isDigit() }) {
            calculatorExpression += value
        }
        updateCalculatorDisplay()
    }

    private fun updateCalculatorDisplay() {
        val display = calculatorExpression
            .replace("/", "÷")
            .replace("*", "×")
            .replace("-", "−")
            .ifEmpty { "" }
        binding.calculatorView.calculatorDisplay.text = display
    }

    private fun evaluateCalculatorExpression(): String? {
        if (calculatorExpression.isBlank() || calculatorExpression.last() in "+-*/") return null
        val numbers = mutableListOf<Double>()
        val operators = mutableListOf<Char>()
        var number = StringBuilder()

        fun applyOperation(): Boolean {
            if (numbers.size < 2 || operators.isEmpty()) return false
            val right = numbers.removeAt(numbers.lastIndex)
            val left = numbers.removeAt(numbers.lastIndex)
            when (operators.removeAt(operators.lastIndex)) {
                '+' -> numbers.add(left + right)
                '-' -> numbers.add(left - right)
                '*' -> numbers.add(left * right)
                '/' -> if (right != 0.0) numbers.add(left / right) else return false
            }
            return true
        }

        fun precedence(operator: Char) = if (operator == '+' || operator == '-') 1 else 2

        calculatorExpression.forEachIndexed { index, char ->
            if (char.isDigit() || char == '.' || (char == '-' && (index == 0 || calculatorExpression[index - 1] in "+-*/"))) {
                number.append(char)
            } else if (char in "+-*/") {
                if (number.isEmpty()) return null
                numbers.add(number.toString().toDoubleOrNull() ?: return null)
                number = StringBuilder()
                while (operators.isNotEmpty() && precedence(operators.last()) >= precedence(char)) {
                    if (!applyOperation()) return null
                }
                operators.add(char)
            } else return null
        }
        if (number.isEmpty()) return null
        numbers.add(number.toString().toDoubleOrNull() ?: return null)
        while (operators.isNotEmpty()) if (!applyOperation()) return null
        if (numbers.size != 1 || !numbers[0].isFinite()) return null
        return if (numbers[0] % 1.0 == 0.0) numbers[0].toLong().toString() else numbers[0].toString()
    }

    fun toggleCalculatorView(visible: Boolean) {
        if (!::binding.isInitialized) return
        val calculator = binding.calculatorView.root
        if (!visible) {
            calculator.animate()
                .translationY(calculator.height.toFloat())
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    calculator.visibility = GONE
                    calculator.translationY = 0f
                    binding.topBar.visibility = VISIBLE
                    setKeyboardRowsVisible(true)
                    setEmojiQuickAccessVisible(true)
                }
                .start()
            return
        }
        binding.textStylePanel.visibility = GONE
        binding.featurePanel.root.visibility = GONE
        binding.editToolbar.root.visibility = GONE
        binding.emojiView.root.visibility = GONE
        binding.clipboardView.root.visibility = GONE
        binding.numpadView.root.visibility = GONE
        binding.textEditorPanel.root.visibility = GONE
        setPanelHeight(calculator, keyboardReplacementHeight())
        binding.topBar.visibility = GONE
        setKeyboardRowsVisible(false)
        calculator.visibility = VISIBLE
        animatePanelInFromRight(calculator)
        setEmojiQuickAccessVisible(false)
    }

    private fun applyNumpadTheme() {
        val themedContext = keyboardThemeContext ?: context
        val foregroundValue = TypedValue()
        val foregroundColor = if (
            themedContext.theme.resolveAttribute(R.attr.foreground, foregroundValue, true)
        ) foregroundValue.data else primaryTextColor

        fun themedDrawable(resourceId: Int) =
            AppCompatResources.getDrawable(themedContext, resourceId)?.mutate()

        val backgroundValue = TypedValue()
        if (themedContext.theme.resolveAttribute(R.attr.fox_background, backgroundValue, true)) {
            binding.numpadView.root.setBackgroundColor(backgroundValue.data)
        }

        listOf(
            binding.numpadView.num1, binding.numpadView.num2, binding.numpadView.num3,
            binding.numpadView.num4, binding.numpadView.num5, binding.numpadView.num6,
            binding.numpadView.num7, binding.numpadView.num8, binding.numpadView.num9,
            binding.numpadView.num0
        ).forEach { button ->
            button.background = themedDrawable(R.drawable.key_background_normal)
            button.setTextColor(foregroundColor)
        }

        listOf(
            binding.numpadView.numPlus, binding.numpadView.numMinus,
            binding.numpadView.numMultiply, binding.numpadView.numDivide
        ).forEach { button ->
            button.background = null
            button.setTextColor(foregroundColor)
        }
        (binding.numpadView.numPlus.parent as? View)?.background =
            themedDrawable(R.drawable.key_background_function)

        listOf(
            binding.numpadView.numPercent, binding.numpadView.numEquals,
            binding.numpadView.numComma, binding.numpadView.numDot,
            binding.numpadView.numSymbolToggle
        ).forEach { button ->
            button.background = themedDrawable(R.drawable.key_background_function)
            button.setTextColor(foregroundColor)
        }
        binding.numpadView.numAbc.setTextColor(foregroundColor)

        binding.numpadView.numExtraAction.background = themedDrawable(R.drawable.key_background_function)
        binding.numpadView.numBackspace.background = themedDrawable(R.drawable.key_background_function)
        binding.numpadView.numAction.background = themedDrawable(R.drawable.key_background_enter)
        val iconTint = ColorStateList.valueOf(foregroundColor)
        binding.numpadView.numExtraAction.imageTintList = iconTint
        binding.numpadView.numBackspace.imageTintList = iconTint
        binding.numpadView.numAction.imageTintList = iconTint
    }

    fun toggleNumpadView(visible: Boolean) {
        if (!::binding.isInitialized) return
        val panelHeight = if (visible) keyboardReplacementHeight() else 0
        binding.textStylePanel.visibility = GONE
        binding.featurePanel.root.visibility = GONE
        binding.calculatorView.root.visibility = GONE
        binding.topBar.visibility = if (visible) GONE else VISIBLE
        setEmojiQuickAccessVisible(!visible)
        isNumpadMode = visible
        if (visible) {
            applyNumpadTheme()
            setPanelHeight(binding.numpadView.root, panelHeight)
            setKeyboardRowsVisible(false)
            binding.emojiView.root.visibility = GONE
            binding.clipboardView.root.visibility = GONE
            binding.numpadView.root.visibility = VISIBLE
            animatePanelInFromRight(binding.numpadView.root)
            binding.btnEmoji.setImageResource(R.drawable.ic_emoji)
            binding.btnClipboard.setImageResource(R.drawable.ic_clipboard)
        } else {
            binding.numpadView.root.visibility = GONE
            setKeyboardRowsVisible(true)
            binding.emojiView.root.visibility = GONE
            binding.clipboardView.root.visibility = GONE
            binding.btnEmoji.setImageResource(R.drawable.ic_emoji)
            binding.btnClipboard.setImageResource(R.drawable.ic_clipboard)
        }
    }

    fun toggleTextEditor() {
        if (!::binding.isInitialized) return
        val show = binding.textEditorPanel.root.visibility != VISIBLE
        if (!show) {
            restoreMainKeyboard()
            return
        }
        setPanelHeight(binding.textEditorPanel.root, keyboardReplacementHeight())
        binding.textStylePanel.visibility = GONE
        binding.editToolbar.root.visibility = GONE
        binding.featurePanel.root.visibility = GONE
        binding.topBar.visibility = GONE
        clickListener.menuStateChanged(false)
        setEmojiQuickAccessVisible(false)
        setKeyboardRowsVisible(false)
        binding.numpadView.root.visibility = GONE
        binding.emojiView.root.visibility = GONE
        binding.clipboardView.root.visibility = GONE
        animatePanelInFromRight(binding.textEditorPanel.root)
    }

    val isTextEditorVisible: Boolean
        get() = ::binding.isInitialized && binding.textEditorPanel.root.isVisible

    private fun setRepeatingEditorControl(view: View, action: () -> Unit) {
        val repeatAction = object : Runnable {
            override fun run() {
                if (!view.isPressed) return
                action()
                editorControlRepeatHandler.postDelayed(this, 50L)
            }
        }
        view.setOnClickListener { action() }
        view.setOnTouchListener { touchedView, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    editorControlRepeatHandler.removeCallbacks(repeatAction)
                    touchedView.isPressed = true
                    touchedView.performClick()
                    editorControlRepeatHandler.postDelayed(repeatAction, 400L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    editorControlRepeatHandler.removeCallbacks(repeatAction)
                    touchedView.isPressed = false
                    true
                }
                else -> true
            }
        }
    }

    fun setEditorSelectionMode(enabled: Boolean) {
        if (!::binding.isInitialized) return
        binding.textEditorPanel.editorSelect.isSelected = enabled
        binding.textEditorPanel.editorSelect.setTextColor(if (enabled) Color.WHITE else primaryTextColor)
        binding.textEditorPanel.editorSelect.setBackgroundColor(if (enabled) Color.BLUE else Color.TRANSPARENT)
    }

    fun toggleFlashboard() {
        if (!::binding.isInitialized) return
        if (flashboardCollapsed) {
            restoreFromFlashboard()
            return
        }

        val managedViews = listOf(
            binding.topBar,
            binding.featurePanel.root,
            binding.textStylePanel,
            binding.editToolbar.root,
            binding.emojiQuickAccess,
            binding.keyboardRows,
            binding.emojiView.root,
            binding.clipboardView.root,
            binding.numpadView.root,
            binding.textEditorPanel.root
        )
        flashboardVisibilitySnapshot = managedViews.map { it to it.visibility }
        flashboardCollapsed = true
        keyboardBackgroundBeforeFlashboard = binding.root.background
        binding.root.background = Color.TRANSPARENT.toDrawable()

        binding.flashboardPill.visibility = VISIBLE
        binding.flashboardPill.alpha = 0f
        binding.flashboardPill.bringToFront()
        binding.flashboardPill.animate().alpha(1f).setDuration(180L).start()

        managedViews.filter { it.isVisible }.forEach { view ->
            view.animate().cancel()
            view.animate()
                .translationY(view.height.coerceAtLeast(rowHeight).toFloat())
                .alpha(0f)
                .setDuration(180L)
                .withEndAction {
                    view.visibility = GONE
                    view.translationY = 0f
                    view.alpha = 1f
                    requestLayout()
                }
                .start()
        }
        requestLayout()
    }

    private fun restoreFromFlashboard() {
        val snapshot = flashboardVisibilitySnapshot ?: return
        flashboardCollapsed = false
        binding.root.background = keyboardBackgroundBeforeFlashboard
        binding.flashboardPill.animate().cancel()
        binding.flashboardPill.visibility = GONE
        binding.flashboardPill.alpha = 1f

        snapshot.forEach { (view, savedVisibility) ->
            view.animate().cancel()
            view.visibility = savedVisibility
            if (savedVisibility == VISIBLE) {
                view.alpha = 0f
                view.translationY = (rowHeight * 0.35f)
                view.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(220L)
                    .start()
            } else {
                view.alpha = 1f
                view.translationY = 0f
            }
        }
        applyEmojiQuickRowVisibility()
        flashboardVisibilitySnapshot = null
        requestLayout()
    }

    private fun enterEmojiSearch() {
        if (!::binding.isInitialized || emojiSearchModeActive || !::emojiSearchAdapter.isInitialized) return
        emojiSearchModeActive = true
        val emojiView = binding.emojiView
        val searchField = emojiView.emojiSearch

        emojiView.emojiCategoryBar.visibility = GONE
        animateEmojiBottomBarVisibility(false)
        emojiView.emojiTopBar.visibility = VISIBLE
        emojiView.emojiSearchControl.visibility = VISIBLE
        emojiView.emojiGrid.layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
        emojiView.emojiGrid.adapter = emojiSearchAdapter

        val recent = EmojiData.recentEmojis(context).take(20)
        emojiSearchAdapter.submitEmojis(recent)
        renderEmojiEmptyState(recent.isEmpty(), searchLanding = true)

        searchField.setText("")
        searchField.requestFocus()
        searchField.post {
            if (emojiSearchModeActive) {
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                    ?.showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun submitEmojiSearch() {
        if (!emojiSearchModeActive || !::emojiSearchAdapter.isInitialized) return
        val searchField = binding.emojiView.emojiSearch
        val query = searchField.text?.toString()?.trim().orEmpty()
        val results = if (query.isBlank()) {
            EmojiData.recentEmojis(context).take(20)
        } else {
            EmojiData.search(context, query).map { it.emoji }
        }
        emojiSearchAdapter.submitEmojis(results)
        renderEmojiEmptyState(
            empty = results.isEmpty(),
            searching = query.isNotBlank(),
            searchLanding = query.isBlank()
        )
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(searchField.windowToken, 0)
        searchField.clearFocus()
    }

    private fun exitEmojiSearchMode() {
        if (!::binding.isInitialized || !emojiSearchModeActive) return
        emojiSearchModeActive = false
        val emojiView = binding.emojiView
        val searchField = emojiView.emojiSearch
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(searchField.windowToken, 0)
        searchField.setText("")
        searchField.clearFocus()

        emojiView.emojiTopBar.visibility = GONE
        emojiView.emojiSearchControl.visibility = GONE
        emojiView.emojiCategoryBar.visibility = VISIBLE
        animateEmojiBottomBarVisibility(true)
        emojiView.emojiGrid.layoutManager = emojiGridLayoutManager
        emojiView.emojiGrid.adapter = emojiAdapter
        emojiAdapter.updateSections(buildEmojiSections())
        renderEmojiEmptyState(false)
        val selectedPosition = emojiAdapter.positionForCategory(selectedEmojiCategory)
        if (selectedPosition >= 0) {
            emojiGridLayoutManager.scrollToPositionWithOffset(selectedPosition, 0)
        }
    }

    private fun animateEmojiBottomBarVisibility(visible: Boolean) {
        if (!::binding.isInitialized) return
        if (visible == emojiBottomBarRequestedVisible) return
        emojiBottomBarRequestedVisible = visible
        val bar = binding.emojiView.emojiBottomBar
        if (!visible && bar.visibility != VISIBLE) return
        val animationToken = ++emojiBottomBarAnimationToken
        bar.animate().cancel()
        if (visible) {
            bar.visibility = VISIBLE
            bar.alpha = 0f
            bar.translationY = dp(10).toFloat()
            bar.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(150L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        } else if (bar.visibility == VISIBLE) {
            bar.animate()
                .alpha(0f)
                .translationY(dp(10).toFloat())
                .setDuration(120L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    if (animationToken == emojiBottomBarAnimationToken) {
                        bar.visibility = GONE
                        bar.alpha = 1f
                        bar.translationY = 0f
                    }
                }
                .start()
        }
    }

    fun toggleEmojiView(visible: Boolean) {
        if (!::binding.isInitialized) return
        val emojiPanel = binding.emojiView.root
        if (emojiSearchModeActive) exitEmojiSearchMode()
        if (visible == emojiPanel.isVisible) return

        val animationToken = ++emojiPanelAnimationToken
        emojiPanel.animate().cancel()
        binding.calculatorView.root.animate().cancel()
        binding.textStylePanel.visibility = GONE
        binding.featurePanel.root.visibility = GONE
        binding.editToolbar.root.visibility = GONE
        binding.clipboardView.root.visibility = GONE
        binding.textEditorPanel.root.visibility = GONE
        binding.topBar.visibility = if (visible) GONE else VISIBLE
        if (featureMenuOpen) {
            featureMenuOpen = false
            applyFeatureMenuState(false)
        }
        if (visible) {
            clickListener.menuStateChanged(false)
            binding.emojiView.emojiCategoriesScroll.visibility = VISIBLE
            binding.emojiView.emojiCategoryBar.visibility = VISIBLE
            binding.emojiView.emojiBottomBar.visibility = VISIBLE
            animateEmojiBottomBarVisibility(true)
            binding.emojiView.emojiTopBar.visibility = GONE
            binding.emojiView.emojiSearchControl.visibility = GONE
            val initialCategory = preferredInitialEmojiCategory()
            binding.emojiView.emojiCategories.children
                .firstOrNull { it.tag == initialCategory }
                ?.performClick()
        }
        binding.calculatorView.root.visibility = GONE
        binding.calculatorView.root.translationY = 0f
        binding.btnEmoji.setImageResource(R.drawable.ic_emoji)
        binding.btnClipboard.setImageResource(R.drawable.ic_clipboard)
        if (visible) {
            setPanelHeight(emojiPanel, keyboardReplacementHeight())
            binding.numpadView.root.visibility = GONE
            setKeyboardRowsVisible(false)
            setEmojiQuickAccessVisible(false)
            emojiPanel.visibility = VISIBLE
            emojiPanel.alpha = 0f
            emojiPanel.translationX = 0f
            emojiPanel.translationY = dp(18).toFloat()
            emojiPanel.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator(1.5f))
                .start()
        } else {
            val searchField = binding.emojiView.emojiSearch
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(searchField.windowToken, 0)
            searchField.setText("")
            searchField.clearFocus()
            binding.emojiView.emojiTopBar.visibility = GONE
            binding.emojiView.emojiSearchControl.visibility = GONE
            emojiPanel.animate()
                .alpha(0f)
                .translationY(dp(18).toFloat())
                .setDuration(150L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    if (animationToken == emojiPanelAnimationToken) {
                        emojiPanel.visibility = GONE
                        emojiPanel.alpha = 1f
                        emojiPanel.translationY = 0f
                    }
                }
                .start()
            if (isNumpadMode) {
                binding.numpadView.root.visibility = VISIBLE
                setKeyboardRowsVisible(false)
                setEmojiQuickAccessVisible(false)
            } else {
                binding.numpadView.root.visibility = GONE
                setKeyboardRowsVisible(true)
                setEmojiQuickAccessVisible(true)
            }
        }
    }

    fun toggleClipboardView(visible: Boolean) {
        if (!::binding.isInitialized) return
        val panelHeight = if (visible) keyboardReplacementHeight() else 0
        binding.featurePanel.root.visibility = GONE
        if (visible) {
            binding.topBar.visibility = GONE
            setEmojiQuickAccessVisible(false)
            binding.clipboardView.clipboardCategoryScroll.visibility = GONE
            binding.clipboardView.btnClipboardFilter.isSelected = false
            binding.clipboardView.btnClipboardFilter.contentDescription = "Show clip categories"
        }
        if (visible) {
            clickListener.menuStateChanged(false)
            setPanelHeight(binding.clipboardView.root, panelHeight)
            setKeyboardRowsVisible(false)
            binding.numpadView.root.visibility = GONE
            binding.emojiView.root.visibility = GONE
            val panel = binding.clipboardView.root
            panel.animate().cancel()
            panel.alpha = 1f
            panel.translationX = 0f
            panel.translationY = 0f
            panel.visibility = VISIBLE
            binding.btnEmoji.setImageResource(R.drawable.ic_emoji)
            refreshClipboardList()
        } else {
            val panel = binding.clipboardView.root
            panel.animate().cancel()
            panel.visibility = GONE
            panel.alpha = 1f
            panel.translationX = 0f
            panel.translationY = 0f
            binding.topBar.visibility = VISIBLE
            restoreMainKeyboard()
            selectedClipboardItem = null
            binding.clipboardView.clipboardActionRail.visibility = GONE
            clipboardAdapter?.clearSelection()
            binding.btnClipboard.setImageResource(R.drawable.ic_clipboard)
            binding.numpadView.root.visibility = GONE
        }
    }

    // Expose top bar and suggestion views for IME to control
    val topBarView: LinearLayout get() = binding.topBar
    val toolbarExpandView: View get() = binding.toolbarExpand
    val emojiButtonView: ImageView get() = binding.btnEmoji
    val clipboardButtonView: ImageView get() = binding.btnClipboard
    val toolbarButtonViews: List<View> get() = listOf(
        binding.toolbarLanguage,
        binding.btnEmoji,
        binding.toolbarTextTools,
        binding.btnClipboard,
        binding.toolbarFont,
        binding.toolbarEdit
    )
    val numpadActionView: ImageView get() = binding.numpadView.numAction
    // suggestionContainer in the binding is a generated binding object; use its root view when a View is expected
    val suggestionContainerView: View get() = binding.suggestionContainer.root
    fun getEmojiSuggestionTextViews(): List<TextView> = listOf(
        binding.suggestionContainer.emojiSuggestion1,
        binding.suggestionContainer.emojiSuggestion2,
        binding.suggestionContainer.emojiSuggestion3
    )
    fun getSuggestionTextViews(): List<TextView> {
        val list = ArrayList<TextView>()
        // Use the root view of the suggestion container binding to access children
        val suggestionContainerRoot = binding.suggestionContainer.root

        if (suggestionContainerRoot is ViewGroup) {
            // Iterate children and check tag to ensure correct order (0, 1, 2)
            for (child in suggestionContainerRoot.children) {
                if (child is TextView && child.tag?.toString()?.startsWith("suggest_") == true) {
                    list.add(child)
                }
            }
            // Sort the list based on the numeric part of the tag
            list.sortBy { it.tag.toString().substringAfter("_").toIntOrNull() ?: Int.MAX_VALUE }
        }
        return list
    }
}
