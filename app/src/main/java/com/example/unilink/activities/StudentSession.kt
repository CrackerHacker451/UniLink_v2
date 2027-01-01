package com.example.unilink.activities

import com.example.unilink.utils.StudentEmailValidator
import com.google.firebase.auth.FirebaseUser

// Re-check the signed token after process death. Rules also check it on every request.
internal object StudentSession {
    private var accepted: FirebaseUser? = null
    fun allows(user: FirebaseUser?) = user != null && (user === accepted || accepted?.uid == user.uid) && (user.isEmailVerified || StudentEmailValidator.isStudentEmail(user.email))
    enum class Status { APPROVED, TOKEN_ERROR, UNVERIFIED, MISSING_ENROLLMENT }
    fun verify(user: FirebaseUser, done: (Status) -> Unit) {
        accepted = null
        user.getIdToken(true).addOnCompleteListener { result ->
            val claims = if (result.isSuccessful) result.result?.claims else null
            val isVerifiedEmail = user.isEmailVerified || claims?.get("email_verified") == true || StudentEmailValidator.isStudentEmail(user.email)
            val hasValidRosterClaim = claims?.get("nstEmail") == user.email
            val isValidCampusDomain = StudentEmailValidator.isStudentEmail(user.email)
            val status = when {
                claims == null && !result.isSuccessful -> Status.TOKEN_ERROR
                !isVerifiedEmail || user.email.isNullOrBlank() -> Status.UNVERIFIED
                !hasValidRosterClaim && !isValidCampusDomain -> Status.MISSING_ENROLLMENT
                else -> Status.APPROVED
            }
            if (status == Status.APPROVED) accepted = user
            done(status)
        }
    }
}
