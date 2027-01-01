package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class ProjectIntegrityReview(
    var projectId: String = "",
    var projectTitle: String = "",
    var codeQualityScore: Int = 90,    // 0-100
    var originalityScore: Int = 92,    // 0-100
    var overallIntegrityScore: Int = 91, // 0-100
    var auditSummary: String = "Automated AI Code Quality & Originality Audit Passed",
    var zeroGProofHash: String = "",
    @ServerTimestamp var evaluatedAt: Date? = null
)
