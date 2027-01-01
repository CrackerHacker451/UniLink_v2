package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class MentorProfile(
    var mentorUid: String = "",
    var name: String = "",
    var avatarUrl: String? = null,
    var title: String = "Campus Mentor & Tech Lead",
    var companyOrUniversity: String = "Newton's Lobby",
    var expertise: List<String> = listOf("Android", "System Design", "AI/ML"),
    var hourlyRateCoins: Int = 100,
    var rating: Double = 4.9,
    var totalSessions: Int = 12,
    var isAvailable: Boolean = true
)

data class MentorSession(
    var sessionId: String = "",
    var mentorUid: String = "",
    var mentorName: String = "",
    var studentUid: String = "",
    var studentName: String = "",
    var topic: String = "",
    var scheduledTime: String = "Today, 5:00 PM",
    var status: String = "requested", // requested, confirmed, completed, cancelled
    var coinsWagered: Int = 100,
    @ServerTimestamp var createdAt: Date? = null
)
