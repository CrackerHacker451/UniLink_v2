package com.example.unilink.repository

import com.example.unilink.models.Post
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class LiveFeedRepository {
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    fun observeCampusPulse(
        tagFilter: String? = null,
        onError: ((Exception) -> Unit)? = null,
        onUpdate: (List<Post>) -> Unit
    ): com.google.firebase.firestore.ListenerRegistration =
        observePosts(db.collection("posts"), tagFilter, onError, false, null, onUpdate)

    fun observeHomePage(
        limit: Int,
        onError: (Exception) -> Unit,
        onUpdate: (posts: List<Post>, mayHaveOlder: Boolean, isFromCache: Boolean) -> Unit
    ): com.google.firebase.firestore.ListenerRegistration {
        val query = db.collection("posts")
            .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(limit.toLong())
        var mayHaveOlder = false
        var isFromCache = false
        return observePosts(query, null, onError, true, { snapshot ->
            mayHaveOlder = snapshot.size() >= limit
            isFromCache = snapshot.metadata.isFromCache
        }) { posts -> onUpdate(posts, mayHaveOlder, isFromCache) }
    }

    private fun observePosts(
        query: com.google.firebase.firestore.Query,
        tagFilter: String?,
        onError: ((Exception) -> Unit)?,
        ordered: Boolean,
        onSnapshot: ((com.google.firebase.firestore.QuerySnapshot) -> Unit)?,
        onUpdate: (List<Post>) -> Unit
    ): com.google.firebase.firestore.ListenerRegistration {
        val metadata = if (ordered) com.google.firebase.firestore.MetadataChanges.INCLUDE
            else com.google.firebase.firestore.MetadataChanges.EXCLUDE
        return query.addSnapshotListener(metadata) { snapshot, e ->
            if (e != null) {
                onError?.invoke(e)
                return@addSnapshotListener
            }
            val firestorePosts = if (e == null && snapshot != null && !snapshot.isEmpty) {
                snapshot.mapNotNull { doc ->
                    try {
                        val p = doc.toObject(Post::class.java)
                        if (p != null && p.postId.isNotEmpty()) p else {
                            Post(
                                postId = doc.id,
                                authorId = doc.getString("authorId") ?: doc.getString("userId") ?: "system",
                                authorName = doc.getString("authorName") ?: doc.getString("userName") ?: "Campus Live+ 📡",
                                authorAvatarUrl = doc.getString("authorAvatarUrl") ?: doc.getString("profileImageUrl") ?: doc.getString("avatar") ?: doc.getString("photoUrl") ?: doc.getString("userAvatar"),
                                authorMajor = doc.getString("authorMajor") ?: "Campus",
                                content = doc.getString("content") ?: doc.getString("message") ?: "Campus update",
                                imageUrl = doc.getString("imageUrl") ?: doc.getString("image") ?: doc.getString("mediaUrl") ?: doc.getString("postImageUrl") ?: doc.getString("photoUrl") ?: doc.getString("img") ?: doc.getString("pic"),
                                postType = doc.getString("postType") ?: "post",
                                tag = doc.getString("tag") ?: "#General",
                                timestamp = doc.get("timestamp"),
                                likes = (doc.getLong("likes") ?: 0L).toInt(),
                                commentCount = (doc.getLong("commentCount") ?: 0L).toInt()
                            )
                        }
                    } catch (_: Exception) {
                        try {
                            Post(
                                postId = doc.id,
                                authorId = doc.getString("authorId") ?: doc.getString("userId") ?: "system",
                                authorName = doc.getString("authorName") ?: doc.getString("userName") ?: "Campus Live+ 📡",
                                authorAvatarUrl = doc.getString("authorAvatarUrl") ?: doc.getString("profileImageUrl") ?: doc.getString("avatar") ?: doc.getString("photoUrl") ?: doc.getString("userAvatar"),
                                authorMajor = doc.getString("authorMajor") ?: "Campus",
                                content = doc.getString("content") ?: doc.getString("message") ?: "Campus update",
                                imageUrl = doc.getString("imageUrl") ?: doc.getString("image") ?: doc.getString("mediaUrl") ?: doc.getString("postImageUrl") ?: doc.getString("photoUrl") ?: doc.getString("img") ?: doc.getString("pic"),
                                postType = doc.getString("postType") ?: "post",
                                tag = doc.getString("tag") ?: "#General",
                                timestamp = doc.get("timestamp"),
                                likes = (doc.getLong("likes") ?: 0L).toInt(),
                                commentCount = (doc.getLong("commentCount") ?: 0L).toInt()
                            )
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            } else {
                emptyList()
            }

            var posts = firestorePosts

            // Filter out system notifications & Campus Live+ broadcast alerts (only show real user posts)
            posts = posts.filter {
                it.authorId != "system" &&
                it.postType != "system_update" &&
                !it.authorName.contains("Campus Live", ignoreCase = true)
            }

             if (!tagFilter.isNullOrEmpty() && tagFilter != "All") {
                posts = posts.filter { it.tag.contains(tagFilter, ignoreCase = true) }
            }

            if (snapshot != null) onSnapshot?.invoke(snapshot)
            onUpdate(if (ordered) posts else posts.sortedByDescending {
                it.timestampDate?.time ?: System.currentTimeMillis()
            })
        }
    }

    fun publishTwite(content: String, tag: String = "#General", onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val pulseId = db.collection("posts").document().id

        db.collection("users").document(uid).get().addOnSuccessListener { doc ->
            val name = doc.getString("name") ?: "Student"
            val avatar = doc.getString("profileImageUrl")
            val major = doc.getString("branch") ?: "Campus"

            val pulseData = hashMapOf(
                "postId" to pulseId,
                "authorId" to uid,
                "authorName" to name,
                "authorAvatarUrl" to avatar,
                "authorMajor" to major,
                "content" to content,
                "postType" to "twite",
                "tag" to tag,
                "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                "likes" to 0,
                "commentCount" to 0,
                "likedBy" to emptyList<String>(),
                "reactions" to emptyMap<String, List<String>>()
            )

            db.collection("posts").document(pulseId).set(pulseData).addOnSuccessListener {
                db.collection("users").document(uid).update(
                    "uniCoins", com.google.firebase.firestore.FieldValue.increment(5),
                    "totalXp", com.google.firebase.firestore.FieldValue.increment(10)
                )
                onComplete(true)
            }.addOnFailureListener {
                onComplete(false)
            }
        }
    }

    fun publishPulse(content: String, type: String = "info") {
        val pulseId = db.collection("posts").document().id
        val pulseData = hashMapOf(
            "postId" to pulseId,
            "authorId" to "system",
            "authorName" to "Campus Live+ 📡",
            "content" to content,
            "postType" to "system_update",
            "tag" to "#Official",
            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        db.collection("posts").document(pulseId).set(pulseData)
    }

    fun publishAnnouncement(announcement: com.example.unilink.models.CampusAnnouncement, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val id = announcement.announcementId.ifEmpty { db.collection("announcements").document().id }
        announcement.announcementId = id

        db.collection("announcements").document(id).set(announcement)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    publishPulse("📢 ANNOUNCEMENT: ${announcement.title}")
                    NotificationRepository().sendNotification(
                        receiverUid = uid,
                        type = "announcement",
                        title = "📢 ${announcement.title}",
                        message = announcement.content
                    )
                }
                onComplete(task.isSuccessful)
            }
    }

    fun observeAnnouncements(onResult: (List<com.example.unilink.models.CampusAnnouncement>) -> Unit): com.google.firebase.firestore.ListenerRegistration {
        return db.collection("announcements")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(10)
            .addSnapshotListener { snapshot, _ ->
                val list = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(com.example.unilink.models.CampusAnnouncement::class.java) } catch (_: Exception) { null }
                } ?: emptyList()

                if (list.isNotEmpty()) {
                    onResult(list)
                } else {
                    onResult(listOf(
                        com.example.unilink.models.CampusAnnouncement(
                            announcementId = "sample_ann_1",
                            title = "🏆 HackNIT 2026 Submissions Now Open!",
                            content = "Submit your team demo & GitHub links before Sunday 11:59 PM.",
                            authorName = "Hackathon Organizing Team",
                            category = "hackathon",
                            isUrgent = true
                        )
                    ))
                }
            }
    }
}
