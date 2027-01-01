package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class HackathonCertificate(
    var certificateId: String = "",
    var recipientUid: String = "",
    var recipientName: String = "",
    var hackathonId: String = "",
    var hackathonName: String = "",
    var projectTitle: String = "",
    var awardCategory: String = "Participant 📜", // 1st Place Winner 🥇, 2nd Place 🥈, 3rd Place 🥉, Participant 📜
    @ServerTimestamp var issuedDate: Date? = null,
    var verificationHash: String = ""
)
