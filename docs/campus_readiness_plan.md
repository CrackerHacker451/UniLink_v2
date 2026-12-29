# Newton's Lobby - Campus Readiness, Commercial Strategy & 6-Month Vision

## Section 1: Resolution of Flagged Issues & Safety Governance

### 1. Signup Restriction to Verified Newton Students
- **Client Enforcement**: `StudentSession.verify(user)` verifies user email verification and token custom claims (`nstEmail`). Unverified accounts are signed out immediately with user feedback.
- **Server Identity Blocking**: Firebase Auth blocking functions (`beforeUserCreated`, `beforeUserSignedIn`) execute `enrolled(user, db)` in `functions/enrollment.js`. Non-Newton roster emails or non-approved campus domains are blocked at the authentication gate before issuing session claims.
- **Database Rule Enforcement**: Security rules in `firestore.rules` and `storage.rules` enforce `request.auth.token.nstEmail == request.auth.token.email`, ensuring non-roster users cannot read or write campus documents or storage buckets.

### 2. Profile and Location Permissions
- **Granular Storage Permissions**: Configured for Android 13+ (API 33+) with `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, and `READ_MEDIA_AUDIO`. Legacy storage (`READ_EXTERNAL_STORAGE`) is restricted with `android:maxSdkVersion="32"`.
- **Location Permissions**: `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` are declared in `AndroidManifest.xml` and managed dynamically via `LocationHelper.kt` with user consent and fallbacks.

### 3. Installable Release & Review Builds
- **Release Build Variant**: Configured in `app/build.gradle.kts` (`./gradlew app:assembleCampusReview` or `./gradlew app:assembleRelease`).
- **Signing & APK Output**: Debug and production signing configs are isolated. Artifacts assemble cleanly to `app/build/outputs/apk/`.

### 4. Prominent Reporting, Blocking & Moderation Governance
- **Accessibility**: Available on user profiles (`ProfileActivity`), direct chat headers (`ChatActivity`), group chat settings (`ChatInfoActivity`), and the settings menu (`SettingsActivity` -> `ReportInbox` & `BlockedUsersActivity`).
- **Designated Report Handlers**:
  - **Handling Entity**: **Newton Student Safety & Campus Moderation Team**
  - **Team Lead**: **Laltesh Chaudhary** (Campus Safety Lead) & Designated Campus Safety Officers.
  - **Contact & Escalation**: `safety@newtonslobby.com` / `moderation@newtonslobby.com`.
  - **Service Level Agreement (SLA)**: All incoming student reports are triaged and reviewed within **24 hours**.

---

## Section 2: Feature Usage, Value Split & Commercial Monetization

### 1. Feature Usage Breakdown (Daily vs. Weekly Matrix)

| Feature | Primary Personas | Cadence | Key Value Provided |
| :--- | :--- | :--- | :--- |
| **Direct & Group Chat** | Undergraduates, Project Squads | **Daily** | Real-time campus communication, file sharing & read receipts |
| **Campus Doubt Board** | Undergraduates, TAs | **Daily** | Peer-to-peer Q&A for courses, homework help, and tutor responses |
| **Live Stage Broadcasts** | Club Officers, Event Hosts | **Daily / Bi-weekly** | Interactive live video streams, campus announcements & webinars |
| **Daily Reward Wheel** | Active Campus Members | **Daily** | Gamified engagement rewarding daily check-ins with UniCoins |
| **Resource Vault** | Students, Study Groups | **Weekly** | Shared repository for lecture notes, past exam papers, and code |
| **Hackathons & Squad Hub** | Developers, Designers, Hackers | **Weekly** | Team formation, project showcase, and hackathon registrations |
| **Campus Arena & Quiz** | General Students | **Weekly** | Friendly academic battles and skill leaderboard rankings |
| **Barter Block Marketplace**| Students | **Weekly** | Peer-to-peer campus marketplace for textbooks, gear, and dorm items |

### 2. Free vs. Paid (Pro Pass) Value Split

#### Free Tier (Core Campus Experience)
- Verified Newton student profile & badge
- Unlimited 1:1 and group messaging
- Access to public Resource Vault notes & Doubt Board Q&A
- Live Stage broadcast viewing
- 1x Daily Reward Wheel spin

#### Paid Tier ("Newton's Lobby Pro Pass 👑" @ $4.99/mo or ₹199/mo)
- **Incognito & Stealth Mode**: Browse campus profiles and student lists without leaving profile view traces.
- **AI Study Assistant**: Powered by Gemini API for automated note summarization, assignment help, and code debugging.
- **2x UniCoin Multiplier**: Double coin rewards on daily spins, doubt answers, and vault contributions.
- **High-Res Vault Storage**: Upload large project source archives and high-resolution PDF sets up to 500 MB per file.
- **Priority Squad Matchmaking**: Featured placement on Find Team & Hackathons Hub for team leads.

### 3. Commercial Product Strategy & Customer Value Proposition

#### Primary Public Product: "Newton's Lobby Pro Pass 👑" + "Campus Enterprise Suite"
1. **B2C Product (Student SaaS)**: **Newton's Lobby Pro Pass**
   - **Target Audience**: Ambitious undergraduates, CS/Engineering project builders, and academic overachievers.
   - **Why Customers Pay**: Instant access to AI tutoring, unlimited high-res vault storage, double reward accumulation, and stealth profile browsing.
2. **B2B Product (Campus Enterprise & Recruiter Portal)**: **Newton's Lobby Campus Sponsor Portal**
   - **Target Audience**: Enterprise recruiters, local campus businesses, and tech hackathon sponsors.
   - **Why Customers Pay**: Guaranteed reach to 100% verified student populations without spam; verified candidate skill telemetry from Hackathons Hub and Resource Vault contributions.

---

## Section 3: Six-Month Product Vision & Roadmap

```mermaid
gantt
    title Newton's Lobby - 6-Month Roadmap
    dateFormat  YYYY-MM-DD
    section Phase 1: Verification & Multi-Campus
    Pilot Hardening & Roster Verification  :m1, 2027-01-01, 30d
    Multi-University Onboarding Gateway   :m2, 2027-02-01, 30d
    section Phase 2: AI & Real-time Workspace
    AI Tutor & Document Summarizer        :m3, 2027-03-01, 30d
    Collaborative Whiteboard & Code Vault  :m4, 2027-04-01, 30d
    section Phase 3: Monetization & Expansion
    Pro Pass B2C & Recruiter B2B Launch    :m5, 2027-05-01, 30d
    Inter-Campus League & Public Scale     :m6, 2027-06-01, 30d
```

### Months 1–2: Roster Verification Hardening & Multi-Campus Onboarding
- Expand zero-trust roster verification (`enrolled()`) to support 10 initial university domains.
- Automate World ID liveness integration to prevent duplicate/bot accounts across multi-campus pilot partner sites.
- Harden student safety moderation SLA with automated toxic message filtering and 24-hour human moderation review.

### Months 3–4: Real-time AI Workspace & Vault Collaboration
- Launch embedded AI Study Assistant inside Resource Vault and Doubt Board.
- Enable real-time collaborative Markdown notes, whiteboards, and code sandboxes for student project squads.
- Implement audio/video breakout rooms inside Focus Rooms and Live Stage.

### Months 5–6: Commercial Monetization & Inter-Campus League
- Officially launch **Newton's Lobby Pro Pass 👑** subscription billing via Google Play Billing / Stripe.
- Open **Campus Recruiter Portal** for corporate sponsors seeking verified student developer talent.
- Launch **Inter-Campus Arena League**: Competitive multi-college hackathons, quiz duels, and project leaderboards.
