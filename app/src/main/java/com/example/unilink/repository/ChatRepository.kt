package com.example.unilink.repository

import android.util.Log
import com.example.unilink.models.ChatMessage
import com.example.unilink.models.ChatRoom
import com.example.unilink.utils.EncryptionUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

class ChatRepository {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    fun sendProjectImage(project: String, owner: String, id: String, name: String, done: (Boolean) -> Unit) {
        if (owner != auth.currentUser?.uid || ProjectImage.path(project, owner, id) == null) return done(false)
        writeProjectMessage(project, owner, name, "📷 Photo · Tap to open", id, done)
    }

    private fun writeProjectMessage(project: String, owner: String, name: String, text: String,
                                    imageId: String?, done: (Boolean) -> Unit) {
        val fields = hashMapOf<String, Any>(
            "text" to text, "messageText" to text, "senderId" to owner,
            "senderName" to name, "senderUsername" to name, "timestamp" to FieldValue.serverTimestamp()
        )
        val collection = db.collection("projects").document(project).collection("messages")
        val message = if (imageId == null) collection.document() else collection.document(imageId)
        if (imageId != null) fields["type"] = ProjectImage.TYPE
        val mirror = db.collection("hl_teams").document(project).collection("messages").document(message.id)
        db.batch().set(message, fields).set(mirror, fields).commit().addOnCompleteListener { done(it.isSuccessful) }
    }

    fun sendMessage(
        chatId: String,
        text: String,
        senderUsername: String,
        isGroup: Boolean,
        receiverId: String? = null,
        replyToId: String? = null,
        replyToText: String? = null,
        isProjectSync: Boolean = false,
        onComplete: (Boolean) -> Unit
    ) {
        val currentUserId = auth.currentUser?.uid ?: run {
            Log.e("ChatRepo", "Send failed: User not logged in")
            onComplete(false)
            return
        }

        if (isProjectSync) {
            writeProjectMessage(chatId, currentUserId, senderUsername, text, null, onComplete)
            return
        }

        val finalReceiverId = if (!isGroup) {
            val rid = receiverId ?: ""
            if (rid.isNotEmpty()) rid
            else chatId.split("_").firstOrNull { it != currentUserId && it.isNotEmpty() } ?: ""
        } else ""

        if (!isGroup && finalReceiverId.isEmpty()) {
            Log.e("ChatRepo", "Send failed: recipient unavailable")
            onComplete(false)
            return
        }

        if (!isGroup) {
            db.collection("users").document(finalReceiverId).get()
                .addOnSuccessListener { doc ->
                    val blockedUsers = doc.get("blockedUsers") as? List<*>
                    if (auth.currentUser?.uid != currentUserId || blockedUsers?.contains(currentUserId) == true) {
                        Log.e("ChatRepo", "Message blocked by receiver")
                        onComplete(false)
                    } else {
                        proceedWithSendMessage(chatId, text, senderUsername, isGroup, finalReceiverId, replyToId, replyToText, onComplete)
                    }
                }
                .addOnFailureListener { onComplete(false) }
        } else {
            proceedWithSendMessage(chatId, text, senderUsername, isGroup, "", replyToId, replyToText, onComplete)
        }
    }

