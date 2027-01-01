package com.example.unilink.utils

import com.example.unilink.models.CampusEvent
import com.example.unilink.models.PersonalizedFeed
import com.example.unilink.models.Project
import com.example.unilink.models.User

object PersonalizedRecommender {

    fun getRecommendationsForUser(
        user: User,
        allProjects: List<Project>,
        allUsers: List<User>,
        allEvents: List<CampusEvent>
    ): PersonalizedFeed {
        val userSkills = user.skills.map { it.lowercase().trim() }
        val userCollege = user.collegeName?.lowercase()?.trim().orEmpty()

        // Rank Projects
        val rankedProjects = allProjects.sortedByDescending { project ->
            var score = 0
            val projSkills = project.effectiveSkills.map { it.lowercase().trim() }
            val matching = projSkills.count { s -> userSkills.any { u -> s.contains(u) || u.contains(s) } }
            score += matching * 20
            if (project.source == "unilink_app") score += 10
            if (project.status.equals("Open", ignoreCase = true)) score += 15
            score
        }.take(5)

        // Rank Students
        val rankedStudents = allUsers.filter { it.uid != user.uid }.sortedByDescending { target ->
            var score = 0
            val targetSkills = target.skills.map { it.lowercase().trim() }
            val matching = targetSkills.count { s -> userSkills.any { u -> s.contains(u) || u.contains(s) } }
            score += matching * 15
            if (!target.collegeName.isNullOrEmpty() && target.collegeName?.lowercase()?.trim() == userCollege) score += 25
            if (target.hireMe) score += 10
            score += target.totalXp / 100
            score
        }.take(5)

        // Rank Events
        val rankedEvents = allEvents.sortedByDescending { event ->
            var score = 0
            val category = event.category.lowercase()
            if (category.contains("hackathon") || category.contains("tech")) score += 30
            if (event.status.equals("live", ignoreCase = true)) score += 20
            score
        }.take(5)

        return PersonalizedFeed(
            recommendedProjects = rankedProjects,
            recommendedStudents = rankedStudents,
            recommendedEvents = rankedEvents
        )
    }
}
