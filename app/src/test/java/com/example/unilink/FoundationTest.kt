package com.example.unilink

import com.example.unilink.models.CampusEvent
import com.example.unilink.models.TeamSquad
import com.example.unilink.models.User
import com.example.unilink.models.UserRole
import com.example.unilink.utils.AdminAccess
import com.example.unilink.utils.AppEnvironment
import org.junit.Assert.*
import org.junit.Test

class FoundationTest {

    @Test
    fun testUserRoleResolutionAndPermissions() {
        val student = User(uid = "s1", name = "Alex Student", userType = "Student", isAdminField = false)
        val admin = User(uid = "a1", name = "Admin Laltesh", userType = "Admin", isAdminField = true)
        val moderator = User(uid = "m1", name = "Mod Sneha", userType = "Moderator", isAdminField = false)

        assertEquals(UserRole.STUDENT, UserRole.fromUser(student))
        assertEquals(UserRole.PLATFORM_ADMIN, UserRole.fromUser(admin))
        assertEquals(UserRole.PLATFORM_MODERATOR, UserRole.fromUser(moderator))

        assertTrue(AdminAccess.hasRolePermission(admin, UserRole.PLATFORM_ADMIN))
        assertTrue(AdminAccess.hasRolePermission(admin, UserRole.STUDENT))
        assertFalse(AdminAccess.hasRolePermission(student, UserRole.PLATFORM_ADMIN))
        assertTrue(AdminAccess.hasRolePermission(student, UserRole.STUDENT))
    }

    @Test
    fun testAppEnvironmentDefaults() {
        val env = AppEnvironment.current
        assertNotNull(env)
        assertNotNull(AppEnvironment.pushBackendOrigin)
        assertTrue(AppEnvironment.pushBackendOrigin.startsWith("http"))
    }

    @Test
    fun testCampusEventDataStructure() {
        val event = CampusEvent(
            eventId = "evt_hacknit_2026",
            title = "HackNIT 2026",
            description = "48-hour campus hackathon sprint",
            organizerUid = "org_123",
            category = "Hackathon",
            location = "Main Auditorium",
            prizePool = "$10,000",
            capacity = 250
        )
        assertEquals("evt_hacknit_2026", event.eventId)
        assertEquals("HackNIT 2026", event.title)
        assertEquals("$10,000", event.prizePool)
        assertEquals(250, event.capacity)
        assertEquals("upcoming", event.status)
    }

    @Test
    fun testTeamSquadDataStructure() {
        val squad = TeamSquad(
            teamId = "squad_alpha",
            name = "Alpha Builders",
            description = "Building AI Smart Campus Assistant",
            leaderUid = "leader_1",
            eventId = "evt_hacknit_2026",
            members = listOf("leader_1", "member_2"),
            requiredRoles = listOf("Kotlin Dev", "Figma Designer"),
            maxMembers = 4
        )
        assertEquals("squad_alpha", squad.teamId)
        assertEquals(2, squad.members.size)
        assertEquals(4, squad.maxMembers)
        assertEquals("open", squad.status)
    }
}
