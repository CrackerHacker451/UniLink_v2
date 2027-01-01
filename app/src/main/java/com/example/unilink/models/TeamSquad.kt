package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class TeamSquad(
    var teamId: String = "",
    var name: String = "",
    var description: String = "",
    var leaderUid: String = "",
    var leaderName: String = "",
    var eventId: String? = null,
    var eventName: String? = null,
    var members: List<String> = emptyList(),
    var requiredRoles: List<String> = emptyList(),
    var tags: List<String> = emptyList(),
    var maxMembers: Int = 4,
    var status: String = "open", // open, building, full, submitted
    @ServerTimestamp var createdAt: Date? = null
)
