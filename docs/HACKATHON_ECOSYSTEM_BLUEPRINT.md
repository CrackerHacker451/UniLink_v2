# UniLink Full Hackathon Ecosystem — Technical Implementation Blueprint

> Status: Proposed implementation plan. This document describes a target design; it does not claim the features are implemented or load-tested.

## 1. Goals and non-goals

Build a complete hackathon operating system inside Newton's Lobby / UniLink while preserving the existing Android app, web companion, Firebase project, authentication flow, and current Team Squads records.

Primary workflows:
1. Discover and register for events.
2. Create or join teams.
3. Collaborate and receive mentorship.
4. Submit a project with evidence.
5. Assign judges and collect independent evaluations.
6. Publish results, certificates, and project showcases.
7. Provide organizers with event operations and analytics.

Non-goals for the initial release: replacing Firebase, migrating all general-purpose projects, moving core workflows on-chain, or making AI the final judge.

## 2. Verified repository baseline

Inspected the public repository `CrackerHacker451/UniLink_v2` on its `main` branch on 2027-01-01. Relevant facts:

- Android application is Kotlin-based, namespace/application ID `com.example.unilink`; it uses Firebase Auth, Firestore, Cloud Functions, Messaging, Storage, Crashlytics, App Check, WebRTC, Retrofit, Google AI, and Compose alongside existing ViewBinding/Fragments.
- README documents the web companion at `newtonslobby.com`, sharing Firebase project `uni-link-b7f2c` and Firebase UIDs with Android.
- README says current Team Squads uses canonical Firestore `projects/{projectId}`; it explicitly says new writes no longer mirror to `hl_teams` or `hackathon_teams`.
- Existing `Project` model has `ownerId`, `members`, `maxTeamSize`, `skillsRequired`, `tags`, `progress`, `status`, GitHub URL, and hackathon compatibility fields.
- `ProjectRepository` creates and lists `projects`. Its current listing code also fetches legacy `hackathon_teams` and `web_projects`; avoid adding another competing write path. Plan a separate cleanup/compatibility task for read consolidation.
- `firestore.rules` already uses default deny, verified-student token helpers and project rules. It contains older `hackathon_teams` paths with broad authenticated writes; do not use those for new features.
- `database.rules.json` currently gives any authenticated user read/write access to `signaling/{channelId}` and `chats/{chatId}`. This is not safe for new hackathon collaboration. Restrict membership, or keep hackathon data in Firestore and use existing chat service only after its rules are reviewed.
- `storage.rules` has project attachment paths tied to membership in `projects/{teamId}`; implement hackathon uploads under an event/team-scoped path with matching membership rules and type/size limits.
- `server/routes/api.mjs` is the existing Node server pattern for World ID routes; `server/package.json` uses Node >=20 and `server/README.md` says run Node 22.
- `functions/index.js` uses Firebase Functions v2, Admin SDK, callable functions and Firestore triggers. Extend this boundary for privileged operations rather than allowing clients to set trusted event roles or outcomes.
- Existing server tests run with `cd server && npm ci && npm test`; Functions tests run with `cd functions && npm ci && npm test`.
- `firestore.indexes.json` is the canonical index manifest.
- Android release build has guarded signing configuration; repository security notes say previously committed signing keystores/passwords must be treated as compromised and rotated as appropriate.

References:
- README: https://github.com/CrackerHacker451/UniLink_v2/blob/main/README.md
- Firestore rules: https://github.com/CrackerHacker451/UniLink_v2/blob/main/firestore.rules
- Realtime Database rules: https://github.com/CrackerHacker451/UniLink_v2/blob/main/database.rules.json
- Storage rules: https://github.com/CrackerHacker451/UniLink_v2/blob/main/storage.rules
- Project model: https://github.com/CrackerHacker451/UniLink_v2/blob/main/app/src/main/java/com/example/unilink/models/Project.kt
- Project repository: https://github.com/CrackerHacker451/UniLink_v2/blob/main/app/src/main/java/com/example/unilink/repository/ProjectRepository.kt
- Functions: https://github.com/CrackerHacker451/UniLink_v2/blob/main/functions/index.js
- World ID API server: https://github.com/CrackerHacker451/UniLink_v2/blob/main/server/routes/api.mjs
- Release security notes: https://github.com/CrackerHacker451/UniLink_v2/blob/main/SECURITY_RELEASE.md

