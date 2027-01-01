package com.example.unilink.models

data class SmartMatchResult(
    var candidateUid: String = "",
    var candidateName: String = "",
    var matchPercentage: Int = 85,
    var complementarySkills: List<String> = emptyList(),
    var matchReason: String = ""
)
