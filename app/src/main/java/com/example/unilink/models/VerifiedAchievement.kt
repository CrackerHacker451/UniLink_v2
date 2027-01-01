package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class VerifiedAchievement(
    var achievementId: String = "",
    var studentUid: String = "",
    var studentName: String = "",
    var title: String = "Hackathon Champion 🥇",
    var description: String = "1st Place Winner at HackNIT 2026",
    var issuer: String = "Newton's Lobby ZK Engine",
    var proofHash: String = "",
    var badgeIcon: String = "🏆",
    @ServerTimestamp var verifiedAt: Date? = null
)
