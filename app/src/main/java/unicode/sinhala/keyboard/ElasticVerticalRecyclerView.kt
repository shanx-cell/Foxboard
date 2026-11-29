package unicode.sinhala.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.min

/** RecyclerView variant of the restrained vertical boundary pull used by toolbar panels. */
class ElasticVerticalRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {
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
        overScrollMode = OVER_SCROLL_NEVER
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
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
                if (verticalGesture) updateBoundaryStretch(event.y - lastY)
                lastY = event.y
            }
        }

        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            verticalGesture = false
            animateContentBack()
        }
        return handled
    }

    private fun updateBoundaryStretch(fingerDelta: Float) {
        if (fingerDelta == 0f) return
        val atStart = !canScrollVertically(-1)
        val atEnd = !canScrollVertically(1)
        val pullingOutward = (atStart && fingerDelta > 0f) || (atEnd && fingerDelta < 0f)
        val current = translationY
        val limit = min(maxStretchPx, height * 0.06f).coerceAtLeast(density)
        if (pullingOutward) {
            val progress = (abs(current) / limit).coerceIn(0f, 1f)
            val resistance = 0.42f * (1f - progress * 0.72f)
            translationY = (current + fingerDelta * resistance).coerceIn(-limit, limit)
        } else if (current != 0f) {
            val next = current + fingerDelta * 0.72f
            translationY = when {
                current > 0f && next < 0f -> 0f
                current < 0f && next > 0f -> 0f
                else -> next
            }
        }
    }

    private fun animateContentBack() {
        if (abs(translationY) < 0.5f) {
            translationY = 0f
            return
        }
        springBackAnimation?.cancel()
        springBackAnimation = SpringAnimation(this, DynamicAnimation.TRANSLATION_Y, 0f)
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
        translationY = 0f
        super.onDetachedFromWindow()
    }
}
