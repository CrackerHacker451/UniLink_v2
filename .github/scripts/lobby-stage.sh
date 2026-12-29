#!/usr/bin/env bash
set -euo pipefail
npx --yes --package firebase-tools@14 firebase emulators:exec --config firebase.lobby-ci.json --project demo-lobby-ui --only auth,firestore,storage \
  "node .github/scripts/lobby-stage.cjs seed && ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.unilink.LobbyStageTest,com.example.unilink.LobbyUiTest"
