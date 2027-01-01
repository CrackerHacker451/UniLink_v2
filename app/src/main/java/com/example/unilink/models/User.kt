package com.example.unilink.models

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.PropertyName
import java.util.Date

data class User(
    var uid: String = "",
    var name: String = "",
    var username: String = "",
    var email: String = "",
    var userType: String = "Student",
    var collegeName: String? = null,
    var schoolName: String? = null,
    var branch: String? = null,
    var yearOrSemester: String? = null,
    var city: String = "",
    var state: String = "",
    var bio: String = "",
    var profileImageUrl: String? = null,
    
    @get:PropertyName("avatar") @set:PropertyName("avatar")
    var rawAvatar: String? = null,
    @get:PropertyName("photoUrl") @set:PropertyName("photoUrl")
    var rawPhotoUrl: String? = null,
    @get:PropertyName("image") @set:PropertyName("image")
    var rawImage: String? = null,

    var profileBannerUrl: String? = null,
    var chatWallpaperUrl: String? = null,
    var defaultWallpaperUrl: String? = null,
    var defaultThemeColor: String? = null,
    var appTheme: String? = null,
    var phoneNumber: String? = null,
    var goals: String = "",
    var fcmToken: String? = null,
    var latitude: Double? = null,
    var longitude: Double? = null,

    // Social
    var linked: List<String> = emptyList(), // Following
    var linkers: List<String> = emptyList(), // Followers
    var blockedUsers: List<String> = emptyList(),
    var profileViews: List<String> = emptyList(),

    // Gamification
    var skills: List<String> = emptyList(),
    var skillVouches: Map<String, List<String>> = emptyMap(),
    var vouchCount: Int = 0,
    var uniCoins: Int = 100,
    var totalXp: Int = 0,
    var impactScore: Int = 0,
    var streakDays: Int = 0,
    var badges: List<String> = emptyList(),
    var lastLoginDate: Date? = null,
    var vipLevel: Int = 0,
    var isIncognito: Boolean = false,

    var status: String = "Open to Pair",

    // Status & Matching with 3-Minute Heartbeat Expiry Check
    var isOnline: Boolean = false,
    var isPremium: Boolean = false,
    var isVip: Boolean = false,
    @get:PropertyName("isAdmin") @set:PropertyName("isAdmin")
    var isAdminField: Boolean = false,
    var createdAt: Date? = null,
    var distanceKm: Double? = null,
    var lastActiveTime: Long = 0L,

    // World ID Verification & Proof Audit Fields
    var worldIdNullifierHash: String? = null,
    var worldIdVerificationLevel: String? = null,
    var worldIdProof: String? = null,
    var isHumanVerified: Boolean = false,
    var lastVerifiedTimestamp: Long = 0L,

    // Campus Verification & Geofencing
    var verified: Boolean = false,
    var campusId: String? = null,

    // Hire Me & Campus Hiring Board
    var hireMe: Boolean = false,
    var hireSkills: List<String> = emptyList(),
    var hirePitch: String? = null,
    var hireRateCoins: Int = 0,

    // Barter & Duels Stats
    var completedSwaps: Int = 0,
    var duelsWon: Int = 0,
    var totalDuels: Int = 0
) {
    @get:Exclude
    val avatarUrl: String?
        get() = profileImageUrl?.takeIf { it.isNotBlank() }
            ?: rawAvatar?.takeIf { it.isNotBlank() }
            ?: rawPhotoUrl?.takeIf { it.isNotBlank() }
            ?: rawImage?.takeIf { it.isNotBlank() }

    @get:Exclude
    val worldIdVerified: Boolean
        get() = isHumanVerified || !worldIdNullifierHash.isNullOrBlank()

    @get:Exclude
    val isAdmin: Boolean
        get() = isAdminField || userType.equals("Admin", ignoreCase = true) || email.contains("admin", ignoreCase = true)
}
