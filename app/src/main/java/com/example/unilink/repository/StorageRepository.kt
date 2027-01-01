package com.example.unilink.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.unilink.UniLinkApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.StorageReference
import com.google.firebase.storage.UploadTask
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.min

class StorageRepository {
    companion object {
        private val worker = Executors.newFixedThreadPool(2)
        private const val MAX_VIDEO = 100L * 1024 * 1024
    }
    private val storage by lazy { runCatching { FirebaseStorage.getInstance() }.getOrNull() }
    private val main = Handler(Looper.getMainLooper())
    private fun uid() = FirebaseAuth.getInstance().currentUser?.uid
    private fun metadata(type: String) = StorageMetadata.Builder().setContentType(type).build()

    private fun compact(uri: Uri, width: Int, height: Int): ByteArray? {
        val resolver = UniLinkApp.instance.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: return null
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > width * 2 || bounds.outHeight / sample > height * 2) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        var scaled: Bitmap? = null
        try {
            val ratio = min(1f, min(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height))
            val output = if (ratio < 1f) Bitmap.createScaledBitmap(bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1), true) else bitmap
            scaled = output
            return ByteArrayOutputStream().use { buffer ->
                if (!output.compress(Bitmap.CompressFormat.JPEG, 85, buffer)) return null
                buffer.toByteArray().takeIf { it.size <= 8 * 1024 * 1024 }
            }
        } finally {
            scaled?.takeIf { it !== bitmap }?.recycle()
            bitmap.recycle()
        }
    }

    private fun mime(context: Context, uri: Uri): String? = try {
        context.contentResolver.getType(uri)
    } catch (_: Exception) {
        null // A document provider can disappear or revoke access after selection.
    }

    private fun upload(owner: String, ref: StorageReference, done: (String?) -> Unit, privateObject: Boolean = false, start: () -> UploadTask) {
        val currentUid = uid()
        if (currentUid != owner) {
            Log.w("StorageRepository", "Cannot upload: User is not authenticated")
            return done(null)
        }
        val task = try { start() } catch (e: Exception) {
            Log.e("StorageRepository", "Upload failed to start")
            return done(null)
        }
        task.addOnCompleteListener { result ->
            if (!result.isSuccessful || uid() != owner) {
                Log.e("StorageRepository", "Upload completed with error")
                done(null)
            } else if (privateObject) {
                done(ref.path)
            } else {
                ref.downloadUrl.addOnCompleteListener { url ->
                    if (url.isSuccessful && uid() == owner) {
                        done(url.result.toString())
                    } else {
                        Log.e("StorageRepository", "Failed to retrieve downloadUrl")
                        done(null)
                    }
                }
            }
        }
    }

    private fun image(path: String, uri: Uri, width: Int, height: Int, done: (String?) -> Unit, privateOwner: String? = null) {
        val owner = uid() ?: return done(null)
        val ref = storage?.reference?.child(path) ?: return done(null)
        worker.execute {
            val bytes = try { compact(uri, width, height) } catch (e: Exception) {
                Log.w("StorageRepository", "Image decode failed"); null
            } catch (_: OutOfMemoryError) { null }

            main.post {
                // Reject undecodable or oversized input instead of relabelling arbitrary files as JPEG.
                if (bytes == null || (privateOwner != null && privateOwner != owner)) done(null)
                else upload(owner, ref, done, privateOwner != null) { ref.putBytes(bytes, metadata("image/jpeg")) }
            }
        }
    }

    private fun file(owner: String, path: String, uri: Uri, type: String, done: (String?) -> Unit) {
        val ref = storage?.reference?.child(path) ?: return done(null)
        upload(owner, ref, done) { ref.putFile(uri, metadata(type)) }
    }

    fun copyUriToCacheFile(context: Context, uri: Uri): File? {
        var target: File? = null
        return try {
            val dest = File.createTempFile("proof_", ".mp4", context.cacheDir)
            target = dest
            val source = context.contentResolver.openInputStream(uri) ?: run { dest.delete(); return null }
            source.use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_VIDEO) { "Video too large" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            dest
        } catch (e: Exception) { target?.delete(); null }
    }

    fun uploadProfilePicture(uid: String, imageUri: Uri, onComplete: (String?) -> Unit) {
        if (uid != this.uid()) return onComplete(null)
        image("profile_images/$uid/avatar.jpg", imageUri, 1080, 1080, onComplete)
    }

    fun uploadPostImage(imageUri: Uri, onComplete: (String?) -> Unit) {
        val owner = uid() ?: return onComplete(null)
        image("post_images/$owner/${UUID.randomUUID()}.jpg", imageUri, 1920, 1920, onComplete)
    }

    fun uploadChatImage(chatId: String, imageUri: Uri, onComplete: (String?) -> Unit) {
        if (chatId.isBlank() || chatId.contains('/')) return onComplete(null)
        image("chat_media/$chatId/${UUID.randomUUID()}.jpg", imageUri, 1440, 1440, onComplete)
    }

    fun uploadProjectImage(project: String, sender: String, id: String, uri: Uri, done: (Boolean) -> Unit) {
        val path = ProjectImage.path(project, sender, id) ?: return done(false)
        if (mime(UniLinkApp.instance, uri)?.startsWith("image/") != true) return done(false)
        image(path, uri, 1440, 1440, { done(it != null) }, sender)
    }

    fun discardProjectImage(project: String, sender: String, id: String) {
        if (uid() != sender) return
        val path = ProjectImage.path(project, sender, id) ?: return
        storage?.reference?.child(path)?.delete()?.addOnFailureListener {
            Log.w("StorageRepository", "Failed to clean up an unsent project attachment")
        }
    }

    fun readProjectImage(project: String, sender: String, id: String, done: (ByteArray?) -> Unit) {
        val viewer = uid() ?: return done(null)
        val path = ProjectImage.path(project, sender, id) ?: return done(null)
        val ref = storage?.reference?.child(path) ?: return done(null)
        ref.getBytes(ProjectImage.MAX_BYTES).addOnCompleteListener { task ->
            done(if (task.isSuccessful && uid() == viewer) task.result else null)
        }
    }

    fun uploadVaultPdf(fileUri: Uri, fileName: String, onComplete: (String?) -> Unit) {
        val owner = uid() ?: return onComplete(null)
        if (mime(UniLinkApp.instance, fileUri) != "application/pdf") return onComplete(null)
        file(owner, "vault_files/$owner/${UUID.randomUUID()}.pdf", fileUri, "application/pdf", onComplete)
    }

    private fun bannerPath(teamId: String, owner: String) = "teams/$teamId/banner/$owner/cover.jpg"

    fun teamBanner(teamId: String, owner: String, done: (ByteArray?) -> Unit) {
        val viewer = uid() ?: return done(null)
        if (teamId.isBlank() || '/' in teamId || owner.isBlank() || '/' in owner) return done(null)
        val ref = storage?.reference?.child(bannerPath(teamId, owner)) ?: return done(null)
        ref.getBytes(ProjectImage.MAX_BYTES).addOnCompleteListener { result ->
            done(if (result.isSuccessful && uid() == viewer) result.result else null)
        }
    }

    fun uploadTeamBanner(teamId: String, imageUri: Uri, onComplete: (ByteArray?) -> Unit) {
        if (teamId.isBlank() || '/' in teamId) return onComplete(null)
        val owner = uid() ?: return onComplete(null)
        image(bannerPath(teamId, owner), imageUri, 800, 500, { path ->
            if (path == null) onComplete(null) else teamBanner(teamId, owner, onComplete)
        }, owner)
    }

    fun uploadDareVideo(context: Context, videoUri: Uri, onResult: (String?) -> Unit) {
        val owner = uid() ?: return onResult(null)
        val type = mime(context, videoUri) ?: return onResult(null)
        if (type !in setOf("video/mp4", "video/quicktime", "video/webm")) return onResult(null)
        file(owner, "dare_media/$owner/${UUID.randomUUID()}", videoUri, type, onResult)
    }

    fun uploadDarePhoto(photoUri: Uri, onResult: (String) -> Unit) {
        val owner = uid() ?: return onResult("")
        image("dare_media/$owner/${UUID.randomUUID()}.jpg", photoUri, 1920, 1920, { onResult(it.orEmpty()) })
    }
}