## 3. Product roles and permission model

Use event-scoped roles; a user's global app role must not automatically grant judge/organizer privileges for every event.

- Participant: register, create/join a team, view public event data, work on own team, submit before deadline.
- Team captain: invite/remove members within policy, manage team metadata, submit on behalf of team, assign task responsibilities.
- Mentor: see assigned help requests and booked sessions; no access to private judge scores.
- Judge: see assigned projects, submit own evaluation, view their own evaluation history.
- Organizer: manage only events for which they are an organizer; create tracks, manage registrations, allocate judges, publish announcements and approve results.
- Platform admin: platform-wide administration, separated from event organizer permissions.

Authoritative assignments should be maintained in backend-controlled documents and never accepted from client-writable profile fields. Use custom claims only for coarse global privileges; use event role documents for per-event authorization.

## 4. Frontend information architecture

### Web companion (desktop-first organizer/judge, responsive participant)
Top navigation: Discover, My Hackathons, Teams, Projects, Mentors, Leaderboard, Profile.
Organizer-only: Organizer Console.
Judge-only: Judge Desk.

Screens:
1. Discover: search, filters (online/offline/hybrid, domain, date, college), event cards, status and registration deadline.
2. Event detail: overview, eligibility, tracks, schedule, prizes, sponsors, rules, FAQ, register CTA.
3. Registration wizard: profile confirmation, eligibility questions, consent, team preference, confirmation.
4. Team finder: create team, browse open teams, skill tags, join requests, invite links, team capacity.
5. Team workspace: team members/roles, task board, chat entry, files, repository links, milestones, mentor help request.
6. Submission editor: project story, track, tech stack, GitHub/demo/video URLs, screenshots, disclosures, autosaved draft and final submit.
7. Project showcase: public project page, team, media, README summary, demo and opt-in contact.
8. Leaderboard/results: published winners and award categories; no display of private judge notes.
9. Mentor directory and booking: profiles, expertise, slots, request queue and session feedback.
10. Participant portfolio: past events, projects, awards, verified certificates, privacy controls.
11. Organizer overview: registration funnel, check-in, team formation, pending requests, submission status and event health.
12. Event editor: draft/publish state, rules, tracks, dates, team size, caps, sponsors and schedule.
13. Registration operations: list/filter/export/check-in and waitlist.
14. Team operations: review team changes, merge/split only under policy, handle disputes.
15. Judge allocation: conflict declarations, assignment, coverage and workload balance.
16. Submission review: completeness, eligibility and plagiarism/integrity flags for human review.
17. Results approval: score aggregation, tie rules, moderation/audit trail, publish gate.
18. Announcements: targeted segments and scheduled communications.
19. Analytics: funnels, attendance, submission/mentor/judge SLAs, exports.
20. Moderation/support: reports, incident queue, audit log and appeals.

### Android app
Add a Hackathons entry to existing navigation without replacing the Home/Projects/Messages experiences:
- HackathonDiscoverFragment / Compose destination.
- HackathonDetailActivity or destination.
- Registration flow.
- TeamFinder destination reusing Projects/Team Squads components.
- HackathonTeamWorkspace destination.
- Submission screen with offline draft support.
- Event notifications via existing FCM service.
- Participant certificates/project portfolio.

Organizer and judge screens may be web-first initially; Android should provide responsive viewing and essential judging/operations only if organizers request it.

