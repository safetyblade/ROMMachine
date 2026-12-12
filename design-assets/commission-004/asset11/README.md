# Commission 004 — ASSET-11 approved asset library

Owner-approved D01 production art and separate D02 approved design candidates. This is a design-only staging commit; no application code or runtime resources are changed.

The exact 18,999,673-byte handover ZIP is stored in 26 lossless binary parts because the single-file upload exceeded the connector transport capacity. All part Git blob IDs were independently checked against the approved local archive.

## Codex

Fetch this branch from the current PR #470 worktree without resetting any engineering changes. Extract the asset directory into a separate worktree, then run:

```sh
python3 design-assets/commission-004/asset11/unpack.py /tmp/cartdeck-asset11
```

Read the extracted CODEX_HANDOVER.md, asset_manifest.json, runtime_import.csv, outstanding_register.csv and validation.json. Import only the 102 registered D01 runtime layers from the approved list. Keep editable sources outside Android resources and retain the existing fallback until verification succeeds. No flattened preset artwork in production. D02 remains a separate design-approved package pending Architecture and implementation specification.

The archive SHA-256 is `691f3d241440eaf084b93e1cdafd9fa478dfb64b9594abdbd3cb95e7e272bfd4`. The unpacker checks every part, the entire archive, ZIP CRCs, and the internal file checksums. Verify the actual current PR head before integrating; no reset to the historical baseline is authorized.

Design staging baseline: b3c08902527bcd71637eb9c3fdff03130b20afdf. No production code, active PR, profile persistence, role permissions or authentication changes are included.
