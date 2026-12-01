#!/usr/bin/env bash
# Retry only dependency service transport failures; do not bypass tests or change inputs.
set -euo pipefail
if [[ $# -eq 0 ]]; then
  echo "Gradle command required" >&2
  exit 2
fi
log_dir="$(mktemp -d "${RUNNER_TEMP:-/tmp}/cartdeck-gradle-retry.XXXXXX")"
trap 'rm -rf "$log_dir"' EXIT
for attempt in 1 2 3; do
  log="$log_dir/attempt-$attempt.log"
  set +e
  "$@" 2>&1 | tee "$log"
  statuses=("${PIPESTATUS[@]}")
  set -e
  status="${statuses[0]}"
  if [[ "${statuses[1]}" != 0 ]]; then
    exit "${statuses[1]}"
  fi
  if [[ "$status" == 0 ]]; then
    exit 0
  fi
  # A test assertion, compilation error or unrelated task failure is not retryable.
  if [[ "$attempt" == 3 ]] ||
     ! grep -Eq 'Could not (resolve all files|download|get resource|GET|HEAD)' "$log" ||
     ! grep -Eq 'Received status code (429|502|503|504)' "$log"; then
    exit "$status"
  fi
  if grep -Eq '(^|[[:space:]])[0-9]+ tests? completed, [1-9][0-9]* failed|^e: |There were failing tests' "$log"; then
    exit "$status"
  fi
  echo "::warning::Pinned Gradle dependency service returned a transient HTTP error; retry $attempt/2"
  sleep "$((attempt * 45))"
done
exit 1
