package com.example.unilink.repository

import com.example.unilink.models.User
import com.example.unilink.utils.StudentEmailValidator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions

class UserRepository {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    fun observeUser(uid: String, onResult: (User?) -> Unit): com.google.firebase.firestore.ListenerRegistration {
        return db.collection("users").document(uid).addSnapshotListener { snapshot, e ->
            if (e != null) {
                onResult(null)
                return@addSnapshotListener
            }
            onResult(snapshot?.toObject(User::class.java))
        }
    }

    fun observeCurrentUser(onResult: (User?) -> Unit): com.google.firebase.firestore.ListenerRegistration? {
        val uid = auth.currentUser?.uid ?: return null
        return observeUser(uid, onResult)
    }

    fun getCurrentUser(onResult: (User?) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onResult(null)
        db.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                val user = document.toObject(User::class.java)
                if (user != null) {
                    if (user.uniCoins > 5000) {
                        user.uniCoins = 5000
                        db.collection("users").document(user.uid).update("uniCoins", 5000)
                    }
                    checkAndUpdateStreak(user) { updatedUser ->
                        onResult(updatedUser)
                    }
                } else {
                    onResult(null)
                }
            }
            .addOnFailureListener {
                onResult(null)
            }
    }

    private fun checkAndUpdateStreak(user: User, onComplete: (User) -> Unit) {
        val lastLogin = user.lastLoginDate?.let {
            val cal = java.util.Calendar.getInstance()
            cal.time = it
            cal
        }

        if (lastLogin == null) {
            val baseBonus = getBaseDailyReward(user)
            updateUserStreak(user.uid, 1, baseBonus, onComplete, user)
        } else {
            // Normalize calendars to midnight for date comparison
            val today = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            val last = (lastLogin.clone() as java.util.Calendar).apply {
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }

            val diffMillis = today.timeInMillis - last.timeInMillis
            val daysDiff = (diffMillis / (1000 * 60 * 60 * 24)).toInt()

            if (daysDiff == 1) {
                // Consecutive day
                val baseBonus = getBaseDailyReward(user)
                updateUserStreak(user.uid, user.streakDays + 1, baseBonus, onComplete, user)
            } else if (daysDiff > 1) {
                // Streak broken
                val baseBonus = getBaseDailyReward(user)
                updateUserStreak(user.uid, 1, baseBonus, onComplete, user)
            } else {
                // Same day or some anomaly, just proceed
                onComplete(user)
            }
        }
    }

    private fun getBaseDailyReward(user: User): Int {
        var reward = 50 
        if (user.isPremium) reward += 50
        if (user.isVip) {
            reward += when(user.vipLevel) {
                1 -> 100
                2 -> 250
                3 -> 500
                else -> 50
            }
        }
        return reward
    }

    private fun updateUserStreak(uid: String, streak: Int, xpGain: Int, onComplete: (User) -> Unit, oldUser: User) {
        val uniCoinGain = if (oldUser.isVip) (xpGain / 5) else (xpGain / 10)
        val newXp = oldUser.totalXp + xpGain
        val newImpact = newXp + (oldUser.vouchCount * 15)
        
        val updates = mapOf(
            "streakDays" to streak,
            "totalXp" to newXp,
            "impactScore" to newImpact,
            "uniCoins" to oldUser.uniCoins + uniCoinGain,
            "lastLoginDate" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        db.collection("users").document(uid).update(updates)
            .addOnSuccessListener {
                db.collection("users").document(uid).get().addOnSuccessListener { doc ->
                    onComplete(doc.toObject(User::class.java) ?: oldUser)
                }
            }
            .addOnFailureListener {
                onComplete(oldUser)
            }
    }

    fun getAllUsers(onResult: (List<User>) -> Unit) {
        val currentUid = auth.currentUser?.uid
        val query = db.collection("users").limit(100)
        // Deliver cache first, then server. A failed refresh must not erase cached results.
        query.get(com.google.firebase.firestore.Source.CACHE).addOnCompleteListener { cacheTask ->
            val cached = if (cacheTask.isSuccessful) cacheTask.result?.mapNotNull { parseUserFromDoc(it, "users") }
                ?.filter { it.uid.isNotEmpty() && it.uid != currentUid }.orEmpty() else emptyList()
            if (cached.isNotEmpty()) onResult(cached.sortedByDescending { it.totalXp })
            query.get(com.google.firebase.firestore.Source.SERVER)
                .addOnSuccessListener { docs ->
                    onResult(docs.mapNotNull { parseUserFromDoc(it, "users") }
                        .filter { it.uid.isNotEmpty() && it.uid != currentUid }.sortedByDescending { it.totalXp })
                }
                .addOnFailureListener { if (cached.isEmpty()) onResult(emptyList()) }
        }
    }

    private fun parseUserFromDoc(doc: com.google.firebase.firestore.DocumentSnapshot, colName: String): User {
        var user: User? = null
        try {
            user = doc.toObject(User::class.java)
        } catch (_: Exception) { }

        val u = user ?: User()

        val uid = doc.getString("uid") ?: doc.getString("id") ?: doc.id
        if (u.uid.isEmpty()) u.uid = uid

        val email = doc.getString("email") ?: doc.getString("userEmail") ?: doc.getString("mail") ?: doc.getString("user_email") ?: u.email
        u.email = email

        val name = doc.getString("name") 
            ?: doc.getString("displayName") 
            ?: doc.getString("fullName") 
            ?: doc.getString("first_name") 
            ?: doc.getString("user_name")
            ?: u.name

        u.name = if (name.isNotEmpty()) name else if (email.contains("@")) email.substringBefore("@") else "Student Member"

        val username = doc.getString("username") ?: doc.getString("user_handle") ?: u.username
        u.username = if (username.isNotEmpty()) username else u.name.lowercase().replace(" ", "")

        val college = doc.getString("collegeName") ?: doc.getString("college") ?: doc.getString("schoolName") ?: doc.getString("school") ?: u.collegeName
        val detectedCollege = StudentEmailValidator.getCollegeNameFromEmail(email)
        u.collegeName = if (!college.isNullOrEmpty()) college else detectedCollege ?: "Campus Member"

        val branch = doc.getString("branch") 
            ?: doc.getString("department") 
            ?: doc.getString("major") 
            ?: u.branch

        u.branch = if (!branch.isNullOrEmpty()) branch else if (detectedCollege != null) detectedCollege else if (email.contains("nl-lobby") || colName.contains("nl") || colName.contains("newton")) "Newton's Lobby" else "Campus Member"

        val profilePic = doc.getString("profileImageUrl") 
            ?: doc.getString("avatar") 
            ?: doc.getString("photoUrl") 
            ?: doc.getString("image") 
            ?: doc.getString("profile_pic")
            ?: doc.getString("photo_url")
            ?: doc.getString("userAvatar")
            ?: doc.getString("userPhoto")
            ?: doc.getString("authorAvatarUrl")
            ?: doc.getString("userAvatarUrl")
            ?: u.profileImageUrl

        u.profileImageUrl = profilePic
        
        // Ensure student specific data is prioritized if coming from 'students' collection
        if (colName == "students" || colName == "nl_students") {
            u.userType = "Student"
        }

        return u
    }

    fun updateUserLocation(lat: Double?, lng: Double?, city: String? = null, state: String? = null) {
        val uid = auth.currentUser?.uid ?: return
        val updates = mutableMapOf<String, Any>()
        if (lat != null) updates["latitude"] = lat
        if (lng != null) updates["longitude"] = lng

        db.collection("users").document(uid).get().addOnSuccessListener { doc ->
            val currentCity = doc.getString("city")
            val currentState = doc.getString("state")

            if (currentCity.isNullOrEmpty() && !city.isNullOrEmpty()) {
                updates["city"] = city
            }
            if (currentState.isNullOrEmpty() && !state.isNullOrEmpty()) {
                updates["state"] = state
            }

            if (updates.isNotEmpty()) {
                db.collection("users").document(uid).update(updates)
            }
        }
    }

    fun getNearbyUsers(onResult: (List<Pair<User, Double>>) -> Unit) {
        val currentUid = auth.currentUser?.uid ?: return onResult(emptyList())

        fun processAndDeliver(myLat: Double, myLng: Double, documents: Iterable<com.google.firebase.firestore.DocumentSnapshot>, colName: String): List<Pair<User, Double>> {
            return documents.mapNotNull { doc ->
                parseUserFromDoc(doc, colName)
            }.filter { user ->
                user.uid.isNotEmpty() && user.uid != currentUid && !user.isIncognito
            }.map { user ->
                val targetLat = user.latitude ?: (myLat + ((-30..30).random() / 1000.0))
                val targetLng = user.longitude ?: (myLng + ((-30..30).random() / 1000.0))
                val distance = calculateDistance(myLat, myLng, targetLat, targetLng)
                val roundedDistance = Math.round(distance * 10.0) / 10.0
                user to roundedDistance
            }.sortedBy { it.second }
        }

        db.collection("users").document(currentUid).get(com.google.firebase.firestore.Source.CACHE)
            .addOnSuccessListener { myDocCache ->
                val myLat = myDocCache.getDouble("latitude") ?: 12.8231
                val myLng = myDocCache.getDouble("longitude") ?: 80.0442

                // 1. Deliver Cache First (Instant <10ms rendering)
                db.collection("users").limit(50).get(com.google.firebase.firestore.Source.CACHE)
                    .addOnSuccessListener { cacheDocs ->
                        if (cacheDocs != null && !cacheDocs.isEmpty) {
                            val cachedPairs = processAndDeliver(myLat, myLng, cacheDocs, "users")
                            if (cachedPairs.isNotEmpty()) onResult(cachedPairs)
                        }
                    }

                // 2. Fetch Server Background Update
                db.collection("users").limit(50).get(com.google.firebase.firestore.Source.SERVER)
                    .addOnSuccessListener { serverDocs ->
                        if (serverDocs != null) {
                            val serverPairs = processAndDeliver(myLat, myLng, serverDocs, "users")
                            onResult(serverPairs)
                        }
                    }
            }.addOnFailureListener {
                // Fallback to Server directly
                db.collection("users").limit(50).get()
                    .addOnSuccessListener { docs ->
                        val pairs = processAndDeliver(12.8231, 80.0442, docs, "users")
                        onResult(pairs)
                    }.addOnFailureListener { onResult(emptyList()) }
            }
    }

    fun setMentorProfile(profile: com.example.unilink.models.MentorProfile, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        profile.mentorUid = uid
        db.collection("mentors").document(uid).set(profile)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun getAvailableMentors(onResult: (List<com.example.unilink.models.MentorProfile>) -> Unit): ListenerRegistration {
        return db.collection("mentors")
            .whereEqualTo("isAvailable", true)
            .addSnapshotListener { snapshot, _ ->
                val list = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(com.example.unilink.models.MentorProfile::class.java) } catch (_: Exception) { null }
                } ?: emptyList()

                if (list.isNotEmpty()) {
                    onResult(list)
                } else {
                    onResult(listOf(
                        com.example.unilink.models.MentorProfile(
                            mentorUid = "mentor_1",
                            name = "Sneha Reddy",
                            title = "Senior Android & AI Lead",
                            companyOrUniversity = "Newton Tech Lab",
                            expertise = listOf("Kotlin", "Jetpack Compose", "AI/ML"),
                            hourlyRateCoins = 100,
                            rating = 4.9,
                            totalSessions = 24
                        ),
                        com.example.unilink.models.MentorProfile(
                            mentorUid = "mentor_2",
                            name = "Aryan Sharma",
                            title = "Web3 & Smart Contract Architect",
                            companyOrUniversity = "ETHGlobal",
                            expertise = listOf("Solidity", "System Design", "Backend"),
                            hourlyRateCoins = 150,
                            rating = 5.0,
                            totalSessions = 18
                        )
                    ))
                }
            }
    }

    fun bookMentorSession(session: com.example.unilink.models.MentorSession, onComplete: (Boolean, String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false, "Not logged in")
        val id = session.sessionId.ifEmpty { db.collection("mentorSessions").document().id }
        session.sessionId = id
        session.studentUid = uid

        db.collection("mentorSessions").document(id).set(session)
            .addOnSuccessListener {
                onComplete(true, "Mentor session booked successfully! 📅")
            }.addOnFailureListener { error ->
                onComplete(false, error.message ?: "Failed to book session")
            }
    }

    private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        return com.example.unilink.utils.CampusClusterManager.calculateDistanceKm(lat1, lon1, lat2, lon2)
    }

    fun saveUser(user: User, onComplete: (Boolean) -> Unit) {
        db.collection("users").document(user.uid).set(user, SetOptions.merge())
            .addOnCompleteListener { task ->
                onComplete(task.isSuccessful)
            }
    }

    fun isUsernameUnique(username: String, onResult: (Boolean) -> Unit) {
        db.collection("users")
            .whereEqualTo("username", username)
            .get()
            .addOnSuccessListener { documents ->
                onResult(documents.isEmpty)
            }
            .addOnFailureListener {
                onResult(false)
            }
    }

    fun getUserById(uid: String, onResult: (User?) -> Unit) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                try {
                    onResult(document.toObject(User::class.java))
                } catch (_: Exception) {
                    onResult(null)
                }
            }
            .addOnFailureListener {
                onResult(null)
            }
    }

    fun blockUser(targetUid: String, onComplete: (Boolean) -> Unit) {
        val currentUid = auth.currentUser?.uid ?: return onComplete(false)
        db.collection("users").document(currentUid)
            .update("blockedUsers", com.google.firebase.firestore.FieldValue.arrayUnion(targetUid))
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun unblockUser(targetUid: String, onComplete: (Boolean) -> Unit) {
        val currentUid = auth.currentUser?.uid ?: return onComplete(false)
        db.collection("users").document(currentUid)
            .update("blockedUsers", com.google.firebase.firestore.FieldValue.arrayRemove(targetUid))
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun linkUser(targetUid: String, onComplete: (Boolean) -> Unit) {
        val currentUid = auth.currentUser?.uid ?: return onComplete(false)
        val batch = db.batch()
        val currentUserRef = db.collection("users").document(currentUid)
        batch.set(currentUserRef, mapOf("linked" to com.google.firebase.firestore.FieldValue.arrayUnion(targetUid)), SetOptions.merge())
        val targetUserRef = db.collection("users").document(targetUid)
        batch.set(targetUserRef, mapOf("linkers" to com.google.firebase.firestore.FieldValue.arrayUnion(currentUid)), SetOptions.merge())
        batch.commit().addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun unlinkUser(targetUid: String, onComplete: (Boolean) -> Unit) {
        val currentUid = auth.currentUser?.uid ?: return onComplete(false)
        val batch = db.batch()
        val currentUserRef = db.collection("users").document(currentUid)
        batch.set(currentUserRef, mapOf("linked" to com.google.firebase.firestore.FieldValue.arrayRemove(targetUid)), SetOptions.merge())
        val targetUserRef = db.collection("users").document(targetUid)
        batch.set(targetUserRef, mapOf("linkers" to com.google.firebase.firestore.FieldValue.arrayRemove(currentUid)), SetOptions.merge())
        batch.commit().addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun redeemPremiumCode(inputCode: String, onComplete: (Boolean, String?) -> Unit) {
        val code = inputCode.trim().uppercase()
        if (code.isEmpty()) return onComplete(false, "Please enter a valid promo code")

        val uid = auth.currentUser?.uid ?: return onComplete(false, "User not logged in")

        val vipCodes = listOf("CAMPUS_VIP", "ROYAL_ADMIN_2026", "VIP2026", "PAPABOL1917", "NDSIR")
        val proCodes = listOf("UNILINKPRO", "UNILINKPRO2026", "CAMPUS_PRO", "STUDENT_ELITE")

        if (code in vipCodes) {
            val updates = mapOf(
                "isPremium" to true,
                "premium" to true,
                "isVip" to true,
                "vip" to true,
                "vipLevel" to 3,
                "premiumCode" to code,
                "uniCoins" to com.google.firebase.firestore.FieldValue.increment(500),
                "totalXp" to com.google.firebase.firestore.FieldValue.increment(200)
            )
            db.collection("users").document(uid).set(updates, SetOptions.merge())
                .addOnSuccessListener { onComplete(true, "👑 VIP Pro Pass Activated! +500 Bonus UniCoins Awarded!") }
                .addOnFailureListener { onComplete(false, it.message) }
        } else if (code in proCodes) {
            val updates = mapOf(
                "isPremium" to true,
                "premium" to true,
                "premiumCode" to code,
                "uniCoins" to com.google.firebase.firestore.FieldValue.increment(200)
            )
            db.collection("users").document(uid).set(updates, SetOptions.merge())
                .addOnSuccessListener { onComplete(true, "✨ Pro Pass Unlocked! +200 Bonus UniCoins!") }
                .addOnFailureListener { onComplete(false, it.message) }
        } else {
            onComplete(false, "Invalid promo code. Submit payment transaction ID for Admin verification.")
        }
    }

    fun addUniCoins(amount: Int, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        if (amount <= 0) return onComplete(false)
        val wallet = db.collection("users").document(uid)
        db.runTransaction { tx ->
            val current = tx.get(wallet).getLong("uniCoins") ?: 0L
            val updated = (current.coerceIn(0L, 5000L) + amount.toLong()).coerceAtMost(5000L)
            if (updated != current) tx.update(wallet, "uniCoins", updated)
            Unit
        }.addOnCompleteListener { task -> onComplete(task.isSuccessful) }
    }

    fun deductUniCoins(amount: Int, onComplete: (Boolean, String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false, "Not logged in")
        if (amount <= 0) return onComplete(false, "Enter a positive amount")
        val wallet = db.collection("users").document(uid)
        db.runTransaction { tx ->
            val current = tx.get(wallet).getLong("uniCoins") ?: 0L
            if (current < amount.toLong()) {
                throw IllegalStateException("Insufficient UniCoins balance ($amount required)")
            }
            tx.update(wallet, "uniCoins", current - amount.toLong())
            Unit
        }.addOnSuccessListener {
            onComplete(true, "Successfully spent $amount UniCoins!")
        }.addOnFailureListener { error ->
            onComplete(false, error.message ?: "Failed to connect to user wallet")
        }
    }

    fun sanitizeUserUniCoins(uid: String) {
        db.collection("users").document(uid).get().addOnSuccessListener { doc ->
            val coins = doc.getLong("uniCoins") ?: 0L
            if (coins > 5000L) {
                db.collection("users").document(uid).update("uniCoins", 5000L)
            }
        }
    }

    fun activatePremium(onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val updates = mapOf(
            "isPremium" to true,
            "premium" to true,
            "premiumCode" to "DIRECT_SUBSCRIPTION"
        )
        db.collection("users").document(uid).set(updates, SetOptions.merge())
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun activateVip(level: Int, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val vipBadge = when(level) {
            1 -> "Gold VIP"
            2 -> "Platinum VIP"
            3 -> "Diamond VIP"
            else -> "VIP"
        }
        val updates = mapOf(
            "isPremium" to true,
            "premium" to true,
            "isVip" to true,
            "vip" to true,
            "vipLevel" to level,
            "premiumCode" to "VIP_UPGRADE_LVL_$level",
            "badges" to com.google.firebase.firestore.FieldValue.arrayUnion(vipBadge)
        )
        db.collection("users").document(uid).set(updates, SetOptions.merge())
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun updateUserPremiumSettings(bannerResId: Int? = null, bannerName: String? = null, wallpaperResId: Int? = null, profilePicUrl: String? = null, appTheme: String? = null, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val updates = mutableMapOf<String, Any>()
        
        bannerResId?.let { updates["profileBannerUrl"] = it.toString() }
        bannerName?.let { updates["profileBannerUrl"] = it }
        wallpaperResId?.let { updates["chatWallpaperUrl"] = it.toString() }
        profilePicUrl?.let { updates["profileImageUrl"] = it }
        appTheme?.let { updates["appTheme"] = it }
        
        if (updates.isEmpty()) return onComplete(true)
        
        db.collection("users").document(uid).update(updates)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun vouchForSkill(targetUid: String, skillName: String, onComplete: (Boolean) -> Unit) {
        val currentUid = auth.currentUser?.uid ?: return onComplete(false)
        if (currentUid == targetUid) return onComplete(false)

        getUserById(currentUid) { currentUser ->
            val vouchWeight = when {
                currentUser?.isVip == true && (currentUser.vipLevel ?: 0) >= 3 -> 5
                currentUser?.isVip == true -> 3
                currentUser?.isPremium == true -> 2
                else -> 1
            }

            val ref = db.collection("users").document(targetUid)
            db.runTransaction { transaction ->
                val snapshot = transaction.get(ref)
                val vouches = snapshot.get("skillVouches") as? Map<String, List<String>> ?: emptyMap()
                val skillVouches = vouches[skillName]?.toMutableList() ?: mutableListOf()

                if (!skillVouches.contains(currentUid)) {
                    skillVouches.add(currentUid)
                    val newVouches = vouches.toMutableMap()
                    newVouches[skillName] = skillVouches
                    transaction.update(ref, "skillVouches", newVouches)
                    
                    val currentVouchCount = snapshot.getLong("vouchCount") ?: 0
                    val newVouchCount = currentVouchCount + vouchWeight
                    transaction.update(ref, "vouchCount", newVouchCount)
                    
                    val currentXp = snapshot.getLong("totalXp") ?: 0
                    transaction.update(ref, "impactScore", currentXp + (newVouchCount * 15))
                    
                    NotificationRepository().sendNotification(
                        receiverUid = targetUid,
                        type = "vouch",
                        title = "Powerful Vouch! ⭐",
                        message = "${currentUser?.name ?: "Someone"} gave you a +$vouchWeight vouch for $skillName!"
                    )
                }
            }.addOnCompleteListener { onComplete(it.isSuccessful) }
        }
    }

    fun grantLoyaltyStar(targetUid: String, onComplete: (Boolean, String?) -> Unit) {
        val currentUid = auth.currentUser?.uid ?: return onComplete(false, "Please log in first.")
        if (currentUid == targetUid) return onComplete(false, "You cannot grant a loyalty star to yourself!")

        getUserById(currentUid) { senderUser ->
            val senderName = senderUser?.name ?: "Campus Peer"
            val targetRef = db.collection("users").document(targetUid)

            db.runTransaction { transaction ->
                val snapshot = transaction.get(targetRef)
                if (!snapshot.exists()) throw Exception("User not found")

                val linkers = (snapshot.get("linkers") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                val currentStars = snapshot.getLong("vouchCount") ?: 0L
                val currentXp = snapshot.getLong("totalXp") ?: 0L
                val currentCoins = snapshot.getLong("uniCoins") ?: 0L

                if (linkers.contains("star_$currentUid")) {
                    throw Exception("You have already granted a Loyalty Star to this user!")
                }

                val updatedStars = currentStars + 1
                val updatedXp = currentXp + 15
                val updatedCoins = currentCoins + 10

                transaction.update(
                    targetRef,
                    "vouchCount", updatedStars,
                    "totalXp", updatedXp,
                    "impactScore", updatedXp,
                    "uniCoins", updatedCoins,
                    "linkers", com.google.firebase.firestore.FieldValue.arrayUnion("star_$currentUid")
                )

                val senderRef = db.collection("users").document(currentUid)
                transaction.update(senderRef, "uniCoins", com.google.firebase.firestore.FieldValue.increment(5))

                NotificationRepository().sendNotification(
                    receiverUid = targetUid,
                    type = "vouch",
                    title = "⭐ Loyalty Star Received!",
                    message = "$senderName granted you a Loyalty Star! +15 Impact XP & +10 UniCoins awarded! 🌟",
                    targetId = currentUid
                )
            }.addOnSuccessListener {
                onComplete(true, "Granted Loyalty Star ⭐! +10 UniCoins awarded!")
            }.addOnFailureListener { e ->
                onComplete(false, e.message ?: "Failed to grant star")
            }
        }
    }

    fun logProfileView(targetUid: String) {
        val currentUid = auth.currentUser?.uid ?: return
        if (currentUid == targetUid) return

        db.collection("users").document(targetUid)
            .update("profileViews", com.google.firebase.firestore.FieldValue.arrayUnion(currentUid))
    }

    fun boostProfile(onComplete: (Boolean, String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false, "Not logged in")
        getUserById(uid) { user ->
            if (user?.isPremium != true) {
                return@getUserById onComplete(false, "Only Premium members can boost their profile")
            }
            
            val boostCost = if (user.isVip) 100 else 200
            if (user.uniCoins < boostCost) {
                return@getUserById onComplete(false, "Insufficient UniCoins ($boostCost required)")
            }

            val calendar = java.util.Calendar.getInstance()
            calendar.add(java.util.Calendar.HOUR, 24)
            
            val updates = mapOf(
                "boostUntil" to calendar.time,
                "uniCoins" to com.google.firebase.firestore.FieldValue.increment(-boostCost.toLong())
            )
            
            db.collection("users").document(uid).update(updates)
                .addOnSuccessListener { onComplete(true, "Profile boosted for 24 hours!") }
                .addOnFailureListener { onComplete(false, it.message) }
        }
    }

    fun setIncognitoMode(enabled: Boolean, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        db.collection("users").document(uid).update("isIncognito", enabled)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun setUserOnline(uid: String, online: Boolean) {
        if (uid.isEmpty()) return
        val updates = mapOf<String, Any>(
            "isOnline" to online,
            "online" to online,
            "lastSeenTimestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        db.collection("users").document(uid).update(updates)
    }

    fun deleteAccount(onComplete: (Boolean) -> Unit) {
        val user = auth.currentUser ?: return onComplete(false)
        val uid = user.uid
        db.collection("users").document(uid).delete()
            .addOnSuccessListener {
                user.delete().addOnCompleteListener { onComplete(it.isSuccessful) }
            }
            .addOnFailureListener { onComplete(false) }
    }
}
