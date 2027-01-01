package com.example.unilink.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusEventLogicTest {

    @Test fun safeEventUrlAllowsOnlyCredentialFreeHttps() {
        assertEquals("https://devfolio.co/hackathons", CampusEventLogic.safeEventUrl("https://devfolio.co/hackathons"))
        assertEquals("https://unstop.com/events", CampusEventLogic.safeEventUrl("  https://unstop.com/events  "))
        assertNull(CampusEventLogic.safeEventUrl("http://example.com"))
        assertNull(CampusEventLogic.safeEventUrl("javascript:alert(1)"))
        assertNull(CampusEventLogic.safeEventUrl("https://user:pass@example.com"))
        assertNull(CampusEventLogic.safeEventUrl("not a url"))
        assertNull(CampusEventLogic.safeEventUrl(""))
        assertNull(CampusEventLogic.safeEventUrl(null))
    }

    @Test fun combinePrioritizesLiveDedupesFiltersAndSorts() {
        val nowMs = CampusEventLogic.parseDeadlineEndMillis("2027-01-10")!! - 1_000L
        val live = listOf(
            CampusEvent(
                id = "live-1",
                title = "Alpha Hack",
                url = "https://alpha.example/live",
                deadline = "2027-02-01",
                prizePool = "$50K"
            ),
            CampusEvent(
                id = "live-bad-url",
                title = "Bad URL Hack",
                url = "http://insecure.example",
                deadline = "2027-01-12"
            )
        )
        val fallback = listOf(
            CampusEvent(
                id = "fb-dupe",
                title = "alpha hack",
                url = "https://alpha.example/fallback",
                deadline = "2027-01-15"
            ),
            CampusEvent(
                id = "fb-soon",
                title = "Beta Sprint",
                url = "https://beta.example",
                deadline = "2027-01-12"
            ),
            CampusEvent(
                id = "fb-expired",
                title = "Past Event",
                url = "https://past.example",
                deadline = "2026-12-01"
            ),
            CampusEvent(
                id = "fb-closed",
                title = "Closed Event",
                url = "https://closed.example",
                deadline = "2027-03-01",
                regStatus = "closed"
            )
        )

        val result = CampusEventLogic.combine(live, fallback, nowMs)
        assertEquals(listOf("Beta Sprint", "Alpha Hack"), result.map { it.title })
        assertFalse(result[0].isLive)
        assertTrue(result[1].isLive)
        assertEquals("https://alpha.example/live", result[1].url)
    }

    @Test fun filterMatchesRegionCategoryModeAndQuery() {
        val events = listOf(
            CampusEvent(
                id = "1",
                title = "SIH Roorkee",
                organizer = "IIT Roorkee",
                region = "india",
                category = "gov",
                mode = "In-Person",
                techStack = listOf("Kotlin", "AI")
            ),
            CampusEvent(
                id = "2",
                title = "ETHGlobal Online",
                organizer = "ETHGlobal",
                region = "global",
                category = "web3",
                mode = "Online / Hybrid",
                techStack = listOf("Solidity")
            )
        )
        assertEquals(listOf("1"), CampusEventLogic.filter(events, "", region = "india").map { it.id })
        assertEquals(listOf("2"), CampusEventLogic.filter(events, "", category = "web3", mode = "online").map { it.id })
        assertEquals(listOf("1"), CampusEventLogic.filter(events, "kotlin", mode = "in-person").map { it.id })
        assertTrue(CampusEventLogic.filter(events, "solana", region = "india").isEmpty())
    }

    @Test fun spotlightAndDaysCountdownWorkCleanly() {
        val endMs = CampusEventLogic.parseDeadlineEndMillis("2027-01-20")
        assertNotNull(endMs)
        assertEquals(1, CampusEventLogic.daysUntilDeadline("2027-01-20", endMs!! - 10_000L))
        assertEquals(0, CampusEventLogic.daysUntilDeadline("2027-01-20", endMs + 10_000L))
        assertNull(CampusEventLogic.parseDeadlineEndMillis("2027-02-31"))

        val list = listOf(
            CampusEvent(id = "a", title = "First"),
            CampusEvent(id = "b", title = "Featured", featured = true)
        )
        assertEquals("b", CampusEventLogic.pickSpotlight(list)?.id)
        assertEquals("a", CampusEventLogic.pickSpotlight(list.take(1))?.id)
        assertNull(CampusEventLogic.pickSpotlight(emptyList()))
    }
}
