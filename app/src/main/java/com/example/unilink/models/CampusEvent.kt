package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class CampusEvent(
    var eventId: String = "",
    var title: String = "",
    var description: String = "",
    var organizerUid: String = "",
    var organizerName: String = "",
    var category: String = "Hackathon",
    var location: String = "Campus Main Auditorium",
    var campusId: String = "newton_campus",
    var startsAt: Date? = null,
    var endsAt: Date? = null,
    var prizePool: String? = null,
    var rsvps: List<String> = emptyList(),
    var capacity: Int = 100,
    var status: String = "upcoming", // upcoming, live, completed, cancelled
    @ServerTimestamp var createdAt: Date? = null
)
