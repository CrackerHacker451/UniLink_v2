package com.example.unilink.hackathons.domain

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

enum class EventStatus { DRAFT, PUBLISHED, REGISTRATION_OPEN, LIVE, JUDGING, COMPLETED, ARCHIVED }
enum class EventMode { ONLINE, OFFLINE, HYBRID }
enum class EventRole { ORGANIZER, MENTOR, JUDGE, PARTICIPANT }
enum class RegistrationStatus { REGISTERED, WAITLISTED, CANCELLED, CHECKED_IN }
enum class TeamStatus { FORMING, READY, SUBMITTED, WITHDRAWN }
enum class SubmissionStatus { DRAFT, SUBMITTED, WITHDRAWN, LOCKED }
enum class EvaluationStatus { DRAFT, SUBMITTED, LOCKED }

data class HackathonEvent(
    var eventId: String = "",
    var title: String = "",
    var slug: String = "",
    var description: String = "",
    var organizerUid: String = "",
    var organizerUids: List<String> = emptyList(),
    var status: EventStatus = EventStatus.PUBLISHED,
    var mode: EventMode = EventMode.ONLINE,
    var timezone: String = "UTC",
    var venue: String? = null,
    var startsAt: Date? = null,
    var endsAt: Date? = null,
    var registrationOpensAt: Date? = null,
    var registrationClosesAt: Date? = null,
    var submissionDeadline: Date? = null,
    var minTeamSize: Int = 1,
    var maxTeamSize: Int = 4,
    var participantCap: Int = 500,
    var visibility: String = "public",
    var rulesVersion: String = "1.0",
    @ServerTimestamp var createdAt: Date? = null,
    @ServerTimestamp var updatedAt: Date? = null
)

data class HackathonRoleRecord(
    var uid: String = "",
    var role: EventRole = EventRole.PARTICIPANT,
    var status: String = "active",
    var assignedBy: String = "",
    @ServerTimestamp var assignedAt: Date? = null
)

data class HackathonTrack(
    var trackId: String = "",
    var name: String = "",
    var description: String = "",
    var prizeLabels: List<String> = emptyList(),
    var rubricId: String = ""
)

data class HackathonRegistrationRecord(
    var uid: String = "",
    var eventId: String = "",
    var status: RegistrationStatus = RegistrationStatus.REGISTERED,
    var teamId: String? = null,
    var registeredAt: Date? = null,
    var checkedInAt: Date? = null
)

data class HackathonTeamRecord(
    var teamId: String = "",
    var eventId: String = "",
    var name: String = "",
    var captainUid: String = "",
    var memberUids: List<String> = emptyList(),
    var trackId: String? = null,
    var status: TeamStatus = TeamStatus.FORMING,
    @ServerTimestamp var createdAt: Date? = null
)

data class HackathonSubmissionRecord(
    var teamId: String = "",
    var eventId: String = "",
    var projectId: String = "",
    var trackId: String = "",
    var title: String = "",
    var tagline: String = "",
    var problem: String = "",
    var solution: String = "",
    var techStack: List<String> = emptyList(),
    var repositoryUrl: String? = null,
    var demoUrl: String? = null,
    var videoUrl: String? = null,
    var status: SubmissionStatus = SubmissionStatus.SUBMITTED,
    var snapshotHash: String = "",
    @ServerTimestamp var submittedAt: Date? = null
)

data class RubricCriterion(
    var key: String = "",
    var label: String = "",
    var description: String = "",
    var weight: Double = 1.0,
    var maxScore: Int = 25
)

data class HackathonRubric(
    var rubricId: String = "",
    var title: String = "",
    var version: String = "1.0",
    var criteria: List<RubricCriterion> = emptyList()
)

data class HackathonEvaluationRecord(
    var evaluationId: String = "",
    var eventId: String = "",
    var judgeUid: String = "",
    var teamId: String = "",
    var criteriaScores: Map<String, Int> = emptyMap(),
    var feedback: String? = null,
    var totalScore: Double = 0.0,
    var status: EvaluationStatus = EvaluationStatus.SUBMITTED,
    @ServerTimestamp var submittedAt: Date? = null
)

data class HackathonResultRecord(
    var teamId: String = "",
    var eventId: String = "",
    var rank: Int? = null,
    var awardName: String = "",
    var publishedScore: Double = 0.0,
    @ServerTimestamp var publishedAt: Date? = null
)
