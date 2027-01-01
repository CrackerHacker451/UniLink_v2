package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class ProjectUniverseItem(
    var universeId: String = "",
    var projectId: String = "",
    var title: String = "",
    var description: String = "",
    var ownerName: String = "",
    var collegeName: String = "Newton Campus",
    var upvotesCount: Int = 0,
    var starRating: Double = 4.8,
    var tags: List<String> = emptyList(),
    var githubUrl: String? = null,
    var demoUrl: String? = null,
    @ServerTimestamp var featuredAt: Date? = null
)