### UI states required on every screen
Loading skeleton, empty state with useful action, permission-denied state, offline/cached state, retryable error, deadline-closed state, and success confirmation. Avoid a blank screen when Firebase listeners fail. Provide keyboard/screen-reader labels and reduced-motion behavior.

## 5. Backend architecture

Keep Firebase as the system of record:
- Firebase Auth: existing account identity and verified-student eligibility.
- Firestore: events, membership, tracks, submissions, evaluation metadata, audit records.
- Cloud Functions v2: trusted state transitions and privileged writes.
- Cloud Storage: project media, submission attachments, certificates.
- FCM: announcements, reminders, assignment notifications.
- Realtime Database: presence/ephemeral signals only where existing safe rules permit; do not use broad authenticated write paths.
- Existing Node server: World ID and other server-only integrations; do not mix event domain logic into the World ID gate.

Recommended modules:
- `functions/hackathons/events.js`
- `functions/hackathons/registration.js`
- `functions/hackathons/teams.js`
- `functions/hackathons/submissions.js`
- `functions/hackathons/judging.js`
- `functions/hackathons/mentors.js`
- `functions/hackathons/certificates.js`
- `functions/hackathons/notifications.js`
- `functions/hackathons/audit.js`

Use callable functions for authenticated commands, scheduled functions for reminders/deadline transitions, triggers only for idempotent asynchronous side effects. For transactional commands, read all relevant documents before writes, use idempotency keys, validate event state and use server timestamps. Never trust client-provided role, score totals, registration counts, award result, certificate validity, or deadline.

## 6. Firestore schema proposal

Use event-scoped paths. All IDs are random Firestore IDs; never use user-provided names as document IDs.

```
hackathons/{eventId}
  fields: title, slug, description, organizerUid, organizerUids[],
          status[draft|published|registration_open|live|judging|completed|archived],
          mode[online|offline|hybrid], timezone, venue?, startsAt, endsAt,
          registrationOpensAt, registrationClosesAt, submissionDeadline,
          minTeamSize, maxTeamSize, participantCap, visibility,
          rulesVersion, publishedAt, createdAt, updatedAt

hackathons/{eventId}/roles/{uid}
  role[organizer|mentor|judge|participant], status[active|revoked],
  assignedBy, assignedAt

hackathons/{eventId}/tracks/{trackId}
  name, description, eligibility, prizeLabels[], maxSubmissions,
  rubricId, status, createdAt

hackathons/{eventId}/registrations/{uid}
  uid, status[registered|waitlisted|cancelled|checked_in],
  teamId?, registrationAnswers, consentVersion,
  registeredAt, checkedInAt?, checkInActor?

hackathons/{eventId}/teams/{teamId}
  projectId, name, captainUid, memberUids[], pendingMemberUids[],
  maxSize, trackId?, status[forming|ready|submitted|withdrawn],
  createdAt, updatedAt

hackathons/{eventId}/teamInvites/{inviteId}
  teamId, invitedUid, createdBy, status[pending|accepted|declined|expired],
  expiresAt, createdAt

hackathons/{eventId}/tasks/{taskId}
  teamId, title, description, assigneeUids[], status,
  dueAt?, createdBy, updatedAt

hackathons/{eventId}/submissions/{teamId}
  teamId, projectId, trackId, title, tagline, problem, solution,
  techStack[], repositoryUrl?, demoUrl?, videoUrl?, mediaPaths[],
  disclosures, draftVersion, status[draft|submitted|withdrawn|locked],
  submittedBy, submittedAt, snapshotHash, createdAt, updatedAt

hackathons/{eventId}/rubrics/{rubricId}
  title, version, criteria:[{key,label,description,weight,maxScore}],
  publishedAt, locked

hackathons/{eventId}/judgeAssignments/{assignmentId}
  judgeUid, teamId, trackId, status[assigned|started|submitted|recused],
  conflictDeclared, assignedAt

hackathons/{eventId}/evaluations/{evaluationId}
  judgeUid, teamId, assignmentId, rubricVersion,
  criteriaScores:{criterionKey:number}, feedback,
  totalScore, status[draft|submitted|locked],
  submittedAt, updatedAt

hackathons/{eventId}/mentorProfiles/{uid}
  expertise[], bio, availability, status

hackathons/{eventId}/mentorRequests/{requestId}
  teamId, requesterUid, topic, description,
  status[open|accepted|scheduled|completed|cancelled],
  mentorUid?, createdAt, scheduledAt?, completedAt?

hackathons/{eventId}/announcements/{announcementId}
  title, body, audience, publishedBy, publishAt, publishedAt

hackathons/{eventId}/checkins/{uid}
  checkedInAt, checkedInBy, method, eventId

hackathons/{eventId}/results/{teamId}
  awardId, rank?, publishedScore?, publishedAt, approvedBy

hackathons/{eventId}/certificates/{certificateId}
  uid, teamId?, type, templateVersion, issuedAt,
  verificationCodeHash, revokedAt?, storagePath

hackathons/{eventId}/auditLogs/{logId}
  actorUid, action, targetType, targetId, requestId,
  beforeHash?, afterHash?, reason?, createdAt

projects/{projectId}
  existing canonical Team Squads project
  add optional hackathonEventId, hackathonTeamId and trackId
  only after compatibility/rules validation; do not create duplicate
  project records or write legacy hackathon_teams.

users/{uid}/... existing canonical profile, unchanged.
```

