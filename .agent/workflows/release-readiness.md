---
description: Check Marunthagam against the seven release gates (QA, security, compliance, offline sync, data and no hard-coding, deploy, pilot) and report what is signed off and what blocks release
---

Same playbook as `.claude/skills/release-readiness/SKILL.md` (every AI agent follows the same steps):

The gates and owners are on Hub → Ship Marunthagam and in `docs/team/SHIP_MENO.md`. For each gate gather evidence, do not assume:

1. **Flows tested:** scenario tests in `docs/testing/TEST_STRATEGY.md` pass; golden vectors pass in Java and the TS billing engine; Playwright green, no skips (`grep -rn "skip\|@Disabled"`).
2. **Security and tenants:** every tenant endpoint has a cross-tenant test (`AgentGuardsTest`); RLS on every tenant table; scans clean; no secrets in git.
3. **Compliance:** every ⚠ in `RULES_TO_CONFIRM.md` confirmed or shipped OFF; sign-off sheets in `docs/compliance/signoff/`.
4. **Offline and sync:** the scenarios in `docs/architecture/OFFLINE_SYNC.md` pass; no duplicate or lost document after reconnect.
5. **Data and hard-coding:** `check:hardcode` and `check:hygiene` green; a real-data import reconciles; a backup restore was tested.
6. **Deploy:** staging mirrors production, rollback works, monitoring and nightly stock reconciliation live (`docs/deployment/AZURE_DEPLOYMENT.md`).
7. **Pilot:** one shop billed for a week, issues triaged; Hub gates P0 to P7 Done.

Output a table: gate, evidence found, status (signed off / partial / missing / unverified), owner. Never sign a gate off yourself: that is the named owner's call.

Never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done by hand, no AI attribution, never invent a rule without a source.
