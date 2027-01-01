# Maintaining the Hackathons screen

The Android screen combines three sources. Project teams and AI suggestions cannot publish official events.

| Source | Who updates it | What appears |
| --- | --- | --- |
| Campus | An authorized operator using a trusted backend or Firebase console | Up to 150 published Hackathon records ordered by end time, with a live Firestore listener |
| India | A scheduled daily web search at 06:30 IST checks [organizer schedules on Devfolio](https://devfolio.co/hackathons) and updates the hackathon-feed branch copy of [hackathons.json](../app/src/main/assets/hackathons.json) | The release snapshot of this public file ships with Android for first launch. The initial ten listings were reviewed on 1 January 2027. This is a curated selection. |
| [Hack Club Hackathons](https://hackathons.hackclub.com/) | The directory updates its [upcoming API](https://hackathons.hackclub.com/data/) | International listings, often for high school students. Preserve the visible attribution and eligibility reminder. |

## Publish or correct a campus listing

Use a trusted publisher. Student writes to `campusEvents` are denied. Review the organizer, audience, registration terms, official URL and cancellation policy. Store only public information in these documents. All enrolled users can read published documents, across campuses.

| Field | Firestore type and meaning |
| --- | --- |
| published, category | Boolean true and exact string `Hackathon` |
| title, location | Plain strings up to 140 and 180 characters respectively |
| startsAt, endsAt | Timestamps converted from the organizer's time zone. End must be later than start. |
| createdAt, registrationClosesAt | Timestamp of publication for Latest added and optional registration deadline for Apply soon |
| registrationUrl | Optional HTTPS website, no credentials or custom port |
| countryCode, online | Use `IN` for India and a Boolean for online participation. |
| status | Omit or use `published`, `live` or `upcoming`. Dates determine the label. |

Set published to false when canceled, and correct date changes promptly. Wait for the composite index in [firestore.indexes.json](../firestore.indexes.json) to build in staging. Test with a roster account and a signed-out client before release.

## Recover the India selection if automated publishing fails

The scheduled ChatGPT task Refresh Newton’s Lobby hackathons writes only to the public hackathon-feed branch. It requires connected GitHub write access. Both clients read that branch. A stale checked date signals a missed verification. Preserve organizer and teamSize, a short factual summary, separate preparation advice in guide, and checked as YYYY-MM-DD. Never infer eligibility or a missing cutoff.

1. Check the linked organizer page for dates, deadlines, postponements, registration, city, age and student eligibility. Check at least weekly and before major deadlines. Remove canceled or expired entries. Keep the file public and free of applicant or organizer contact data.
2. Copy an existing record. Use UTC timestamps like `2027-01-03T18:29:00Z`. Set createdAt to the date added to this list, leave unknown deadlines out, and use virtual or hybrid only if confirmed. Link directly to the official event subdomain on Devfolio. Leave an empty array if no listings qualify.
3. Run `python3 tests/android_policy.py` and `./gradlew :app:testDebugUnitTest`. After merge check the [production feed URL](https://raw.githubusercontent.com/CrackerHacker451/UniLink_v2/hackathon-feed/app/src/main/assets/hackathons.json). Change the endpoint if the repository, path or branch changes. The bundled copy can work before the first merge. A remote update requires no APK release.

## What to verify

- Open or refresh the screen. While visible it rechecks public sources at 30-minute intervals and reclassifies events every 30 seconds using device time. Failed sources show a warning and can keep previous results. A valid empty list clears a source. Offline results can miss cancellations.
- Check live, upcoming, Indian, online, campus, deadline and latest views. Dates display in IST. Events disappear at end time. Registration can close before the event. Unknown deadlines do not appear under Apply soon. Latest added uses known creation dates only.
- Matching normalized titles and start times collapse into one card, preferring the campus listing. Team matching currently uses the title, so include a year or edition in recurring names. Test both Find team and Start team, the last available place, leaving a team, a completed project and an offline retry. Joining a project never registers a user with an organizer.
- Test a bad link, expired listing and unavailable provider. Public requests do not carry the campus token or search text. The hosts can receive ordinary connection metadata. Browser navigation is an external handoff. Keep the organizer confirmation prompt.
