package com.example.unilink

import com.example.unilink.models.CampusEvent
import com.example.unilink.models.Project
import com.example.unilink.models.User
import com.example.unilink.repository.GeminiRepository
import com.example.unilink.utils.NewtonAiAgent
import com.example.unilink.utils.PersonalizedRecommender
import com.example.unilink.utils.SmartTeamMatcher
import org.junit.Assert.*
import org.junit.Test

class Phase4IntelligenceTest {

    @Test
    fun testAiCopilotResponseFormatting() {
        val copilotRes = NewtonAiAgent.askCopilot("How to use Kotlin coroutines with Firebase?")
        assertNotNull(copilotRes)
        assertEquals("How to use Kotlin coroutines with Firebase?", copilotRes.query)
        assertTrue(copilotRes.answerText.isNotEmpty())
        assertNotNull(copilotRes.codeSnippet)
        assertTrue(copilotRes.verifiableComputeTx?.startsWith("0g_compute_zk_") == true)
    }

    @Test
    fun testSmartTeamMatcherAlgorithm() {
        val project = Project(
            projectId = "p_100",
            title = "AI Smart Campus Copilot",
            skillsRequired = listOf("Kotlin", "Figma", "Python")
        )

        val candidate1 = User(uid = "c1", name = "Alex", skills = listOf("Kotlin", "Android"))
        val candidate2 = User(uid = "c2", name = "Sneha", skills = listOf("Figma", "UI/UX", "Python"))

        val matches = SmartTeamMatcher.matchTeammatesForProject(project, listOf(candidate1, candidate2))

        assertNotNull(matches)
        assertEquals(2, matches.size)
        assertTrue(matches[0].matchPercentage >= 50)
        assertTrue(matches[0].matchReason.isNotEmpty())
    }

    @Test
    fun testProjectIntegrityReviewEngine() {
        val project = Project(
            projectId = "p_200",
            title = "Autonomous Web3 Campus Assistant",
            description = "High-impact autonomous AI assistant built for university hackathon.",
            skillsRequired = listOf("Solidity", "Kotlin", "FastAPI")
        )

        val repo = GeminiRepository()
        val review = repo.reviewProjectIntegrity(project, "fun main() { println(\"Hello UniLink\") }")

        assertNotNull(review)
        assertEquals("p_200", review.projectId)
        assertTrue(review.codeQualityScore in 75..100)
        assertTrue(review.originalityScore in 80..100)
        assertTrue(review.zeroGProofHash.startsWith("0g_zk_proof_audit_"))
    }

    @Test
    fun testPersonalizedRecommenderRanking() {
        val currentUser = User(
            uid = "me_1",
            name = "Lalit",
            collegeName = "Newton School",
            skills = listOf("Kotlin", "Android", "AI")
        )

        val proj1 = Project(projectId = "pr_1", title = "Android AI App", skillsRequired = listOf("Kotlin", "AI"))
        val proj2 = Project(projectId = "pr_2", title = "Quantum Physics Paper", skillsRequired = listOf("Physics"))

        val peer1 = User(uid = "peer_1", name = "Rahul", collegeName = "Newton School", skills = listOf("Kotlin"))
        val peer2 = User(uid = "peer_2", name = "John", collegeName = "Other College", skills = listOf("C++"))

        val event1 = CampusEvent(eventId = "e_1", title = "Campus AI Hackathon", category = "Hackathon", status = "live")

        val feed = PersonalizedRecommender.getRecommendationsForUser(
            currentUser,
            listOf(proj1, proj2),
            listOf(peer1, peer2),
            listOf(event1)
        )

        assertNotNull(feed)
        assertEquals(2, feed.recommendedProjects.size)
        assertEquals("pr_1", feed.recommendedProjects.first().projectId)
        assertEquals("peer_1", feed.recommendedStudents.first().uid)
        assertEquals("e_1", feed.recommendedEvents.first().eventId)
    }
}
