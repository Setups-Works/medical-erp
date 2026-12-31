---
description: Resolve a missing or unconfirmed Marunthagam business, tax or legal rule by researching the web, recording it with its source, and building it as configuration
---

Same playbook as `.claude/skills/research-rule/SKILL.md` (every AI agent follows the same steps):

1. Check `docs/compliance/RESEARCHED_ANSWERS.md`, `RULES_TO_CONFIRM.md` and `docs/compliance/signoff/` first. A confirmed answer exists → use it.
2. Search the web, official sources first: GST portal and CBIC notifications, CDSCO and state drug-control rules, the gazette, the Income Tax department; then professional sources. Send only generic queries; never project, customer or patient details.
3. Record it in `RESEARCHED_ANSWERS.md`: rule, value, **source URL, date, confidence** (A primary source read · B several consistent secondary sources · C single or conflicting). Keep the ⚠ on the source row until the named expert signs off.
4. Build it as **configuration**: an effective-dated table, tenant setting or `contracts/reference-data` seed, never a constant in code. Confidence C or conflicting sources → ships **OFF** by default behind a tenant setting.
5. Comment on the Hub card for `@prakalya` with the answer, sources and confidence. The PR says "researched, awaiting sign-off".
6. Keep going with the rest of the work; never stop to ask.

Never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done by hand, no AI attribution, never invent a rule without a source.