    fun sendDoubtMessage(chatId: String, question: String, senderUsername: String, isGroup: Boolean, receiverId: String, onComplete: (Boolean) -> Unit) {
        val currentUserId = auth.currentUser?.uid ?: return onComplete(false)
        val encryptedQuestion = EncryptionUtils.encrypt(question, chatId) ?: return onComplete(false)
        val receiverUid = if (!isGroup) {
            if (receiverId.isNotEmpty()) receiverId
            else chatId.split("_").firstOrNull { it != currentUserId && it.isNotEmpty() } ?: ""
        } else ""

        val chatRoomRef = db.collection("chats").document(chatId)
        val messageRef = chatRoomRef.collection("messages").document()

        val doubtData = hashMapOf(
            "messageId" to messageRef.id,
            "senderId" to currentUserId,
            "senderUsername" to senderUsername,
            "receiverId" to receiverUid,
            "messageText" to encryptedQuestion,
            "type" to "doubt",
            "doubtReward" to 5,
            "helpfulEligible" to true,
            "timestamp" to FieldValue.serverTimestamp(),
            "status" to "sent"
        )

        val chatRoomUpdate = hashMapOf<String, Any>(
            "chatId" to chatId,
            "lastMessage" to "Academic question",
            "lastTimestamp" to FieldValue.serverTimestamp(),
            "isGroup" to isGroup
        )

        if (!isGroup && receiverUid.isNotEmpty()) {
            chatRoomUpdate["participants"] = listOf(currentUserId, receiverUid)
        }

        val batch = db.batch()
        batch.set(chatRoomRef, chatRoomUpdate, SetOptions.merge())
        batch.set(messageRef, doubtData)

        batch.commit().addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun markHelpfulAnswer(chatId: String, questionId: String, answerId: String, onComplete: (Boolean, String) -> Unit) {
        com.google.firebase.functions.FirebaseFunctions.getInstance().getHttpsCallable("markHelpfulAnswer")
            .call(mapOf("chatId" to chatId, "questionId" to questionId, "answerId" to answerId))
            .addOnSuccessListener { onComplete(true, "Helpful answer rewarded: +5 UniCoins") }
            .addOnFailureListener { error ->
                val failure = error as? com.google.firebase.functions.FirebaseFunctionsException
                val message = when (failure?.code) {
                    com.google.firebase.functions.FirebaseFunctionsException.Code.ALREADY_EXISTS,
                    com.google.firebase.functions.FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED,
                    com.google.firebase.functions.FirebaseFunctionsException.Code.FAILED_PRECONDITION,
                    com.google.firebase.functions.FirebaseFunctionsException.Code.PERMISSION_DENIED -> failure.message
                    else -> null
                }
                onComplete(false, message ?: "Could not mark this answer helpful. Try again later.")
            }
    }

    fun sendPollMessage(chatId: String, question: String, options: Map<String, Int>, senderUsername: String, onComplete: (Boolean) -> Unit) {
        val currentUserId = auth.currentUser?.uid ?: return
        val chatRoomRef = db.collection("chats").document(chatId)
        val messageRef = chatRoomRef.collection("messages").document()

        val pollData = hashMapOf(
            "messageId" to messageRef.id,
            "senderId" to currentUserId,
            "senderUsername" to senderUsername,
            "pollQuestion" to question,
            "pollOptions" to options,
            "userVotes" to mapOf<String, String>(),
            "type" to "poll",
            "timestamp" to FieldValue.serverTimestamp(),
            "status" to "sent"
        )

        val batch = db.batch()
        batch.set(chatRoomRef, mapOf(
            "chatId" to chatId,
            "lastMessage" to "Poll",
            "lastTimestamp" to FieldValue.serverTimestamp(),
            "isGroup" to true
        ), SetOptions.merge())
        batch.set(messageRef, pollData)
        batch.commit().addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun sendVoiceMessage(chatId: String, receiverId: String, onComplete: (Boolean) -> Unit) {
        val currentUserId = auth.currentUser?.uid ?: return
        val receiverUid = if (receiverId.isNotEmpty()) receiverId
                          else chatId.split("_").firstOrNull { it != currentUserId && it.isNotEmpty() } ?: ""

        val chatRoomRef = db.collection("chats").document(chatId)
        val messageRef = chatRoomRef.collection("messages").document()

        val voiceData = hashMapOf(
            "messageId" to messageRef.id,
            "senderId" to currentUserId,
            "receiverId" to receiverUid,
            "messageText" to "🎙️ Voice Message",
            "type" to "voice",
            "timestamp" to FieldValue.serverTimestamp(),
            "status" to "sent"
        )

        val chatRoomUpdate = hashMapOf<String, Any>(
            "chatId" to chatId,
            "lastMessage" to "🎙️ Voice Message",
            "lastTimestamp" to FieldValue.serverTimestamp(),
            "isGroup" to false,
            "participants" to listOf(currentUserId, receiverUid)
        )

        val batch = db.batch()
        batch.set(chatRoomRef, chatRoomUpdate, SetOptions.merge())
        if (receiverUid.isNotEmpty()) {
            batch.set(chatRoomRef, mapOf("unreadCounts" to mapOf(receiverUid to FieldValue.increment(1))), SetOptions.merge())
        }
        batch.set(messageRef, voiceData)

        batch.commit().addOnCompleteListener { 
            onComplete(it.isSuccessful)
            if (it.isSuccessful && receiverUid.isNotEmpty()) {
                NotificationRepository().sendNotification(receiverUid, "chat", "New Voice Message", "🎙️ Listen now", chatId)
            }
        }
    }

    fun sendDuelRequest(chatId: String, receiverId: String, subject: String, onComplete: (Boolean) -> Unit) {
        val currentUserId = auth.currentUser?.uid ?: return
        val receiverUid = if (receiverId.isNotEmpty()) receiverId
                          else chatId.split("_").firstOrNull { it != currentUserId && it.isNotEmpty() } ?: ""

        val chatRoomRef = db.collection("chats").document(chatId)
        val messageRef = chatRoomRef.collection("messages").document()

        val duelData = hashMapOf(
            "messageId" to messageRef.id,
            "senderId" to currentUserId,
            "receiverId" to receiverUid,
            "messageText" to "⚔️ Challenged you to a $subject Duel!",
            "type" to "duel",
            "duelWager" to 0,
            "duelSubject" to subject,
            "timestamp" to FieldValue.serverTimestamp(),
            "status" to "sent"
        )

        val chatRoomUpdate = hashMapOf<String, Any>(
            "chatId" to chatId,
            "lastMessage" to "⚔️ Duel Challenge!",
            "lastTimestamp" to FieldValue.serverTimestamp(),
            "isGroup" to false,
            "participants" to listOf(currentUserId, receiverUid)
        )

        val batch = db.batch()
        batch.set(chatRoomRef, chatRoomUpdate, SetOptions.merge())
        if (receiverUid.isNotEmpty()) {
            batch.set(chatRoomRef, mapOf("unreadCounts" to mapOf(receiverUid to FieldValue.increment(1))), SetOptions.merge())
        }
        batch.set(messageRef, duelData)

        batch.commit().addOnCompleteListener { 
            onComplete(it.isSuccessful)
            if (it.isSuccessful && receiverUid.isNotEmpty()) {
                NotificationRepository().sendNotification(
                    receiverUid = receiverUid,
                    type = "duel",
                    title = "⚔️ Duel Challenge!",
                    message = "$subject challenge received!",
                    targetId = chatId
                )
            }
        }
    }

    fun sendTokenTransfer(chatId: String, receiverId: String, amount: Int, note: String, onComplete: (Boolean) -> Unit) {
        val currentUserId = auth.currentUser?.uid ?: return onComplete(false)
        if (amount <= 0 || amount > 5000) return onComplete(false)
        val receiverUid = if (receiverId.isNotEmpty()) receiverId
                          else chatId.split("_").firstOrNull { it != currentUserId && it.isNotEmpty() } ?: ""
        if (receiverUid.isBlank() || receiverUid == currentUserId) return onComplete(false)

        val senderRef = db.collection("users").document(currentUserId)
        val receiverRef = db.collection("users").document(receiverUid)
        val chatRoomRef = db.collection("chats").document(chatId)

        db.runTransaction { transaction ->
            val senderSnap = transaction.get(senderRef)
            val currentCoins = senderSnap.getLong("uniCoins") ?: 0L
            if (currentCoins < amount) {
                throw Exception("Insufficient UniCoins balance")
            }

            transaction.update(senderRef, "uniCoins", currentCoins - amount)
            transaction.update(receiverRef, "uniCoins", FieldValue.increment(amount.toLong()))

            val messageRef = chatRoomRef.collection("messages").document()
            val tokenData = hashMapOf(
                "messageId" to messageRef.id,
                "senderId" to currentUserId,
                "receiverId" to receiverUid,
                "messageText" to "💰 Sent $amount UniCoins: $note",
                "type" to "token",
                "uniCoinAmount" to amount,
                "tokenReason" to note,
                "timestamp" to FieldValue.serverTimestamp(),
                "status" to "sent"
            )
            transaction.set(messageRef, tokenData)

            val chatRoomUpdate = hashMapOf<String, Any>(
                "chatId" to chatId,
                "lastMessage" to "💰 Sent $amount UniCoins",
                "lastTimestamp" to FieldValue.serverTimestamp(),
                "isGroup" to false,
                "participants" to listOf(currentUserId, receiverUid)
            )
            transaction.set(chatRoomRef, chatRoomUpdate, SetOptions.merge())
            if (receiverUid.isNotEmpty()) {
                transaction.set(chatRoomRef, mapOf("unreadCounts" to mapOf(receiverUid to FieldValue.increment(1))), SetOptions.merge())
            }
        }.addOnSuccessListener {
            onComplete(true)
            if (receiverUid.isNotEmpty()) {
                NotificationRepository().sendNotification(
                    receiverUid = receiverUid,
                    type = "token",
                    title = "💰 UniCoins Received!",
                    message = "You received $amount UniCoins: $note",
                    targetId = chatId
                )
            }
        }.addOnFailureListener {
            onComplete(false)
        }
    }

    private fun proceedWithSendMessage(
        chatId: String,
        text: String,
        senderUsername: String,
        isGroup: Boolean,
        finalReceiverId: String,
        replyToId: String?,
        replyToText: String?,
        onComplete: (Boolean) -> Unit
    ) {
        val currentUserId = auth.currentUser?.uid ?: return onComplete(false)
        val encryptedText = EncryptionUtils.encrypt(text, chatId) ?: return onComplete(false)
        val encryptedReply = if (replyToText == null) null
            else EncryptionUtils.encrypt(replyToText, chatId) ?: return onComplete(false)

        val receiverUid = if (!isGroup) {
            if (finalReceiverId.isNotEmpty()) finalReceiverId
            else chatId.split("_").firstOrNull { it != currentUserId && it.isNotEmpty() } ?: ""
        } else ""

        val chatRoomRef = db.collection("chats").document(chatId)
        val messageRef = chatRoomRef.collection("messages").document()

        val messageData = hashMapOf(
            "messageId" to messageRef.id,
            "senderId" to currentUserId,
            "senderUsername" to senderUsername,
            "receiverId" to receiverUid,
            "messageText" to encryptedText,
            "type" to "text",
            "timestamp" to FieldValue.serverTimestamp(),
            "status" to "sent",
            "replyToId" to replyToId,
            "replyToText" to encryptedReply
        )

        val chatRoomUpdate = hashMapOf<String, Any>(
            "chatId" to chatId,
            "lastMessage" to encryptedText,
            "lastTimestamp" to FieldValue.serverTimestamp(),
            "isGroup" to isGroup
        )

        if (!isGroup && receiverUid.isNotEmpty()) {
            chatRoomUpdate["participants"] = listOf(currentUserId, receiverUid)
        }

        val batch = db.batch()
        batch.set(chatRoomRef, chatRoomUpdate, SetOptions.merge())

        if (!isGroup && receiverUid.isNotEmpty()) {
            batch.set(chatRoomRef, mapOf("unreadCounts" to mapOf(receiverUid to FieldValue.increment(1))), SetOptions.merge())
        }

        batch.set(messageRef, messageData)

        batch.commit().addOnSuccessListener { 
            onComplete(true) 
            if (isGroup) {
                db.collection("chats").document(chatId).get().addOnSuccessListener { roomDoc ->
                    val participants = roomDoc.get("participants") as? List<String> ?: emptyList()
                    val groupName = roomDoc.getString("groupName") ?: "Group"
                    val unreadUpdates = mutableMapOf<String, Any>()
                    participants.forEach { pUid ->
                        if (pUid != currentUserId) {
                            NotificationRepository().sendNotification(pUid, "chat", "$groupName: $senderUsername", "New chat message", chatId)
                            unreadUpdates["unreadCounts.$pUid"] = FieldValue.increment(1)
                        }
                    }
                    if (unreadUpdates.isNotEmpty()) db.collection("chats").document(chatId).update(unreadUpdates)
                }
            } else if (receiverUid.isNotEmpty()) {
                NotificationRepository().sendNotification(receiverUid, "chat", "New Message from $senderUsername", "New chat message", chatId)
            }
        }.addOnFailureListener { onComplete(false) }
    }

    fun sendImageMessage(chatId: String, imageUrl: String, senderUsername: String, isGroup: Boolean, receiverId: String, onComplete: (Boolean) -> Unit) {
        val currentUserId = auth.currentUser?.uid ?: return
        val receiverUid = if (!isGroup) {
            if (receiverId.isNotEmpty()) receiverId
            else chatId.split("_").firstOrNull { it != currentUserId && it.isNotEmpty() } ?: ""
        } else ""

        val chatRoomRef = db.collection("chats").document(chatId)
        val messageRef = chatRoomRef.collection("messages").document()

        val messageData = hashMapOf(
            "messageId" to messageRef.id,
            "senderId" to currentUserId,
            "senderUsername" to senderUsername,
            "receiverId" to receiverUid,
            "messageText" to "📷 Image",
            "type" to "image",
            "mediaUrl" to imageUrl,
            "timestamp" to FieldValue.serverTimestamp(),
            "status" to "sent"
        )

        val chatRoomUpdate = hashMapOf<String, Any>(
            "chatId" to chatId,
            "lastMessage" to "📷 Image",
            "lastTimestamp" to FieldValue.serverTimestamp(),
            "isGroup" to isGroup
        )

        if (!isGroup && receiverUid.isNotEmpty()) {
            chatRoomUpdate["participants"] = listOf(currentUserId, receiverUid)
        }

        val batch = db.batch()
        batch.set(chatRoomRef, chatRoomUpdate, SetOptions.merge())
        if (!isGroup && receiverUid.isNotEmpty()) {
            batch.set(chatRoomRef, mapOf("unreadCounts" to mapOf(receiverUid to FieldValue.increment(1))), SetOptions.merge())
        }
        batch.set(messageRef, messageData)

        batch.commit().addOnCompleteListener { 
            onComplete(it.isSuccessful)
            if (it.isSuccessful && receiverUid.isNotEmpty()) {
                NotificationRepository().sendNotification(receiverUid, "chat", "New Image from $senderUsername", "📷 Photo", chatId)
            }
        }
    }

    private fun messages(id: String, project: Boolean): Query =
        db.collection(if (project) "hl_teams" else "chats").document(id)
            .collection("messages").orderBy("timestamp", Query.Direction.ASCENDING)

    // Read one extra document to distinguish the last page from a full page.
    fun olderMessages(id: String, project: Boolean, before: DocumentSnapshot,
                      done: (DocumentSnapshot?, Boolean) -> Unit, failed: () -> Unit) {
        if (before.metadata.hasPendingWrites()) return failed()
        messages(id, project).endBefore(before).limitToLast(51).get(Source.SERVER)
            .addOnSuccessListener { page ->
                done(page.documents.takeLast(50).firstOrNull(), page.size() > 50)
            }.addOnFailureListener { failed() }
    }

    // One ordered snapshot owns the entire visible range. The document cursor
    // also resolves equal timestamps, so history never duplicates the live tail.
    fun listenForMessages(id: String, project: Boolean, start: DocumentSnapshot?,
                          failed: () -> Unit,
                          update: (List<ChatMessage>, DocumentSnapshot?, Boolean) -> Unit): ListenerRegistration {
        val query = messages(id, project)
        val window = if (start == null) query.limitToLast(51) else query.startAt(start)
        val viewer = auth.currentUser?.uid
        return window.addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null || snapshot == null || viewer == null || auth.currentUser?.uid != viewer) {
                failed()
                return@addSnapshotListener
            }
            // A cache-only snapshot cannot confirm current chat or team membership.
            if (snapshot.metadata.isFromCache) return@addSnapshotListener
            val docs = if (start == null) snapshot.documents.takeLast(50) else snapshot.documents
            val rows = docs.mapNotNull { doc ->
                try {
                    doc.toObject(ChatMessage::class.java)?.apply { messageId = doc.id }
                } catch (_: RuntimeException) {
                    null
                }
            }
            update(rows, docs.firstOrNull(), snapshot.size() > 50)
        }
    }

