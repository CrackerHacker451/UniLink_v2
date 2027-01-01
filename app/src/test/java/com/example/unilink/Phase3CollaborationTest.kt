package com.example.unilink

import com.example.unilink.models.CampusAnnouncement
import com.example.unilink.models.GitHubRepoInfo
import com.example.unilink.models.MentorProfile
import com.example.unilink.models.MentorSession
import com.example.unilink.models.TeamTask
import com.example.unilink.models.TeamWorkspace
import org.junit.Assert.*
import org.junit.Test

class Phase3CollaborationTest {

    @Test
    fun testTeamWorkspaceAndTaskKanban() {
        val task1 = TeamTask(
            taskId = "task_01",
            title = "Implement Firebase Auth Login",
            assigneeUid = "u_sarah",
            assigneeName = "Sarah",
            status = "in_progress"
        )
        val task2 = TeamTask(
            taskId = "task_02",
            title = "Design Figma UI Mockups",
            assigneeUid = "u_alex",
            assigneeName = "Alex",
            status = "done"
        )

        val workspace = TeamWorkspace(
            workspaceId = "ws_100",
            teamId = "squad_alpha",
            title = "AI Smart Campus Assistant Workspace",
            tasks = listOf(task1, task2),
            sharedNotes = "Weekly sync on Tuesdays at 5 PM."
        )

        assertEquals("ws_100", workspace.workspaceId)
        assertEquals(2, workspace.tasks.size)
        assertEquals("in_progress", workspace.tasks[0].status)
        assertEquals("done", workspace.tasks[1].status)
    }

    @Test
    fun testGitHubRepoUrlParser() {
        val validUrl = "https://github.com/CrackerHacker451/UniLink_v2.git"
        val repoInfo = GitHubRepoInfo.parseUrl(validUrl)

        assertNotNull(repoInfo)
        assertEquals("CrackerHacker451", repoInfo?.owner)
        assertEquals("UniLink_v2", repoInfo?.repoName)
        assertEquals("https://github.com/CrackerHacker451/UniLink_v2", repoInfo?.repoUrl)

        val invalidUrl = "https://example.com/notgithub"
        assertNull(GitHubRepoInfo.parseUrl(invalidUrl))
    }

    @Test
    fun testMentorProfileAndSessionBooking() {
        val mentor = MentorProfile(
            mentorUid = "mentor_01",
            name = "Dr. Alan Turing",
            title = "Principal AI Scientist",
            companyOrUniversity = "Newton Tech",
            expertise = listOf("AI/ML", "System Design"),
            hourlyRateCoins = 150,
            rating = 5.0
        )

        val session = MentorSession(
            sessionId = "sess_99",
            mentorUid = mentor.mentorUid,
            mentorName = mentor.name,
            studentUid = "student_77",
            studentName = "Alex",
            topic = "Reviewing System Architecture for Hackathon MVP",
            coinsWagered = mentor.hourlyRateCoins
        )

        assertEquals("mentor_01", mentor.mentorUid)
        assertEquals(150, session.coinsWagered)
        assertEquals("requested", session.status)
    }

    @Test
    fun testCampusAnnouncementDataStructure() {
        val ann = CampusAnnouncement(
            announcementId = "ann_2026",
            title = "🏆 HackNIT 2026 Final Submissions Open!",
            content = "Submit your project GitHub and live demo link before midnight.",
            authorName = "Campus Organizing Team",
            category = "hackathon",
            isUrgent = true
        )

        assertEquals("ann_2026", ann.announcementId)
        assertTrue(ann.isUrgent)
        assertEquals("hackathon", ann.category)
    }
}
