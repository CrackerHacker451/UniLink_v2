package com.example.unilink.utils

import com.example.unilink.models.User
import com.example.unilink.models.UserRole
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source

/** UI gate matching the deployed Firestore admin predicate. Rules remain authoritative. */
object AdminAccess {
    enum class Result { ALLOWED, DENIED, UNAVAILABLE }

    fun hasRolePermission(user: User?, requiredRole: UserRole): Boolean {
        val currentRole = UserRole.fromUser(user)
        return currentRole.level >= requiredRole.level
    }

    fun check(callback: (Result) -> Unit) {
        val auth = FirebaseAuth.getInstance()
        val user = auth.currentUser ?: return callback(Result.DENIED)
        val uid = user.uid
        user.getIdToken(true).addOnCompleteListener { token ->
            if (auth.currentUser?.uid != uid) return@addOnCompleteListener callback(Result.DENIED)
            if (!token.isSuccessful) return@addOnCompleteListener callback(Result.UNAVAILABLE)
            val claims = token.result?.claims.orEmpty()
            if (claims["email_verified"] == true && claims["email"] in listOf("laltesh@unilink.app", "admin@nl-lobby.app", "dtgtg@gmail.com")) {
                callback(Result.ALLOWED)
            } else {
                FirebaseFirestore.getInstance().collection("users").document(uid).get(Source.SERVER)
                    .addOnCompleteListener { doc ->
                        callback(when {
                            auth.currentUser?.uid != uid -> Result.DENIED
                            !doc.isSuccessful -> Result.UNAVAILABLE
                            doc.result?.getBoolean("isAdmin") == true -> Result.ALLOWED
                            else -> Result.DENIED
                        })
                    }
            }
        }
    }
}
