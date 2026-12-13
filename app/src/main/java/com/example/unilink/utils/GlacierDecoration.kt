package com.example.unilink.utils

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.min
import kotlin.math.sin

/**
 * Local, static ice rim. ViewOverlay does not replace Material's background, ripple,
 * shape, click listener or accessibility semantics. Geometry is cached on resize.
 */
object GlacierDecoration {
    fun apply(view: View, radiusDp: Float, gold: Boolean = false) {
        if (!ThemeUtils.isGlacierTheme(view.context)) return
        val rim = GlacierRim(view.resources.displayMetrics.density, radiusDp, gold)
        fun resize() { rim.setBounds(0, 0, view.width, view.height) }
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> resize() }
        resize()
        view.overlay.add(rim)
    }
}

private class GlacierRim(private val density: Float, private val radiusDp: Float,
    private val gold: Boolean) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = RectF()
    private val crest = Path()
    private val cracks = Path()
    private var rimShader: Shader? = null
    private var iceShader: Shader? = null
    private var radius = 0f
    private var depth = 0f
    private var opacity = 255

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val inset = 2.2f * density
        outline.set(inset, inset, w - inset, h - inset)
        radius = min(radiusDp * density, min(outline.width(), outline.height()) / 2f)
        depth = min(8f * density, h * 0.13f)
        // Rounded corners with low-profile, asymmetric ice ridges.
        crest.reset()
        val left = outline.left + radius * .8f
        val right = outline.right - radius * .8f
        val span = right - left
        val top = outline.top
        if (span > 0f) {
            crest.moveTo(left, top + depth * .35f)
            val steps = 32
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                val x = left + span * t
                val y = top + depth * (.16f + .13f * sin(t * 29f) + .07f * sin(t * 61f))
                crest.lineTo(x, y)
            }
            for (i in steps downTo 0) {
                val t = i.toFloat() / steps
                val x = left + span * t
                val spike = when (i % 11) { 4 -> .88f; 5 -> .43f; else -> .34f }
                val y = top + depth * (spike + .12f * sin(t * 41f))
                crest.lineTo(x, y)
            }
            crest.close()
        }
        cracks.reset()
        if (span > 12f * density) {
            listOf(.19f, .66f, .87f).forEach { f ->
                val x = left + span * f
                cracks.moveTo(x, top + depth * .2f)
                cracks.lineTo(x + depth * .18f, top + depth * .55f)
                cracks.lineTo(x - depth * .05f, top + depth * .82f)
            }
        }
        rimShader = LinearGradient(0f, 0f, w, h,
            intArrayOf(0xE5DAF5FF.toInt(), 0xB0629DBA.toInt(),
                if (gold) 0xE0F4C96B.toInt() else 0xC475E0CB.toInt(),
                0xD1D5F4FF.toInt()), floatArrayOf(0f, .34f, .7f, 1f), Shader.TileMode.CLAMP)
        iceShader = LinearGradient(0f, top, 0f, top + depth,
            intArrayOf(0xEFF1FAFF.toInt(), 0xAA9FD7EB.toInt(), 0x1875AFC8),
            floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty || outline.width() <= 0 || outline.height() <= 0) return
        paint.alpha = opacity
        paint.style = Paint.Style.STROKE
        paint.shader = null
        paint.color = if (gold) 0x38F4C96B else 0x386DCCE0
        paint.strokeWidth = 4.2f * density
        canvas.drawRoundRect(outline, radius, radius, paint)
        paint.shader = rimShader
        paint.strokeWidth = 1.7f * density
        canvas.drawRoundRect(outline, radius, radius, paint)
        // A second thin inner seam evokes translucent glass without opaque white bars.
        paint.shader = null
        paint.color = 0x655C90AE
        paint.strokeWidth = .7f * density
        val inner = density * 1.7f
        canvas.drawRoundRect(outline.left + inner, outline.top + inner,
            outline.right - inner, outline.bottom - inner, (radius-inner).coerceAtLeast(0f),
            (radius-inner).coerceAtLeast(0f), paint)
        paint.style = Paint.Style.FILL
        paint.shader = iceShader
        canvas.drawPath(crest, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = 0x94DAF5FF.toInt()
        paint.strokeWidth = .6f * density
        canvas.drawPath(cracks, paint)
    }

    override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
