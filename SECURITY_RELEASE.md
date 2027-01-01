# Secure release signing and human gate changes

## Android signing

The previous revision tracked Android keystores and signing passwords in the public repository. Treat those keys as compromised. Removing files from the current tree does not remove Git history. Keep a secure backup before merging and check which keys are registered with Google Play. If Play App Signing is enabled and an upload key was exposed, request an upload key reset; contact Play support for the appropriate app-signing-key rotation options if the app-signing key was exposed. Do not simply switch keys for an existing installed app without checking its signing lineage.

Supply these values through protected local Gradle properties or environment secrets on a trusted release machine.

- `NL_RELEASE_STORE_FILE`, `NL_RELEASE_STORE_PASSWORD`, `NL_RELEASE_KEY_ALIAS` and `NL_RELEASE_KEY_PASSWORD` select the production key. Prefer an absolute path outside the checkout.
- `NL_PUSH_BACKEND_ORIGIN` must be the approved HTTPS origin without a path.
- `NL_VERSION_CODE` must exceed both 36 and the last published code.

Verify the Play application ID and certificate lineage. Run `./gradlew :app:bundleRelease` and verify the output certificate. Keep signing material away from pull requests and untrusted jobs. Neither debug nor campusReview builds are production artifacts. Follow the [India release review](docs/INDIA_RELEASE_REVIEW.md) before rollout.

## Human gate

New World ID sessions are disabled by default. Configure a trusted, dedicated HTTPS origin in `app/src/main/res/values/human_gate.xml` only after reviewing the provider, consent flow and same-origin Node deployment in [server/README.md](server/README.md). Firebase static Hosting alone does not serve the API. The backend revalidates the pairing's expiry, owner and nonce inside the transaction before recording a successful proof. World ID requests use an 8-second timeout signal. Provider response bodies are no longer logged, to avoid retaining proof-related data in operational logs.

Run `cd server && npm ci && npm test`. Before deployment, test fresh, expired, replayed and concurrent verification sessions against a staging Firebase project. Existing production data and deployment settings are unchanged by this branch.