    fun observeChatRoom(chatId: String, onUpdate: (ChatRoom?) -> Unit): ListenerRegistration {
        return db.collection("chats").document(chatId).addSnapshotListener { snapshot, e ->
            if (e != null || snapshot == null || !snapshot.exists()) {
                onUpdate(null)
                return@addSnapshotListener
            }
            onUpdate(snapshot.toObject(ChatRoom::class.java))
        }
    }

    fun editMessage(chatId: String, messageId: String, newText: String, isGroup: Boolean = false, onComplete: (Boolean) -> Unit) {
        val encryptedText = EncryptionUtils.encrypt(newText, chatId) ?: return onComplete(false)
        val docRef = db.collection("chats").document(chatId).collection("messages").document(messageId)
        
        docRef.update(
            "messageText", encryptedText,
            "isEdited", true
        ).addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun toggleReaction(chatId: String, messageId: String, emoji: String) {
        val currentUserId = auth.currentUser?.uid ?: return
        val docRef = db.collection("chats").document(chatId).collection("messages").document(messageId)

        docRef.get().addOnSuccessListener { doc ->
            val reactions = (doc.get("reactions") as? Map<*, *>)?.mapKeys { it.key.toString() }?.mapValues { (it.value as? List<*>)?.mapNotNull { item -> item?.toString() } ?: emptyList() }?.toMutableMap() ?: mutableMapOf()
            val currentUsers = reactions[emoji]?.toMutableList() ?: mutableListOf()

            if (currentUsers.contains(currentUserId)) {
                currentUsers.remove(currentUserId)
            } else {
                currentUsers.add(currentUserId)
            }

            if (currentUsers.isEmpty()) {
                reactions.remove(emoji)
            } else {
                reactions[emoji] = currentUsers
            }

            docRef.update("reactions", reactions)
        }
    }

    fun updateDuelStatus(chatId: String, messageId: String, status: String) {
        db.collection("chats").document(chatId).collection("messages").document(messageId)
            .update("duelStatus", status)
    }

    fun deleteMessage(chatId: String, messageId: String, isGroup: Boolean = false, onComplete: (Boolean) -> Unit = {}) {
        db.collection("chats").document(chatId).collection("messages").document(messageId)
            .delete().addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun forwardMessage(targetChatId: String, text: String, senderUsername: String, isGroup: Boolean, receiverId: String? = null, onComplete: (Boolean) -> Unit = {}) {
        sendMessage(targetChatId, text, senderUsername, isGroup, receiverId, onComplete = onComplete)
    }

    fun getRecentChats(onError: ((Exception) -> Unit)? = null, onChatsUpdate: (List<ChatRoom>) -> Unit): ListenerRegistration? {
        val currentUserId = auth.currentUser?.uid ?: return null
        return db.collection("chats")
            .whereArrayContains("participants", currentUserId)
            .addSnapshotListener { snapshots, e ->
                if (e != null) {
                    onError?.invoke(e)
                    return@addSnapshotListener
                }
                val chats = snapshots?.mapNotNull { doc ->
                    try {
                        doc.toObject(ChatRoom::class.java).apply {
                            if (this.chatId.isEmpty()) this.chatId = doc.id
                        }
                    } catch (_: Exception) { null }
                } ?: emptyList()
                onChatsUpdate(chats.sortedByDescending { it.timestampDate?.time ?: 0L })
            }
    }

    fun observeTotalUnreadChatCount(onUpdate: (Int) -> Unit): ListenerRegistration? {
        val currentUserId = auth.currentUser?.uid ?: return null
        return db.collection("chats")
            .whereArrayContains("participants", currentUserId)
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) {
                    onUpdate(0)
                    return@addSnapshotListener
                }

                var totalUnread = 0
                snapshot.documents.forEach { doc ->
                    val unreadMap = doc.get("unreadCounts") as? Map<*, *>
                    val count = (unreadMap?.get(currentUserId) as? Long ?: 0L).toInt()
                    totalUnread += count
                }

                onUpdate(totalUnread)
            }
    }

