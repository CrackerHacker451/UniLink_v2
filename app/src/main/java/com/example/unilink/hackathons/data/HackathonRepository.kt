package com.example.unilink.hackathons.data

import com.example.unilink.hackathons.domain.HackathonEvaluationRecord
import com.example.unilink.hackathons.domain.HackathonEvent
import com.example.unilink.hackathons.domain.HackathonRegistrationRecord
import com.example.unilink.hackathons.domain.HackathonResultRecord
import com.example.unilink.hackathons.domain.HackathonSubmissionRecord
import com.example.unilink.hackathons.domain.HackathonTeamRecord
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class HackathonRepository {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    fun observeEvent(eventId: String, onResult: (HackathonEvent?) -> Unit): ListenerRegistration {
        return db.collection("hackathons").document(eventId)
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) {
                    onResult(null)
                    return@addSnapshotListener
                }
                onResult(snapshot.toObject(HackathonEvent::class.java))
            }
    }

    fun observeEventTeams(eventId: String, onResult: (List<HackathonTeamRecord>) -> Unit): ListenerRegistration {
        return db.collection("hackathons").document(eventId).collection("teams")
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) {
                    onResult(emptyList())
                    return@addSnapshotListener
                }
                onResult(snapshot.mapNotNull { it.toObject(HackathonTeamRecord::class.java) })
            }
    }

    fun observeEventSubmissions(eventId: String, onResult: (List<HackathonSubmissionRecord>) -> Unit): ListenerRegistration {
        return db.collection("hackathons").document(eventId).collection("submissions")
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) {
                    onResult(emptyList())
                    return@addSnapshotListener
                }
                onResult(snapshot.mapNotNull { it.toObject(HackathonSubmissionRecord::class.java) })
            }
    }

    fun observeEventResults(eventId: String, onResult: (List<HackathonResultRecord>) -> Unit): ListenerRegistration {
        return db.collection("hackathons").document(eventId).collection("results")
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) {
                    onResult(emptyList())
                    return@addSnapshotListener
                }
                onResult(snapshot.mapNotNull { it.toObject(HackathonResultRecord::class.java) })
            }
    }

    fun registerUserForEvent(eventId: String, done: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return done(false)
        val record = HackathonRegistrationRecord(
            uid = uid,
            eventId = eventId,
            registeredAt = java.util.Date()
        )
        db.collection("hackathons").document(eventId).collection("registrations").document(uid)
            .set(record)
            .addOnCompleteListener { done(it.isSuccessful) }
    }

    fun submitEvaluationDraft(eventId: String, evaluation: HackathonEvaluationRecord, done: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return done(false)
        val id = evaluation.evaluationId.ifEmpty { db.collection("hackathons").document(eventId).collection("evaluations").document().id }
        evaluation.evaluationId = id
        evaluation.judgeUid = uid

        db.collection("hackathons").document(eventId).collection("evaluations").document(id)
            .set(evaluation)
            .addOnCompleteListener { done(it.isSuccessful) }
    }
}