Denormalize small read-only display fields (event title, team name, member display names) only where needed. Treat copies as snapshots, not authorization sources. Never store full private evaluation notes in public result documents. Store only hashes or non-sensitive references in audit records; minimize personal data.

## 7. Security rules strategy

Prefer Firestore client access for simple, participant-owned reads/updates with strict field allowlists; use callable Functions for all privileged and multi-document transitions.

Core rule helpers (illustrative; adapt to the existing helpers and test in Emulator Suite):
```javascript
function signedStudent() {
  return request.auth != null
    && request.auth.token.email_verified == true
    && request.auth.token.get('nstEmail', '') != ''
    && request.auth.token.nstEmail == request.auth.token.email;
}
function eventRole(eventId, role) {
  return signedStudent()
    && exists(/databases/$(database)/documents/hackathons/$(eventId)/roles/$(request.auth.uid))
    && get(/databases/$(database)/documents/hackathons/$(eventId)/roles/$(request.auth.uid)).data.role == role
    && get(/databases/$(database)/documents/hackathons/$(eventId)/roles/$(request.auth.uid)).data.status == 'active';
}
function isTeamMember(eventId, teamId) {
  return signedStudent()
    && exists(/databases/$(database)/documents/hackathons/$(eventId)/teams/$(teamId))
    && request.auth.uid in get(/databases/$(database)/documents/hackathons/$(eventId)/teams/$(teamId)).data.memberUids;
}
match /hackathons/{eventId} {
  allow get, list: if resource.data.visibility == 'public' && resource.data.status != 'draft'
    || eventRole(eventId, 'organizer');
  // Event creation, status, dates, role assignment and counters: backend only.
  allow create, update, delete: if false;

  match /roles/{uid} {
    allow read: if request.auth.uid == uid || eventRole(eventId, 'organizer');
    allow write: if false;
  }
  match /registrations/{uid} {
    allow read: if request.auth.uid == uid || eventRole(eventId, 'organizer');
    allow create, update, delete: if false; // callable functions
  }
  match /teams/{teamId} {
    allow read: if isTeamMember(eventId, teamId) || resource.data.visibility == 'public'
      || eventRole(eventId, 'organizer');
    allow write: if false; // join/leave/invite operations via transaction function
  }
  match /submissions/{teamId} {
    allow read: if isTeamMember(eventId, teamId) || eventRole(eventId, 'judge')
      || eventRole(eventId, 'organizer');
    allow write: if false; // callable functions enforce deadline and snapshot
  }
  match /evaluations/{evaluationId} {
    allow read: if signedStudent()
      && resource.data.judgeUid == request.auth.uid;
    allow write: if false; // judge submit function validates assignment
  }
  match /auditLogs/{logId} {
    allow read: if eventRole(eventId, 'organizer');
    allow write: if false;
  }
}
```

