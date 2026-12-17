# CARTLINK plugin publishing — CL-D.02

## Release levels

- **Contract validated:** the data pack or web manifest conforms to the current shared contract, including size, stable identifiers, supported card fields, hosting rules and numeric major.minor.patch versions.
- **Integrity verified:** SHA-256 matches the original UTF-8 plugin payload.
- **Publisher verified:** Ed25519 signature matches an independently trusted publisher public key and declared publisher ID.
- **Reviewed for distribution:** a maintainer reviews the submission, rights declaration, publisher fingerprint and upgrade history. This is not device acceptance or runtime security certification.
- **Device accepted / web runtime reviewed:** separate evidence is required. Release envelopes deliberately cannot self-assert these outcomes.

Creator can export an unsigned release candidate and inspect a release's structure and hash in a modern browser with Web Crypto. The existing plain JSON export remains available. No private key is entered into Creator. Signing and distribution use the local Node 22 CLI.

## Publisher procedure

From `cartlink-sdk`:

```sh
npm test
npm run plugin:release -- prepare plugin.json publisher.json candidate.release.json
npm run plugin:release -- keygen publisher-private.pem publisher-public.pem
npm run plugin:release -- sign candidate.release.json publisher-private.pem signed.release.json
npm run plugin:release -- verify signed.release.json publisher-public.pem your-publisher-id
npm run plugin:release -- distribute signed.release.json publisher-public.pem your-publisher-id output
```

Publisher declaration example (replace all values with real declarations):

```json
{"id":"your-publisher-id","name":"Your publisher name","source":"Original content or licensed source details","rightsConfirmed":true,"notes":"Initial release"}
```

Keep the private key outside the repository and back it up securely. Share the public key fingerprint through an independently authenticated channel. A self-generated key is not automatically trusted. The CLI creates output files exclusively and does not upload anything. For an update, use `upgrade previous.release.json next.release.json publisher-public.pem your-publisher-id` before distributing. A higher version, same plugin ID/type, same publisher and same verified key are required. Key rotation requires separate trust review.

## Release contents

The release JSON wraps the exact installable plugin JSON string and its byte length and SHA-256 hash, publisher declaration, plugin metadata and compatibility facts. The signature covers a canonical sorted-key JSON representation of the unsigned envelope plus algorithm and key fingerprint. The distribution command produces a versioned directory containing the original installable JSON, signed release envelope, verification receipt and SHA256SUMS. The `extract` command writes the original installable JSON only after verification. Import that original JSON via CARTLINK; Android does not yet verify signed envelopes or enforce publisher trust. A web manifest signature covers the manifest, not the mutable hosted application.

## Review and distribution

Submit a signed release under `submissions/` and a reviewed public key under `trusted-publishers/` via a pull request. Reviewers establish identity, rights, compatibility, version history and any device or runtime evidence. The manual distribution workflow runs against master, verifies the reviewed key and signature, optionally checks the previous signed release (required by review procedure for updates), and produces a GitHub Actions artifact. No real publisher keys, submissions, public directory entries or release approvals are included. The workflow does not publish to a public store. Public discovery, approved release registry, revocation, automatic updates and Android-side trust enforcement remain separate development.

## Verification

Run `npm test` for cryptographic tampering, version, host policy and end-to-end CLI tests; `npm run build:creator` for the offline browser bundle. Review workflow behavior with a controlled fixture before enabling real distribution. Device install and web runtime security remain independent acceptance requirements.
