package com.example.unilink

import com.example.unilink.activities.FormChecks
import com.example.unilink.utils.FeedState
import com.example.unilink.utils.uniquePosts
import org.junit.Assert.*
import org.junit.Test

class ExperienceTest {
    @Test fun profileLimits() {
        assertNotNull(FormChecks.name("  "))
        assertNotNull(FormChecks.name("a".repeat(101)))
        assertNull(FormChecks.name("A"))
        assertNotNull(FormChecks.username(" x "))
        assertNotNull(FormChecks.username("x".repeat(31)))
        assertNull(FormChecks.username("ab"))
        assertNull(FormChecks.bio(""))
        assertNull(FormChecks.bio("x".repeat(500)))
        assertNotNull(FormChecks.bio("x".repeat(501)))
    }

    @Test fun teamLimits() {
        listOf("", "0", "1", "21", "4.1", "-2", "abc", "9".repeat(30)).forEach {
            assertNull(FormChecks.size(it))
        }
        assertEquals(2, FormChecks.size("2"))
        assertEquals(20, FormChecks.size("20"))
        assertNotNull(FormChecks.title(" "))
        assertNotNull(FormChecks.title("a".repeat(81)))
        assertNull(FormChecks.title("Campus"))
        assertNotNull(FormChecks.description(""))
        assertNotNull(FormChecks.description("a".repeat(1001)))
        assertNull(FormChecks.description("a".repeat(1000)))
        assertNull(FormChecks.entries(30))
        assertNotNull(FormChecks.entries(31))
    }

    @Test fun photoOnlyAndTextPosts() {
        assertNotNull(FormChecks.post(" ", false))
        assertNull(FormChecks.post("", true))
        assertNull(FormChecks.post("a".repeat(5000), false))
        assertNotNull(FormChecks.post("a".repeat(5001), true))
    }

    @Test fun cacheNeverClaimsLiveOrEmpty() {
        assertEquals(FeedState.LOADING, FeedState.snapshot(true, true, false, false))
        assertEquals(FeedState.CACHE, FeedState.snapshot(true, false, false, false))
        assertEquals(FeedState.OLDER, FeedState.snapshot(true, false, true, true))
        assertEquals(FeedState.EMPTY, FeedState.snapshot(false, true, false, false))
        assertEquals(FeedState.SEARCH, FeedState.snapshot(false, true, true, false))
        listOf(FeedState.WAITING, FeedState.FAILED, FeedState.OLDER_FAILED, FeedState.CACHE).forEach {
            assertTrue(it.retry)
        }
        assertEquals(FeedState.READY, FeedState.snapshot(false, false, false, false))
        assertEquals(listOf("a", "b"), uniquePosts(listOf("a", "b", "a")) { it })
    }
}
