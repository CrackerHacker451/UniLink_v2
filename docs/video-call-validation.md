# Video call reliability and UI upgrade

- Dedicated call ID per direct call avoids stale offer/answer and candidate reuse. Existing random match IDs are preserved.
- Await local and remote SDP callbacks; buffer ICE until descriptions are ready, respond to terminal signaling status, stop on timeout, stop capture on camera-off, remove render sinks and release native resources independently.
- Default capture 720p, no forced minimum bitrate, 480p fallback when capture throws. Actual resolution and quality depend on devices, WebRTC and network. No guarantee of HD or recovery after ICE failure.
- Direct incoming calls are validated against a fresh server read before requesting media (expired, answered, ended and mismatched calls are rejected). Incoming call notification requires explicit tap, no full-screen auto-answer. App deliberately ends a call when backgrounded; a compliant foreground call service and Bluetooth routing are separate work.
- Existing public TURN credentials are best effort and not suitable for production SLA; provision short-lived authenticated TURN credentials before campus rollout. Firestore calls rules remain overly permissive: participant validation here is UI-side, not a security boundary. A coordinated server/rules migration (including old clients and random matching) is still necessary; do not claim private signaling or production security. Random-match reservation cleanup is not changed.

## Device matrix
1. Two real devices: first call, repeated call to same peer, both directions, declined/missed call, notification tap, call cancellation during negotiation.
2. Mute/unmute, camera off (camera indicator turns off), camera on, front/back mirror, speaker/earpiece, permission denial; do not change user's call volume.
3. Wi-Fi to cellular, poor network, temporary disconnect, 45-second setup timeout, 20-second reconnect timeout, remote hangup, background/lock/back, repeated calls; verify camera/mic and native resources release.
4. Test random-match flow separately; existing matching rules/reservations require verification. Do not deploy without an Android build and real-device testing.
5. Test large text and narrow devices. The dedicated call UI uses a neutral dark palette for video legibility. Chat toolbar video icon, touch target and composer wording also refreshed. No changes to clubs, app theme PRs, or Firebase rules.
