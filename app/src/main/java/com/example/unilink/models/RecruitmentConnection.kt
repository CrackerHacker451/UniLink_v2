package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class RecruitmentConnection(
    var connectionId: String = "",
    var recruiterUid: String = "",
    var recruiterCompany: String = "",
    var studentUid: String = "",
    var roleTitle: String = "Software Engineering Intern",
    var salaryRangeOrStipend: String? = "Competitive Stipend + Equity",
    var status: String = "pending", // pending, interviewing, offered, declined
    var message: String = "",
    @ServerTimestamp var createdAt: Date? = null
)
