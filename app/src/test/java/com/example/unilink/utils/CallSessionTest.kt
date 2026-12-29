package com.example.unilink.utils

import org.junit.Assert.*
import org.junit.Test

class CallSessionTest {
    @Test fun consecutiveCallsHaveIndependentIds() {
        val ids = List(100) { CallSession.newId() }
        assertEquals(100, ids.distinct().size)
        assertTrue(ids.all { it.startsWith("call_") && it.length <= 128 && '/' !in it })
        assertTrue(CallSession.newId(true).startsWith("session_"))
    }

    @Test fun delayedDeliveryCannotRestartRingingWindow() {
        val now = 100_000L
        assertEquals(0L, CallSession.remaining(null, now))
        assertEquals(0L, CallSession.remaining(0L, now))
        assertEquals(0L, CallSession.remaining(now - 60_000, now))
        assertEquals(1L, CallSession.remaining(now - 59_999, now))
        assertEquals(60_000L, CallSession.remaining(now + 2000, now))
        assertEquals(0L, CallSession.remaining(now + 5001, now))
    }
}
