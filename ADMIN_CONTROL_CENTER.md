# Admin control center

The admin entry in Settings and the dashboard use refreshed Firebase authentication and server profile permissions, matching existing Firestore admin rules. No embedded PIN or unlock code. Dashboard offers server count queries, bounded user/post/log lists, role and account flag controls, capped coin grants, VIP grants, club moderation, maintenance configuration, explicit app release versions and separate announcement fanout (400 accounts maximum).

Limitations: account flags do not enforce global bans, maintenance is a configuration notice, audit logs are best effort client writes, and push is best effort. Existing generic broadcast helper elsewhere in app is unchanged. No mass coin airdrop or destructive stream purge buttons in the new UI. Existing admin privilege rules allow delegated admins to assign roles. No new Firebase paid service. Deploy rules after CI; test an ordinary user, delegated admin, reserved verified email, revoked admin, offline account, all confirmation dialogs and update configuration on a test project. Never send a real broadcast as a test.


Product analytics: see [review implementation and activation controls](docs/PRODUCT_ANALYTICS.md). The aggregate-only screen is Android-specific; collection is disabled by default and requires separately verified adults, explicit optional consent, App Check, private server-side dedup, and verified retention. No individual click trail or live sample figures.
