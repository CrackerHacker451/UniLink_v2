package com.example.unilink.utils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CampusLinkTest {
    @Test fun knownDestinations() {
        assertEquals("teams", CampusLink.parse("teams"))
        assertEquals("clubs", CampusLink.parse("clubs"))
        assertEquals("team/Ab_123-xy", CampusLink.parse("team/Ab_123-xy"))
    }
    @Test fun rejectUnknownOrMalformedRoutes() {
        listOf(null, "", "admin", "team/", "team/a/b", "team/..", "team/a?token=x", "team/" + "x".repeat(129)).forEach {
            assertNull(CampusLink.parse(it))
        }
    }
}
