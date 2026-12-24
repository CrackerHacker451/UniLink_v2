package com.example.unilink.activities

import com.google.firebase.auth.FirebaseUser

// Re-check the signed token after process death. Rules also check it on every request.
internal object StudentSession {
    private var accepted: FirebaseUser? = null
    fun allows(user: FirebaseUser?) = user != null && user === accepted && user.isEmailVerified
    fun verify(user: FirebaseUser, done: (Boolean) -> Unit) {
        user.getIdToken(true).addOnCompleteListener { result ->
            val claims = if (result.isSuccessful) result.result?.claims else null
            val ok = user.isEmailVerified && !user.email.isNullOrBlank() &&
                claims?.get("email_verified") == true && claims?.get("nstEmail") == user.email
            if (ok) accepted = user
            done(ok)
        }
    }
}
