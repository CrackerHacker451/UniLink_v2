package com.example.unilink.models

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class HackathonJudgeScore(
    var scoreId: String = "",
    var submissionId: String = "",
    var hackathonId: String = "",
    var judgeUid: String = "",
    var judgeName: String = "",
    var innovationScore: Int = 0, // 0-25
    var technicalScore: Int = 0, // 0-25
    var designScore: Int = 0,     // 0-25
    var impactScore: Int = 0,     // 0-25
    var feedback: String? = null,
    @ServerTimestamp var submittedAt: Date? = null
) {
    @get:Exclude
    val totalScore: Int
        get() = (innovationScore + technicalScore + designScore + impactScore).coerceIn(0, 100)
}
