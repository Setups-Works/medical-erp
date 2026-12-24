---
name: fix-ci
description: Diagnose and fix failing or stuck CI checks on a Marunthagam pull request, on the PR's own branch. Use when a PR check is red, someone says "CI failed", "fix the checks", "why is my PR red", or before self-merge when a check fails.
---

# Fix CI

1. `gh pr checks <n>` to list the red checks, then `gh run view <run-id> --log-failed` (or `gh run view --job <job-id> --log`) for the failing job. Read the real error; do not guess.
2. Reproduce locally with the same command: backend `./mvnw verify` (one test: `-Dtest=Class`), frontend `pnpm typecheck`, `pnpm test`, `pnpm check:design`, `pnpm check:hardcode`, `pnpm check:hygiene`, `pnpm check:api`, `pnpm check:nav`; E2E: the Playwright spec named in the job.
3. Fix the **cause** on the PR branch. Common ones: regenerate `contracts/openapi/marunthagam-api.yaml` and `packages/api-client`; `pnpm sync:develop` for drift or conflicts in shared files; a missing cross-tenant test (`AgentGuardsTest`); a hard-coded value flagged by `check:hardcode`; a flaky test (re-run once, then fix the race, do not retry in a loop).
4. Never disable, skip or `@Disabled` a test, lower a coverage gate, or edit CI to get green; never edit an applied migration (add a new one).
5. Commit with a Conventional Commit, push, re-check `gh pr checks <n>`.

If the failure is not yours (develop is red, an outage), say so with the log line and wait; do not merge over it.

Rules that stay the same: no AI attribution, never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done or tick a page by hand (the merge does), never invent a business or tax rule without a source.
