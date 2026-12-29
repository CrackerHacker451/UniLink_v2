package com.example.unilink.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

enum class FilterType(val displayName: String) {
    ORIGINAL("Original"),
    CYBER_GLOW("Cyber Glow"),
    WARM_SUN("Warm Sun"),
    COOL_CYAN("Cool Cyan"),
    BW_MINIMAL("B&W Minimal"),
    VINTAGE("Vintage"),
    VIVID_HDR("Vivid HDR")
}

object ImageEditorUtils {

    fun colorFilter(
        filterType: FilterType,
        brightness: Float,
        contrast: Float,
        saturation: Float
    ): ColorMatrixColorFilter {
        val cm = ColorMatrix()

        // Apply Base Preset Filter Matrix
        when (filterType) {
            FilterType.ORIGINAL -> {
                // Identity Matrix
            }
            FilterType.CYBER_GLOW -> {
                // Boost Cyans & Magentas
                val cyberMatrix = ColorMatrix(floatArrayOf(
                    1.2f, 0f, 0.2f, 0f, 10f,
                    0f, 1.3f, 0.4f, 0f, 15f,
                    0.2f, 0.3f, 1.5f, 0f, 20f,
                    0f, 0f, 0f, 1f, 0f
                ))
                cm.postConcat(cyberMatrix)
            }
            FilterType.WARM_SUN -> {
                val warmMatrix = ColorMatrix(floatArrayOf(
                    1.2f, 0.1f, 0f, 0f, 20f,
                    0.1f, 1.1f, 0f, 0f, 10f,
                    0f, 0f, 0.8f, 0f, -10f,
                    0f, 0f, 0f, 1f, 0f
                ))
                cm.postConcat(warmMatrix)
            }
            FilterType.COOL_CYAN -> {
                val cyanMatrix = ColorMatrix(floatArrayOf(
                    0.9f, 0f, 0.1f, 0f, -10f,
                    0f, 1.1f, 0.2f, 0f, 10f,
                    0.1f, 0.2f, 1.3f, 0f, 20f,
                    0f, 0f, 0f, 1f, 0f
                ))
                cm.postConcat(cyanMatrix)
            }
            FilterType.BW_MINIMAL -> {
                cm.setSaturation(0f)
                val bwMatrix = ColorMatrix(floatArrayOf(
                    1.2f, 0f, 0f, 0f, -10f,
                    0f, 1.2f, 0f, 0f, -10f,
                    0f, 0f, 1.2f, 0f, -10f,
                    0f, 0f, 0f, 1f, 0f
                ))
                cm.postConcat(bwMatrix)
            }
            FilterType.VINTAGE -> {
                val vintageMatrix = ColorMatrix(floatArrayOf(
                    0.9f, 0.1f, 0.1f, 0f, 15f,
                    0.1f, 0.8f, 0.1f, 0f, 10f,
                    0.1f, 0.1f, 0.7f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
                cm.postConcat(vintageMatrix)
            }
            FilterType.VIVID_HDR -> {
                cm.setSaturation(1.4f)
                val vividMatrix = ColorMatrix(floatArrayOf(
                    1.15f, 0f, 0f, 0f, 5f,
                    0f, 1.15f, 0f, 0f, 5f,
                    0f, 0f, 1.15f, 0f, 5f,
                    0f, 0f, 0f, 1f, 0f
                ))
                cm.postConcat(vividMatrix)
            }
        }

        // Apply Saturation Adjustment
        if (saturation != 1f) {
            val satMatrix = ColorMatrix()
            satMatrix.setSaturation(saturation)
            cm.postConcat(satMatrix)
        }

        // Apply Contrast Adjustment
        if (contrast != 1f) {
            val scale = contrast
            val translate = (-0.5f * scale + 0.5f) * 255f
            val contrastMatrix = ColorMatrix(floatArrayOf(
                scale, 0f, 0f, 0f, translate,
                0f, scale, 0f, 0f, translate,
                0f, 0f, scale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            ))
            cm.postConcat(contrastMatrix)
        }

        // Apply Brightness Adjustment
        if (brightness != 0f) {
            val brightMatrix = ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, brightness,
                0f, 1f, 0f, 0f, brightness,
                0f, 0f, 1f, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            ))
            cm.postConcat(brightMatrix)
        }

        return ColorMatrixColorFilter(cm)
    }

    // Preview and export share the same rotation, flip and fit calculation.
    fun transform(width: Int, height: Int, outWidth: Int, outHeight: Int, rotation: Float, flip: Boolean): Matrix {
        val sideways = rotation % 180f != 0f
        val scale = minOf(
            outWidth.toFloat() / (if (sideways) height else width),
            outHeight.toFloat() / (if (sideways) width else height)
        )
        return Matrix().apply {
            postTranslate(-width / 2f, -height / 2f)
            postRotate(rotation)
            postScale(if (flip) -scale else scale, scale)
            postTranslate(outWidth / 2f, outHeight / 2f)
        }
    }

    fun export(context: Context, source: Bitmap, filter: ColorMatrixColorFilter, rotation: Float, flip: Boolean): Uri {
        val sideways = rotation % 180f != 0f
        val width = if (sideways) source.height else source.width
        val height = if (sideways) source.width else source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val matrix = transform(source.width, source.height, width, height, rotation, flip)
            Canvas(output).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter })
            val dir = File(context.cacheDir, "edited_photos")
            dir.mkdirs()
            val file = File.createTempFile("edited_", ".jpg", dir)
            try {
                FileOutputStream(file).use { check(output.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
                return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } catch (e: Exception) {
                file.delete()
                throw e
            }
        } finally {
            output.recycle()
        }
    }
}