Important: the illustration uses functions that access fixed documents; ensure rule document-access limits are respected and avoid repeated get calls. Firestore rules are not filters: list queries must be constrained so all returned documents meet the rule. Add explicit rules for public result documents, announcements, mentor requests, tasks and certificates. Do not paste this snippet over the existing 55 KB rules file; merge deliberately.

Realtime Database:
- Keep root `.read` and `.write` false.
- Remove broad `auth != null` access from `signaling/$channelId` and `chats/$chatId`.
- Prefer Firestore chat membership validation or per-call participant ACLs established by server, not client-created signaling IDs.
- Limit presence read/write to necessary scope and validate user UID.
Storage:
- `hackathons/{eventId}/submissions/{teamId}/{uid}/{fileId}`: only active team members can upload before deadline; enforce owner, membership, MIME allowlist, size, object count and metadata checks.
- `hackathons/{eventId}/certificates/{uid}/{certificateId}.pdf`: server-write only; user can read own certificate, public verification endpoint exposes only minimal verified fields.
- Deny list by default; do not trust MIME metadata alone for dangerous formats. Consider server-side content inspection for uploads.
- Ensure deletes are restricted to uploader or event organizer where allowed.

Security acceptance tests:
- participant cannot set role, registration status, team owner, evaluation score, total score, rank, published result or certificate status.
- judge can read assigned submission and write only own evaluation through function.
- judge cannot read another judge's evaluation.
- unassigned judge cannot access submission.
- former team member loses access after removal.
- member from event A cannot read event B private records.
- unauthenticated user cannot read private data.
- event owner cannot self-assign judge role from a client.
- expired event invite and duplicate requests cannot mutate membership.

## 8. API / callable function contracts

Use namespaced Cloud Functions v2 callable functions. Require Firebase Auth; require App Check in production; validate payload schema, max sizes and idempotency key.

| Function | Input | Result / behavior |
|---|---|---|
| `createHackathon` | title, description, dates, mode, timezone, team limits | draft event + organizer role |
| `publishHackathon` | eventId, idempotencyKey | validate required fields; set published |
| `setRegistrationState` | eventId, open/close | organizer-only event state change |
| `registerForHackathon` | eventId, answers, consentVersion, idempotencyKey | registered or waitlisted |
| `cancelRegistration` | eventId, idempotencyKey | policy-checked cancellation |
| `createHackathonTeam` | eventId, projectId?, name, trackId? | create event-team linked to canonical project |
| `requestTeamJoin` | eventId, teamId, idempotencyKey | pending request |
| `respondTeamInvite` | eventId, inviteId, accept | atomic membership/capacity check |
| `leaveHackathonTeam` | eventId, teamId | rules for captain transfer/minimum size |
| `assignEventRole` | eventId, uid, role | organizer-only, audit write |
| `submitHackathonProject` | eventId, teamId, submissionPayload, idempotencyKey | deadline-checked snapshot and hash |
| `withdrawSubmission` | eventId, teamId, reason | policy-controlled, audit |
| `assignJudges` | eventId, assignments[] | conflict and load checks |
| `declareJudgeConflict` | eventId, assignmentId, reason | recuse and reassign |
| `saveEvaluationDraft` | eventId, assignmentId, scores, feedback | judge-owned draft |
| `submitEvaluation` | eventId, assignmentId, rubricVersion, idempotencyKey | validate and lock judge score |
| `calculateResults` | eventId | backend-only deterministic aggregation |
| `approveResults` | eventId, resultVersion | second-person approval recommended |
| `publishResults` | eventId, resultVersion | public result snapshot |
| `createMentorRequest` | eventId, teamId, topic, description | queue request |
| `acceptMentorRequest` | eventId, requestId, slot | mentor assignment |
| `issueCertificates` | eventId, type, recipientUids[] | idempotent batch issuance |
| `verifyCertificate` | verificationCode | minimal valid/revoked response |
| `publishAnnouncement` | eventId, content, audience, schedule | queued FCM fan-out |

