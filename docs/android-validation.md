# Android validation

CI uses Temurin JDK 21, the checked-in Gradle 9.6.0 wrapper and Android SDK 35. Run from the repository root with an Android SDK available.

```sh
chmod +x gradlew
python3 tests/android_policy.py
python3 tests/gradle_retry.py
bash .github/scripts/gradle-check.sh :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

For an isolated dependency resolution check, set GRADLE_USER_HOME to a new empty temporary directory before running the commands. CI caches Gradle dependencies through setup-java. Plugin resolution uses Google, Maven Central and the Gradle Plugin Portal. Application dependencies use Google, Maven Central and JitPack. Keep the repository filters in settings.gradle.kts.

CI retries a failed dependency transfer once after ten seconds when a timeout, reset, temporary DNS failure or selected transient HTTP response appears. Check both attempts under build/ci-logs in the android-reports artifact. Resolve missing plugin versions, certificate errors, compiler failures and failed tests at source. The APK is for debug testing only.

## Device checks

1. Send a photo from a verified project member. Open it as another verified member and remove that member. Reopen the conversation and confirm a fresh download is denied.
2. Disable the network before opening a chat. Reconnect and retry. Confirm the sender sees receipts, unread badges clear for the reader only and a paused activity leaves new messages unread.
3. Open a group with two other members. Read it on one device. Check the third member's badge is unchanged.
