package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class CampusAnnouncement(
    var announcementId: String = "",
    var title: String = "",
    var content: String = "",
    var authorName: String = "Campus Admin",
    var category: String = "general", // hackathon, general, urgent, workshop
    var isUrgent: Boolean = false,
    @ServerTimestamp var createdAt: Date? = null
)
