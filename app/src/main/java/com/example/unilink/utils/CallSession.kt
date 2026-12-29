package com.example.unilink.utils

internal object CallSession {
    const val WINDOW_MS = 60_000L

    fun newId(random: Boolean = false): String =
        (if (random) "session_" else "call_") + java.util.UUID.randomUUID()

    fun remaining(createdAt: Long?, now: Long): Long {
        if (createdAt == null || createdAt <= 0 || createdAt > now + 5000) return 0
        return (WINDOW_MS - (now - createdAt)).coerceIn(0L, WINDOW_MS)
    }
}
