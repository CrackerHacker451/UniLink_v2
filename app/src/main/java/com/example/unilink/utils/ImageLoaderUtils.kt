package com.example.unilink.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.Base64
import android.util.Log
import android.widget.ImageView
import coil.load
import coil.transform.CircleCropTransformation
import com.example.unilink.R
import java.net.URLEncoder

object ImageLoaderUtils {

    fun getFallbackAvatarUrl(userName: String?, fallbackSeed: String? = null): String {
        val nameToUse = userName?.takeIf { it.isNotBlank() } ?: fallbackSeed?.takeIf { it.isNotBlank() } ?: "Student"
        val cleanName = try { URLEncoder.encode(nameToUse, "UTF-8") } catch (_: Exception) { "Student" }
        return "https://ui-avatars.com/api/?name=$cleanName&background=random&color=fff&bold=true&size=256"
    }

    private fun getCircularBitmap(bitmap: Bitmap): Bitmap {
        val size = minOf(bitmap.width, bitmap.height)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint().apply { isAntiAlias = true }
        val rect = Rect(0, 0, size, size)
        val srcRect = Rect((bitmap.width - size) / 2, (bitmap.height - size) / 2, (bitmap.width + size) / 2, (bitmap.height + size) / 2)
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(bitmap, srcRect, rect, paint)
        return output
    }

    fun loadSmartImage(
        imageView: ImageView,
        url: String?,
        placeholderRes: Int = R.drawable.ic_profile_placeholder,
        isCircle: Boolean = false,
        fallbackName: String? = null
    ) {
        val rawTarget = url?.trim()
        val targetUrl = if (rawTarget.isNullOrEmpty()) {
            if (!fallbackName.isNullOrEmpty()) getFallbackAvatarUrl(fallbackName) else null
        } else {
            rawTarget
        }

        if (targetUrl == null) {
            imageView.setImageResource(placeholderRes)
            return
        }

        if (targetUrl.startsWith("data:image/") || targetUrl.startsWith("data:")) {
            try {
                val base64Data = if (targetUrl.contains("base64,")) targetUrl.substringAfter("base64,") else targetUrl
                val decodedBytes = Base64.decode(base64Data, Base64.NO_WRAP)
                val bitmap = BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
                if (bitmap != null) {
                    val finalBitmap = if (isCircle) getCircularBitmap(bitmap) else bitmap
                    imageView.setImageBitmap(finalBitmap)
                    return
                }
            } catch (e: Exception) {
                Log.e("ImageLoaderUtils", "Failed to decode base64 image: ${e.message}")
            }
        }

        imageView.load(targetUrl) {
            crossfade(150)
            allowHardware(true)
            precision(coil.size.Precision.INEXACT)
            diskCachePolicy(coil.request.CachePolicy.ENABLED)
            memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            placeholder(placeholderRes)
            error(placeholderRes)
            if (isCircle) {
                transformations(CircleCropTransformation())
            }
        }
    }
}
