package com.example.unilink.utils

/** Process-local. A prompt can complete only once, for its original signed-in account. */
internal class LockSession {
    class Attempt internal constructor(internal val uid: String)
    private var account: String? = null
    private var pending: Attempt? = null
    private var unlocked: String? = null

    fun observe(uid: String?) {
        if (account != uid) {
            clear()
            account = uid
        }
    }

    fun clear() {
        pending = null
        unlocked = null
    }

    fun begin(uid: String?): Attempt? {
        observe(uid)
        pending = uid?.takeIf { it.isNotBlank() }?.let { Attempt(it) }
        return pending
    }

    fun complete(attempt: Attempt, current: String?, success: Boolean): Boolean {
        observe(current)
        if (attempt !== pending) return false
        pending = null
        if (!success || current != attempt.uid) return false
        unlocked = current
        return true
    }

    fun passed(uid: String?): Boolean {
        observe(uid)
        return uid != null && unlocked == uid
    }
}
