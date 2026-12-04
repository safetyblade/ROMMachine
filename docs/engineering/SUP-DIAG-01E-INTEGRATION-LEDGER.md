# SUP-DIAG-01E — support integration and acceptance

Source implementation on consolidated PR #417, parent 22b591fd. The same immutable SupportReport drives editor/review/history, copy, JSON/text and ZIP. Added collapsible read-only diagnostic evidence projection to the editor and review. Distinguish session PID from matched exit PID, launch override from observed native value, host counters from presentation evidence. Existing consent, screenshot, save, offline retry, endpoint and receipt validation unchanged. No automatic submission of recovery reports. Regression fixture checks readback and immutability. No new wire keys.

## Final gates

- Run pinned formatting, full targeted unit tests, Robolectric UI tests, archive/receipt/offline and privacy tests. Verify exact head APK, no bypass of native receipt gates.
- Audit support storage retention, recovery queue, screenshot consent, idempotent retries, duplicate recovery IDs and legacy migration; verify no queued submission is lost at retention or crash boundaries.
- Verify against Support Intake PR #2 (schema v2; main remains at e6680a8d at review); server branch dee54b84f passed its verification workflow 47318118468. Independently verify real app ZIPs from exact candidate, legacy/v2, flat allowlist, redaction on every field and text entry, receipt and notification. Ensure email exposes explicit A/B mode/launch/effective values without inferring any; inspect actual production deployment before release. No deployment authorised here.
- Marcus acceptance: actual Conflict Desert Storm II freeze and Perfect Dark exit reports, requested vs actual settings, matched exit evidence and save state; repeat deliberate closure, low-memory and true crashes; guide switching across representative hosts. Report diagnostics PASS does not establish game compatibility.
- Native 01C receipt gaps, 01D multi-session durability, shutdown audit and retention service policy/device verification remain outstanding; see respective ledgers. No master merge. No source-only release acceptance.
