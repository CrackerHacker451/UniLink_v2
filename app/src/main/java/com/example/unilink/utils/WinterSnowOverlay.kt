package com.example.unilink.utils

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin

/**
 * Lightweight non-interactive snowfall overlay matching the BunnyBox Rusted Iron Winter Edition.
 */
class WinterSnowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class Flake(
        val xFraction: Float,
        val radiusPx: Float,
        val durationSec: Float,
        val phaseSec: Float,
        val alpha: Int,
        val driftPx: Float
    )

    private val density = resources.displayMetrics.density
    private val flakes = List(38) { i ->
        val duration = (10 + ((i * 17) % 15)).toFloat()
        val radiusDp = 1.2f + (i % 5) * 0.45f
        val opacity = 0.25f + (i % 6) * 0.10f
        val driftDp = (if (i % 2 == 1) 1f else -1f) * (12f + (i % 20))
        Flake(
            xFraction = ((i * 37.71f) % 100f) / 100f,
            radiusPx = radiusDp * density,
            durationSec = duration,
            phaseSec = ((i * 3.13f) % duration),
            alpha = (opacity * 255f).toInt().coerceIn(40, 210),
            driftPx = driftDp * density
        )
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#A8BCC3")
        style = Paint.Style.FILL
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E5F3F6")
        style = Paint.Style.FILL
    }

    private var animator: ValueAnimator? = null
    private var paused = false
    private var startTimeMs = SystemClock.uptimeMillis()

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setPaused(pause: Boolean) {
        if (paused == pause) return
        paused = pause
        if (pause) {
            animator?.cancel()
            animator = null
        } else {
            startIfNeeded()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startIfNeeded()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && !paused && isAttachedToWindow) {
            startIfNeeded()
        } else {
            animator?.cancel()
            animator = null
        }
    }

    private fun startIfNeeded() {
        if (paused || visibility != VISIBLE || !isAttachedToWindow) return
        if (!ValueAnimator.areAnimatorsEnabled()) return
        if (animator?.isRunning == true) return
        startTimeMs = SystemClock.uptimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (visibility != VISIBLE || !ValueAnimator.areAnimatorsEnabled()) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val elapsedSec = (SystemClock.uptimeMillis() - startTimeMs) / 1000f
        val marginPx = 16f * density
        val spanH = h + marginPx * 2f

        for (flake in flakes) {
            val progress = ((elapsedSec + flake.phaseSec) % flake.durationSec) / flake.durationSec
            val y = -marginPx + progress * spanH
            val sway = sin(progress * 2.0 * PI).toFloat() * flake.driftPx
            val x = flake.xFraction * w + sway

            glowPaint.alpha = (flake.alpha * 0.35f).toInt()
            canvas.drawCircle(x, y, flake.radiusPx * 2.0f, glowPaint)

            corePaint.alpha = flake.alpha
            canvas.drawCircle(x, y, flake.radiusPx, corePaint)
        }
    }
}

object WinterSnowOverlay {
    private val excludedActivities = setOf(
        "VideoCallActivity",
        "LiveStreamActivity",
        "MediaViewerActivity",
        "ImageEditorActivity"
    )

    fun sync(activity: Activity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val existing = findSnowView(content)
        val shouldShow = !activity.isFinishing &&
            !activity.isDestroyed &&
            activity::class.java.simpleName !in excludedActivities &&
            ThemeUtils.isWinterTheme(activity) &&
            ThemeUtils.isWinterSnowEnabled(activity) &&
            ValueAnimator.areAnimatorsEnabled()

        if (shouldShow) {
            val snowView = existing ?: WinterSnowView(activity).also { view ->
                content.addView(
                    view,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
            snowView.visibility = View.VISIBLE
            snowView.setPaused(false)
            snowView.bringToFront()
        } else if (existing != null) {
            existing.setPaused(true)
            content.removeView(existing)
        }
    }

    fun pause(activity: Activity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        findSnowView(content)?.setPaused(true)
    }

    private fun findSnowView(content: ViewGroup): WinterSnowView? {
        for (i in content.childCount - 1 downTo 0) {
            val child = content.getChildAt(i)
            if (child is WinterSnowView) return child
        }
        return null
    }
}
