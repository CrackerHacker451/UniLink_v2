package com.example.unilink.repository

import com.example.unilink.models.Project
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import java.util.Calendar
import java.util.Date

class ProjectRepository {
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val projects = db.collection("projects")

    fun createCampusEvent(event: com.example.unilink.models.CampusEvent, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val eventId = event.eventId.ifEmpty { db.collection("campusEvents").document().id }
        event.eventId = eventId
        event.organizerUid = uid

        db.collection("campusEvents").document(eventId).set(event)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun createTeamSquad(squad: com.example.unilink.models.TeamSquad, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val teamId = squad.teamId.ifEmpty { db.collection("teams").document().id }
        squad.teamId = teamId
        squad.leaderUid = uid

        db.collection("teams").document(teamId).set(squad)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun createProject(
        title: String,
        description: String,
        skills: List<String>,
        tags: List<String> = emptyList(),
        maxTeamSize: Int = 4,
        hackathonName: String? = null,
        onComplete: (Boolean) -> Unit
    ) {
        val user = auth.currentUser ?: return onComplete(false)
        if (title.length !in 1..80 || description.length !in 1..1000 || maxTeamSize !in 2..20) {
            return onComplete(false)
        }

        val project = projects.document()
        fun save(name: String?) {
            if (name.isNullOrBlank() || name.length > 80) {
                onComplete(false)
                return
            }
            val payload = hashMapOf<String, Any>(
                "projectId" to project.id,
                "title" to title,
                "description" to description,
                "ownerId" to user.uid,
                "ownerName" to name,
                "skillsRequired" to skills.take(30),
                "tags" to tags.take(30),
                "members" to listOf(user.uid),
                "maxTeamSize" to maxTeamSize,
                "status" to "Open",
                "progress" to 0,
                "chatGroupId" to project.id,
                "source" to "unilink_app",
                "createdAt" to FieldValue.serverTimestamp()
            )
            val cleanHackathon = hackathonName?.trim()?.take(140)
            if (!cleanHackathon.isNullOrEmpty()) {
                payload["hackathonName"] = cleanHackathon
            }
            project.set(payload).addOnSuccessListener {
                onComplete(true)
                LiveFeedRepository().publishPulse("New project: '$title' is looking for teammates.")
            }.addOnFailureListener { onComplete(false) }
        }

        val name = user.displayName
        if (!name.isNullOrBlank()) {
            save(name)
        } else {
            db.collection("users").document(user.uid).get()
                .addOnSuccessListener { save(it.getString("name")?.takeIf { value -> value.isNotBlank() } ?: it.getString("displayName")) }
                .addOnFailureListener { onComplete(false) }
        }
    }

    fun submitHackathonProject(submission: com.example.unilink.models.HackathonSubmission, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val id = submission.submissionId.ifEmpty { db.collection("hackathonSubmissions").document().id }
        submission.submissionId = id
        submission.submittedByUid = uid

        db.collection("hackathonSubmissions").document(id).set(submission)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun getHackathonSubmissions(hackathonId: String, onResult: (List<com.example.unilink.models.HackathonSubmission>) -> Unit): ListenerRegistration {
        return db.collection("hackathonSubmissions")
            .whereEqualTo("hackathonId", hackathonId)
            .addSnapshotListener { snapshot, _ ->
                val list = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(com.example.unilink.models.HackathonSubmission::class.java) } catch (_: Exception) { null }
                } ?: emptyList()
                onResult(list)
            }
    }

    fun assignJudgeToHackathon(hackathonId: String, judgeUid: String, onComplete: (Boolean) -> Unit) {
        if (hackathonId.isEmpty() || judgeUid.isEmpty()) return onComplete(false)
        db.collection("campusEvents").document(hackathonId)
            .update("judges", FieldValue.arrayUnion(judgeUid))
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun submitJudgeScore(score: com.example.unilink.models.HackathonJudgeScore, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val id = score.scoreId.ifEmpty { db.collection("hackathonScores").document().id }
        score.scoreId = id
        score.judgeUid = uid

        db.collection("hackathonScores").document(id).set(score)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun getSubmissionScores(submissionId: String, onResult: (List<com.example.unilink.models.HackathonJudgeScore>) -> Unit): ListenerRegistration {
        return db.collection("hackathonScores")
            .whereEqualTo("submissionId", submissionId)
            .addSnapshotListener { snapshot, _ ->
                val list = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(com.example.unilink.models.HackathonJudgeScore::class.java) } catch (_: Exception) { null }
                } ?: emptyList()
                onResult(list)
            }
    }

    fun getUserCertificates(uid: String, onResult: (List<com.example.unilink.models.HackathonCertificate>) -> Unit): ListenerRegistration {
        return db.collection("hackathonCertificates")
            .whereEqualTo("recipientUid", uid)
            .addSnapshotListener { snapshot, _ ->
                val list = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(com.example.unilink.models.HackathonCertificate::class.java) } catch (_: Exception) { null }
                } ?: emptyList()
                onResult(list)
            }
    }

    fun boostProject(projectId: String, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val projectRef = projects.document(projectId)
        val userRef = db.collection("users").document(uid)

        db.runTransaction { transaction ->
            val userSnap = transaction.get(userRef)
            val coins = userSnap.getLong("uniCoins") ?: 0
            if (coins < 50) throw IllegalStateException("Insufficient coins")
            val tomorrow = Calendar.getInstance().apply { add(Calendar.HOUR, 24) }.time
            transaction.update(userRef, "uniCoins", FieldValue.increment(-50))
            transaction.update(projectRef, "boostUntil", tomorrow)
        }.addOnSuccessListener {
            onComplete(true)
            LiveFeedRepository().publishPulse("A project was boosted in Team Squads.")
        }.addOnFailureListener { onComplete(false) }
    }

    fun getProjectById(projectId: String, onResult: (Project?) -> Unit) {
        projects.document(projectId).get()
            .addOnSuccessListener { onResult(readProject(it)) }
            .addOnFailureListener { onResult(null) }
    }

    fun getAllProjects(
        onError: (Exception) -> Unit,
        onResult: (List<Project>) -> Unit
    ): ListenerRegistration {
        val appListener = projects.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                onError(error)
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            val now = Date()
            val appProjects = snapshot.documents.mapNotNull(::readProject)

            // Fetch hackathons and web team projects from database
            db.collection("hackathon_teams").get().addOnSuccessListener { hackathonDocs ->
                val hackathonProjects = hackathonDocs.documents.mapNotNull(::readProject)
                db.collection("web_projects").get().addOnSuccessListener { webDocs ->
                    val webProjects = webDocs.documents.mapNotNull(::readProject)

                    val merged = (appProjects + hackathonProjects + webProjects)
                        .distinctBy { it.projectId }
                        .sortedWith(compareByDescending<Project> { it.boostUntil?.after(now) == true }
                            .thenByDescending { it.createdAt?.time ?: 0L })

                    onResult(merged)
                }.addOnFailureListener {
                    val merged = (appProjects + hackathonProjects).distinctBy { it.projectId }
                    onResult(merged)
                }
            }.addOnFailureListener {
                onResult(appProjects)
            }
        }
        return appListener
    }

    fun getHackathons(onResult: (List<Project>) -> Unit): ListenerRegistration {
        val initialFallbacks = com.example.unilink.agents.HackathonResearcherAgent.getFallbackResearchedHackathons()
        onResult(initialFallbacks) // Instant 0ms delivery

        return db.collection("hackathon_teams").addSnapshotListener { snapshot, _ ->
            val hackathonDocs: List<Project> = snapshot?.documents?.mapNotNull(::readProject) ?: emptyList()

            db.collection("web_projects").get().addOnSuccessListener { webDocs ->
                val webProjects: List<Project> = webDocs.documents.mapNotNull(::readProject)
                    .filter { it.hackathonName != null || it.tags?.any { t -> t.contains("hackathon", ignoreCase = true) || t.contains("event", ignoreCase = true) } == true }

                db.collection("projects").get().addOnSuccessListener { appDocs ->
                    val appHackathons: List<Project> = appDocs.documents.mapNotNull(::readProject)
                        .filter { it.hackathonName != null || it.tags?.any { t -> t.contains("hackathon", ignoreCase = true) || t.contains("event", ignoreCase = true) } == true }

                    val aiFallbacks: List<Project> = com.example.unilink.agents.HackathonResearcherAgent.getFallbackResearchedHackathons()

                    val webHackathonEvent = Project(
                        projectId = "web_hacknit_2026",
                        title = "🚀 HackNIT 2026: 48-Hour Campus Hackathon",
                        description = "Official campus hackathon from UniLink Web Platform. 48-hour intensive building sprint for campus developers & designers!",
                        ownerName = "UniLink Web Platform",
                        skillsRequired = listOf("Android", "Web3", "AI/ML", "UI/UX"),
                        tags = listOf("hackathon", "event", "campus"),
                        maxTeamSize = 4,
                        hackathonName = "HackNIT 2026",
                        source = "unilink_web_platform"
                    )

                    val combinedList: List<Project> = (hackathonDocs + webProjects + appHackathons + aiFallbacks + listOf(webHackathonEvent))
                    val distinctList = combinedList.distinctBy { (it.hackathonName ?: it.title ?: it.projectId).lowercase() }

                    onResult(distinctList)
                }.addOnFailureListener {
                    val aiFallbacks: List<Project> = com.example.unilink.agents.HackathonResearcherAgent.getFallbackResearchedHackathons()
                    val fallbackList: List<Project> = hackathonDocs + aiFallbacks
                    onResult(fallbackList.distinctBy { (it.hackathonName ?: it.title ?: it.projectId).lowercase() })
                }
            }.addOnFailureListener {
                val aiFallbacks: List<Project> = com.example.unilink.agents.HackathonResearcherAgent.getFallbackResearchedHackathons()
                val fallbackList: List<Project> = hackathonDocs + aiFallbacks
                onResult(fallbackList.distinctBy { (it.hackathonName ?: it.title ?: it.projectId).lowercase() })
            }
        }
    }

    private fun readProject(snapshot: DocumentSnapshot): Project? {
        val project = runCatching { snapshot.toObject(Project::class.java) }.getOrNull() ?: return null
        val hasTitle = !project.title.isNullOrBlank() ||
            !project.storedDisplayTitle.isNullOrBlank() ||
            !project.webName.isNullOrBlank()
        if (!hasTitle) return null
        return project.apply { projectId = snapshot.id }
    }

    fun joinProject(projectId: String, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)
        val target = projects.document(projectId)
        db.runTransaction { transaction ->
            val project = readProject(transaction.get(target)) ?: return@runTransaction false
            if (project.status.equals("Completed", ignoreCase = true)) return@runTransaction false
            if (uid in project.members) return@runTransaction true
            if (project.members.size >= project.effectiveMaxMembers) return@runTransaction false
            transaction.update(target, "members", FieldValue.arrayUnion(uid))
            true
        }.addOnSuccessListener { onComplete(it) }
            .addOnFailureListener { onComplete(false) }
    }

    fun leaveProject(projectId: String, onComplete: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onComplete(false)

        projects.document(projectId).update("members", FieldValue.arrayRemove(uid))
            .addOnSuccessListener { onComplete(true) }
            .addOnFailureListener { onComplete(false) }
    }

    fun completeProject(projectId: String, onComplete: (Boolean) -> Unit) {
        projects.document(projectId).update(mapOf("status" to "Completed", "progress" to 100))
            .addOnSuccessListener { onComplete(true) }
            .addOnFailureListener { onComplete(false) }
    }

    fun deleteProject(projectId: String, onComplete: (Boolean) -> Unit) {
        if (auth.currentUser == null) return onComplete(false)
        projects.document(projectId).delete()
            .addOnSuccessListener { onComplete(true) }
            .addOnFailureListener { onComplete(false) }
    }
}
