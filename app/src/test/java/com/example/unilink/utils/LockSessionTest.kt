package com.example.unilink.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockSessionTest {
    private val session = LockSession()

    @Test fun correctAccountCanUnlockOnlyOncePerAttempt() {
        val attempt = session.begin("alice")!!
        assertFalse(session.passed("alice"))
        assertTrue(session.complete(attempt, "alice", true))
        assertTrue(session.passed("alice"))
        assertFalse(session.complete(attempt, "alice", true))
    }

    @Test fun cancelledOrUnavailablePromptCannotGrantAccessLater() {
        val attempt = session.begin("alice")!!
        assertFalse(session.complete(attempt, "alice", false))
        assertFalse(session.complete(attempt, "alice", true))
        assertFalse(session.passed("alice"))
    }

    @Test fun failedScanWithoutSuccessLeavesLockClosed() {
        session.begin("alice")
        assertFalse(session.passed("alice"))
        assertNull(session.begin(null))
        assertFalse(session.passed(null))
    }

    @Test fun restartRequiresNewAuthentication() {
        session.complete(session.begin("alice")!!, "alice", true)
        assertFalse(LockSession().passed("alice"))
    }

    @Test fun accountSwitchInvalidatesPromptEvenAfterSwitchingBack() {
        val attempt = session.begin("alice")!!
        session.observe("bob")
        assertFalse(session.complete(attempt, "alice", true))
        assertFalse(session.passed("alice"))
        assertFalse(session.passed("bob"))
    }

    @Test fun logoutDiscardsSuccessfulAuthentication() {
        session.complete(session.begin("alice")!!, "alice", true)
        session.observe(null)
        assertFalse(session.passed("alice"))
    }

    @Test fun delayedCallbackCannotReplaceRetry() {
        val first = session.begin("alice")!!
        val retry = session.begin("alice")!!
        assertFalse(session.complete(first, "alice", true))
        assertTrue(session.complete(retry, "alice", true))
    }
}
