# Supply-chain security (SEC-08, Hub #1304 / #1305)

What is in place, what proves it, and what only a repository admin can finish. The same status (with evidence, editable by staff) is on `/platform/security` → Controls.

| Control | How | Where |
|---|---|---|
| Pinned dependencies | Every GitHub Action is pinned to a commit SHA and both API base images to a digest; pnpm has a lockfile (`--frozen-lockfile` in CI) and Maven versions are fixed. Dependabot bumps SHAs and digests. `pnpm check:supply-chain` fails CI ("Guards") on an unpinned action or image. | `.github/workflows`, `infrastructure/docker`, `scripts/guards/check-supply-chain.mjs` |
| SBOM per build (CycloneDX) | CI: the API image and the source tree (artifact `sbom`, 90 days). Deploy: the jar (`sbom-api-jar`). Desktop: not yet. | `ci.yml`, `deploy-api.yml` |
| Build provenance (SLSA level 2) | Deploy API and Desktop release sign provenance with GitHub's keyless (Sigstore) attestations; the jar's SBOM is signed to it too. Deploy verifies the jar with `gh attestation verify` before uploading it. | `deploy-api.yml`, `desktop-release.yml` |
| Signed container images | **Not applicable yet:** no image is published or deployed (App Service runs the jar, ADR-0018; CI builds an image only to scan it). Sign with cosign when an image is first pushed to a registry. | |
| Protected branches, required reviews | **Not on** (checked 16-12-2026: `develop` and `main` are unprotected). Needs an admin, below. | `.github/rulesets/develop-and-main.json`, `.github/CODEOWNERS` |

## Admin step: protect `develop` and `main`

Settings → Rules → Rulesets → New ruleset → **Import a ruleset** → `.github/rulesets/develop-and-main.json`, then check it shows **Active**. It blocks deletion and force-pushes, requires a pull request with one code-owner approval (not from the last pusher), and requires the checks Guards, Backend verify, API image + scan, Frontend checks and CodeQL (java-kotlin). With one approval required and nobody merging their own pull request, a second person must always review.

## Checking a release

```bash
gh attestation verify app.jar --repo Setups-Works/medical-erp
```

## Not covered

Signing of desktop installers with an OS certificate (the `CSC_*` secrets, separate from provenance), SBOMs for desktop releases, and a licence policy over the SBOMs.
