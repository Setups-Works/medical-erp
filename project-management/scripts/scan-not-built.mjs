// Scans the web app for every "Not built yet" style message a user can see, and CURRENT_STATE.md for work marked as
// unverified, into src/generated/not-built.json (Hub → Not built yet). Committed, so hosts without ../apps still work.
import fs from "node:fs";
import path from "node:path";

const repo = path.resolve(process.cwd(), "..");
const web = path.join(repo, "apps/web/src");
const out = path.resolve(process.cwd(), "src/generated/not-built.json");
if (!fs.existsSync(web)) {
  console.log("[not-built] ../apps/web not found; keeping the committed not-built.json");
  process.exit(0);
}

const walk = (dir) =>
  fs.readdirSync(dir, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(path.join(dir, e.name)) : [path.join(dir, e.name)]));
const files = walk(web)
  .filter((f) => /\.tsx?$/.test(f) && !/\.test\.|\/locales\/|mocks|__tests__/.test(f))
  .sort();
const source = new Map(files.map((f) => [f, fs.readFileSync(f, "utf8")]));
const rel = (f) => path.relative(web, f).split(path.sep).join("/");

const GAP = /not built|not available yet|(?<!doesn&rsquo;t )come[sr]? (with|later)|later release|are not available|is not available yet/i;
/** Wording that matches but is a normal state of the product, not missing work. */
const NORMAL = /keystore|This order page|tile-unavailable|^Not available yet$|^\{?"?Not built yet"?\}?;?$|NOT_BUILT_YET =|aria-label="Not built yet"|>Not built yet<\/h2>|title="Not built yet"|>Not built yet<\/Badge>/i;

const routeOfPage = (f) => {
  const dirs = rel(path.dirname(f)).replace(/^app\/?/, "").split("/").filter((s) => s && !s.startsWith("("));
  return `/${dirs.join("/")}`;
};
/** The screens that show a file: follow who imports it until a page.tsx is reached. */
function routes(file) {
  const found = new Set();
  const seen = new Set([file]);
  let layer = [file];
  for (let depth = 0; depth < 4 && layer.length && !found.size; depth++) {
    const next = [];
    for (const f of layer) {
      if (f.endsWith("page.tsx") && rel(f).startsWith("app/")) {
        found.add(routeOfPage(f));
        continue;
      }
      const name = path.basename(f).replace(/\.tsx?$/, "");
      const feature = rel(f).match(/^features\/([^/]+)\//)?.[1];
      for (const [g, s] of source) {
        if (seen.has(g)) continue;
        const sameFeature = feature && rel(g).startsWith(`features/${feature}/`);
        const imports = [...s.matchAll(/from\s+"([^"]+)"/g)].some(([, spec]) => {
          if (path.basename(spec) !== name) return false;
          if (spec.startsWith(".")) return path.resolve(path.dirname(g), spec) === f.replace(/\.tsx?$/, "");
          return sameFeature || spec.endsWith(rel(f).replace(/\.tsx?$/, ""));
        });
        if (imports) {
          seen.add(g);
          next.push(g);
        }
      }
    }
    layer = next;
  }
  for (const f of layer) if (f.endsWith("page.tsx")) found.add(routeOfPage(f));
  return [...found].sort();
}

/** A shared constant (features/x/utils.ts) is shown only by the files that name it, not by every importer of its module. */
function routesOfText(file, lines, index) {
  if (file.endsWith(".tsx")) return routes(file);
  const name = lines.slice(0, index + 1).reverse().map((l) => l.match(/^export const ([A-Z][A-Z0-9_]+)\b/)?.[1]).find(Boolean);
  if (!name) return routes(file);
  const users = [...source].filter(([g, s]) => g !== file && new RegExp(`\\b${name}\\b`).test(s));
  return [...new Set(users.flatMap(([g]) => routes(g)))].sort();
}

const notices = [];
for (const [file, s] of source) {
  // Comments are blanked (line numbers kept): only text the code can render counts.
  const body = s.replace(/\/\*[\s\S]*?\*\//g, (m) => "\n".repeat(m.split("\n").length - 1));
  const lines = body.split("\n");
  lines.forEach((raw, i) => {
    const line = raw.trim();
    if (line.startsWith("//") || line.startsWith("import ") || !GAP.test(line) || NORMAL.test(line)) return;
    const text = line
      .replace(/<[^>]*>/g, " ")
      .replace(/&rsquo;/g, "’")
      .replace(/&[lr]dquo;/g, '"')
      .replace(/^(export )?const \w+[^=]*=\s*/, "")
      .replace(/\{" "\}/g, " ")
      .replace(/^\{?["'`]|["'`]\}?[;,]?$/g, "")
      .replace(/\s+/g, " ")
      .trim();
    // Identifiers such as {CLAIM_NOT_BUILT} are reported where their text is defined.
    if (!GAP.test(text)) return;
    const on = routesOfText(file, lines, i);
    // No screen shows it (an unused component): nobody sees the message.
    if (on.length) notices.push({ file: `apps/web/src/${rel(file)}`, line: i + 1, text, routes: on });
  });
}

const statePath = path.join(repo, "docs/planning/CURRENT_STATE.md");
const unverified = !fs.existsSync(statePath)
  ? []
  : fs
      .readFileSync(statePath, "utf8")
      .split("\n")
      .filter((l) => l.startsWith("|") && /not verified|not run|not (yet )?compiled|not tested|never tried|not been run/i.test(l))
      .map((l) => {
        const [area = "", status = "", note = ""] = l.split("|").slice(1).map((c) => c.trim().replace(/\*\*/g, ""));
        return { area, note: (note || status).slice(0, 400) };
      });

fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, `${JSON.stringify({ notices, unverified }, null, 2)}\n`);
console.log(`[not-built] ${notices.length} on-screen notices, ${unverified.length} unverified areas`);
