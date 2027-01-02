#!/usr/bin/env node
/**
 * No-hard-coding guard (root AGENTS.md rules 13 and 5, ADR-0014). Scans web and backend source for business values
 * that must come from configuration tables, tenant settings or the API, and for decisions made on role names
 * instead of permissions. Same for every AI agent and every human: it runs in CI on each PR.
 *
 * A real exception: put `hardcode-ok: <reason>` in a comment on the same line.
 *
 * Usage: node scripts/guards/check-hardcode.mjs [paths…]
 *   (default: apps/web/src, apps/mobile/src, apps/mobile/app, packages/*\/src, backend/marunthagam-api/src/main/java)
 */
import { existsSync, readdirSync, readFileSync, statSync } from "node:fs";
import { join, relative } from "node:path";

const ROOT = new URL("../..", import.meta.url).pathname;
const DEFAULT_TARGETS = ["apps/web/src", "apps/mobile/src", "apps/mobile/app", "backend/marunthagam-api/src/main/java", ...listPackages()];
const targets = process.argv.slice(2).length ? process.argv.slice(2) : DEFAULT_TARGETS;

// Where literal values legitimately live: seeds, migrations, generated code, mocks, tests, the test vectors, and the
// billing engine (it implements CALCULATIONS.md and takes rates as inputs; its tests hold the vectors).
const SKIP = [
  /\/generated\//, /\/lib\/mocks\//, /\/tests?\//, /\.test\.tsx?$/, /\.spec\.tsx?$/, /\/db\/migration\//, /\/db\/seed\//,
  /packages\/billing-engine\//, /contracts\//,
];
const EXT = /\.(tsx?|java)$/;

const ROLES = "OWNER|ADMIN|BRANCH_MANAGER|PHARMACIST|BILLING_OPERATOR|INVENTORY_MANAGER|ACCOUNTANT|CASHIER|AUDITOR|WHOLESALE_MANAGER|SALES_REP";
const STATES = [
  "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh", "Goa", "Gujarat", "Haryana", "Himachal Pradesh",
  "Jharkhand", "Karnataka", "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur", "Meghalaya", "Mizoram", "Nagaland",
  "Odisha", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu", "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand",
  "West Bengal", "Puducherry", "Chandigarh", "Ladakh", "Lakshadweep",
].join("|");

const RULES = [
  {
    id: "role-name-check",
    re: new RegExp(`(?:===?|!==?|\\.equals\\(|hasRole\\(|hasAuthority\\(|\\.includes\\(|\\.contains\\()\\s*["'](?:ROLE_)?(?:${ROLES})["']|["'](?:ROLE_)?(?:${ROLES})["']\\s*(?:===?|!==?|\\.equals\\()`),
    why: "Check a permission (module.resource.action), never a role name (ADR-0014).",
  },
  {
    id: "gst-rate",
    re: /\b(?:gst|cgst|sgst|igst|tax|cess)(?:Rate|Pct|Percent)?\s*[:=]\s*(?:new BigDecimal\(\s*)?["']?(?:0?\.(?:05|12|18|28)|5|12|18|28)(?:\.0+)?["']?\s*\)?\s*[;,)]|["'](?:5|12|18|28)\s*%["']/i,
    why: "GST / cess rates come from the HSN tax table (effective-dated), never a literal (rule 13).",
  },
  {
    id: "state-list",
    re: new RegExp(`["'](?:${STATES})["']`),
    why: "States come from the state table / API (rule 13), not a literal list.",
  },
  {
    id: "schedule-list",
    re: /\[\s*["'](?:OTC|H|H1|X|G|NDPS)["']\s*,\s*["'](?:OTC|H|H1|X|G|NDPS)["']/,
    why: "Drug schedules come from the drug_schedule lookup / API (rule 13).",
  },
  {
    id: "money-float",
    re: /\b(?:double|float|Double|Float)\s+\w*(?:amount|price|rate|mrp|ptr|total|tax|gst|discount)\w*\s*[=;]/i,
    why: "Money and tax are BigDecimal (rule 5), never double / float.",
  },
  {
    // The phone app was written after this rule, so it starts clean. `total` alone is left out: it is also a count of rows.
    id: "money-number",
    only: /^apps\/mobile\//,
    re: /\b\w*(?:amount|price|mrp|ptr|balance|outstanding|payable|netRate|grandTotal)\w*\??\s*:\s*number\b|\b(?:Number|parseFloat|Number\.parseFloat)\(\s*[\w.?![\]]*(?:amount|price|mrp|ptr|balance|outstanding|payable|rate|total|due)\w*/i,
    why: "Money is the API's string or a Decimal (rule 5), never a JS number. Show it with <Amount>, work with `d()` of billing-engine.",
  },
];

function listPackages() {
  const dir = join(ROOT, "packages");
  if (!existsSync(dir)) return [];
  return readdirSync(dir).filter((p) => existsSync(join(dir, p, "src"))).map((p) => `packages/${p}/src`);
}

function* files(dir) {
  for (const name of readdirSync(dir)) {
    if (name === "node_modules" || name.startsWith(".")) continue;
    const p = join(dir, name);
    if (statSync(p).isDirectory()) yield* files(p);
    else if (EXT.test(name)) yield p;
  }
}

let problems = 0;
for (const t of targets) {
  const abs = join(ROOT, t);
  if (!existsSync(abs)) continue;
  for (const file of files(abs)) {
    const rel = relative(ROOT, file);
    if (SKIP.some((r) => r.test(rel))) continue;
    readFileSync(file, "utf8").split("\n").forEach((line, i) => {
      if (line.includes("hardcode-ok:")) return;
      if (/^\s*(\*|\/\*|\/\/)/.test(line)) return; // comments may name the rules they follow
      const code = line.replace(/\/\/.*$/, "").replace(/\/\*.*?\*\//g, "");
      for (const rule of RULES) {
        if (rule.only && !rule.only.test(rel)) continue;
        if (rule.re.test(code)) {
          problems += 1;
          console.log(`${rel}:${i + 1}  [${rule.id}] ${rule.why}\n    ${line.trim()}`);
        }
      }
    });
  }
}

if (problems > 0) {
  console.log(`\n✗ check:hardcode found ${problems} problem(s). Fix them, or mark a real exception with "hardcode-ok: <reason>".`);
  process.exit(1);
}
console.log(`✓ check:hardcode: no problems in ${targets.join(", ")}`);
