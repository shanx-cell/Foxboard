
package unicode.sinhala.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Drawable
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.AttributeSet
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.Gravity.CENTER
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.view.animation.AccelerateInterpolator
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.appcompat.widget.AppCompatTextView
import unicode.sinhala.com.R
import android.util.TypedValue
import androidx.core.content.withStyledAttributes
import java.util.Locale

class KeyboardButton : AppCompatTextView {
    private var isSpecial = false
    private var secondaryLabel: String? = null
    private var secondaryLabelRightPadding = 8f
    private var secondaryLabelTopPadding = 8f
    private var secondaryLabelSizeScale = 0.38f
    private val secondaryLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var previewPopup: PopupWindow? = null
    private var previewContainer: FrameLayout? = null
    private var previewView: AppCompatTextView? = null
    private var previewNumberView: AppCompatTextView? = null
    private var previewAdditionalView: AppCompatTextView? = null
    var pressedBackgroundOverride: Drawable? = null
    private var touchBaseBackground: Drawable? = null
    private var touchBackgroundCaptured = false
    private var restingScaleX = 1f
    private var restingScaleY = 1f
    private var restingTranslationY = 0f
    private var restingTranslationZ = 0f
    private var alternateOptionViews: List<AppCompatTextView> = emptyList()
    private var secondaryAlternateView: AppCompatTextView? = null
    private var selectedAlternateOption: AppCompatTextView? = null
    private var alternateValues: List<String> = emptyList()
    private var secondaryAlternateValue: String? = null
    private var selectedAlternateValue: String? = null
    private var alternateRowItemWidthPx = 0
    private var alternateRowLeftPx = 0
    private var alternateRowTopPx = 0
    private var alternateRowHeightPx = 0
    private var secondaryOptionTopPx = 0
    private var secondaryOptionHeightPx = 0
    private var secondaryOptionWidthPx = 0
    private var popupInnerPaddingPx = 0
    private var popupScreenX = 0
    private var popupScreenY = 0
    private var popupScreenWidth = 0
    private var popupScreenHeight = 0
    private var longPressMenuShown = false
    private var longPressActionInvoked = false
    private var previewIsDismissing = false
    private var previewAnimationGeneration = 0
    private var cachedPreviewColorBackground: Drawable? = null
    private var cachedPreviewPressedColor: Int? = null
    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null
    private var gestureTouchObserver: View.OnTouchListener? = null
    private var deferTapForGesture: (() -> Boolean)? = null
    private var gestureTapDeferred = false

    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init(attrs, 0)
    }
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr) {
        init(attrs, defStyleAttr)
    }

    var clickListener: (tag: String) -> Unit = { }
    var repeatsWhileHeld: Boolean = false
    var previewEnabled: Boolean = true
    var showPreviewBeforeClick: Boolean = true
    var deferClickUntilTouchUp: Boolean = false
    var preservePreviewOnDetach: Boolean = false
    var longPressClickListener: ((String) -> Unit)? = null
    var longPressAction: (() -> Unit)? = null
    private var pendingTapValue: String? = null
    private var pendingAlternateCommit: Runnable? = null
    private var longPressTriggered = false
    private var currentPressValue = ""

    fun setGestureTouchObserver(
        observer: View.OnTouchListener?,
        deferTap: (() -> Boolean)? = null
    ) {
        gestureTouchObserver = observer
        deferTapForGesture = deferTap
    }

    private fun restoreTouchBackground() {
        if (!touchBackgroundCaptured) return
        background = touchBaseBackground
        touchBaseBackground = null
        touchBackgroundCaptured = false
    }

    private fun applyPressedBackground() {
        pressedBackgroundOverride?.let { pressedBackground ->
            if (!touchBackgroundCaptured) {
                touchBaseBackground = background
                touchBackgroundCaptured = true
            }
            background = pressedBackground
        }
    }

    private fun animatePressedIn() {
        val density = resources.displayMetrics.density
        animate().cancel()
        animate()
            .scaleX(restingScaleX * PRESS_SCALE_X)
            .scaleY(restingScaleY * PRESS_SCALE_Y)
            .translationY(restingTranslationY + PRESS_TRANSLATION_Y_DP * density)
            .translationZ(restingTranslationZ - PRESS_TRANSLATION_Z_DP * density)
            .setDuration(PRESS_IN_DURATION_MS)
            .setInterpolator(PRESS_IN_INTERPOLATOR)
            .start()
    }

    private fun animatePressedOut() {
        animate().cancel()
        animate()
            .scaleX(restingScaleX)
            .scaleY(restingScaleY)
            .translationY(restingTranslationY)
            .translationZ(restingTranslationZ)
            .setDuration(PRESS_OUT_DURATION_MS)
            .setInterpolator(PRESS_OUT_INTERPOLATOR)
            .start()
    }

    private fun resetPressedTransform() {
        animate().cancel()
        scaleX = restingScaleX
        scaleY = restingScaleY
        translationY = restingTranslationY
        translationZ = restingTranslationZ
    }

    private fun startRepeating(value: String) {
        stopRepeating()
        longPressTriggered = false
        val hasAlternates = hasLongPressAlternates()
        val holdAction = longPressAction
        if (!repeatsWhileHeld && !hasAlternates && holdAction == null) return

        val repeater = object : Runnable {
            override fun run() {
                if (!isPressed) return
                if (holdAction != null) {
                    longPressActionInvoked = true
                    longPressTriggered = true
                    pendingTapValue = null
                    dismissPreview(immediate = true)
                    holdAction()
                    repeatRunnable = null
                    return
                }
                val secondaryValue = secondaryAlternateValue
                if (secondaryValue != null && longPressClickListener != null) {
                    longPressActionInvoked = true
                    longPressTriggered = true
                    pendingTapValue = null
                    cancelPendingAlternateCommit()
                    showPreview(secondaryValue, alternatePreview = true)
                    val commit = Runnable {
                        pendingAlternateCommit = null
                        dismissPreview(immediate = true)
                        dispatchAlternateValue(secondaryValue)
                    }
                    pendingAlternateCommit = commit
                    repeatHandler.postDelayed(commit, ALTERNATE_PREVIEW_COMMIT_DELAY_MS)
                    repeatRunnable = null
                    return
                }
                if (hasAlternates) {
                    longPressMenuShown = showAlternateMenu()
                    longPressTriggered = true
                    if (longPressMenuShown) cancelGestureObserverForAlternateMenu()
                    repeatRunnable = null
                    return
                }
                if (longPressClickListener != null) {
                    longPressTriggered = true
                    pendingTapValue = null
                    dismissPreview(immediate = true)
                    repeatRunnable = null
                    return
                }
                if (!repeatsWhileHeld) return
                clickListener.invoke(value)
                repeatHandler.postDelayed(this, KEY_REPEAT_INTERVAL_MS)
            }
        }
        repeatRunnable = repeater
        repeatHandler.postDelayed(repeater, KEY_REPEAT_START_DELAY_MS)
    }

    private fun stopRepeating() {
        repeatRunnable?.let(repeatHandler::removeCallbacks)
        repeatRunnable = null
    }

    private fun cancelPendingAlternateCommit() {
        pendingAlternateCommit?.let(repeatHandler::removeCallbacks)
        pendingAlternateCommit = null
    }

    private fun cancelGestureObserverForAlternateMenu() {
        val observer = gestureTouchObserver ?: return
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        try {
            observer.onTouch(this, cancel)
        } finally {
            cancel.recycle()
        }
    }

    override fun onDetachedFromWindow() {
        stopRepeating()
        cancelPendingAlternateCommit()
        restoreTouchBackground()
        resetPressedTransform()
        pendingTapValue = null
        currentPressValue = ""
        if (longPressMenuShown) parent?.requestDisallowInterceptTouchEvent(false)
        longPressMenuShown = false
        longPressActionInvoked = false
        longPressTriggered = false
        dismissPreview(immediate = !preservePreviewOnDetach, dispose = true)
        super.onDetachedFromWindow()
    }

    fun dismissPreview(immediate: Boolean = false, dispose: Boolean = false) {
        val popup = previewPopup
        val preview = previewContainer
        if (popup == null || preview == null || !popup.isShowing) {
            if (dispose) disposePreview()
            return
        }

        if (immediate) {
            previewAnimationGeneration++
            preview.animate().cancel()
            popup.dismiss()
            previewIsDismissing = false
            clearActivePreviewOwner()
            if (dispose) disposePreview()
            return
        }

        if (previewIsDismissing) return
        previewIsDismissing = true
        val generation = ++previewAnimationGeneration
        preview.animate().cancel()
        preview.animate()
            .alpha(0f)
            .scaleX(PREVIEW_EXIT_SCALE)
            .scaleY(PREVIEW_EXIT_SCALE)
            .translationY(0f)
            .setDuration(PREVIEW_EXIT_DURATION_MS)
            .setInterpolator(AccelerateInterpolator(1.3f))
            .withEndAction {
                if (generation == previewAnimationGeneration && previewIsDismissing) {
                    if (popup.isShowing) popup.dismiss()
                    previewIsDismissing = false
                    clearActivePreviewOwner()
                    if (dispose) disposePreview()
                }
            }
    }

    private fun disposePreview() {
        previewPopup?.dismiss()
        previewPopup = null
        previewContainer = null
        previewView = null
        previewNumberView = null
        previewAdditionalView = null
        alternateOptionViews = emptyList()
        secondaryAlternateView = null
        selectedAlternateOption = null
        selectedAlternateValue = null
        alternateRowItemWidthPx = 0
        secondaryOptionHeightPx = 0
        previewIsDismissing = false
        clearActivePreviewOwner()
    }

    private fun clearActivePreviewOwner() {
        if (activePreviewOwner === this) activePreviewOwner = null
    }

    private fun init(attrs: AttributeSet?, defStyleAttr: Int) {
        gravity = CENTER
        isClickable = true
        restingScaleX = scaleX
        restingScaleY = scaleY
        restingTranslationY = translationY
        restingTranslationZ = translationZ
        // Use the regular sans face so key lettering stays consistent across layouts.
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)

        if (attrs != null) {
            context.withStyledAttributes(attrs, R.styleable.KeyboardButton, defStyleAttr, 0) {
                isSpecial = getBoolean(R.styleable.KeyboardButton_isSpecial, false)
            }
        }

        val typedValue = TypedValue()
        context.theme.resolveAttribute(R.attr.foreground, typedValue, true)
        setTextColor(typedValue.data)

        setOnTouchListener { view, event ->
            val gestureConsumed = !longPressMenuShown && gestureTouchObserver?.onTouch(view, event) == true
            if (gestureConsumed) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        view.isPressed = false
                        restoreTouchBackground()
                        animatePressedOut()
                        stopRepeating()
                        pendingTapValue = null
                        dismissPreview(immediate = true)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        view.isPressed = false
                        restoreTouchBackground()
                        animatePressedOut()
                        stopRepeating()
                        pendingTapValue = null
                        gestureTapDeferred = false
                        longPressTriggered = false
                        longPressMenuShown = false
                        longPressActionInvoked = false
                        selectedAlternateValue = null
                        dismissPreview(immediate = true)
                        true
                    }
                    else -> true
                }
            } else when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    applyPressedBackground()
                    view.isPressed = true
                    animatePressedIn()
                    gestureTapDeferred = deferTapForGesture?.invoke() == true
                    // Prefer visible text (what the user sees). Fallback to tag only when text is empty.
                    val visible = text?.toString()?.takeIf { it.isNotEmpty() }
                    val rawTag = tag?.toString()?.takeIf { it.isNotEmpty() } ?: ""
                    val tagString = visible ?: convertTagToText(rawTag)
                    currentPressValue = tagString
                    selectedAlternateValue = null
                    longPressMenuShown = false
                    longPressActionInvoked = false
                    pendingTapValue = tagString.takeIf { hasLongPressAlternates() || longPressAction != null }
                    val dispatchImmediately = pendingTapValue == null &&
                        !gestureTapDeferred && !deferClickUntilTouchUp
                    if (showPreviewBeforeClick && dispatchImmediately) {
                        clickListener.invoke(tagString)
                    }
                    if (showPreviewBeforeClick) showPreview(tagString)
                    else {
                        showPreview(tagString)
                        if (dispatchImmediately) clickListener.invoke(tagString)
                    }
                    startRepeating(tagString)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (longPressMenuShown) {
                        // Keep the original gesture routed here while the finger travels
                        // through the popup or briefly outside its visible bounds.
                        parent?.requestDisallowInterceptTouchEvent(true)
                        updateAlternateSelection(event.rawX, event.rawY)
                    } else {
                        val insideKey = event.x >= 0f && event.x < width &&
                            event.y >= 0f && event.y < height
                        if (insideKey != view.isPressed) {
                            view.isPressed = insideKey
                            if (insideKey) {
                                applyPressedBackground()
                                animatePressedIn()
                            } else {
                                restoreTouchBackground()
                                animatePressedOut()
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    restoreTouchBackground()
                    animatePressedOut()
                    stopRepeating()
                    if (longPressMenuShown) updateAlternateSelection(event.rawX, event.rawY)
                    val tapValue = pendingTapValue
                    pendingTapValue = null
                    when {
                        longPressActionInvoked -> Unit
                        longPressMenuShown -> {
                            val selected = selectedAlternateValue
                            if (selected != null) dispatchAlternateValue(selected)
                            view.performClick()
                        }
                        !longPressTriggered -> {
                            if (tapValue != null) clickListener.invoke(tapValue)
                            else if (gestureTapDeferred || deferClickUntilTouchUp) {
                                clickListener.invoke(currentPressValue)
                            }
                            view.performClick()
                        }
                    }
                    gestureTapDeferred = false
                    if (longPressMenuShown) parent?.requestDisallowInterceptTouchEvent(false)
                    longPressTriggered = false
                    longPressMenuShown = false
                    longPressActionInvoked = false
                    selectedAlternateValue = null
                    if (pendingAlternateCommit == null) dismissPreview()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    restoreTouchBackground()
                    animatePressedOut()
                    stopRepeating()
                    cancelPendingAlternateCommit()
                    pendingTapValue = null
                    if (longPressMenuShown) parent?.requestDisallowInterceptTouchEvent(false)
                    longPressTriggered = false
                    longPressMenuShown = false
                    longPressActionInvoked = false
                    selectedAlternateValue = null
                    gestureTapDeferred = false
                    dismissPreview()
                    true
                }
                else -> false
            }
        }

        if (background == null) {
            // Use AppCompatResources for theme-aware drawable inflation
            background = AppCompatResources.getDrawable(context, R.drawable.key_background)
        }

        if (isSpecial) {
            background = AppCompatResources.getDrawable(context, R.drawable.key_background_special)
        }

        secondaryLabelPaint.color = ContextCompat.getColor(context, R.color.keyboard_number_label)
        secondaryLabelPaint.alpha = 255
        secondaryLabelPaint.textAlign = Paint.Align.RIGHT
        secondaryLabelPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        secondaryLabelPaint.textSize = textSize * 0.38f
    }

    private fun dispatchAlternateValue(value: String) {
        val alternateClick = longPressClickListener
        if (alternateClick != null) alternateClick(value) else clickListener.invoke(value)
    }

    private fun convertTagToText(raw: String): String {
        if (raw.isEmpty()) return ""
        // If tag is a number like "32", interpret as Unicode code point or ASCII
        val digitsOnly = raw.all { it.isDigit() }
        if (digitsOnly) {
            return try {
                val code = raw.toInt()
                when (code) {
                    32 -> " "
                    else -> Character.toChars(code).concatToString()
                }
            } catch (t: Throwable) {
                raw
            }
        }
        return raw
    }

    fun setSecondaryLabel(label: String?, showLabel: Boolean = true) {
        secondaryLabel = label.takeIf { showLabel }
        val mappedAlternate = label?.takeIf {
            it.codePointCount(0, it.length) in 1..8 && isNumberOrSymbolOnly(it)
        }
        alternateValues = emptyList()
        secondaryAlternateValue = mappedAlternate?.takeIf { it != text?.toString() }
        invalidate()
    }

    fun setSecondaryLabelMetrics(rightPadding: Float, topPadding: Float, sizeScale: Float) {
        secondaryLabelRightPadding = rightPadding
        secondaryLabelTopPadding = topPadding
        secondaryLabelSizeScale = sizeScale
        invalidate()
    }

    private fun hasLongPressAlternates(): Boolean =
        alternateValues.isNotEmpty() || secondaryAlternateValue != null

    private fun isNumberOrSymbolOnly(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            val codePoint = value.codePointAt(index)
            val type = Character.getType(codePoint)
            val isSymbolOrPunctuation = when (type) {
                Character.CONNECTOR_PUNCTUATION.toInt(),
                Character.DASH_PUNCTUATION.toInt(),
                Character.START_PUNCTUATION.toInt(),
                Character.END_PUNCTUATION.toInt(),
                Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
                Character.FINAL_QUOTE_PUNCTUATION.toInt(),
                Character.OTHER_PUNCTUATION.toInt(),
                Character.MATH_SYMBOL.toInt(),
                Character.CURRENCY_SYMBOL.toInt(),
                Character.MODIFIER_SYMBOL.toInt(),
                Character.OTHER_SYMBOL.toInt() -> true
                else -> false
            }
            if (!Character.isDigit(codePoint) && !isSymbolOrPunctuation) return false
            index += Character.charCount(codePoint)
        }
        return value.isNotEmpty()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        secondaryLabel?.let {
            secondaryLabelPaint.color = resolveThemeColor(
                R.attr.numberLabel,
                ContextCompat.getColor(context, R.color.keyboard_number_label)
            )
            secondaryLabelPaint.alpha = 255
            secondaryLabelPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            secondaryLabelPaint.textSize = textSize * secondaryLabelSizeScale
            
            canvas.drawText(
                it,
                width.toFloat() - secondaryLabelRightPadding,
                secondaryLabelPaint.textSize + secondaryLabelTopPadding,
                secondaryLabelPaint
            )
        }
    }

    private fun showPreview(value: String, alternatePreview: Boolean = false) {
        if (!previewEnabled || value.isBlank() || value == "\n" || value.length > 3) return

        activePreviewOwner?.takeIf { it !== this }?.dismissPreview(immediate = true)
        activePreviewOwner = this
        val now = SystemClock.uptimeMillis()
        val showLargePreview = isLargePreviewKey(value) && now >= largePreviewCooldownUntil
        if (showLargePreview) largePreviewCooldownUntil = now + LARGE_PREVIEW_COOLDOWN_MS
        val letterOnlyPreview = value.lowercase(Locale.ROOT) in LETTER_ONLY_PREVIEW_KEYS
        val continuousTyping = now - lastPreviewShowAt <= PREVIEW_CONTINUOUS_TYPING_MS
        lastPreviewShowAt = now

        val density = resources.displayMetrics.density
        val popupWidth = ((if (showLargePreview) KEY_PREVIEW_WIDTH_DP else STANDARD_PREVIEW_WIDTH_DP) * density).toInt()
        val popupHeight = ((if (showLargePreview) LARGE_PREVIEW_HEIGHT_DP else STANDARD_PREVIEW_HEIGHT_DP) * density).toInt()
        val container = previewContainer ?: FrameLayout(context).also { previewContainer = it }
        val preview = previewView ?: AppCompatTextView(context).apply {
            gravity = CENTER
            includeFontPadding = false
            textSize = 34f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setPadding((6 * density).toInt(), 0, (6 * density).toInt(), 0)
        }.also { previewView = it }
        if (preview.parent !== container) {
            container.removeAllViews()
            container.addView(preview, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        val previewNumber = secondaryAlternateValue?.takeIf {
            !alternatePreview && !letterOnlyPreview &&
                it.codePointCount(0, it.length) == 1 && it[0].isDigit()
        }
        if (showLargePreview && previewNumber != null) {
            val numberView = previewNumberView ?: AppCompatTextView(context).apply {
                gravity = CENTER
                includeFontPadding = false
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                setTextColor(resolveThemeColor(R.attr.foreground, Color.WHITE))
            }.also { previewNumberView = it }
            numberView.text = previewNumber
            numberView.textSize = 12f
            numberView.alpha = 0.82f
            if (numberView.parent !== container) {
                container.addView(numberView, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                ).apply {
                    topMargin = (7 * density).toInt()
                })
            }
            numberView.visibility = View.VISIBLE
            preview.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            preview.setPadding(0, 0, 0, (8 * density).toInt())
        } else {
            previewNumberView?.visibility = View.GONE
        }
        val previewAdditionalValues = if (
            showLargePreview && !letterOnlyPreview && !alternatePreview
        ) buildList {
            addAll(alternateValues)
            secondaryAlternateValue?.takeIf { !it.all(Char::isDigit) }?.let(::add)
        } else emptyList()
        if (previewAdditionalValues.isNotEmpty()) {
            val additionalView = previewAdditionalView ?: AppCompatTextView(context).apply {
                gravity = CENTER
                includeFontPadding = false
                maxLines = 2
                setTextColor(resolveThemeColor(R.attr.foreground, Color.WHITE))
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            }.also { previewAdditionalView = it }
            additionalView.text = previewAdditionalValues
                .chunked(4)
                .joinToString("\n") { row -> row.joinToString("  ") }
            additionalView.textSize = if (previewAdditionalValues.size > 6) 8f else 10f
            additionalView.alpha = 0.82f
            if (additionalView.parent !== container) {
                container.addView(additionalView, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                ).apply {
                    leftMargin = (2 * density).toInt()
                    rightMargin = (2 * density).toInt()
                    bottomMargin = (3 * density).toInt()
                })
            }
            additionalView.visibility = View.VISIBLE
            preview.gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
            preview.setPadding(0, (4 * density).toInt(), 0, (18 * density).toInt())
        } else if (previewAdditionalView == null) {
            preview.gravity = if (previewNumber != null) {
                Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            } else {
                CENTER
            }
            preview.setPadding(
                if (previewNumber == null) (6 * density).toInt() else 0,
                0,
                if (previewNumber == null) (6 * density).toInt() else 0,
                if (previewNumber != null) (8 * density).toInt() else 0
            )
        } else {
            previewAdditionalView?.visibility = View.GONE
            preview.gravity = if (previewNumber != null) {
                Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            } else {
                CENTER
            }
            preview.setPadding(
                if (previewNumber == null) (6 * density).toInt() else 0,
                0,
                if (previewNumber == null) (6 * density).toInt() else 0,
                if (previewNumber != null) (8 * density).toInt() else 0
            )
        }
        preview.visibility = View.VISIBLE
        val bubble = container.background as? GradientDrawable ?: GradientDrawable().apply {
            cornerRadius = 14 * density
        }.also { container.background = it }
        bubble.setColor(resolvePressedKeyColor())
        preview.setTextColor(resolveThemeColor(R.attr.foreground, Color.WHITE))
        preview.text = value
        preview.textSize = if (showLargePreview) PREVIEW_TEXT_SIZE_SP else STANDARD_PREVIEW_TEXT_SIZE_SP
        val availableTextWidth = (KEY_PREVIEW_WIDTH_DP - PREVIEW_HORIZONTAL_PADDING_DP) * density
        val naturalTextWidth = preview.paint.measureText(value)
        val characterIterator = java.text.BreakIterator.getCharacterInstance(Locale.ROOT).apply {
            setText(value)
        }
        characterIterator.first()
        val isSingleVisibleCharacter = characterIterator.next() == value.length
        if (!isSingleVisibleCharacter && naturalTextWidth > availableTextWidth) {
            preview.textSize = (PREVIEW_TEXT_SIZE_SP * availableTextWidth / naturalTextWidth)
                .coerceAtLeast(MIN_PREVIEW_TEXT_SIZE_SP)
        }
        preview.alpha = 1f
        preview.scaleX = 1f
        preview.scaleY = 1f
        container.alpha = if (previewEnabled) 1f else 0f
        alternateOptionViews = emptyList()
        secondaryAlternateView = null
        selectedAlternateOption = null
        selectedAlternateValue = null

        val popup = previewPopup ?: PopupWindow(container, popupWidth, popupHeight, false).apply {
            isClippingEnabled = false
            isTouchable = false
            elevation = 8 * density
            setBackgroundDrawable(container.background)
        }.also { previewPopup = it; previewContainer = container }
        if (popup.contentView !== container) popup.contentView = container

        val (x, y) = calculatePopupPosition(popupWidth, popupHeight, density)
        updatePopupScreenPosition(x, y)
        popupScreenWidth = popupWidth
        popupScreenHeight = popupHeight
        val wasShowing = popup.isShowing
        val wasDismissing = previewIsDismissing
        val generation = ++previewAnimationGeneration
        container.animate().cancel()
        previewIsDismissing = false

        if (wasShowing) {
            popup.update(x, y, popupWidth, popupHeight)
            if (!previewEnabled) {
                container.alpha = 0f
                container.scaleX = 1f
                container.scaleY = 1f
                container.translationY = 0f
                return
            }
            if (wasDismissing) {
                container.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .setDuration(PREVIEW_REENTRY_DURATION_MS)
                    .setInterpolator(AccelerateDecelerateInterpolator())
            } else if (continuousTyping) {
                container.alpha = 1f
                container.scaleX = 1f
                container.scaleY = 1f
                container.translationY = 0f
            }
            return
        }

        container.alpha = if (previewEnabled) 1f else 0f
        container.scaleX = if (previewEnabled) PREVIEW_START_SCALE else 1f
        container.scaleY = if (previewEnabled) PREVIEW_START_SCALE else 1f
        container.translationY = if (previewEnabled) PREVIEW_START_TRANSLATION_DP * density else 0f
        popup.showAtLocation(this, Gravity.TOP or Gravity.START, x, y)
        if (!previewEnabled) return
        if (continuousTyping) {
            container.alpha = 1f
            container.scaleX = 1f
            container.scaleY = 1f
            container.translationY = 0f
            return
        }
        container.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(if (continuousTyping) PREVIEW_REENTRY_DURATION_MS else PREVIEW_ENTER_DURATION_MS)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .withEndAction {
                if (generation == previewAnimationGeneration) {
                    container.alpha = 1f
                    container.scaleX = 1f
                    container.scaleY = 1f
                    container.translationY = 0f
                }
            }
    }

    private fun isLargePreviewKey(value: String): Boolean =
        value.codePointCount(0, value.length) == 1 &&
            value.lowercase(Locale.ROOT) in LARGE_PREVIEW_KEYS

    private fun calculatePopupPosition(popupWidth: Int, popupHeight: Int, density: Float): Pair<Int, Int> {
        val keyScreenLocation = IntArray(2)
        val hostScreenLocation = IntArray(2)
        getLocationOnScreen(keyScreenLocation)
        rootView.getLocationOnScreen(hostScreenLocation)

        val visibleFrame = Rect()
        getWindowVisibleDisplayFrame(visibleFrame)
        val screenLeft = visibleFrame.left
        val screenRight = visibleFrame.right.takeIf { it > screenLeft }
            ?: (screenLeft + resources.displayMetrics.widthPixels)
        val screenTop = visibleFrame.top
        val screenBottom = visibleFrame.bottom.takeIf { it > screenTop }
            ?: (screenTop + rootView.height)
        val margin = (6 * density).toInt()
        val gap = (2 * density).toInt()
        val keyCenterX = keyScreenLocation[0] + width / 2
        val screenX = (keyCenterX - popupWidth / 2)
            .coerceIn(screenLeft + margin, (screenRight - popupWidth - margin).coerceAtLeast(screenLeft + margin))

        val aboveY = keyScreenLocation[1] - popupHeight - gap
        val belowY = keyScreenLocation[1] + height + gap
        val screenY = if (aboveY >= screenTop + margin) {
            aboveY
        } else {
            belowY.coerceAtMost(screenBottom - popupHeight - margin)
        }.coerceIn(screenTop + margin, (screenBottom - popupHeight - margin).coerceAtLeast(screenTop + margin))

        return (screenX - hostScreenLocation[0]) to (screenY - hostScreenLocation[1])
    }

    private fun updatePopupScreenPosition(windowX: Int, windowY: Int) {
        val hostScreenLocation = IntArray(2)
        rootView.getLocationOnScreen(hostScreenLocation)
        popupScreenX = hostScreenLocation[0] + windowX
        popupScreenY = hostScreenLocation[1] + windowY
    }

    private fun showAlternateMenu(): Boolean {
        if (!hasLongPressAlternates()) return false
        val density = resources.displayMetrics.density
        val container = previewContainer ?: return false
        val popup = previewPopup?.takeIf { it.isShowing } ?: return false
        val preview = previewView ?: return false
        val keyWidth = maxOf(width, (44 * density).toInt())
        val keyHeight = (88 * density).toInt()
        val horizontalPadding = (7 * density).toInt()
        val verticalPadding = (5 * density).toInt()
        val rowHeight = if (alternateValues.isNotEmpty()) (50 * density).toInt() else 0
        val bottomHeight = if (secondaryAlternateValue != null) (42 * density).toInt() else 0
        val minCellWidth = (42 * density).toInt()
        val desiredSecondaryWidth = secondaryAlternateValue?.let {
            (it.codePointCount(0, it.length) * 18 * density).toInt() + (12 * density).toInt()
        } ?: 0
        val desiredRowWidth = if (alternateValues.isNotEmpty()) {
            alternateValues.size * maxOf(keyHeight / 2, minCellWidth) + horizontalPadding * 2
        } else 0
        val screenMargin = (6 * density).toInt()
        val maxWidth = (resources.displayMetrics.widthPixels - screenMargin * 2).coerceAtLeast(keyWidth)
        val menuWidth = maxOf(keyWidth, desiredRowWidth, desiredSecondaryWidth + horizontalPadding * 2).coerceAtMost(maxWidth)
        val menuHeight = maxOf(keyHeight, rowHeight + bottomHeight + verticalPadding * 2)
        val optionCount = alternateValues.size
        val contentWidth = (menuWidth - horizontalPadding * 2).coerceAtLeast(1)
        alternateRowLeftPx = horizontalPadding
        alternateRowItemWidthPx = if (optionCount > 0) contentWidth / optionCount else 0
        alternateRowTopPx = verticalPadding
        alternateRowHeightPx = rowHeight
        secondaryOptionTopPx = verticalPadding + rowHeight
        secondaryOptionHeightPx = bottomHeight
        secondaryOptionWidthPx = desiredSecondaryWidth.coerceAtMost(menuWidth - horizontalPadding * 2)
            .coerceAtLeast((38 * density).toInt())
        popupInnerPaddingPx = horizontalPadding

        val menu = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
            clipChildren = false
            clipToPadding = false
        }
        if (rowHeight > 0) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                clipChildren = false
                clipToPadding = false
            }
            alternateOptionViews = alternateValues.map { alternate ->
                AppCompatTextView(context).apply {
                    text = alternate
                    gravity = CENTER
                    setTextColor(resolveThemeColor(R.attr.foreground, Color.WHITE))
                    textSize = 23f
                    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                    }
                    row.addView(this, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                }
            }
            menu.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight))
        } else {
            alternateOptionViews = emptyList()
        }
        secondaryAlternateView = secondaryAlternateValue?.let { secondary ->
            val slot = FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
            }
            val option = AppCompatTextView(context).apply {
                text = secondary
                gravity = CENTER
                setTextColor(resolveThemeColor(R.attr.foreground, Color.WHITE))
                textSize = if (secondary.codePointCount(0, secondary.length) > 1) 16f else 20f
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                }
            }
            slot.addView(option, FrameLayout.LayoutParams(secondaryOptionWidthPx, secondaryOptionWidthPx, Gravity.CENTER))
            menu.addView(slot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, bottomHeight))
            option
        }
        container.animate().cancel()
        container.removeAllViews()
        container.addView(menu, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        container.background?.let(popup::setBackgroundDrawable)
        preview.visibility = View.GONE
        val (x, y) = calculatePopupPosition(menuWidth, menuHeight, density)
        updatePopupScreenPosition(x, y)
        popupScreenWidth = menuWidth
        popupScreenHeight = menuHeight
        popup.update(x, y, menuWidth, menuHeight)
        selectedAlternateOption = null
        selectedAlternateValue = null
        container.pivotX = (locationInWindowX() + width / 2f - x).coerceIn(0f, menuWidth.toFloat())
        container.pivotY = menuHeight.toFloat()
        container.alpha = 1f
        container.scaleX = (keyWidth.toFloat() / menuWidth).coerceIn(0.78f, 1f)
        container.scaleY = 0.93f
        container.translationY = 2 * density
        container.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(PREVIEW_ENTER_DURATION_MS)
            .setInterpolator(OvershootInterpolator(0.45f))
        parent?.requestDisallowInterceptTouchEvent(true)
        return true
    }

    private fun locationInWindowX(): Int {
        val location = IntArray(2)
        getLocationInWindow(location)
        return location[0]
    }

    private fun updateAlternateSelection(rawX: Float, rawY: Float) {
        val localX = rawX - popupScreenX
        val localY = rawY - popupScreenY
        var choice: String? = null
        if (alternateValues.isNotEmpty() && alternateRowItemWidthPx > 0 &&
            localY >= alternateRowTopPx && localY < alternateRowTopPx + alternateRowHeightPx &&
            localX >= alternateRowLeftPx &&
            localX < alternateRowLeftPx + alternateRowItemWidthPx * alternateValues.size
        ) {
            val index = ((localX - alternateRowLeftPx) / alternateRowItemWidthPx).toInt()
                .coerceIn(0, alternateValues.lastIndex)
            choice = alternateValues[index]
        } else if (secondaryAlternateValue != null && secondaryOptionHeightPx > 0 &&
            localY >= secondaryOptionTopPx && localY < secondaryOptionTopPx + secondaryOptionHeightPx &&
            kotlin.math.abs(localX - popupScreenWidth / 2f) <= secondaryOptionWidthPx / 2f + popupInnerPaddingPx
        ) {
            choice = secondaryAlternateValue
        }
        if (choice == selectedAlternateValue) return
        selectedAlternateValue = choice
        val nextView = when {
            choice == null -> null
            choice == secondaryAlternateValue -> secondaryAlternateView
            else -> alternateOptionViews.getOrNull(alternateValues.indexOf(choice))
        }
        selectedAlternateOption?.takeIf { it !== nextView }?.let { updateOptionHighlight(it, false) }
        if (nextView !== selectedAlternateOption) nextView?.let { updateOptionHighlight(it, true) }
        selectedAlternateOption = nextView
    }

    private fun updateOptionHighlight(option: AppCompatTextView, selected: Boolean) {
        (option.background as? GradientDrawable)?.setColor(
            if (selected) {
                if (resolveThemeColor(R.attr.foreground, Color.WHITE) == Color.WHITE) {
                    Color.argb(72, 255, 255, 255)
                } else {
                    Color.argb(42, 0, 0, 0)
                }
            } else Color.TRANSPARENT
        )
        option.setTextColor(resolveThemeColor(R.attr.foreground, Color.WHITE))
        option.animate().cancel()
        option.animate()
            .scaleX(if (selected) 1.08f else 1f)
            .scaleY(if (selected) 1.08f else 1f)
            .setDuration(if (selected) 105L else 75L)
        if (selected) {
            option.animate().setInterpolator(OvershootInterpolator(0.6f))
        } else {
            option.animate().setInterpolator(AccelerateDecelerateInterpolator())
        }
    }

    private fun resolvePressedKeyColor(): Int {
        val keyBackground = background ?: return resolveThemeColor(R.attr.keyFunction, PREVIEW_FALLBACK_COLOR)
        cachedPreviewPressedColor?.takeIf { cachedPreviewColorBackground === keyBackground }?.let { return it }

        val renderWidth = width.coerceAtLeast(1)
        val renderHeight = height.coerceAtLeast(1)
        val oldBounds = Rect(keyBackground.bounds)
        val oldState = keyBackground.state
        val pixel = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(pixel)
        val color = try {
            keyBackground.state = drawableState
            keyBackground.setBounds(0, 0, renderWidth, renderHeight)
            canvas.translate(-renderWidth / 2f, -renderHeight / 2f)
            keyBackground.draw(canvas)
            pixel.getPixel(0, 0).takeIf { Color.alpha(it) > 0 }
                ?: resolveThemeColor(R.attr.keyFunction, PREVIEW_FALLBACK_COLOR)
        } finally {
            keyBackground.bounds = oldBounds
            keyBackground.state = oldState
            pixel.recycle()
        }
        cachedPreviewColorBackground = keyBackground
        cachedPreviewPressedColor = color
        return color
    }

    private fun resolveThemeColor(attribute: Int, fallback: Int): Int {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(attribute, value, true)) value.data else fallback
    }

    private companion object {
        var activePreviewOwner: KeyboardButton? = null
        var lastPreviewShowAt = 0L
        var largePreviewCooldownUntil = 0L
        val LETTER_ONLY_PREVIEW_KEYS = setOf("a", "e", "y", "u", "i", "o", "s")
        val LARGE_PREVIEW_KEYS = setOf("e", "y", "u", "i", "o", "a", "s", "c")
        const val LARGE_PREVIEW_COOLDOWN_MS = 2000L
        const val PRESS_SCALE_X = 0.98f
        const val PRESS_SCALE_Y = 0.94f
        const val PRESS_TRANSLATION_Y_DP = 1.1f
        const val PRESS_TRANSLATION_Z_DP = 0.7f
        const val PRESS_IN_DURATION_MS = 60L
        const val PRESS_OUT_DURATION_MS = 90L
        val PRESS_IN_INTERPOLATOR = DecelerateInterpolator(1.35f)
        val PRESS_OUT_INTERPOLATOR = AccelerateDecelerateInterpolator()
        const val PREVIEW_FALLBACK_COLOR = -13355718 // Existing #34353A preview color.
        const val PREVIEW_START_SCALE = 0.97f
        const val PREVIEW_EXIT_SCALE = 0.94f
        const val PREVIEW_START_TRANSLATION_DP = 1.5f
        const val PREVIEW_ENTER_DURATION_MS = 45L
        const val PREVIEW_REENTRY_DURATION_MS = 55L
        const val PREVIEW_EXIT_DURATION_MS = 55L
        const val PREVIEW_CONTINUOUS_TYPING_MS = 260L
        const val KEY_PREVIEW_WIDTH_DP = 48f
        const val STANDARD_PREVIEW_WIDTH_DP = 48f
        const val STANDARD_PREVIEW_HEIGHT_DP = 88f
        const val LARGE_PREVIEW_HEIGHT_DP = 88f
        const val PREVIEW_HORIZONTAL_PADDING_DP = 12f
        const val PREVIEW_TEXT_SIZE_SP = 34f
        const val STANDARD_PREVIEW_TEXT_SIZE_SP = 34f
        const val MIN_PREVIEW_TEXT_SIZE_SP = 12f
        const val KEY_REPEAT_START_DELAY_MS = 400L
        const val KEY_REPEAT_INTERVAL_MS = 90L
        const val ALTERNATE_PREVIEW_COMMIT_DELAY_MS = 90L
    }
}
