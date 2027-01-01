package com.example.unilink

import com.example.unilink.models.HackathonCertificate
import com.example.unilink.models.HackathonJudgeScore
import com.example.unilink.models.HackathonSubmission
import org.junit.Assert.*
import org.junit.Test

class Phase2HackathonMvpTest {

    @Test
    fun testHackathonSubmissionModel() {
        val submission = HackathonSubmission(
            submissionId = "sub_101",
            projectId = "proj_202",
            hackathonId = "hacknit_2026",
            teamId = "squad_alpha",
            projectTitle = "AI Smart Campus Assistant",
            tagline = "Autonomous AI study copilot",
            demoUrl = "https://demo.unilink.app",
            githubUrl = "https://github.com/unilink/smart-campus",
            submittedByUid = "user_777",
            submittedByName = "Sarah Coder"
        )

        assertEquals("sub_101", submission.submissionId)
        assertEquals("hacknit_2026", submission.hackathonId)
        assertEquals("submitted", submission.status)
        assertTrue(submission.demoUrl.startsWith("https"))
        assertTrue(submission.githubUrl.contains("github.com"))
    }

    @Test
    fun testJudgeRubricScoringSummation() {
        val score = HackathonJudgeScore(
            scoreId = "score_555",
            submissionId = "sub_101",
            hackathonId = "hacknit_2026",
            judgeUid = "judge_1",
            judgeName = "Prof. Alan Turing",
            innovationScore = 24, // out of 25
            technicalScore = 25,  // out of 25
            designScore = 22,     // out of 25
            impactScore = 23      // out of 25
        )

        assertEquals("judge_1", score.judgeUid)
        assertEquals(94, score.totalScore)
        assertTrue(score.totalScore in 0..100)
    }

    @Test
    fun testDigitalCertificateGeneration() {
        val cert = HackathonCertificate(
            certificateId = "cert_winner_001",
            recipientUid = "user_777",
            recipientName = "Sarah Coder",
            hackathonId = "hacknit_2026",
            hackathonName = "HackNIT 2026 48-Hour Hackathon",
            projectTitle = "AI Smart Campus Assistant",
            awardCategory = "1st Place Winner 🥇",
            verificationHash = "0x8f2a99c4b2e"
        )

        assertEquals("cert_winner_001", cert.certificateId)
        assertEquals("1st Place Winner 🥇", cert.awardCategory)
        assertTrue(cert.verificationHash.startsWith("0x"))
    }
}
