package unicode.sinhala.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.HorizontalScrollView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * HorizontalScrollView with a subtle, symmetric pull that avoids visible gaps at either boundary.
 * Normal scrolling, child click handling, and long presses remain owned by HorizontalScrollView.
 */
class ElasticHorizontalScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : HorizontalScrollView(context, attrs, defStyleAttr) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = resources.displayMetrics.density
    // The APK visibly pulls the complete emoji rail beyond the edge before it settles.
    private val maxStretchPx = 22f * density

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var horizontalGesture = false
    private var gestureRejected = false
    private var springBackAnimation: SpringAnimation? = null

    init {
        // The platform glow is a second, competing overscroll effect. The content pull below
        // is the only edge treatment used by these rails, keeping behavior consistent across
        // Android versions and themes.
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
                lastX = event.x
                horizontalGesture = false
                gestureRejected = false
            }

            MotionEvent.ACTION_MOVE -> {
                val totalX = event.x - downX
                val totalY = event.y - downY
                if (!horizontalGesture && !gestureRejected) {
                    if (abs(totalX) > touchSlop && abs(totalX) > abs(totalY)) {
                        horizontalGesture = true
                    } else if (abs(totalY) > touchSlop && abs(totalY) > abs(totalX)) {
                        gestureRejected = true
                    }
                }
                if (horizontalGesture && content != null) updateBoundaryStretch(content, event.x - lastX)
                lastX = event.x
            }
        }

        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            horizontalGesture = false
            animateContentBack(content)
        }
        return handled
    }

    private fun updateBoundaryStretch(content: View, fingerDelta: Float) {
        if (fingerDelta == 0f) return
        val viewportWidth = width - paddingLeft - paddingRight
        val range = max(0, content.width - viewportWidth)
        val atStart = scrollX <= 0
        val atEnd = scrollX >= range
        val pullingOutward = (atStart && fingerDelta > 0f) || (atEnd && fingerDelta < 0f)
        val current = content.translationX
        val limit = min(maxStretchPx, width * 0.06f).coerceAtLeast(density)

        if (pullingOutward) {
            val progress = (abs(current) / limit).coerceIn(0f, 1f)
            // Reduce the gain as the pull grows. This follows the finger at first, then
            // resists further displacement instead of exposing a large edge gap.
            val resistance = 0.58f * (1f - progress * 0.68f)
            content.translationX = (current + fingerDelta * resistance).coerceIn(-limit, limit)
        } else if (current != 0f) {
            val next = current + fingerDelta * 0.78f
            content.translationX = when {
                current > 0f && next < 0f -> 0f
                current < 0f && next > 0f -> 0f
                else -> next
            }
        }
    }

    private fun animateContentBack(content: View?) {
        if (content == null || abs(content.translationX) < 0.5f) {
            content?.translationX = 0f
            return
        }

        springBackAnimation?.cancel()
        springBackAnimation = SpringAnimation(
            content,
            DynamicAnimation.TRANSLATION_X,
            0f
        ).setSpring(
                SpringForce(0f)
                .setDampingRatio(0.82f)
                .setStiffness(700f)
        ).also { it.start() }
    }

    override fun onDetachedFromWindow() {
        springBackAnimation?.cancel()
        springBackAnimation = null
        getChildAt(0)?.translationX = 0f
        super.onDetachedFromWindow()
    }
}
