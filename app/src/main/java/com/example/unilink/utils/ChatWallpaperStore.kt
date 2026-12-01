package com.example.unilink.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.example.unilink.R
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class WallpaperChoice(val ref: String, val accent: String = "") {
    companion object {
        const val NONE = "none"
        val presets = mapOf(
            "banner_nebula" to R.drawable.banner_nebula, "banner_sci_fi" to R.drawable.banner_sci_fi,
            "banner_lightning" to R.drawable.banner_lightning, "bg_aura_premium" to R.drawable.bg_aura_premium,
            "bg_mesh_gradient" to R.drawable.bg_mesh_gradient, "bg_premium_card" to R.drawable.bg_premium_card
        )
        private val photoPattern = Regex("photo_[a-f0-9-]{36}\\.jpg")
        fun isPhoto(ref: String) = photoPattern.matches(ref)
        fun decode(value: String?): WallpaperChoice? {
            if (value == null) return null
            val parts = value.split('|', limit = 2)
            val ref = parts[0]
            if (ref != NONE && ref !in presets && !isPhoto(ref)) return null
            val color = parts.getOrNull(1).orEmpty().takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }.orEmpty()
            return WallpaperChoice(ref, color)
        }
        fun resolve(chatOverride: WallpaperChoice?, default: WallpaperChoice?): WallpaperChoice? = chatOverride ?: default
    }
    fun encode() = "$ref|$accent"
}

/** Device-local, account-scoped wallpaper settings; no Firestore or Storage writes. */
class ChatWallpaperStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("chat_wallpaper_local", Context.MODE_PRIVATE)
    private val legacy = app.getSharedPreferences("unilink_wallpaper_prefs", Context.MODE_PRIVATE)
    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun account(uid: String) = hash(uid)
    private fun defaultKey(uid: String) = "default_" + account(uid)
    private fun chatKey(uid: String, chat: String) = "chat_" + account(uid) + "_" + hash(chat)
    private fun read(key: String) = WallpaperChoice.decode(prefs.getString(key, null))
    private fun legacyDefault(uid: String): WallpaperChoice? {
        val ref = legacy.getString("local_wallpaper_$uid", null) ?: return null
        // Old content URIs, arbitrary paths, and cloud links are intentionally not reused.
        if (ref !in WallpaperChoice.presets) return null
        return WallpaperChoice.decode(ref + "|" + legacy.getString("local_theme_color_$uid", "").orEmpty())
    }
    fun resolve(uid: String, chat: String): WallpaperChoice? =
        WallpaperChoice.resolve(read(chatKey(uid, chat)), read(defaultKey(uid)) ?: legacyDefault(uid))

    fun photoFile(uid: String, ref: String): File? {
        if (!WallpaperChoice.isPhoto(ref)) return null
        return File(File(app.noBackupFilesDir, "chat_wallpapers/" + account(uid)), ref)
    }

    @Synchronized fun save(uid: String, chat: String, choice: WallpaperChoice?, asDefault: Boolean): Boolean {
        if (uid.isBlank() || chat.isBlank() || (asDefault && choice == null)) return false
        val chatKey = chatKey(uid, chat)
        val target = if (asDefault) defaultKey(uid) else chatKey
        val previous = listOfNotNull(read(target), if (asDefault) read(chatKey) else null)
        val edit = prefs.edit()
        if (choice == null) edit.remove(target) else edit.putString(target, choice.encode())
        if (asDefault) edit.remove(chatKey)
        if (!edit.commit()) return false
        previous.forEach { removeIfUnused(uid, it) }
        return true
    }

    @Synchronized fun clearDefault(uid: String): Boolean {
        val old = read(defaultKey(uid))
        if (!prefs.edit().putString(defaultKey(uid), WallpaperChoice(WallpaperChoice.NONE).encode()).commit()) return false
        old?.let { removeIfUnused(uid, it) }
        return true
    }

    private fun removeIfUnused(uid: String, choice: WallpaperChoice) {
        if (WallpaperChoice.isPhoto(choice.ref) && prefs.all.values.none { value -> WallpaperChoice.decode(value as? String)?.ref == choice.ref }) {
            photoFile(uid, choice.ref)?.delete()
        }
    }

    fun savePhoto(uid: String, chat: String, uri: Uri, asDefault: Boolean): Boolean {
        val ref = "photo_" + UUID.randomUUID().toString() + ".jpg"
        val file = photoFile(uid, ref) ?: return false
        var saved = false
        var bitmap: Bitmap? = null
        try {
            if (file.parentFile?.let { it.isDirectory || it.mkdirs() } != true) return false
            bitmap = decodePhoto(uri)
            val image = bitmap ?: return false
            val accent = ThemeUtils.extractDominantHexColor(image)
            if (!file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 88, it) }) return false
            saved = save(uid, chat, WallpaperChoice(ref, accent), asDefault)
            return saved
        } catch (_: Exception) {
            return false
        } finally {
            bitmap?.recycle()
            if (!saved) file.delete()
        }
    }

    private fun decodePhoto(uri: Uri): Bitmap? {
        val resolver = app.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                require(width > 0 && height > 0)
                val factor = minOf(1.0, 1600.0 / maxOf(width, height))
                decoder.setTargetSize((width * factor).toInt().coerceAtLeast(1), (height * factor).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val orientation = try {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        } catch (_: Exception) { null }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
        }
        if (matrix.isIdentity) return decoded
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated != decoded) decoded.recycle()
        return rotated
    }
}
