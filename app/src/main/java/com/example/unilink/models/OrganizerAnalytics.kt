package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class OrganizerAnalytics(
    var eventId: String = "",
    var eventName: String = "",
    var totalRegistrations: Int = 0,
    var totalSubmissions: Int = 0,
    var teamsFormed: Int = 0,
    var activeJudges: Int = 0,
    var engagementRate: Double = 0.0,
    var conversionRate: Double = 0.0,
    @ServerTimestamp var updatedAt: Date? = null
)
