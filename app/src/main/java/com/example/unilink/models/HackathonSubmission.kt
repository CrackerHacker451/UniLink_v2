package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class HackathonSubmission(
    var submissionId: String = "",
    var projectId: String = "",
    var hackathonId: String = "",
    var teamId: String = "",
    var projectTitle: String = "",
    var tagline: String = "",
    var demoUrl: String = "",
    var githubUrl: String = "",
    var videoUrl: String? = null,
    var pitchDeckUrl: String? = null,
    var submittedByUid: String = "",
    var submittedByName: String = "",
    @ServerTimestamp var submittedAt: Date? = null,
    var status: String = "submitted" // submitted, under_review, evaluated, winner
)
