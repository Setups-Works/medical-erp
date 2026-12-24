#!/usr/bin/env node
/**
 * Full OpenAPI → TypeScript client pipeline (Hub #8, AGENTS.md rule 9):
 *
 *   1. Export the live OpenAPI spec from marunthagam-api (`./mvnw -Pexport-openapi test`)
 *      to `contracts/openapi/marunthagam-api.yaml` (skipped when `--skip-export` is passed).
 *   2. Regenerate `packages/api-client/src/generated/` (`marunthagam-api.ts`, `proposed.ts`)
 *      from `contracts/openapi/` via `openapi-typescript`.
 *
 * Usage:
 *   node scripts/gen-api.mjs                  Export OpenAPI + regenerate TS client
 *   node scripts/gen-api.mjs --skip-export    Regenerate TS client from committed YAML
 *   node scripts/gen-api.mjs --check          Run pipeline and fail if generated files differ
 *   node scripts/gen-api.mjs --check --skip-export   CI frontend check (no JDK required)
 */
import { execFileSync } from "node:child_process";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const args = new Set(process.argv.slice(2));
const skipExport = args.has("--skip-export");
const check = args.has("--check");

function run(cmd, cmdArgs, cwd = root) {
  // Windows cannot spawn .cmd shims directly without a shell; these calls use only fixed repo tool names/arguments.
  execFileSync(cmd, cmdArgs, { cwd, stdio: "inherit", shell: process.platform === "win32" && /\.(?:cmd|bat)$/i.test(cmd) });
}

if (!skipExport) {
  const mvnw = process.platform === "win32" ? "mvnw.cmd" : "./mvnw";
  console.log("→ Exporting OpenAPI spec from backend/marunthagam-api…");
  run(mvnw, ["-B", "-ntp", "-Pexport-openapi", "test"], join(root, "backend/marunthagam-api"));
}

console.log("→ Generating @marunthagam/api-client TypeScript types…");
const pnpm = process.platform === "win32" ? "pnpm.cmd" : "pnpm";
run(pnpm, ["--filter", "@marunthagam/api-client", "gen"], root);

if (check) {
  const paths = skipExport
    ? ["packages/api-client/src/generated"]
    : ["contracts/openapi/marunthagam-api.yaml", "packages/api-client/src/generated"];

  // `git status` marks generated LF files modified on Windows with core.autocrlf=true even when the normalized content
  // is unchanged; compare the generated content against HEAD instead.
  const diff = execFileSync("git", ["diff", "HEAD", "--", ...paths], {
    cwd: root,
    encoding: "utf8",
  }).trim();

  if (diff) {
    console.error(
      `\n✗ OpenAPI / api-client out of date:\n${diff}\n\nRun "${skipExport ? "pnpm gen:api" : "pnpm gen:api:all"}" and commit the changes.`
    );
    process.exit(1);
  }
  console.log("✓ OpenAPI client is up to date.");
}
