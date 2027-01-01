package com.example.unilink

import com.example.unilink.models.Story
import com.example.unilink.models.User
import com.example.unilink.utils.CampusClusterManager
import com.example.unilink.utils.StudentEmailValidator
import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class ModuleUpgradesTest {

    @Test
    fun testUserVerificationAndCampusIdDefaults() {
        val user = User(
            uid = "test_student_123",
            name = "Alex Smith",
            email = "alex@newton.edu",
            verified = true,
            campusId = "newton_campus"
        )
        assertTrue(user.verified)
        assertEquals("newton_campus", user.campusId)
        assertTrue(StudentEmailValidator.isStudentEmail("alex@newton.edu"))
    }

    @Test
    fun testHireMeFields() {
        val user = User(
            uid = "builder_007",
            name = "Sarah Coder",
            hireMe = true,
            hireSkills = listOf("Kotlin", "Figma", "Firebase"),
            hirePitch = "Available for full-stack mobile development & UI design",
            hireRateCoins = 150
        )
        assertTrue(user.hireMe)
        assertEquals(3, user.hireSkills.size)
        assertEquals(150, user.hireRateCoins)
    }

    @Test
    fun testBarterAndDuelStatsDefaults() {
        val user = User(
            uid = "peer_99",
            completedSwaps = 5,
            duelsWon = 12,
            totalDuels = 15
        )
        assertEquals(5, user.completedSwaps)
        assertEquals(12, user.duelsWon)
        assertEquals(15, user.totalDuels)
    }

    @Test
    fun testHaversineGeofenceDistance() {
        val lat1 = 12.8231
        val lon1 = 80.0442
        val lat2 = 12.8240
        val lon2 = 80.0450
        val distanceKm = CampusClusterManager.calculateDistanceKm(lat1, lon1, lat2, lon2)
        assertTrue(distanceKm < 1.0)
    }

    @Test
    fun testStory24HourExpiryFilter() {
        val now = System.currentTimeMillis()
        val recentStory = Story(storyId = "s1", userId = "u1", timestamp = Date(now - 1000 * 60 * 60 * 2))
        val expiredStory = Story(storyId = "s2", userId = "u2", timestamp = Date(now - 1000 * 60 * 60 * 26))

        val twentyFourHoursAgo = now - 24 * 60 * 60 * 1000
        val storiesList = listOf(recentStory, expiredStory)
        val activeStories = storiesList.filter {
            (it.timestampDate?.time ?: 0L) >= twentyFourHoursAgo
        }

        assertEquals(1, activeStories.size)
        assertEquals("s1", activeStories.first().storyId)
    }
}
