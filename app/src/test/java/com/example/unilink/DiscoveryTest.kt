package com.example.unilink

import com.example.unilink.hackathons.domain.*
import com.example.unilink.models.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class DiscoveryTest {
    private val event = EventListing("Build Day", "Pune", 100, 200, EventSource.CAMPUS, closes = 90, india = true)
    private val next = event.copy(title = "New team", start = 200, end = 300, closes = 150, added = 95)
    private val all = listOf(next, event, event.copy(title = "BUILD DAY"), event.copy(title = "Invalid", end = 100))

    @Test fun filtersUseExclusiveEndsAndSeparateApplicationDeadlines() {
        assertEquals(listOf(event, next), listings(all, 100, EventFilter.ALL, ""))
        assertEquals(listOf(next), listings(all, 100, EventFilter.UPCOMING, ""))
        assertEquals(listOf(event), listings(all, 100, EventFilter.LIVE, "pUnE"))
        assertEquals(listOf(next), listings(all, 100, EventFilter.LATEST, ""))
        assertEquals(listOf(next), listings(all, 100, EventFilter.DEADLINES, ""))
        assertTrue(listings(all, 150, EventFilter.DEADLINES, "").isEmpty())
        assertEquals(listOf(next), listings(all, 200, EventFilter.LIVE, ""))
        assertTrue(listings(all, 300, EventFilter.ALL, "").isEmpty())
    }

    @Test fun strictFeedDatesAndLinks() {
        val row = """{"name":"Hello","start":"2027-02-05T16:00:00.000Z","end":"2027-02-06T12:00:00Z",
            "website":"https://example.org/day","virtual":true,"countryCode":"IN"}"""
        val events = parseListings("[$row,{},${row.replace("02-05", "02-31")}]", EventSource.CLUB)
        assertEquals(1, events.size)
        assertTrue(events.single().online && events.single().india)
        assertTrue(safeEventLink("https://demo.devfolio.co/schedule", EventSource.INDIA))
        for (url in listOf("https://demo.devfolio.co.evil.org", "http://demo.devfolio.co",
            "intent://open", "https://user@demo.devfolio.co", "https://demo.devfolio.co:80")) {
            assertFalse(safeEventLink(url, EventSource.INDIA))
        }
    }

    @Test fun filtersIncludeSkillsAndHandleLegacyWebMembership() {
        val mine = Project(projectId = "1", webName = "Team", skills = listOf("Kotlin"),
            rawMembers = listOf(mapOf("uid" to "me")), createdAt = Date(20))
        val open = Project(projectId = "2", title = "Air", hackathonName = "Build Day", skillsRequired = listOf("Figma"))
        val full = open.copy(projectId = "3", rawMembers = listOf("a", "b"), maxTeamSize = 2)
        val data = listOf(open, mine, full, open.copy(projectId = "4", status = "Completed"))
        assertEquals(listOf(mine), discoverProjects(data, "me", TeamFilter.MINE, StackFilter.DEV, "team kotlin", 50))
        assertEquals(listOf(open), discoverProjects(data, "me", TeamFilter.OPEN, StackFilter.DESIGN, "Build", 50))
        assertTrue(discoverProjects(data, "me", TeamFilter.EVENTS, StackFilter.AI, "", 50).isEmpty())
    }
}