Return standard errors: unauthenticated, permission-denied, invalid-argument, failed-precondition, already-exists, resource-exhausted, deadline-exceeded, unavailable, internal. Never return stack traces, tokens, proof payloads or private evaluation content.

## 9. Critical workflows

### Event creation and registration
1. Organizer creates draft.
2. Backend validates organizer permission and writes role + event.
3. Organizer publishes; backend validates dates, rules, rubric and tracks.
4. Participant views only published event.
5. Registration callable verifies eligibility, capacity and time window inside transaction.
6. If capacity reached, record waitlist entry and stable queue position.
7. Confirmation is idempotent; duplicate taps do not create duplicate registrations.

### Team creation and membership
1. Participant registers.
2. Participant creates team via function, optionally linking an existing `projects/{projectId}`.
3. Function checks project owner, event registration, track and capacity.
4. Invites are random, expiring, single-use IDs; do not expose broad invite secrets in analytics.
5. Accept invite in a transaction; recheck capacity and registration at acceptance time.
6. Maintain both event-team and project membership consistently in a single trusted transaction or outbox/saga with reconciliation. Do not make client writes to membership arrays.
7. Team captain transfer and member removal are explicit, audited operations.

### Submission
1. Team drafts save with version and autosave debounce.
2. Validate repository/demo URLs and media paths.
3. Final submit checks team status, track, registration, event deadline and all required fields server-side.
4. Create immutable submission snapshot and hash; return timestamp and receipt ID.
5. A repeat request with same idempotency key returns same receipt.
6. After deadline no edits; approved organizer reopening creates new audited version and reason.
7. A submission should never depend on AI service availability.

### Judging
1. Organizers publish rubric before event launch.
2. Judges declare conflicts before allocation.
3. Function assigns projects and prevents same judge/team conflicts.
4. Judge sees only assigned projects, rubric, submitted snapshot and own draft.
5. Submission locks scores on deadline; each judge submits independently.
6. Backend verifies criterion keys, range, weights and rubric version.
7. Result calculation is deterministic; define missing-score and tie policy in event rules.
8. Two-person approval before publication; audit any override.
9. Public result document contains only intended display fields.

### Certificates and portfolio
1. Generate certificate IDs and PDF on backend.
2. Store PDF under server-only Storage path.
3. Store verification code hash; never put raw code in logs.
4. Verification endpoint returns valid/invalid/revoked, recipient display name only if consented, event title, type and issue date.
5. Allow user to hide event/project from public portfolio.

## 10. Suggested repository changes

Do not rename or replace existing core modules. Add a feature package and repositories:
```
app/src/main/java/com/example/unilink/
  hackathons/
    data/
      HackathonDtos.kt
      HackathonRepository.kt
      HackathonFunctions.kt
      HackathonStorage.kt
    domain/
      HackathonModels.kt
      HackathonUseCases.kt
      HackathonValidators.kt
    ui/
      discover/HackathonDiscoverFragment.kt
      detail/HackathonDetailFragment.kt
      registration/HackathonRegistrationFragment.kt
      teams/HackathonTeamFragment.kt
      workspace/HackathonWorkspaceFragment.kt
      submission/HackathonSubmissionFragment.kt
      portfolio/ProjectShowcaseFragment.kt
      judge/JudgeDeskFragment.kt (phase 2)
      organizer/OrganizerConsoleFragment.kt (phase 2)
    notifications/HackathonNotificationRouter.kt

functions/
  hackathons/
    events.js
    registration.js
    teams.js
    submissions.js
    judging.js
    mentors.js
    certificates.js
    audit.js
    validators.js
    idempotency.js
    *.test.js

tests/
  firestore.rules.test.js
  storage.rules.test.js
  hackathons/
    registration.test.js
    team-capacity.test.js
    submission-deadline.test.js
    judging-access.test.js

docs/
  HACKATHON_ECOSYSTEM_BLUEPRINT.md (this document)
```

