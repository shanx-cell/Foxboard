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

/**
 * Horizontal emoji rail whose edge pull stretches the nearby emoji items individually.
 * Normal scrolling and click handling remain owned by HorizontalScrollView.
 */
class EmojiEdgeStretchScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : HorizontalScrollView(context, attrs, defStyleAttr) {
    private enum class Edge { START, END }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = resources.displayMetrics.density
    private val maxPullPx = 32f * density
    private val maxScaleIncrease = 0.40f
    private val springAnimations = mutableListOf<SpringAnimation>()

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var horizontalGesture = false
    private var gestureRejected = false
    private var stretchedEdge: Edge? = null
    private var pullDistancePx = 0f

    init {
        // Suppress the platform-wide stretch/glow; this rail uses the per-emoji deformation.
        overScrollMode = View.OVER_SCROLL_NEVER
        isSmoothScrollingEnabled = true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            cancelSpringAnimations()
            resetItemTransforms()
            stretchedEdge = null
            pullDistancePx = 0f
            downX = event.x
            downY = event.y
            lastX = event.x
            horizontalGesture = false
            gestureRejected = false
        }

        if (event.actionMasked == MotionEvent.ACTION_MOVE && !horizontalGesture && !gestureRejected) {
            val dx = event.x - downX
            val dy = event.y - downY
            if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                horizontalGesture = true
            } else if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                gestureRejected = true
            }
        }

        val previousX = lastX
        val previousScrollX = scrollX
        val handled = super.dispatchTouchEvent(event)

        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            if (horizontalGesture) {
                updateEdgePull(
                    fingerDelta = event.x - previousX,
                    previousScrollX = previousScrollX,
                    currentScrollX = scrollX
                )
            }
            lastX = event.x
        } else if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            horizontalGesture = false
            springItemsBack()
        }

        return handled
    }

    private fun updateEdgePull(fingerDelta: Float, previousScrollX: Int, currentScrollX: Int) {
        val row = getChildAt(0) ?: return
        val viewportWidth = width - paddingLeft - paddingRight
        val scrollRange = max(0, row.width - viewportWidth)
        if (scrollRange == 0) return

        // Convert finger movement to requested scroll movement and remove what scrolling used.
        val unconsumedScroll = -fingerDelta - (currentScrollX - previousScrollX)

        when (stretchedEdge) {
            Edge.START -> {
                if (fingerDelta < 0f) {
                    pullDistancePx = (pullDistancePx - abs(fingerDelta)).coerceAtLeast(0f)
                } else if (unconsumedScroll < 0f && currentScrollX <= 0) {
                    pullDistancePx = (pullDistancePx + -unconsumedScroll).coerceAtMost(maxPullPx)
                }
                if (pullDistancePx == 0f) stretchedEdge = null
            }
            Edge.END -> {
                if (fingerDelta > 0f) {
                    pullDistancePx = (pullDistancePx - abs(fingerDelta)).coerceAtLeast(0f)
                } else if (unconsumedScroll > 0f && currentScrollX >= scrollRange) {
                    pullDistancePx = (pullDistancePx + unconsumedScroll).coerceAtMost(maxPullPx)
                }
                if (pullDistancePx == 0f) stretchedEdge = null
            }
            null -> when {
                currentScrollX <= 0 && unconsumedScroll < 0f -> {
                    stretchedEdge = Edge.START
                    pullDistancePx = (-unconsumedScroll).coerceAtMost(maxPullPx)
                }
                currentScrollX >= scrollRange && unconsumedScroll > 0f -> {
                    stretchedEdge = Edge.END
                    pullDistancePx = unconsumedScroll.coerceAtMost(maxPullPx)
                }
            }
        }

        applyItemStretch()
    }

    private fun applyItemStretch() {
        val row = getChildAt(0) as? android.view.ViewGroup ?: return
        val edge = stretchedEdge
        val progress = (pullDistancePx / maxPullPx).coerceIn(0f, 1f)
        val childCount = row.childCount
        for (index in 0 until childCount) {
            val item = row.getChildAt(index)
            val distanceFromEdge = when (edge) {
                Edge.START -> index
                Edge.END -> childCount - 1 - index
                null -> Int.MAX_VALUE
            }
            val weight = when (distanceFromEdge) {
                0 -> 1f
                1 -> 0.72f
                2 -> 0.46f
                3 -> 0.22f
                else -> 0f
            }
            item.pivotX = when (edge) {
                Edge.START -> 0f
                Edge.END -> item.width.toFloat()
                null -> item.width / 2f
            }
            item.pivotY = item.height / 2f
            item.scaleX = 1f + maxScaleIncrease * progress * weight
        }
    }

    private fun springItemsBack() {
        val row = getChildAt(0) as? android.view.ViewGroup
        if (row == null || stretchedEdge == null) {
            stretchedEdge = null
            pullDistancePx = 0f
            return
        }

        val edge = stretchedEdge
        stretchedEdge = null
        pullDistancePx = 0f
        cancelSpringAnimations()

        for (index in 0 until row.childCount) {
            val item = row.getChildAt(index)
            if (abs(item.scaleX - 1f) < 0.005f) {
                item.scaleX = 1f
                item.pivotX = item.width / 2f
                continue
            }
            item.pivotX = when (edge) {
                Edge.START -> 0f
                Edge.END -> item.width.toFloat()
                null -> item.width / 2f
            }
            val animation = SpringAnimation(item, DynamicAnimation.SCALE_X, 1f)
                .setSpring(
                    SpringForce(1f)
                        .setDampingRatio(0.82f)
                        .setStiffness(700f)
                )
            animation.addEndListener { _, canceled, _, _ ->
                if (!canceled) item.pivotX = item.width / 2f
            }
            springAnimations += animation
            animation.start()
        }
    }

    private fun cancelSpringAnimations() {
        springAnimations.forEach { it.cancel() }
        springAnimations.clear()
    }

    private fun resetItemTransforms() {
        val row = getChildAt(0) as? android.view.ViewGroup ?: return
        for (index in 0 until row.childCount) {
            val item = row.getChildAt(index)
            item.scaleX = 1f
            item.pivotX = item.width / 2f
            item.pivotY = item.height / 2f
        }
    }

    override fun onDetachedFromWindow() {
        cancelSpringAnimations()
        resetItemTransforms()
        stretchedEdge = null
        pullDistancePx = 0f
        super.onDetachedFromWindow()
    }
}
