# UI regression checks

- Home: inspect compact clubs entry, post author wrapping, card spacing, nav selection, bottom gesture and three-button insets.
- Profile: check compact banner, avatar and settings below status bar, edit profile, and scroll to account tools at 100% and 150% font scale.
- Theme: change between Winter, Indigo, Light and DarkzMidnight; verify Home, Profile and Clubs palette, cold restart and offline settings persistence.
- Snow: enable optional snow; login may show subtle flakes; Home, Profile, Clubs and chat must not have foreground particles. Confirm animations disabled on supported devices.
- Test screen sizes 360dp and 412dp, Android 24 and 35+, and check long author names / no profile photo.

No Firestore schema, club permissions or account data changes. Build and device visual verification required before release.
