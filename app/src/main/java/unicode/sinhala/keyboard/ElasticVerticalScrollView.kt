package unicode.sinhala.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ScrollView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Vertical ScrollView with a restrained content pull at both boundaries.
 * Horizontal gestures are rejected so the panel stays locked to its vertical axis.
 */
class ElasticVerticalScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ScrollView(context, attrs, defStyleAttr) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = resources.displayMetrics.density
    private val maxStretchPx = 12f * density
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var verticalGesture = false
    private var gestureRejected = false
    private var springBackAnimation: SpringAnimation? = null

    init {
        overScrollMode = View.OVER_SCROLL_NEVER
        isSmoothScrollingEnabled = true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val content = getChildAt(0)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                springBackAnimation?.cancel()
                springBackAnimation = null
                downX = event.x
                downY = event.y
                lastY = event.y
                verticalGesture = false
                gestureRejected = false
            }
            MotionEvent.ACTION_MOVE -> {
                val totalX = event.x - downX
                val totalY = event.y - downY
                if (!verticalGesture && !gestureRejected) {
                    if (abs(totalY) > touchSlop && abs(totalY) > abs(totalX)) {
                        verticalGesture = true
                    } else if (abs(totalX) > touchSlop && abs(totalX) > abs(totalY)) {
                        gestureRejected = true
                    }
                }
                if (verticalGesture && content != null) {
                    updateBoundaryStretch(content, event.y - lastY)
                }
                lastY = event.y
            }
        }

        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            verticalGesture = false
            animateContentBack(content)
        }
        return handled
    }

    private fun updateBoundaryStretch(content: View, fingerDelta: Float) {
        if (fingerDelta == 0f) return
        val viewportHeight = height - paddingTop - paddingBottom
        val range = max(0, content.height - viewportHeight)
        val atStart = scrollY <= 0
        val atEnd = scrollY >= range
        val pullingOutward = (atStart && fingerDelta > 0f) || (atEnd && fingerDelta < 0f)
        val current = content.translationY
        val limit = min(maxStretchPx, height * 0.06f).coerceAtLeast(density)
        if (pullingOutward) {
            val progress = (abs(current) / limit).coerceIn(0f, 1f)
            val resistance = 0.42f * (1f - progress * 0.72f)
            content.translationY = (current + fingerDelta * resistance).coerceIn(-limit, limit)
        } else if (current != 0f) {
            val next = current + fingerDelta * 0.72f
            content.translationY = when {
                current > 0f && next < 0f -> 0f
                current < 0f && next > 0f -> 0f
                else -> next
            }
        }
    }

    private fun animateContentBack(content: View?) {
        if (content == null || abs(content.translationY) < 0.5f) {
            content?.translationY = 0f
            return
        }
        springBackAnimation?.cancel()
        springBackAnimation = SpringAnimation(content, DynamicAnimation.TRANSLATION_Y, 0f)
            .setSpring(
                SpringForce(0f)
                    .setDampingRatio(0.86f)
                    .setStiffness(550f)
            )
            .also { it.start() }
    }

    override fun onDetachedFromWindow() {
        springBackAnimation?.cancel()
        springBackAnimation = null
        getChildAt(0)?.translationY = 0f
        super.onDetachedFromWindow()
    }
}
