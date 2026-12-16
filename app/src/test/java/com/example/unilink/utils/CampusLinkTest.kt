package com.example.unilink.utils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CampusLinkTest {
    @Test fun knownDestinations() {
        assertEquals("teams", CampusLink.parse("teams"))
        assertEquals("clubs", CampusLink.parse("clubs"))
        assertEquals("messages", CampusLink.parse("messages"))
        assertEquals("notifications", CampusLink.parse("notifications"))
        assertEquals("chat/Ab_123-xy", CampusLink.parse("chat/Ab_123-xy"))
        assertEquals("live/Ab_123-xy", CampusLink.parse("live/Ab_123-xy"))
        assertEquals("team/Ab_123-xy", CampusLink.parse("team/Ab_123-xy"))
    }
    @Test fun rejectUnknownOrMalformedRoutes() {
        listOf(null, "", "admin", "team/", "team/a/b", "chat/a/b", "chat/..", "chat/", "team/..", "team/a?token=x", "team/" + "x".repeat(129)).forEach {
            assertNull(CampusLink.parse(it))
        }
    }
}