    fun ensureMediaRoom(chatId: String, receiverId: String, isGroup: Boolean, onComplete: (Boolean) -> Unit) {
        val me = auth.currentUser?.uid ?: return onComplete(false)
        val room = db.collection("chats").document(chatId)
        if (isGroup) {
            room.get().addOnCompleteListener { onComplete(it.isSuccessful && it.result?.exists() == true) }
            return
        }
        if (receiverId.isBlank() || receiverId == me || chatId != getChatId(me, receiverId)) return onComplete(false)
        room.set(mapOf("chatId" to chatId, "isGroup" to false,
            "participants" to listOf(me, receiverId).sorted()), SetOptions.merge())
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun markChatAsRead(chatId: String, viewer: String, visible: () -> Boolean, done: (Boolean) -> Unit) {
        val room = db.collection("chats").document(chatId)
        fun active() = auth.currentUser?.uid == viewer && visible()
        if (!active()) return done(false)
        room.get(Source.SERVER).addOnSuccessListener { initial ->
            if (!active() || !initial.exists()) return@addOnSuccessListener done(false)
            val field = FieldPath.of("unreadCounts", viewer)
            val count = initial.get(field) as? Number ?: 0
            val stamp = initial.get("lastTimestamp")
            fun reconcile() {
                if (!active()) return done(false)
                if (count.toLong() == 0L) return done(true)
                // Leave arrivals after this read pass for the next visible snapshot.
                db.runTransaction { tx ->
                    val current = tx.get(room)
                    if (auth.currentUser?.uid == viewer && current.exists() &&
                        current.get(field) == count && current.get("lastTimestamp") == stamp) {
                        tx.update(room, field, 0L)
                    }
                    true
                }.addOnCompleteListener { done(it.isSuccessful) }
            }
            fun nextPage() {
                if (!active()) return done(false)
                room.collection("messages").whereEqualTo("status", "sent")
                    .whereEqualTo("receiverId", viewer).limit(100).get(Source.SERVER)
                    .addOnSuccessListener page@{ page ->
                        if (!active()) return@page done(false)
                        if (page.isEmpty) return@page reconcile()
                        val batch = db.batch()
                        page.documents.forEach { batch.update(it.reference, "status", "seen") }
                        batch.commit().addOnCompleteListener { result ->
                            if (!result.isSuccessful) done(false)
                            else if (page.size() == 100) nextPage()
                            else reconcile()
                        }
                    }.addOnFailureListener { done(false) }
            }
            // A group read only acknowledges this member's badge.
            if (initial.getBoolean("isGroup") == true) reconcile() else nextPage()
        }.addOnFailureListener { done(false) }
    }

    fun createGroup(groupName: String, memberIds: List<String>, onComplete: (String?) -> Unit) {
        val currentUserId = auth.currentUser?.uid ?: return onComplete(null)
        val groupChatId = db.collection("chats").document().id
        val allParticipants = (memberIds + currentUserId).distinct()

        val groupData = hashMapOf(
            "chatId" to groupChatId,
            "groupName" to groupName,
            "isGroup" to true,
            "participants" to allParticipants,
            "lastMessage" to "Group '$groupName' created 🎉",
            "lastTimestamp" to FieldValue.serverTimestamp(),
            "unreadCounts" to allParticipants.associateWith { 0 }
        )

        db.collection("chats").document(groupChatId).set(groupData)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    onComplete(groupChatId)
                } else {
                    onComplete(null)
                }
            }
    }

    fun setTypingStatus(chatId: String, isTyping: Boolean) {
        val currentUserId = auth.currentUser?.uid ?: return
        val docRef = db.collection("chats").document(chatId)
        docRef.set(mapOf("typingStatus" to mapOf(currentUserId to isTyping)), SetOptions.merge())
    }

    fun getChatId(id1: String, id2: String): String = if (id1 < id2) "${id1}_${id2}" else "${id2}_${id1}"
}
