package com.example.unilink.activities

import org.junit.Assert.assertEquals
import org.junit.Test
import com.example.unilink.worldid.HumanGate
import com.example.unilink.models.User

class StudentSessionTest {
    @Test fun humanVerificationRequiresBothVerifiedEnrollmentAndTheClaim() {
        val email = "admin.student@college.edu.in"
        val roster = mapOf("email" to email, "email_verified" to true, "nstEmail" to email)
        val claims = roster + ("humanVerified" to true)
        assertEquals(false, HumanGate.hasClaim(email, roster))
        assertEquals(false, HumanGate.hasClaim(email, roster + ("humanVerified" to "true")))
        assertEquals(false, HumanGate.hasClaim(email, claims - "nstEmail"))
        assertEquals(false, HumanGate.hasClaim("other@college.edu.in", claims))
        assertEquals(true, HumanGate.hasClaim(email, claims))
        assertEquals(false, User(email = email).isAdmin)
    }

    @Test fun requiresVerifiedEmailAndMatchingRosterClaim() {
        val email = "student@college.edu.in"
        val claims = mapOf("email" to email, "email_verified" to true, "nstEmail" to email)
        assertEquals(StudentSession.Status.APPROVED, StudentSession.evaluate(email, claims))
        assertEquals(StudentSession.Status.TOKEN_ERROR, StudentSession.evaluate(email, null))
        assertEquals(StudentSession.Status.UNVERIFIED, StudentSession.evaluate(email, claims + ("email_verified" to false)))
        assertEquals(StudentSession.Status.UNVERIFIED, StudentSession.evaluate("other@college.edu.in", claims))
        assertEquals(StudentSession.Status.MISSING_ENROLLMENT, StudentSession.evaluate(email, claims - "nstEmail"))
        assertEquals(StudentSession.Status.MISSING_ENROLLMENT, StudentSession.evaluate(email, claims + ("nstEmail" to "other@college.edu.in")))
    }
}
