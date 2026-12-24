---
name: review-merge
description: Nitheesh's reviewer loop for Marunthagam: list the open developer PRs, check each one against the architecture rules and its DONE WHEN list, merge the ones that pass, then make the Hub agree (cards Done, BE / FE ready, page Completed, features Done). Use when Nitheesh says "review the PRs", "merge all PRs", "what is waiting for me", "accept this page", or types /review-merge. Not for developers: they open the PR and stop.
---

# Review and merge (Nitheesh only)

Developers build a page with their AI tool and open one PR each. This skill is the other half. Playbook: `docs/team/PHASE_CLOSEOUT.md`. Never merge a PR unless Nitheesh is the person asking.

1. **Queue.** `gh pr list --state open --json number,title,author,headRefName,mergeable,statusCheckRollup`. Group them: *green and mergeable*, *red*, *conflicting*. `gh` has a 5,000 / hour API limit shared by every tool: batch calls, never poll in a loop (`gh api rate_limit` if a call returns 403).
2. **Review each PR** (use the `architecture-reviewer` agent for big ones): module boundaries, tenant isolation + cross-tenant test, money / stock / posted-document rules, audit, validation in four layers, no hard-coded business values, migration file is new and not edited, OpenAPI + api-client regenerated, docs updated, **no AI attribution**, `Hub tasks: #BE #FE` line present, and the **title names the Hub page, BE / FE / DB and the features** (`feat(<area>): <Page> page · BE #n FE #n · DB | no DB · IDs`; ask the author to rename it if not, `gh pr edit <n> --title`). Compare the PR's DONE WHEN list with what is really built.
3. **Red CI.** Read the failing job before deciding. Known fixes: stale `contracts/openapi/marunthagam-api.yaml` (run `./mvnw verify`, commit it, then `pnpm gen:api`); duplicate Flyway version (rename the newer file, never edit an applied one); E2E shards failing on every PR are a shared problem, not this PR's. Fix small things on the PR branch (merge `develop` into it in a worktree, resolve, push) or ask the author.
4. **Merge** green or accepted PRs one at a time, oldest first, `gh pr merge <n> --merge` (merge commits, as the repo does). Never force-push `develop`/`main`. After each merge re-check the next PR's `mergeable`: an earlier merge often creates new conflicts. Conflicts in generated files: regenerate them, do not hand-merge.
5. **Make the Hub agree.** `hub-on-merge.yml` moves the cards and ticks the page on merge, but rapid merges cancel runs: `gh run list --workflow hub-on-merge.yml` and `gh run rerun` any cancelled one. Then from `project-management/`:
   - `npm run agent-task -- phase <Pn>` → read **NEEDS ATTENTION**.
   - Page fully built (PR has no "not built" / `--partial`) → `npm run agent-task -- complete-page "<route>"`, or **Accept page** on Hub → Build plan.
   - Partial slice → leave open; name what is missing as the next task.
   - `npm run agent-task -- sync-features` for features whose pages are all Completed.
   - **QA passed** belongs to QA (Prakalya / Meyyarivu): never tick it.
6. **Report**: merged PRs, skipped PRs and why, Hub counts for the phase (pages / features / board), and what each developer builds next (`npm run agent-task -- next`).

Never invent a pharmacy or tax rule, never tick a partial page as complete, no AI attribution in commits or PR text.
