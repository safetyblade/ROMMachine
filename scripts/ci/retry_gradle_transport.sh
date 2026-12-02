#!/usr/bin/env bash
# Keep all Gradle tasks and verification flags intact. Change only Central transport
# after a classified service failure; never retry an assertion, compiler or lint error.
set -euo pipefail
if [[ $# -eq 0 ]]; then
  echo "Gradle command required" >&2
  exit 2
fi
route="${CARTDECK_MAVEN_CENTRAL_ROUTE:-central}"
case "$route" in central|google) ;; *) echo "Invalid Maven Central route" >&2; exit 2 ;; esac
log_dir="$(mktemp -d "${RUNNER_TEMP:-/tmp}/cartdeck-gradle-retry.XXXXXX")"
trap 'rm -rf "$log_dir"' EXIT
for attempt in 1 2 3; do
  log="$log_dir/attempt-$attempt.log"
  echo "::notice::Gradle attempt $attempt/3, Maven Central route: $route"
  set +e
  CARTDECK_MAVEN_CENTRAL_ROUTE="$route" "$@" 2>&1 | tee "$log"
  statuses=("${PIPESTATUS[@]}")
  set -e
  status="${statuses[0]}"
  if [[ "${statuses[1]}" != 0 ]]; then exit "${statuses[1]}"; fi
  if [[ "$status" == 0 ]]; then exit 0; fi
  if grep -Eq '(^|[[:space:]])[0-9]+ tests? completed, [1-9][0-9]* failed|^e: |There were failing tests|[.]kt:[0-9]+:[0-9]+|checksum mismatch|Dependency verification failed' "$log"; then
    exit "$status"
  fi
  if [[ "$attempt" == 3 ]] ||
     ! grep -Eq 'Could not (resolve all files|download|get resource|GET|HEAD)' "$log" ||
     ! grep -Eq 'Received status code (429|502|503|504)' "$log"; then
    exit "$status"
  fi
  if grep -E 'Received status code (429|502|503|504)' "$log" |
      grep -Eq 'https://(repo[.]maven[.]apache[.]org|repo1[.]maven[.]org|maven-central[.]storage-download[.]googleapis[.]com)/maven2/'; then
    if [[ "$route" == central ]]; then route=google; else route=central; fi
  fi
  echo "::warning::Dependency transport failure; next attempt uses $route after bounded backoff"
  sleep "$((attempt * 45))"
done
exit 1
