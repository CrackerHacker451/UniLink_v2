package com.example.unilink

import com.example.unilink.models.CollegeScoreRank
import com.example.unilink.models.CrossCollegeLeague
import com.example.unilink.models.OrganizerAnalytics
import com.example.unilink.models.ProjectUniverseItem
import com.example.unilink.models.RecruitmentConnection
import com.example.unilink.models.VerifiedAchievement
import com.example.unilink.utils.CampusClusterManager
import org.junit.Assert.*
import org.junit.Test

class Phase5GrowthTest {

    @Test
    fun testProjectUniverseShowcaseItem() {
        val item = ProjectUniverseItem(
            universeId = "uni_001",
            projectId = "p_100",
            title = "AI Smart Campus Assistant",
            description = "Global campus AI showcase",
            ownerName = "Sarah Coder",
            collegeName = "Newton School",
            upvotesCount = 142,
            starRating = 4.9,
            tags = listOf("AI", "Kotlin", "Android")
        )

        assertEquals("uni_001", item.universeId)
        assertEquals(142, item.upvotesCount)
        assertEquals(4.9, item.starRating, 0.01)
        assertTrue(item.tags.contains("AI"))
    }

    @Test
    fun testRecruitmentConnectionStatusFlow() {
        val conn = RecruitmentConnection(
            connectionId = "rec_55",
            recruiterUid = "recruiter_google",
            recruiterCompany = "Google",
            studentUid = "student_777",
            roleTitle = "Android Engineering Intern",
            salaryRangeOrStipend = "$5,000/month",
            status = "interviewing"
        )

        assertEquals("rec_55", conn.connectionId)
        assertEquals("Google", conn.recruiterCompany)
        assertEquals("interviewing", conn.status)

        conn.status = "offered"
        assertEquals("offered", conn.status)
    }

    @Test
    fun testCrossCollegeLeagueLeaderboard() {
        val leagues = CampusClusterManager.getCrossCollegeLeagues()
        assertNotNull(leagues)
        assertTrue(leagues.isNotEmpty())

        val mainLeague = leagues.first()
        assertEquals("2026 Inter-Campus Hackathon League", mainLeague.leagueName)

        val leaderboard = mainLeague.leaderboard
        assertTrue(leaderboard.isNotEmpty())
        assertEquals("Newton School", leaderboard.first().collegeName)
        assertEquals(1, leaderboard.first().rank)
    }

    @Test
    fun testVerifiedAchievementCredential() {
        val ach = VerifiedAchievement(
            achievementId = "ach_99",
            studentUid = "student_777",
            studentName = "Sarah Coder",
            title = "HackNIT 2026 1st Place Winner 🥇",
            description = "Top 1% Campus Innovator Award",
            issuer = "Newton's Lobby ZK Engine",
            proofHash = "0x9a8f7c6e"
        )

        assertEquals("ach_99", ach.achievementId)
        assertTrue(ach.proofHash.startsWith("0x"))
        assertEquals("Newton's Lobby ZK Engine", ach.issuer)
    }

    @Test
    fun testOrganizerAnalyticsMetrics() {
        val analytics = OrganizerAnalytics(
            eventId = "evt_hacknit_2026",
            eventName = "HackNIT 2026",
            totalRegistrations = 250,
            totalSubmissions = 52,
            teamsFormed = 55,
            activeJudges = 8,
            engagementRate = 96.0,
            conversionRate = 89.5
        )

        assertEquals("evt_hacknit_2026", analytics.eventId)
        assertEquals(250, analytics.totalRegistrations)
        assertEquals(52, analytics.totalSubmissions)
        assertEquals(89.5, analytics.conversionRate, 0.01)
    }
}
