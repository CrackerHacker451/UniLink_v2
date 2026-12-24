package com.example.unilink.activities

import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.text.DateFormat

/** Keep report text out of list rows, screenshots and saved activity state. */
internal class ReportInbox(private val host: AppCompatActivity) : DefaultLifecycleObserver {
    private val auth = FirebaseAuth.getInstance()
    private val owner = auth.currentUser
    private val reports = FirebaseFirestore.getInstance().collection("studentReports")
    private var dialog: AlertDialog? = null
    private var active = false
    private val authListener = FirebaseAuth.AuthStateListener {
        if (it.currentUser !== owner) finish()
    }

    private fun current() = active && auth.currentUser === owner &&
        !host.isFinishing && !host.isDestroyed &&
        host.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    override fun onStop(owner: LifecycleOwner) = finish()

    private fun finish() {
        active = false
        auth.removeAuthStateListener(authListener)
        host.lifecycle.removeObserver(this)
        dialog?.dismiss()
        dialog = null
    }

    private fun show(builder: AlertDialog.Builder) {
        if (!current()) return
        dialog?.dismiss()
        val next = builder.setNegativeButton("Done") { _, _ -> finish() }.create()
        dialog = next
        next.setOnCancelListener { finish() }
        next.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        next.show()
    }

    private fun notice(message: String) {
        show(AlertDialog.Builder(host).setTitle("Reports and safety").setMessage(message))
    }

    fun open() {
        val user = owner ?: return
        active = true
        host.lifecycle.addObserver(this)
        auth.addAuthStateListener(authListener)
        notice("Checking access…")
        user.getIdToken(false).addOnCompleteListener { task ->
            if (!current()) return@addOnCompleteListener
            if (!task.isSuccessful || task.result.claims["nstModerator"] != true) {
                page(null)
            } else {
                val choices = arrayOf("My reports", "Awaiting review", "Under review")
                show(AlertDialog.Builder(host).setTitle("Reports and safety")
                    .setItems(choices) { _, index ->
                        page(when (index) { 1 -> "open"; 2 -> "reviewing"; else -> null })
                    })
            }
        }
    }

    private fun page(queue: String?, cursor: DocumentSnapshot? = null) {
        val uid = owner?.uid ?: return
        val title = when (queue) {
            "open" -> "Awaiting review"
            "reviewing" -> "Under review"
            else -> "My reports"
        }
        notice("Loading reports…")
        val base = if (queue == null) reports.whereEqualTo("reporter", uid)
            else reports.whereEqualTo("status", queue)
        val query = if (cursor == null) base else base.startAfter(cursor)
        query.limit(21).get(Source.SERVER).addOnCompleteListener { result ->
            if (!current()) return@addOnCompleteListener
            if (!result.isSuccessful) {
                show(AlertDialog.Builder(host).setTitle(title)
                    .setMessage("Could not load reports. Check your connection and access.")
                    .setPositiveButton("Retry") { _, _ -> page(queue, cursor) })
                return@addOnCompleteListener
            }
            val docs = result.result.documents
            if (docs.isEmpty()) {
                notice(if (queue != null || cursor != null) "No more reports here."
                    else "No reports yet. Choose Report or block on a student profile or in a direct chat. You can track your reports here.")
                return@addOnCompleteListener
            }
            val rows = docs.take(20)
            val labels = rows.map { doc ->
                val stamp = doc.getTimestamp("createdAt")?.toDate()?.let {
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(it)
                }.orEmpty()
                val status = when (doc.getString("status")) {
                    "closed" -> "Closed"
                    "reviewing" -> "Under review"
                    else -> "Submitted"
                }
                "#${doc.id.take(8)} · $status\n$stamp"
            }
            val builder = AlertDialog.Builder(host).setTitle(title)
                .setItems(labels.toTypedArray()) { _, index -> detail(rows[index], queue, cursor) }
            if (docs.size > 20) builder.setPositiveButton("Next 20") { _, _ -> page(queue, rows.last()) }
            if (cursor != null) builder.setNeutralButton("First page") { _, _ -> page(queue) }
            show(builder)
        }
    }

    private fun detail(doc: DocumentSnapshot, queue: String?, cursor: DocumentSnapshot?) {
        val conflict = owner?.uid in listOf(doc.getString("reporter"), doc.getString("target"))
        val details = when {
            queue == null -> doc.getString("reason")
            conflict -> "An independent reviewer must handle this report."
            else -> "Reported account: ${doc.getString("target")}\n\n${doc.getString("reason")}"
        }
        val builder = AlertDialog.Builder(host).setTitle("Report #${doc.id.take(8)}")
            .setMessage(details).setNeutralButton("Back") { _, _ -> page(queue, cursor) }
        if (queue != null && !conflict) {
            val start = queue == "open"
            builder.setPositiveButton(if (start) "Start review" else "Close report") { _, _ ->
                show(AlertDialog.Builder(host).setTitle(if (start) "Start review?" else "Close this report?")
                    .setMessage("The student who submitted it will see the new status.")
                    .setPositiveButton("Confirm") { _, _ ->
                        if (current()) {
                            notice("Updating report…")
                            doc.reference.update("status", if (start) "reviewing" else "closed")
                                .addOnCompleteListener { change ->
                                    if (current()) {
                                        if (change.isSuccessful) page(queue, cursor)
                                        else notice("Update failed. Reopen the queue to check the latest status.")
                                    }
                                }
                        }
                    })
            }
        }
        show(builder)
    }
}
