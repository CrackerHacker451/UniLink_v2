package com.example.unilink.utils

import com.example.unilink.models.Project
import com.example.unilink.models.SmartMatchResult
import com.example.unilink.models.User

object SmartTeamMatcher {

    fun matchTeammatesForProject(project: Project, candidates: List<User>): List<SmartMatchResult> {
        val requiredSkills = project.effectiveSkills.map { it.lowercase().trim() }.filter { it.isNotEmpty() }
        if (requiredSkills.isEmpty()) {
            return candidates.take(3).map { user ->
                SmartMatchResult(
                    candidateUid = user.uid,
                    candidateName = user.name.ifEmpty { "@${user.username}" },
                    matchPercentage = 80,
                    complementarySkills = user.skills.take(2),
                    matchReason = "Active campus innovator available for team formation."
                )
            }
        }

        return candidates.mapNotNull { user ->
            val userSkills = user.skills.map { it.lowercase().trim() }
            val matching = userSkills.filter { s -> requiredSkills.any { req -> s.contains(req) || req.contains(s) } }

            if (userSkills.isEmpty() && matching.isEmpty()) return@mapNotNull null

            val matchRatio = if (requiredSkills.isNotEmpty()) (matching.size.toFloat() / requiredSkills.size.toFloat()) else 0.5f
            val basePercentage = (matchRatio * 60 + 35).toInt().coerceIn(40, 99)

            val reason = if (matching.isNotEmpty()) {
                "Matches ${matching.size} required skill(s): ${matching.joinToString(", ").uppercase()}"
            } else {
                "Complementary campus builder with background in ${user.branch ?: "Engineering"}"
            }

            SmartMatchResult(
                candidateUid = user.uid,
                candidateName = user.name.ifEmpty { "@${user.username}" },
                matchPercentage = basePercentage,
                complementarySkills = matching.ifEmpty { user.skills.take(2) },
                matchReason = reason
            )
        }.sortedByDescending { it.matchPercentage }
    }
}
