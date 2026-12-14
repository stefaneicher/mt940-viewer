# Security Policy

## Reporting a vulnerability

Please **do not open a public issue** for security problems.
Report them privately via GitHub: *Security › Report a vulnerability* in this repository.
You will get an answer within a few working days.

## Supported versions

Only the latest release receives fixes.

## How releases are protected

- Every change runs through the CI gate: tests, coverage threshold, detekt, the IntelliJ Plugin Verifier, CodeQL, dependency review and a workflow audit (zizmor).
- Releases are built in a pinned Docker image without shared caches, only from `main` or a version tag, and only after the CI gate passed for that commit.
- Each release ships a CycloneDX SBOM, `SHA256SUMS` and a SLSA build-provenance attestation. Verify a download with:

  ```bash
  gh attestation verify mt940-viewer-<version>.zip --repo stefaneicher/mt940-viewer
  ```
- Release ZIPs are signed with the JetBrains Marketplace ZIP signer; the release job checks the signature before publishing. The JetBrains Marketplace and the IDE verify it on install.
- All GitHub Actions are pinned to commit SHAs; Renovate updates them after a 3-day waiting period.

The plugin itself only reads files that are open in the IDE. It makes no network connections and collects no data.
