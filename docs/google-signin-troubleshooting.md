# Google sign-in troubleshooting

1. From the app root run `./gradlew :app:signingReport`. Copy SHA-1 and SHA-256 for the exact variant installed. The checked-in Google config has only one Android OAuth certificate for applicationId `com.Newtons_Lobby.myapp`; debug keystores vary by machine.
2. In Firebase project `uni-link-b7f2c`, Project settings > Your apps, choose `com.Newtons_Lobby.myapp` (not the Kotlin namespace `com.example.unilink`). Add the actual signing fingerprints. For Play builds add the Play app signing certificate. Keep existing valid fingerprints.
3. Authentication > Sign-in method > Google must be enabled. Verify OAuth consent/audience and access if using test mode. Download updated google-services.json to app/; never share service-account keys.
4. Rebuild, install and use the Google button. Update Google Play services if unavailable. Do not automatically retry cancellation. Test first-time Google account, existing account, cancel, no account, multiple accounts, offline, and Newton Login.
5. Collect safe diagnostic messages with `adb logcat -s LoginActivity`. Do not send ID tokens or credentials.
6. Profile creation now uses a server-confirmed transaction and omits server-only identity fields. Existing profile is not rewritten during login. If profile synchronization fails the app shows an error rather than routing to the main screen. Check App Check enforcement and Firestore rules if this occurs. No auth/Firestore security settings were weakened.

Sources: https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation and https://firebase.google.com/docs/auth/android/google-signin