For web companion, if it stays as the current single HTML app, isolate hackathon code in separate JS modules and keep API calls in a repository/service layer. Prefer a gradual migration to the web stack already used by the website repository rather than growing a giant inline script. Reuse its Firebase Auth initialization; do not create a second user identity store.

## 11. Development roadmap and definition of done

### Phase 0 — safety and foundations (P0)
- Audit all current rules that cover `projects`, `hackathon_teams`, `chats`, `signaling` and user roles.
- Lock down broad RTDB chat/signaling reads and writes before launching hackathon messaging.
- Rotate historically exposed signing credentials as described in SECURITY_RELEASE.md; verify release key lineage.
- Confirm App Check enforcement rollout and staging behavior.
- Add Emulator Suite configuration and test fixtures.
- Add production monitoring, budget alerts and backup/restore runbook.
- Define event states, roles, data retention, consent text, tie policy, appeal process.

### Phase 1 — hackathon MVP
- Discover, detail, create event, register/waitlist/cancel.
- Team create/invite/join/leave with transactional capacity enforcement.
- Organizer participant roster and CSV export.
- Submission draft, autosave, final lock and receipt.
- Judge assignment, rubric and score submissions.
- Results approval/publish and certificates.
- Android participant flow and responsive web admin/judge desk.

Definition of done: full happy path works on Android + web; permission matrix tests pass; no duplicate registration/member/submission/evaluation under retries; deadline enforced by server; event organizer can export data.

### Phase 2 — collaboration
- Task board, team activity feed, project repository link.
- Mentor profiles, help queue and bookings.
- FCM announcements/reminders.
- Submission attachments and project gallery.
- Support and moderation process.

### Phase 3 — intelligence and growth
- Skill-based team matching (recommendation only; users choose).
- AI co-pilot with quotas, privacy notice, service timeout and fallback.
- Integrity flags with human review and appeals.
- Public project portfolio, opt-in recruiter access.
- Analytics and multi-college event network.

## 12. Test strategy

### Unit tests
- Date windows/time zones, DST, open/close boundary.
- Rubric weights, score ranges and tie computation.
- Team capacity and captain transfer.
- Idempotency key behavior.
- Invite expiry and duplicate acceptance.
- Registration caps and waitlist promotion.
- Certificate validation and revocation.
- URL and payload validators.

### Firebase Emulator Suite integration tests
- Firestore rules: every role × every collection × read/create/update/delete.
- Storage: membership, file size, MIME, cross-event isolation.
- Functions: transactions, retries, concurrent registrations, capacity races.
- FCM: audience fan-out and dedupe.
- Test with real token claims shape from the existing sign-in blocking hook.

### Android tests
- ViewModel/use-case unit tests.
- Repository fake/emulator tests.
- Navigation/deep-link route tests.
- Registration/submission UI instrumentation.
- Network loss while saving draft.
- Process death and resume.
- Low-memory and Android API/device matrix.
- TalkBack, font scaling, landscape and dark/light themes.

### Web tests
- Component tests for form validation and screen state.
- End-to-end Playwright flows for participant, captain, organizer and judge.
- Cross-browser responsive checks.
- Keyboard-only and screen-reader checks.
- Auth expiry and stale page permission tests.

### Performance/load tests
Model actual event traffic, not only raw HTTP requests:
- 50 concurrent users smoke.
- 100 normal traffic.
- 250 busy period.
- 500 target concurrency.
- 1,000 stress/capacity exploration.
Workloads: browse event, registration, join team, open workspace, save draft, upload media, submit, judge evaluation, load results.
Record P50/P95/P99 latency, success ratio, Firebase reads/writes, function duration/concurrency, queue lag, storage throughput, cost per active user, and mobile crash-free sessions.
Use staging project with synthetic data, ramp gradually, include burst traffic at registration opening and submission deadline. Do not load test production without explicit change window and budget controls.

