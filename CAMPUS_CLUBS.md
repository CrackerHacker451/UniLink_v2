# Campus Clubs

A Firebase-backed club workspace, separate from app-wide admin and general group chats. No additional paid backend needed. Club listings are visible to signed-in students after approval; internal announcements, events and discussions are restricted to active members (and platform admins for moderation).

## Roles and workflows

| Action | Owner | Club admin | Moderator | Member | Platform admin |
|---|---|---|---|---|---|
| Apply to host club | yes | any signed-in user | any signed-in user | any signed-in user | yes |
| Approve/reject club, suspend/restore | no | no | no | no | yes |
| Change description/join policy | yes | yes | no | no | no |
| Approve/reject ordinary member, remove/ban | yes | ordinary members only | no | no | yes |
| Promote/demote staff, reinstate banned member | yes | no | no | no | yes |
| Publish content, moderate discussion, view RSVPs | yes | yes | yes | no | yes |
| Edit/cancel other staff content | yes | yes | own content only | no | yes |
| Join, RSVP, discuss | yes | yes | yes | active members | only if member |
| Submit club report | yes for other clubs | yes | yes | signed-in visitor | yes |
| Review/resolve reports | no | no | no | no | yes |
| Archive own active club | yes | no | no | no | yes |

Owner role is implicit and immutable; only platform admins restore archived/suspended clubs. Names/category/campus are locked after approval. A rejected application may be edited and resubmitted by its owner. Ban/rejection cannot be self-reversed. Platform authority reuses the existing Firestore `isAdmin()` rule; no club role grants app-wide privileges. Platform review notes must not contain confidential details (the active club document is readable by signed-in users). Reports are separate and private. Changes store actor and server timestamp, but this is not a full immutable historical audit log.

## Setup and verification
1. Review the PR, build the debug app: `./gradlew assembleDebug`.
2. Run Firestore emulator security tests (Java and Firebase CLI required):
   `npm --prefix tests/clubs install`
   then from repo root:
   `firebase emulators:exec --only firestore --project demo-unilink-clubs "npm --prefix tests/clubs test"`.
3. Review Firestore rules and indexes against staging before deploying. `firebase deploy --only firestore:rules,firestore:indexes` on the intended project. Do not approve deletion of pre-existing production indexes; merge any existing index definitions before deploy. The Joined tab requires the clubMembers.uid collection-group index.
4. Open Home > Campus Clubs. Use test accounts for owner, platform admin, club admin, moderator, member, pending member and visitor. Submit a club, approve in Review (also accessible from existing Admin Dashboard), join, publish, RSVP, moderate messages and verify that unauthorized actions fail. Test suspension and restoration, leaving/rejoining, and role changes while screens are open.

## Scope and limits
This version has live directory/search over up to 100 loaded clubs, up to 200 loaded members/RSVPs, membership approvals, roles, announcements, event RSVP, private discussions and platform reports. It does not yet provide pagination, verified college affiliation, unique name reservations, ownership transfer, event seat limits, attendance check-in, file uploads, dues/payment collection, full audit history or background push fanout. The Netlify notification backend is unchanged. All club features require a signed-in account; college/campus is self-reported and platform reviewers must confirm affiliation separately. Free Firestore quotas apply. A club suspension hides its directory listing and freezes content and membership writes, though managers may still view membership records for administration. Do not deploy rules until emulator tests and Android compilation pass.

## Automated checks
The Campus Clubs validation workflow runs the Firestore emulator suite and Android debug build separately. Both should pass before merging or deploying. It uses a demo Firebase project for rules tests, not production credentials. Additional tests cover cross-club privilege isolation and loss of staff privileges after leaving a club.

## Clubs enhancements
Club staff may publish, edit and archive HTTPS resource links (no file storage or external permissions are provided by UniLink). The event list includes an upcoming filter and staff-recorded present/absent attendance after event start, limited to existing RSVPs. Students see only their own attendance. The roster supports server-side status filters and local name/ID search over up to 200 loaded results. Attendance is manual, not QR verified. An existing Projects screen binding error was fixed by restoring Hackathons and Team squads buttons.

## Membership cards, QR check-in and club finances
Members can display a QR containing their club/account IDs. Staff scan it, check the event RSVP and confirm identity in person before marking attendance; copied codes are possible. Managers can record INR income/expenses as integer paise, and void rather than overwrite entries. No payment processing. Insights and ledger totals are limited to loaded records. QR scanning requires camera access; test on a real device. Elections, certificates, official faculty verification, branding uploads and notification fanout remain separate future work.

## Open clubs (membership removed)
Approved clubs now allow signed-in, non-blocked users to read announcements, events, resources and discussions and RSVP without joining. This also makes existing club content accessible to those users; review existing sensitive content before deployment. The old membership documents are retained as access/role records so existing staff roles and bans remain effective. No join/leave, approval queue, Joined tab or membership QR is exposed in the app. Club managers assign staff or block accounts by Firebase UID. Attendance remains manual and RSVP-based; finance, attendance rosters and moderation controls remain restricted. This supersedes earlier membership-related instructions above. Deploy rules and rebuild together; no records are deleted.
