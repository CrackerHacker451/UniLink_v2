package com.example.unilink.activities

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser

internal object StudentSession {
    private var accepted: FirebaseUser? = null
    private var acceptedEmail: String? = null
    private var generation = 0L

    enum class Status { APPROVED, TOKEN_ERROR, UNVERIFIED, MISSING_ENROLLMENT }

    fun allows(user: FirebaseUser?) =
        user != null && accepted === user && acceptedEmail != null && user.email == acceptedEmail

    fun clear() {
        generation++
        accepted = null
        acceptedEmail = null
    }

    // Match the verified email session claim issued by Firebase Auth / Google Sign-In.
    fun evaluate(email: String?, claims: Map<String, Any>?): Status = when {
        claims == null -> Status.TOKEN_ERROR
        email.isNullOrBlank() || claims["email_verified"] != true || (claims["email"] != null && claims["email"] != email) ->
            Status.UNVERIFIED
        else -> Status.APPROVED
    }

    fun verify(user: FirebaseUser, done: (Status) -> Unit) {
        clear()
        val attempt = generation
        user.getIdToken(true).addOnCompleteListener { result ->
            if (generation != attempt || FirebaseAuth.getInstance().currentUser !== user) return@addOnCompleteListener
            val status = evaluate(user.email, if (result.isSuccessful) result.result.claims else null)
            if (status == Status.APPROVED) {
                accepted = user
                acceptedEmail = user.email
            }
            done(status)
        }
    }
}
