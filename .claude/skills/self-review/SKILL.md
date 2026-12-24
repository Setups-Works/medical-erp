---
name: self-review
description: Review your own diff against Marunthagam's architecture and quality rules before opening or merging a PR, and fix what you find. Use before every PR and before self-merge, or when asked "review my changes", "is this ready to merge", "check my diff against AGENTS.md".
---

# Self-review

Read `git diff origin/develop...HEAD` and check each line against `AGENTS.md` §4, §5, §7. Fix every failure; do not just list it.

- **Boundaries:** a module uses another only through its `api` package; no entity leaves its module; controllers thin, services own transactions.
- **Tenant:** `tenant_id` from the token only; RLS and an index starting with `tenant_id` on every tenant table; a cross-tenant test for every new endpoint.
- **Stock and money:** stock changes only as `inventory_movement` rows in the document's transaction; money `BigDecimal` / `numeric(18,4)` / `decimal.js`, never double or JS number; posted documents immutable; idempotency key on create / post.
- **Audit and validation:** every write audited; validation in four layers (Zod, Bean Validation, service rule, DB constraint).
- **Hard-coding:** no tax rate, unit, schedule, state, limit or option list in code; permissions checked, never role names. Run `pnpm check:hardcode` and `check:hygiene`.
- **Quality:** no stubs, TODOs, placeholder data, skipped or disabled tests; no `any`; friendly user errors, details only in logs; no secrets or patient data in logs, fixtures or screenshots.
- **Contracts:** OpenAPI and `packages/api-client` regenerated; shared maths matches `contracts/test-vectors`.
- **Docs:** folder `AGENTS.md`, `CURRENT_STATE.md`, `DATA_MODEL.md`; DONE WHEN ticked honestly; no AI attribution in commits or PR.

Output: what you checked, what you fixed, and anything you could not verify.

Rules that stay the same: no AI attribution, never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done or tick a page by hand (the merge does), never invent a business or tax rule without a source.
