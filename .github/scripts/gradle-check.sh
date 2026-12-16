#!/usr/bin/env bash
# Keep each attempt's diagnostics. Retry dependency transport failures once.
set -uo pipefail
mkdir -p build/ci-logs || exit 1
for attempt in 1 2; do
    log="build/ci-logs/gradle-$attempt.log"
    ./gradlew "$@" --no-daemon --stacktrace 2>&1 | tee "$log"
    result=("${PIPESTATUS[@]}")
    if (( result[1] != 0 )); then exit 1; fi
    status=${result[0]}
    if (( status == 0 )); then exit 0; fi
    if (( attempt == 2 )) ||
        grep -Eiq 'compilation (error|failed)|^e: |tests? failed|failing tests|lint found|error: |status code (400|401|403|404)|PKIX' "$log" ||
        ! grep -Eiq 'Could not (resolve|download|get resource|GET|HEAD)|Could not transfer artifact|Failed to download' "$log" ||
        ! grep -Eiq 'timed out|connection reset|temporary failure in name resolution|status code (429|50[0234])' "$log"; then
        exit "$status"
    fi
    echo '::warning::Transient dependency transfer failure. Retrying once in 10 seconds.'
    sleep 10
done
