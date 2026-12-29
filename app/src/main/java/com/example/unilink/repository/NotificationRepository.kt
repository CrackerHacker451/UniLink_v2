package com.example.unilink.repository

import com.example.unilink.models.Notification
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

class NotificationRepository {
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    fun sendNotification(receiverUid: String, type: String, title: String, message: String, targetId: String? = null) {
        val currentUid = auth.currentUser?.uid ?: return
        if (currentUid == receiverUid || receiverUid.isBlank() || receiverUid.contains('/')) return

        db.collection("users").document(currentUid).get().addOnSuccessListener { doc ->
            if (auth.currentUser?.uid != currentUid) return@addOnSuccessListener
            val senderName = doc.get("name") as? String ?: "User"
            val notificationId = db.collection("users").document(receiverUid).collection("notifications").document().id
            
            val notification = hashMapOf(
                "notificationId" to notificationId,
                "type" to type,
                "title" to title,
                "message" to message,
                "senderId" to currentUid,
                "senderName" to senderName,
                "targetId" to targetId,
                "isRead" to false,
                "timestamp" to FieldValue.serverTimestamp()
            )

            db.collection("users").document(receiverUid).collection("notifications").document(notificationId)
                .set(notification)
                .addOnSuccessListener {
                    com.example.unilink.services.PushBackendClient.request(receiverUid, notificationId, currentUid)
                }
                .addOnFailureListener { android.util.Log.w("NotificationRepository", "Inbox write failed") }

        }.addOnFailureListener { android.util.Log.w("NotificationRepository", "Could not load sender") }
    }

    fun observeUnreadBadge(onCount: (Int) -> Unit): com.google.firebase.firestore.ListenerRegistration? {
        val uid = auth.currentUser?.uid ?: return null
        return db.collection("users").document(uid).collection("notifications")
            .whereEqualTo("isRead", false).limit(10)
            .addSnapshotListener { snapshot, _ ->
                if (uid == auth.currentUser?.uid && snapshot != null) onCount(snapshot.size())
            }
    }

    fun observeNotifications(onError: () -> Unit, onUpdate: (List<Notification>) -> Unit): com.google.firebase.firestore.ListenerRegistration? {
        val uid = auth.currentUser?.uid ?: return null
        return db.collection("users").document(uid).collection("notifications")
            .addSnapshotListener { snapshot, e ->
                if (uid != auth.currentUser?.uid) return@addSnapshotListener
                if (e != null || snapshot == null) {
                    onError()
                    return@addSnapshotListener
                }
                val notifications = snapshot.mapNotNull { doc ->
                    try {
                        doc.toObject(Notification::class.java).apply {
                            notificationId = doc.id
                        }
                    } catch (_: Exception) {
                        null
                    }
                }.sortedByDescending { notif ->
                    notif.timestamp?.time ?: System.currentTimeMillis()
                }

                onUpdate(notifications)
            }
    }

    fun markAsRead(notificationId: String) {
        val uid = auth.currentUser?.uid ?: return
        if (notificationId.isEmpty()) return
        db.collection("users").document(uid).collection("notifications").document(notificationId)
            .update("isRead", true)
    }

    fun markNotificationsByTargetAsRead(targetId: String) {
        if (targetId.isNotBlank()) markUnread(targetId) { ok ->
            if (!ok) android.util.Log.w("NotificationRepository", "Chat notifications remain unread")
        }
    }

    fun markAllAsRead(done: (Boolean) -> Unit) = markUnread(null, done)

    private fun markUnread(targetId: String?, done: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return done(false)
        val unread = db.collection("users").document(uid).collection("notifications")
            .whereEqualTo("isRead", false)
        val query = if (targetId == null) unread else unread.whereEqualTo("targetId", targetId)
        // Committed rows leave the unread query. Keep at most one bounded batch in flight.
        fun next() {
            if (auth.currentUser?.uid != uid) return done(false)
            query.limit(200).get(com.google.firebase.firestore.Source.SERVER)
                .addOnSuccessListener { page ->
                    if (auth.currentUser?.uid != uid) return@addOnSuccessListener done(false)
                    if (page.isEmpty) return@addOnSuccessListener done(true)
                    val batch = db.batch()
                    page.documents.forEach { batch.update(it.reference, "isRead", true) }
                    batch.commit().addOnCompleteListener { result ->
                        if (result.isSuccessful && page.size() == 200) next()
                        else done(result.isSuccessful)
                    }
                }.addOnFailureListener { done(false) }
        }
        next()
    }
}
