#!/usr/bin/env node
/**
 * Bring `develop` into your feature branch the safe way, then check nothing is broken (docs/team/CONFLICT_FREE_COLLABORATION.md §11).
 * Run it before you open a PR, again whenever another PR lands, and after any conflict you resolved by hand.
 * Humans and AI agents alike: `pnpm sync:develop`.
 *
 *   1. refuses to run on main / develop or with uncommitted changes (commit or stash first)
 *   2. git fetch + git merge origin/develop (no rebase: your branch is shared with the PR)
 *   3. on conflicts: lists every file with the one rule that applies to it, and stops with the merge still open
 *   4. when clean: runs `check:hygiene` (duplicate migrations, CRLF, leftover conflict markers) and `check:api`
 */
import { execFileSync, spawnSync } from "node:child_process";

const sh = (...a) => execFileSync("git", a, { encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] }).trim();
const branch = sh("rev-parse", "--abbrev-ref", "HEAD");
if (["main", "develop"].includes(branch)) { console.error(`✗ You are on ${branch}. Switch to your feature branch first.`); process.exit(1); }
if (sh("status", "--porcelain", "--untracked-files=no")) { console.error("✗ Uncommitted changes. Commit or stash them first."); process.exit(1); }

sh("fetch", "origin");
const merge = spawnSync("git", ["merge", "origin/develop", "--no-edit"], { encoding: "utf8" });
process.stdout.write(merge.stdout ?? "");

if (merge.status !== 0) {
  const files = sh("diff", "--name-only", "--diff-filter=U").split("\n").filter(Boolean);
  const rule = (f) =>
    /(^|\/)generated\//.test(f) || f === "contracts/openapi/marunthagam-api.yaml" ? "GENERATED: do not hand-merge. Resolve the .yaml by keeping both sides' endpoints, then run `pnpm gen:api`."
    : /pnpm-lock\.yaml$|package-lock\.json$/.test(f) ? "LOCKFILE: take develop's (`git checkout --theirs`), then `pnpm install`."
    : /db\/migration\//.test(f) ? "MIGRATION: never edit one that is merged. Rename YOUR file to a later free version."
    : /(CURRENT_STATE|DATA_MODEL|AGENTS)\.md$/.test(f) ? "DOCS: keep BOTH sides' rows/paragraphs (each page adds its own)."
    : /(index\.ts|handlers\.ts|seed\.ts)$/.test(f) ? "SHARED LIST: keep BOTH sides' lines, then make sure the file still compiles (`pnpm typecheck`)."
    : "Read both sides; keep both features. Ask the file's owner (CODEOWNERS) if unsure.";
  console.error(`\n✗ ${files.length} file(s) conflict. The merge is still open; resolve, \`git add\`, \`git commit\`, then run this again.\n`);
  for (const f of files) console.error(`  ${f}\n      ${rule(f)}`);
  console.error("\nWARNING: after resolving, search for leftover markers (`pnpm check:hygiene` does). Never use `git checkout -m` on a file and commit without opening it.");
  process.exit(1);
}

for (const script of ["check:hygiene", "check:api"]) {
  const r = spawnSync("pnpm", [script], { stdio: "inherit" });
  if (r.status !== 0) { console.error(`✗ ${script} failed after the merge. Fix it before you push.`); process.exit(1); }
}
console.log("✓ develop is merged and the checks pass. Run the full checks, then push.");
