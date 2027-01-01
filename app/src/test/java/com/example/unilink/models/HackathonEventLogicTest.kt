package com.example.unilink.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HackathonEventLogicTest {

    @Test fun safeEventUrlAllowsOnlyCredentialFreeHttps() {
        assertEquals("https://devfolio.co/hackathons", HackathonEventLogic.safeEventUrl("https://devfolio.co/hackathons"))
        assertEquals("https://unstop.com/events", HackathonEventLogic.safeEventUrl("  https://unstop.com/events  "))
        assertNull(HackathonEventLogic.safeEventUrl("http://example.com"))
        assertNull(HackathonEventLogic.safeEventUrl("javascript:alert(1)"))
        assertNull(HackathonEventLogic.safeEventUrl("https://user:pass@example.com"))
        assertNull(HackathonEventLogic.safeEventUrl("not a url"))
        assertNull(HackathonEventLogic.safeEventUrl(""))
        assertNull(HackathonEventLogic.safeEventUrl(null))
    }

    @Test fun combinePrioritizesLiveDedupesFiltersAndSorts() {
        val nowMs = HackathonEventLogic.parseDeadlineEndMillis("2027-01-10")!! - 1_000L
        val live = listOf(
            HackathonEvent(
                id = "live-1",
                title = "Alpha Hack",
                url = "https://alpha.example/live",
                deadline = "2027-02-01",
                prizePool = "$50K"
            ),
            HackathonEvent(
                id = "live-bad-url",
                title = "Bad URL Hack",
                url = "http://insecure.example",
                deadline = "2027-01-12"
            )
        )
        val fallback = listOf(
            HackathonEvent(
                id = "fb-dupe",
                title = "alpha hack",
                url = "https://alpha.example/fallback",
                deadline = "2027-01-15"
            ),
            HackathonEvent(
                id = "fb-soon",
                title = "Beta Sprint",
                url = "https://beta.example",
                deadline = "2027-01-12"
            ),
            HackathonEvent(
                id = "fb-expired",
                title = "Past Event",
                url = "https://past.example",
                deadline = "2026-12-01"
            ),
            HackathonEvent(
                id = "fb-closed",
                title = "Closed Event",
                url = "https://closed.example",
                deadline = "2027-03-01",
                regStatus = "closed"
            )
        )

        val result = HackathonEventLogic.combine(live, fallback, nowMs)
        assertEquals(listOf("Beta Sprint", "Alpha Hack"), result.map { it.title })
        assertFalse(result[0].isLive)
        assertTrue(result[1].isLive)
        assertEquals("https://alpha.example/live", result[1].url)
    }

    @Test fun filterMatchesRegionCategoryModeAndQuery() {
        val events = listOf(
            HackathonEvent(
                id = "1",
                title = "SIH Roorkee",
                organizer = "IIT Roorkee",
                region = "india",
                category = "gov",
                mode = "In-Person",
                techStack = listOf("Kotlin", "AI")
            ),
            HackathonEvent(
                id = "2",
                title = "ETHGlobal Online",
                organizer = "ETHGlobal",
                region = "global",
                category = "web3",
                mode = "Online / Hybrid",
                techStack = listOf("Solidity")
            )
        )
        assertEquals(listOf("1"), HackathonEventLogic.filter(events, "", region = "india").map { it.id })
        assertEquals(listOf("2"), HackathonEventLogic.filter(events, "", category = "web3", mode = "online").map { it.id })
        assertEquals(listOf("1"), HackathonEventLogic.filter(events, "kotlin", mode = "in-person").map { it.id })
        assertTrue(HackathonEventLogic.filter(events, "solana", region = "india").isEmpty())
    }

    @Test fun spotlightAndDaysCountdownWorkCleanly() {
        val endMs = HackathonEventLogic.parseDeadlineEndMillis("2027-01-20")
        assertNotNull(endMs)
        assertEquals(1, HackathonEventLogic.daysUntilDeadline("2027-01-20", endMs!! - 10_000L))
        assertEquals(0, HackathonEventLogic.daysUntilDeadline("2027-01-20", endMs + 10_000L))
        assertNull(HackathonEventLogic.parseDeadlineEndMillis("2027-02-31"))

        val list = listOf(
            HackathonEvent(id = "a", title = "First"),
            HackathonEvent(id = "b", title = "Featured", featured = true)
        )
        assertEquals("b", HackathonEventLogic.pickSpotlight(list)?.id)
        assertEquals("a", HackathonEventLogic.pickSpotlight(list.take(1))?.id)
        assertNull(HackathonEventLogic.pickSpotlight(emptyList()))
    }
}
