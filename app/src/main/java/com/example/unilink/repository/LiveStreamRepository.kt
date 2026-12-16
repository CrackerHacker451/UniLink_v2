package com.example.unilink.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*

data class CampusLiveStream(
    val streamId: String = "", val title: String = "", val description: String = "",
    val hostUid: String = "", val hostName: String = "", val hostAvatarUrl: String? = null,
    val isPrivate: Boolean = false, val isLive: Boolean = true, val viewerCount: Int = 0,
    val startedAtDate: java.util.Date? = null, val heartbeat: Long = 0L
)
data class StreamChatMessage(val id: String = "", val senderName: String = "", val messageText: String = "", val isVip: Boolean = false)
data class StreamReaction(val id: String = "", val emoji: String = "❤️", val startX: Float = 300f)

class LiveStreamRepository {
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val streams = db.collection("live_streams")
    companion object {
        const val PROTOCOL = "stage-v2"
        const val MAX_VIEWERS = 3
        const val EXPIRY_MS = 90_000L
        fun fresh(at: Long, now: Long = System.currentTimeMillis()) = at > 0 && now - at < EXPIRY_MS && at <= now + 30_000L
        fun parse(doc: DocumentSnapshot): CampusLiveStream? {
            if (doc.getString("protocol") != PROTOCOL || doc.getBoolean("isPrivate") != false || doc.getBoolean("isLive") != true) return null
            return CampusLiveStream(doc.id, doc.getString("title").orEmpty(), doc.getString("description").orEmpty(),
                doc.getString("hostUid").orEmpty(), doc.getString("hostName") ?: "Campus host", viewerCount =
                (doc.getLong("viewerCount") ?: 0L).coerceIn(0L, MAX_VIEWERS.toLong()).toInt(),
                startedAtDate = doc.getTimestamp("startedAt")?.toDate(), heartbeat = doc.getTimestamp("heartbeatAt")?.toDate()?.time ?: 0L)
        }
    }
    fun publishLiveStream(title: String, description: String, isPrivate: Boolean, onComplete: (Boolean, String?) -> Unit) {
        val user = auth.currentUser ?: return onComplete(false, null)
        val name = user.displayName?.trim()?.take(80)?.takeIf { it.isNotBlank() } ?: "Campus host"
        if (isPrivate || title.trim().length !in 1..80 || description.length > 500) return onComplete(false, null)
        val ref = streams.document()
        ref.set(mapOf("streamId" to ref.id, "protocol" to PROTOCOL, "title" to title.trim(), "description" to description.trim(),
            "hostUid" to user.uid, "hostName" to name, "isPrivate" to false, "isLive" to true, "viewerCount" to 0,
            "startedAt" to FieldValue.serverTimestamp(), "heartbeatAt" to FieldValue.serverTimestamp()))
            .addOnCompleteListener { onComplete(it.isSuccessful, if (it.isSuccessful) ref.id else null) }
    }
    fun observeActiveStreams(onUpdate: (List<CampusLiveStream>) -> Unit): ListenerRegistration =
        observeDirectory(onUpdate) { onUpdate(emptyList()) }
    fun observeDirectory(onUpdate: (List<CampusLiveStream>) -> Unit, onError: () -> Unit): ListenerRegistration =
        streams.whereEqualTo("protocol", PROTOCOL).whereEqualTo("isPrivate", false).whereEqualTo("isLive", true)
            .limit(100).addSnapshotListener { snap, error ->
                if (error != null || snap == null) onError()
                else if (!snap.metadata.isFromCache) onUpdate(snap.documents.mapNotNull(::parse).sortedByDescending { it.heartbeat })
            }
    fun endLiveStream(streamId: String) {
        if (streamId.isNotBlank()) streams.document(streamId).update("isLive", false, "viewerCount", 0, "endedAt", FieldValue.serverTimestamp())
    }
    // Never delete other users' streams when opening the directory. Expiry is handled by heartbeat.
    fun wipeOldLiveStreams(onComplete: (() -> Unit)? = null) { onComplete?.invoke() }
    fun sendStreamChatMessage(streamId: String, text: String, done: (Boolean) -> Unit = {}) {
        val user = auth.currentUser ?: return done(false)
        val value = text.trim()
        if (streamId.isBlank() || value.length !in 1..500) return done(false)
        val ref = streams.document(streamId).collection("chat").document()
        ref.set(mapOf("id" to ref.id, "senderUid" to user.uid, "senderName" to (user.displayName?.take(80) ?: "Student"),
            "messageText" to value, "timestamp" to FieldValue.serverTimestamp()))
            .addOnCompleteListener { done(it.isSuccessful) }
    }
    fun observeStreamChat(streamId: String, onUpdate: (List<StreamChatMessage>) -> Unit): ListenerRegistration? {
        if (streamId.isBlank()) return null
        return streams.document(streamId).collection("chat").orderBy("timestamp", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { snapshot, e ->
                if (e == null && snapshot != null && !snapshot.metadata.isFromCache)
                    onUpdate(snapshot.documents.map { StreamChatMessage(it.id, it.getString("senderName") ?: "Student", it.getString("messageText").orEmpty()) }.reversed())
            }
    }
    fun sendStreamReaction(streamId: String, emoji: String) {
        val uid = auth.currentUser?.uid ?: return
        if (streamId.isBlank() || emoji !in setOf("❤️","👏","🔥")) return
        val ref = streams.document(streamId).collection("reactions").document()
        ref.set(mapOf("id" to ref.id, "senderUid" to uid, "emoji" to emoji, "timestamp" to FieldValue.serverTimestamp()))
    }
    fun observeStreamReactions(streamId: String, onReactionReceived: (StreamReaction) -> Unit): ListenerRegistration? {
        if (streamId.isBlank()) return null
        var initial = true
        return streams.document(streamId).collection("reactions").orderBy("timestamp", Query.Direction.DESCENDING).limit(30)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || snapshot.metadata.isFromCache) return@addSnapshotListener
                if (initial) { initial = false; return@addSnapshotListener }
                snapshot.documentChanges.filter { it.type == DocumentChange.Type.ADDED }.forEach {
                    onReactionReceived(StreamReaction(it.document.id, it.document.getString("emoji") ?: "❤️"))
                }
            }
    }
}
