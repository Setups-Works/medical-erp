#!/usr/bin/env node
/**
 * Repo hygiene guard: the mistakes that made parallel PRs collide (docs/team/CONFLICT_FREE_WORKFLOW.md).
 * Same for every human and AI agent; runs in CI ("Guards") and locally with `pnpm check:hygiene`.
 *
 *   1. Two Flyway migrations with the same version. Flyway refuses to start, and two PRs that each pick "the next
 *      timestamp" before the other merged is exactly how it happens. Fix: rename YOUR new file to a later free version
 *      (never rename one that is already merged or applied).
 *   2. CRLF line endings in a tracked text file (a Windows editor saving CRLF makes every line a conflict).
 *   3. Conflict markers left in a file by an unfinished merge.
 *   4. A signing key or a store's account file in git (apps/mobile, apps/desktop). They stay with the build service.
 *
 * Known problems already on develop go in KNOWN_DUPLICATE_MIGRATION_VERSIONS below so the guard can ship; remove the
 * entry when the file is renamed. Do NOT add new entries to get green.
 *
 * Usage: node scripts/guards/check-repo-hygiene.mjs
 */
import { execFileSync } from "node:child_process";
import { existsSync, readFileSync, readdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const MIGRATIONS = "backend/marunthagam-api/src/main/resources/db/migration";
const KNOWN_DUPLICATE_MIGRATION_VERSIONS = new Set([]);
const TEXT_EXT = /\.(ts|tsx|mts|cts|js|mjs|cjs|json|java|sql|md|mdx|yml|yaml|css|html|xml|properties|toml|sh|gitattributes|gitignore)$/i;
const problems = [];

// 1. Duplicate Flyway versions.
const dir = join(root, MIGRATIONS);
if (existsSync(dir)) {
  const byVersion = new Map();
  for (const f of readdirSync(dir)) {
    const m = /^(V\d+(?:\.\d+)*)__/.exec(f);
    if (m) byVersion.set(m[1], [...(byVersion.get(m[1]) ?? []), f]);
  }
  for (const [version, files] of byVersion) {
    if (files.length > 1 && !KNOWN_DUPLICATE_MIGRATION_VERSIONS.has(version)) {
      problems.push(`Flyway version ${version} is used by ${files.length} migrations: ${files.join(", ")}. Rename yours to a later free version.`);
    }
  }
  for (const version of KNOWN_DUPLICATE_MIGRATION_VERSIONS) {
    if ((byVersion.get(version) ?? []).length < 2) problems.push(`${version} is no longer duplicated: remove it from KNOWN_DUPLICATE_MIGRATION_VERSIONS in this script.`);
  }
}

// 2 + 3. Tracked text files: CRLF and conflict markers.
const tracked = execFileSync("git", ["ls-files", "-z"], { cwd: root, maxBuffer: 64 * 1024 * 1024 }).toString().split("\0");
const files = tracked.filter((f) => TEXT_EXT.test(f));
for (const f of files) {
  const p = join(root, f);
  if (!existsSync(p)) continue;
  const text = readFileSync(p, "utf8");
  if (text.includes("\r\n")) problems.push(`${f}: CRLF line endings. Save with LF (see .gitattributes); run \`git add --renormalize ${f}\`.`);
  if (/^(<{7} |>{7} )/m.test(text) && /^={7}$/m.test(text)) problems.push(`${f}: merge conflict markers left in the file.`);
}

// 4. Signing keys. Once pushed, a key counts as lost: removing the file is not enough.
const SIGNING = /(\.(jks|keystore|p8|p12|pfx|mobileprovision)|(^|\/)(google-services\.json|GoogleService-Info\.plist|credentials\.json))$/i;
for (const f of tracked.filter((t) => SIGNING.test(t))) problems.push(`${f}: a signing or account file is in git. Take it out, and replace the key: docs/runbooks/mobile-release.md.`);

if (problems.length) {
  console.error(`✗ check:hygiene: ${problems.length} problem(s)\n` + problems.map((p) => `  - ${p}`).join("\n"));
  process.exit(1);
}
console.log(`✓ check:hygiene: ${files.length} text files and the migration versions are clean`);
