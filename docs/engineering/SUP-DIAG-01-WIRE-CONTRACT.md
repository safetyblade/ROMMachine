# SUP-DIAG-01A — wire contract (PCOMP-00B)

Status: Android draft source; CI and independent acceptance pending. Support Intake must implement the same contract before accepting v2 reports in production. This does not complete engine-side capture.

## Versions
- Report envelope `schemaVersion`: JSON integer 1.
- `diagnosticSchemaVersion`: JSON integer 2 for newly created reports; absent or 1 for historical submissions. Never label legacy evidence as v2 merely by reopening it.
- New report JSON is flat. The internal AndroidExitStatus type is not a JSON object on the wire. No arbitrary objects/arrays, unknown fields, or opaque JSON embedded as settings.
- A known draft-only nested androidExitStatus object is migrated on Android legacy read by extracting the five approved string fields and dropping the object. Intake must independently decide how to safely handle an already queued legacy draft archive; reject nested v2; never store or mail raw nested data. Retain valid flat v1 submissions and idempotency.

## Field types and allowlist
Integer fields: schemaVersion, diagnosticSchemaVersion, createdAtMillis, versionCode, androidApi.
String envelope/metadata: id, createdAt, source, category, description, frequency, game, console, engine, session, discSerial, cartridgeId, mediaFormat, launchStage, version, buildRevision, buildChannel, manufacturer, deviceModel, androidVersion, abis, diagnostic, replyAddress, screenshot, screenshotSha256, sourceDiscId, sourceDiscConfidence.
String evidence: requestedEngine, actualEngine, selectedEngineVersion, selectedEngineSHA256, host, host_build, hostBuild, processName, exitMatchStatus, captureUnavailableReason, GL_VENDOR, GL_RENDERER, GL_VERSION, renderer, graphics, graphicsDriver, lastVerifiedStage, stage, stageTime, failure, androidProcessExit, startupRecovery, saveWrite, coreFrameCount, lastCoreFrameAt, mediaRoute, presentedFrameCount, lastNativeSampleAt, nativeError, nativeState, frameProgress, saveWriteAt, saveScope, sessionStarted, pid, nativePresentation, runtimeReceipt, pipeline_ab_active, pipeline_ab_launch_option, vulkan_async_skip_draws, diagnosticTail.
Flat exit evidence: androidExitReason, androidExitCode, androidExitPid, androidExitTimestamp, androidShutdownIntent (all strings).

Required new diagnostic v2 fields, even if unobserved: processName, selectedEngineSHA256, host, hostBuild, exitMatchStatus, saveScope, saveWriteAt, captureUnavailableReason, androidExitReason, androidExitCode, androidExitPid, androidExitTimestamp, androidShutdownIntent. Additional evidence fields may be absent until source capture is wired. Preserve legacy field aliases and historical envelope requirements.

## Semantics and privacy
- NOT_CAPTURED = not observed; NOT_SUPPORTED = capability absent; UNKNOWN = observed context but unresolved state; NOT_APPLICABLE = irrelevant to this session. No fabricated values. Explicit captured values win over legacy fallback.
- Exit code, PID and timestamp are strings to permit these sentinels; actual value semantics and matching remain subject to runtime evidence and 01B–01D. Do not infer that an exit was deliberate merely from reason=1.
- Sanitize free text, redact paths, URLs, credentials, tokens and unsolicited email addresses before exporting, storing or notifying. Explicit replyAddress remains intentional PII under the private support contract; validate its format. Screenshots remain separately consented attachments; validate digest and preserve existing privacy rules.
- Maintain bounded text (Android diagnostic 96,000 characters, extracted fields 512; archive byte caps unchanged). Intake must independently validate types, versions, allowed fields and structural exemptions, and re-redact both report.json and report.txt.
- Preserve original report ID, cartridge ID, timestamp, offline receipt, retention, idempotency and notification behavior. Do not deploy production or claim end-to-end acceptance from source changes.
