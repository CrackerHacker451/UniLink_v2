package com.example.unilink.hackathons.domain

import java.security.MessageDigest

object HackathonValidators {

    fun validateTeamSize(size: Int, min: Int, max: Int): Boolean {
        return size in min..max && size in 1..20
    }

    fun calculateTotalScore(scores: Map<String, Int>, criteria: List<RubricCriterion>): Double {
        var total = 0.0
        criteria.forEach { criterion ->
            val score = scores[criterion.key] ?: 0
            val clamped = score.coerceIn(0, criterion.maxScore)
            total += clamped * criterion.weight
        }
        return total
    }

    fun generateSubmissionHash(eventId: String, teamId: String, title: String, solution: String): String {
        val payload = "$eventId:$teamId:$title:$solution"
        val bytes = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
