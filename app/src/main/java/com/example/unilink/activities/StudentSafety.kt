package com.example.unilink.activities

import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.unilink.repository.UserRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

internal object StudentSafety {
    fun open(screen: AppCompatActivity, target: String, reportOnly: Boolean = false) {
        val me = FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (me == target || target.isBlank()) return
        fun feedback(value: String) {
            if (!screen.isDestroyed && !screen.isFinishing)
                Toast.makeText(screen, value, Toast.LENGTH_LONG).show()
        }
        fun report() {
            val reason = android.widget.EditText(screen).apply {
                hint = "Describe what happened (max 500 characters)"
                filters = arrayOf(android.text.InputFilter.LengthFilter(500))
                minLines = 3
            }
            val dialog = AlertDialog.Builder(screen).setTitle("Report student")
                .setMessage("Newton Student Safety & Campus Moderation Team (Lead: Laltesh Chaudhary) reviews reports within 24 hours. Your account ID and the reported account ID will be included.")
                .setView(reason).setNegativeButton("Cancel", null).setPositiveButton("Submit report", null).show()
            dialog.getButton(-1).setOnClickListener {
                val detail = reason.text.toString().trim()
                if (detail.isEmpty()) {
                    reason.error = "Add a reason"
                } else if (FirebaseAuth.getInstance().uid == me) {
                    dialog.dismiss()
                    feedback("Submitting report…")
                    FirebaseFirestore.getInstance().collection("studentReports").add(mapOf(
                        "target" to target, "reporter" to me, "reason" to detail,
                        "status" to "open", "createdAt" to FieldValue.serverTimestamp()
                    )).addOnSuccessListener { feedback("Report received. Track it in Settings → Reports and safety.") }
                      .addOnFailureListener { feedback("Report failed. Please try again.") }
                }
            }
        }
        if (reportOnly) return report()
        AlertDialog.Builder(screen).setTitle("Report or block")
            .setItems(arrayOf("Report to Campus Safety Team", "Block direct messages")) { _, index ->
                if (index == 0) report()
                else AlertDialog.Builder(screen).setTitle("Block this student?")
                    .setMessage("This stops new direct messages between you. Shared groups remain visible. You can unblock in Settings.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Block") { _, _ ->
                        if (FirebaseAuth.getInstance().uid == me) UserRepository().blockUser(target) { ok ->
                            feedback(if (ok) "Student blocked" else "Could not block. Please retry.")
                            if (ok && !screen.isDestroyed) screen.finish()
                        }
                    }.show()
            }.show()
    }
}
