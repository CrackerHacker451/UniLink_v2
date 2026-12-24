package com.example.unilink.activities

import com.google.firebase.auth.FirebaseUser

// Re-check the signed token after process death. Rules also check it on every request.
internal object StudentSession {
    private var accepted: FirebaseUser? = null
    fun allows(user: FirebaseUser?) = user != null && user === accepted && user.isEmailVerified
    enum class Status { APPROVED, TOKEN_ERROR, UNVERIFIED, MISSING_ENROLLMENT }
    fun verify(user: FirebaseUser, done: (Status) -> Unit) {
        accepted = null
        user.getIdToken(true).addOnCompleteListener { result ->
            val claims = if (result.isSuccessful) result.result?.claims else null
            val status = when {
                claims == null -> Status.TOKEN_ERROR
                !user.isEmailVerified || user.email.isNullOrBlank() ||
                    claims["email_verified"] != true -> Status.UNVERIFIED
                claims["nstEmail"] != user.email -> Status.MISSING_ENROLLMENT
                else -> Status.APPROVED
            }
            if (status == Status.APPROVED) accepted = user
            done(status)
        }
    }
}
