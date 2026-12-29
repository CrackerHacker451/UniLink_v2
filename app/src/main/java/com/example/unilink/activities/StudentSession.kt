package com.example.unilink.activities

import com.example.unilink.utils.StudentEmailValidator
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
            val isEmailValid = !user.email.isNullOrBlank() && (
                StudentEmailValidator.isStudentEmail(user.email) ||
                claims?.get("nstEmail") == user.email
            )
            val status = when {
                claims == null -> Status.TOKEN_ERROR
                !user.isEmailVerified || !isEmailValid -> Status.UNVERIFIED
                else -> Status.APPROVED
            }
            if (status == Status.APPROVED) accepted = user
            done(status)
        }
    }
}
