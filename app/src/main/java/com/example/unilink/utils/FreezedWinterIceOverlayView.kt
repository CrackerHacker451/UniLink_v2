package com.example.unilink.utils

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

@SuppressLint("NewApi")
class FreezedWinterIceOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var showTopSnow: Boolean = true
    var showBottomIcicles: Boolean = true
    var showSideIce: Boolean = true
    var isCircular: Boolean = false
    var glowColor: Int = Color.parseColor("#38BDF8")

    private val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val iciclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val iceBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val snowPath = Path()
    private val iciclePath = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val heightF = h.toFloat()

        // Snow Cap Gradient (#FFFFFF -> #E4EFFF -> #B6D0F8)
        snowPaint.shader = LinearGradient(
            0f, 0f, 0f, heightF * 0.25f,
            intArrayOf(
                Color.parseColor("#FFFFFF"),
                Color.parseColor("#E4EFFF"),
                Color.parseColor("#B6D0F8")
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )

        // Icicle Gradient (#FFFFFF -> rgba(226,238,255,0.7) -> rgba(56,189,248,0.3))
        iciclePaint.shader = LinearGradient(
            0f, heightF * 0.8f, 0f, heightF + 30f,
            intArrayOf(
                Color.parseColor("#FFFFFF"),
                Color.parseColor("#B0E2EEFF"),
                Color.parseColor("#4038BDF8")
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )

        // Glow Paint Setup
        glowPaint.strokeWidth = 2.5f * resources.displayMetrics.density
        glowPaint.color = glowColor
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val density = resources.displayMetrics.density

        if (isCircular) {
            drawCircularIceBubble(canvas, w, h, density)
        } else {
            drawRectangularFrozenFrame(canvas, w, h, density)
        }
    }

    private fun drawCircularIceBubble(canvas: Canvas, w: Float, h: Float, d: Float) {
        val cx = w / 2f
        val cy = h / 2f
        val r = (Math.min(w, h) / 2f) - 2f * d

        // 1. Ice Sphere Glow
        glowPaint.style = Paint.Style.STROKE
        glowPaint.strokeWidth = 3f * d
        glowPaint.color = glowColor
        canvas.drawCircle(cx, cy, r + 1f * d, glowPaint)

        // 2. Translucent Frozen Shell
        iceBorderPaint.style = Paint.Style.STROKE
        iceBorderPaint.strokeWidth = 4f * d
        iceBorderPaint.color = Color.parseColor("#80E2EEFF")
        canvas.drawCircle(cx, cy, r, iceBorderPaint)

        // 3. Snow Cap on top of circular button
        snowPath.reset()
        snowPath.addArc(cx - r, cy - r, cx + r, cy + r, 200f, 140f)
        snowPath.cubicTo(cx + r * 0.5f, cy - r * 0.4f, cx - r * 0.5f, cy - r * 0.4f, cx - r * 0.94f, cy - r * 0.34f)
        snowPath.close()
        canvas.drawPath(snowPath, snowPaint)

        // 4. Dripping Icicles under circular button
        if (showBottomIcicles) {
            iciclePath.reset()
            val icicleYStart = cy + r * 0.7f
            // Icicle 1 (Left)
            iciclePath.moveTo(cx - r * 0.6f, icicleYStart)
            iciclePath.lineTo(cx - r * 0.4f, icicleYStart + 18f * d)
            iciclePath.lineTo(cx - r * 0.2f, icicleYStart)

            // Icicle 2 (Center long)
            iciclePath.lineTo(cx - r * 0.1f, icicleYStart)
            iciclePath.lineTo(cx, icicleYStart + 26f * d)
            iciclePath.lineTo(cx + r * 0.1f, icicleYStart)

            // Icicle 3 (Right)
            iciclePath.lineTo(cx + r * 0.3f, icicleYStart)
            iciclePath.lineTo(cx + r * 0.45f, icicleYStart + 16f * d)
            iciclePath.lineTo(cx + r * 0.6f, icicleYStart)
            iciclePath.close()

            canvas.drawPath(iciclePath, iciclePaint)
        }
    }

    private fun drawRectangularFrozenFrame(canvas: Canvas, w: Float, h: Float, d: Float) {
        // 1. Glow stroke along upper/top edge
        glowPaint.style = Paint.Style.STROKE
        glowPaint.strokeWidth = 2.5f * d
        glowPaint.color = glowColor
        canvas.drawLine(12f * d, 1f * d, w - 12f * d, 1f * d, glowPaint)

        // 2. Heavy Frosted Ice Crystal Border Lines
        if (showSideIce) {
            iceBorderPaint.style = Paint.Style.STROKE
            iceBorderPaint.strokeWidth = 2f * d
            iceBorderPaint.color = Color.parseColor("#60E2EEFF")

            // Top-left frost corner lines
            canvas.drawLine(4f * d, 14f * d, 14f * d, 4f * d, iceBorderPaint)
            canvas.drawLine(6f * d, 22f * d, 22f * d, 6f * d, iceBorderPaint)

            // Top-right frost corner lines
            canvas.drawLine(w - 4f * d, 14f * d, w - 14f * d, 4f * d, iceBorderPaint)
            canvas.drawLine(w - 6f * d, 22f * d, w - 22f * d, 6f * d, iceBorderPaint)

            // Bottom-left frost corner lines
            canvas.drawLine(4f * d, h - 14f * d, 14f * d, h - 4f * d, iceBorderPaint)

            // Bottom-right frost corner lines
            canvas.drawLine(w - 4f * d, h - 14f * d, w - 14f * d, h - 4f * d, iceBorderPaint)
        }

        // 3. Snow accumulation on top ledge
        if (showTopSnow) {
            snowPath.reset()
            snowPath.moveTo(0f, 0f)
            snowPath.lineTo(w, 0f)
            snowPath.lineTo(w, 7f * d)

            var x = w
            val step = w / 8f
            for (i in 7 downTo 0) {
                val nextX = i * step
                val heightVar = if (i % 2 == 0) 10f * d else 4f * d
                snowPath.cubicTo(
                    x - step * 0.3f, heightVar,
                    nextX + step * 0.3f, heightVar * 0.7f,
                    nextX, 6f * d
                )
                x = nextX
            }
            snowPath.lineTo(0f, 0f)
            snowPath.close()

            canvas.drawPath(snowPath, snowPaint)
        }

        // 4. Dripping crystal-clear icicles underneath bottom edge
        if (showBottomIcicles) {
            iciclePath.reset()
            val yBase = h - 2f * d

            // Generated natural dripping icicle pattern
            val stepCount = ((w / (18f * d)).toInt()).coerceAtLeast(4)
            val segmentWidth = w / stepCount

            for (i in 0 until stepCount) {
                val startX = i * segmentWidth
                val endX = (i + 1) * segmentWidth
                val midX = startX + (segmentWidth * 0.5f)

                // Icicle length variation pattern
                val lengthFactor = when (i % 5) {
                    0 -> 22f * d
                    1 -> 12f * d
                    2 -> 28f * d
                    3 -> 15f * d
                    else -> 19f * d
                }

                iciclePath.moveTo(startX + (segmentWidth * 0.1f), yBase)
                iciclePath.lineTo(midX, yBase + lengthFactor)
                iciclePath.lineTo(endX - (segmentWidth * 0.1f), yBase)
            }
            iciclePath.close()

            canvas.drawPath(iciclePath, iciclePaint)
        }
    }
}
