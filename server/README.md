# UniLink human gate server (Node.js)

Runs on Node.js 22 behind HTTPS. It signs the World ID request, asks World ID itself whether the proof is real,
stores the nullifier (one human = one account) and then sets the `humanVerified` flag on the user.
Every error, timeout or missing setting means "not verified". Nothing here ever fails open.

## One-time setup
1. **World ID Developer Portal** (https://developer.world.org): create an app, enable World ID 4.0, keep
   `app_id`, `rp_id` and the `signing_key` (shown once; never commit it).
2. **Firebase service account** (free): Firebase console -> Project settings -> Service accounts ->
   Generate new private key. Open the downloaded JSON, copy ALL of it, and make it a single line.
   Never commit this file: it has full admin access to your project.
3. Run `npm ci && npm test && npm start` in `server/` on Node.js 22. Set PORT (default 8080).
   Terminate HTTPS at a trusted proxy. Serve the included pages and /api routes on the same origin.
4. In the runtime environment, add these (mark the last two as secret):
   `WORLD_APP_ID`, `WORLD_RP_ID`, `WORLD_RP_SIGNING_KEY`, `FIREBASE_SERVICE_ACCOUNT`.
   For simulator testing also add `WORLD_ENVIRONMENT=staging`. Then trigger a deploy.
5. Put your API address (for example `https://api.example.org`) in
   `app/src/main/res/values/human_gate.xml`.
6. Deploy the rules with the Firebase CLI (free): `firebase deploy --only firestore:rules,storage`.
   Check enrollment and moderation setup first.

## Stop scripts and agents that bypass the app (Firebase App Check, free)
App Check proves a request comes from the genuine, untampered app on a genuine device. Without it, a script
or agent holding a stolen login could call your backend directly.
1. Firebase console -> App Check -> Apps -> your Android app -> Play Integrity. Add your release SHA-256
   certificate (Play Console -> App integrity shows the signing certificate).
2. For your own test phones: run a debug build, copy the debug token from Logcat
   (search "App Check debug token") and add it under Manage debug tokens.
3. Turn on **Enforce** for Cloud Firestore and Cloud Storage (App Check -> APIs). Do this after the new
   app version is released, or old versions stop working.
4. This server also checks it. Optional: set `FIREBASE_APP_ID` (the `1:...:android:...` id from
   google-services.json) so only your app is accepted. While setting up, `APP_CHECK_ENFORCE=false` turns
   the server check off; leave it unset in production.
Play Integrity is free up to 10,000 checks a day, and the app caches tokens, so normal use stays far below that.
It needs the app installed from Google Play (internal testing is fine). Sideloaded APKs will be refused.

Check it works: `curl -s -X POST https://api.example.org/api/startVerification` should answer
`{"success":false,"error":"unauthenticated"}`.

Tests: `cd server && npm install && npm test`.

## Push delivery without Cloud Functions
See [../PUSH_BACKEND.md](../PUSH_BACKEND.md). The push route uses a separate configuration from World ID and does not require World ID credentials to initialize.
