package com.example.unilink

import com.example.unilink.agents.HackathonResearcherAgent
import com.example.unilink.models.CampusEvent
import com.example.unilink.models.Project
import com.example.unilink.models.TeamSquad
import org.junit.Assert.*
import org.junit.Test

class HackathonAndTeamTest {

    @Test
    fun testCampusEventRsvpAndCapacityValidation() {
        val event = CampusEvent(
            eventId = "evt_001",
            title = "Smart Campus Hackathon 2026",
            capacity = 2,
            rsvps = listOf("user_1")
        )
        assertEquals(1, event.rsvps.size)
        assertTrue(event.rsvps.size < event.capacity)

        val fullEvent = event.copy(rsvps = listOf("user_1", "user_2"))
        assertEquals(fullEvent.capacity, fullEvent.rsvps.size)
    }

    @Test
    fun testTeamSquadMemberLimits() {
        val squad = TeamSquad(
            teamId = "sq_1",
            name = "Byte Builders",
            leaderUid = "u_leader",
            members = listOf("u_leader", "u_member2", "u_member3"),
            maxMembers = 4
        )
        assertEquals(3, squad.members.size)
        assertTrue(squad.members.size < squad.maxMembers)

        val fullSquad = squad.copy(members = listOf("u_leader", "m2", "m3", "m4"))
        assertEquals("open", fullSquad.status)
        assertEquals(4, fullSquad.members.size)
    }

    @Test
    fun testHackathonResearcherAgentFallbacks() {
        val hackathons: List<Project> = HackathonResearcherAgent.getFallbackResearchedHackathons()
        assertNotNull(hackathons)
        assertTrue(hackathons.isNotEmpty())

        val ethGlobal: Project? = hackathons.firstOrNull { p -> p.projectId == "ai_ethglobal_2026" }
        assertNotNull(ethGlobal)
        assertEquals("ETHGlobal Mumbai 2026", ethGlobal?.hackathonName)
        assertTrue(ethGlobal?.skillsRequired?.contains("Solidity") == true)
    }
}
