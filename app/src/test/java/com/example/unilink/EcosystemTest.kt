package com.example.unilink

import com.example.unilink.hackathons.domain.EventMode
import com.example.unilink.hackathons.domain.EventRole
import com.example.unilink.hackathons.domain.EventStatus
import com.example.unilink.hackathons.domain.HackathonEvent
import com.example.unilink.hackathons.domain.HackathonRegistrationRecord
import com.example.unilink.hackathons.domain.HackathonTeamRecord
import com.example.unilink.hackathons.domain.HackathonValidators
import com.example.unilink.hackathons.domain.RegistrationStatus
import com.example.unilink.hackathons.domain.RubricCriterion
import org.junit.Assert.*
import org.junit.Test

class EcosystemTest {

    @Test
    fun testEventDomainModelDefaults() {
        val event = HackathonEvent(
            eventId = "evt_hacknit_2026",
            title = "HackNIT 2026",
            slug = "hacknit-2026",
            description = "48-hour campus hackathon sprint",
            organizerUid = "org_1",
            status = EventStatus.LIVE,
            mode = EventMode.HYBRID,
            minTeamSize = 2,
            maxTeamSize = 4,
            participantCap = 250
        )

        assertEquals("evt_hacknit_2026", event.eventId)
        assertEquals(EventStatus.LIVE, event.status)
        assertEquals(EventMode.HYBRID, event.mode)
        assertEquals(2, event.minTeamSize)
        assertEquals(4, event.maxTeamSize)
    }

    @Test
    fun testTeamSizeValidation() {
        assertTrue(HackathonValidators.validateTeamSize(3, 2, 4))
        assertFalse(HackathonValidators.validateTeamSize(1, 2, 4))
        assertFalse(HackathonValidators.validateTeamSize(5, 2, 4))
        assertFalse(HackathonValidators.validateTeamSize(25, 1, 30))
    }

    @Test
    fun testRubricTotalScoreCalculation() {
        val criteria = listOf(
            RubricCriterion(key = "innovation", weight = 1.0, maxScore = 25),
            RubricCriterion(key = "technical", weight = 1.0, maxScore = 25),
            RubricCriterion(key = "design", weight = 1.0, maxScore = 25),
            RubricCriterion(key = "impact", weight = 1.0, maxScore = 25)
        )

        val scores = mapOf(
            "innovation" to 24,
            "technical" to 25,
            "design" to 22,
            "impact" to 23
        )

        val total = HackathonValidators.calculateTotalScore(scores, criteria)
        assertEquals(94.0, total, 0.01)
    }

    @Test
    fun testSubmissionHashGeneration() {
        val hash1 = HackathonValidators.generateSubmissionHash("e1", "t1", "Title A", "Solution A")
        val hash2 = HackathonValidators.generateSubmissionHash("e1", "t1", "Title A", "Solution A")
        val hash3 = HackathonValidators.generateSubmissionHash("e1", "t1", "Title A", "Solution B")

        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hash3)
        assertEquals(64, hash1.length) // SHA-256 hex string length
    }

    @Test
    fun testRegistrationAndTeamRecords() {
        val reg = HackathonRegistrationRecord(
            uid = "u_777",
            eventId = "evt_hacknit_2026",
            status = RegistrationStatus.REGISTERED
        )
        val team = HackathonTeamRecord(
            teamId = "t_alpha",
            eventId = "evt_hacknit_2026",
            name = "Alpha Squad",
            captainUid = "u_777",
            memberUids = listOf("u_777", "u_888")
        )

        assertEquals("u_777", reg.uid)
        assertEquals(RegistrationStatus.REGISTERED, reg.status)
        assertEquals("t_alpha", team.teamId)
        assertEquals(2, team.memberUids.size)
    }
}