### Launch gates
- All rules-negative tests pass.
- No high/critical dependency or secret scan findings unresolved.
- Backup restore rehearsed.
- Registration, team membership, final submission and judging flows tested under concurrent retries.
- P95 latency and error budgets meet agreed objectives.
- Rollback tested.
- Incident contact and status updates ready.

## 13. Initial SLOs (targets, not guarantees)

Start with:
- 99.9% availability for event discover/registration/submission APIs over a calendar month.
- ≥99.9% successful critical workflow operations, excluding user validation errors.
- P95 callable response <500 ms for non-upload operations (regional and payload dependent).
- 0 lost acknowledged final submissions.
- 0 unauthorized reads/writes in permission regression suite.
- Notification delivery target measured separately (for example 95% within 30 seconds); do not promise push delivery.
- Crash-free Android sessions ≥99.5%.

Define an error budget, alert on burn rate, freeze risky releases during live events, and maintain a manual fallback for check-in/submission exports.

## 14. Capacity and cost

No real user capacity is established by repository inspection alone. Do not market an exact capacity until measured. A proposed initial load-test envelope is 500 concurrent users with 1,000 as a stress exploration target, not a capacity claim. Measure listeners per user, reads/writes per workflow, uploaded media volume, and Functions invocations. Avoid one global event document counter updated by every registration; use transactionally partitioned counters or controlled sharded counters if contention is observed. Paginate all lists, avoid unbounded listeners, cache public event metadata, and separate high-volume ephemeral presence from event records.

Before launch, model Firebase billing for Firestore ops, Storage egress, Functions invocations and FCM. Set budgets/alerts and event-level quotas for media/AI usage.

## 15. Operational/security checklist

- Least privilege for organizer/judge roles; all changes audited.
- No client writes to privileged fields or final states.
- App Check + verified student token enforcement.
- No secrets, keystores, service account JSON or signing keys in repo or APK.
- Rotate exposed credentials, inspect Git history and CI logs.
- Rate-limit registration, invite, mentor request, AI and upload endpoints.
- Use signed/validated URLs; restrict uploads to expected content.
- Keep PII and judge feedback private; define deletion/retention and consent.
- Backup Firestore and Storage metadata; test restore.
- Establish event-day freeze and incident runbook.
- Keep AI, Web3, GitHub and video dependencies optional; core registration/submission/judging must work without them.

## 16. Recommended immediate sprint (first 10 engineering tickets)

1. Write role/collection permission matrix and threat model.
2. Add Firebase Emulator Suite tests against existing rules.
3. Restrict RTDB `signaling` and `chats` paths to server-established participants; verify Android legacy flows.
4. Add event schema + indexes and read-only discovery screen.
5. Implement create/publish event callable with event-scoped organizer role.
6. Implement registration + waitlist transactional callable and idempotency.
7. Implement event-team membership functions linked to existing canonical `projects/{projectId}`.
8. Implement submission draft/final-submit workflow, immutable snapshot and deadline check.
9. Implement judge allocation, conflict-of-interest and individual score submit.
10. Add cross-client E2E happy path, load test script and release gate.

## 17. Decision log / open design decisions

Before coding, confirm:
- Whether one participant can register for multiple tracks or only one.
- Whether teams can include members from different colleges.
- Whether team formation closes at event start.
- Whether judges may see team identity or only anonymized project snapshots.
- Whether judges score each criterion once or can revise until a lock time.
- Tie-break and appeal process.
- Maximum upload sizes and video hosting choice.
- Public portfolio defaults and recruiter visibility consent.
- Retention period for registrations, judging evidence and moderation reports.

These are policy decisions; make them configurable at event level where practical.
