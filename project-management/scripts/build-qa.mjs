// Collects the facts Hub → QA testing builds its test cases from, into src/generated/qa.json:
//   pages      docs/product/PAGES.md + what each screen really has (fields, buttons, API calls) read from apps/web
//   endpoints  contracts/openapi/marunthagam-api.yaml (permission, parameters, a sample body)
// The wording of the cases lives in src/lib/qa-cases.ts. Runs before dev and build; the result is committed, so hosts
// without the rest of the repository still work.
import fs from "node:fs";
import path from "node:path";

const repo = path.resolve(process.cwd(), "..");
const src = path.join(repo, "apps/web/src");
const spec = path.join(repo, "contracts/openapi/marunthagam-api.yaml");
const list = path.join(repo, "docs/product/PAGES.md");
const out = path.resolve(process.cwd(), "src/generated/qa.json");
if (![src, spec, list].every((p) => fs.existsSync(p))) {
  console.log("[qa] repository sources not found; keeping the committed qa.json");
  process.exit(0);
}
const { parse } = await import("yaml");

// ---------------------------------------------------------------- endpoints
const api = parse(fs.readFileSync(spec, "utf8"), { maxAliasCount: -1 });
const deref = (s) => (s?.$ref ? (api.components.schemas[s.$ref.split("/").pop()] ?? {}) : (s ?? {}));
const ID = "00000000-0000-0000-0000-000000000000";

/** Values by field name first (synthetic, same conventions as scripts/dev/seed-staging.mjs), then by type. */
const BY_NAME = [
  [/e-?mail/i, "qa@seed.example"],
  [/gstin/i, "33ABCDE1234F1Z7"],
  [/^pan$|panNumber/i, "ABCDE1234F"],
  [/mobile|phone|whatsapp/i, "9000000001"],
  [/^pin$|pin_?code|postal/i, "600001"],
  [/^(city|district)$/i, "Chennai"],
  [/^code$/i, "QA1"],
  [/ifsc/i, "HDFC0000001"],
  [/hsn/i, "30049099"],
  [/stateCode/i, "33"],
  [/password/i, "<password>"],
  [/token|secret|otp|apiKey/i, "<secret>"],
  [/^expiry$/i, "12/2030"],
  [/^(free)?qty$|quantity/i, "1"],
  [/reason|note|remark|comment/i, "QA test"],
];
/** A value the contract's own pattern accepts: the usual one, a word the pattern lists, or a common shape. */
const SHAPES = ["1", "10.00", "10:00", "QA-TEST", "QATEST", "QA_TEST", "qa_test", "9000000001", "600001", "33", "123456789012", "998800", "30049099", "Q1"];
function fitting(pattern, value) {
  let re;
  try {
    re = new RegExp(`^(?:${pattern.replace("(?i)", "").replaceAll("\\p{Cntrl}", "\\x00-\\x1f")})$`);
  } catch {
    return value;
  }
  const words = pattern.replace(/^\(\?i\)/, "").replace(/[\^$()?]/g, "").split("|").filter((w) => /^[\w-]+$/.test(w));
  return [value, ...words, ...SHAPES].find((v) => v && re.test(v)) ?? value;
}
const PLACEHOLDER = /^QA tes/;
function sample(schema, name = "", depth = 0) {
  const s = deref(schema);
  const v = plainSample(s, name, depth);
  return s.pattern && typeof v === "string" && !/^[<{]/.test(v) ? fitting(s.pattern, v) : v;
}
function plainSample(schema, name = "", depth = 0) {
  const s = deref(schema);
  if (s.example !== undefined) return s.example;
  if (s.enum) return s.enum[0];
  if (s.allOf) return Object.assign({}, ...s.allOf.map((x) => sample(x, name, depth)));
  if (s.oneOf || s.anyOf) return sample((s.oneOf ?? s.anyOf)[0], name, depth);
  const type = Array.isArray(s.type) ? s.type.find((t) => t !== "null") : s.type;
  if (type === "array") return depth > 3 ? [] : [sample(s.items, name, depth + 1)];
  if (type === "object" || s.properties) {
    if (depth > 3) return {};
    const all = Object.entries(s.properties ?? {}).map(([k, v]) => [k, sample(v, k, depth + 1)]);
    // Inside a line or an address, an optional field nobody has a real value for is better left out
    const needed = new Set(s.required ?? []);
    return Object.fromEntries(depth === 0 || !needed.size ? all : all.filter(([k, v]) => needed.has(k) || !PLACEHOLDER.test(String(v))));
  }
  if (type === "boolean") return false;
  if (type === "integer" || type === "number") return Math.max(s.minimum ?? 1, 1);
  if (s.format === "uuid") return ID;
  if (s.format === "date") return "{today}";
  if (s.format === "date-time") return "{today}T10:00:00Z";
  const known = BY_NAME.find(([re]) => re.test(name));
  if (known) return known[1];
  if (/date$/i.test(name)) return "{today}";
  if (/amount|price|rate|mrp|qty|quantity|percent|value|total|cost/i.test(name)) return "10.00";
  return "QA test".slice(0, s.maxLength ?? 7).padEnd(s.minLength ?? 0, "x");
}

const VERBS = ["get", "post", "put", "patch", "delete"];
const endpoints = [];
for (const [route, item] of Object.entries(api.paths)) {
  for (const verb of VERBS) {
    const o = item[verb];
    if (!o) continue;
    const params = [...(item.parameters ?? []), ...(o.parameters ?? [])];
    const content = o.requestBody?.content ?? {};
    const json = content["application/json"]?.schema;
    const ok = Object.keys(o.responses ?? {}).filter((c) => c.startsWith("2") || c.startsWith("3"));
    endpoints.push({
      method: verb.toUpperCase(),
      path: route,
      tag: o.tags?.[0] ?? "Other",
      name: o.summary ?? o.operationId,
      about: (o.description ?? "").trim(),
      // "Needs a.b.c" in the description is how the contract names the permission.
      perm: o.description?.match(/\b[a-z]+(?:\.[a-z_]+){2,}\b/)?.[0] ?? "",
      open: Array.isArray(o.security) && o.security.length === 0,
      query: params.filter((p) => p.in === "query").map((p) => p.name + (p.required ? "*" : "")),
      headers: params.filter((p) => p.in === "header").map((p) => p.name),
      required: json ? (deref(json).required ?? []) : [],
      body: json ? sample(json) : null,
      upload: !json && Object.keys(content).length > 0,
      // The form field that takes the file, and the other fields of the form
      form: Object.entries(deref(content["multipart/form-data"]?.schema).properties ?? {}).map(([k, v]) => ({ name: k, file: deref(v).format === "binary" })),
      ok: ok.length ? ok : ["200"],
    });
  }
}
endpoints.sort((a, b) => a.tag.localeCompare(b.tag) || a.path.localeCompare(b.path) || VERBS.indexOf(a.method.toLowerCase()) - VERBS.indexOf(b.method.toLowerCase()));
const known = new Set(endpoints.map((e) => `${e.method} ${e.path}`));

// ---------------------------------------------------------------- what a screen has
const cache = new Map();
const read = (f) => {
  if (!cache.has(f)) cache.set(f, fs.readFileSync(f, "utf8").replace(/\/\*[\s\S]*?\*\//g, "").replace(/^\s*\/\/.*$/gm, ""));
  return cache.get(f);
};
function resolve(spec, from) {
  const base = spec.startsWith("@/") ? path.join(src, spec.slice(2)) : spec.startsWith(".") ? path.resolve(path.dirname(from), spec) : null;
  if (!base) return null;
  return [`${base}.tsx`, `${base}.ts`, `${base}/index.tsx`, `${base}/index.ts`].find((f) => fs.existsSync(f)) ?? null;
}
const importsOf = (f) =>
  [
    ...[...read(f).matchAll(/import\s+(?!type\b)([^;]*?)\s+from\s+"([^"]+)"/g)].map(([, names, spec]) => ({ names: names.replace(/[{}]/g, " ").split(",").map((n) => n.trim().replace(/^type\s.*/, "").split(/\s+as\s+/)[0].trim()).filter(Boolean), file: resolve(spec, f) })),
    ...[...read(f).matchAll(/import\("([^"]+)"\)/g)].map(([, spec]) => ({ names: [], file: resolve(spec, f) })),
  ].filter((i) => i.file);

/** The opening tag starting at `i`, and where it ends: `>` inside {…} or quotes does not close it. */
function tagAt(s, i) {
  let depth = 0;
  let quote = "";
  for (let j = i; j < s.length && j < i + 4000; j++) {
    const c = s[j];
    if (quote) {
      if (c === quote) quote = "";
    } else if (c === '"' || c === "`" || (c === "'" && depth > 0)) quote = c;
    else if (c === "{") depth++;
    else if (c === "}") depth--;
    else if (c === ">" && depth === 0) return { tag: s.slice(i, j + 1), end: j + 1 };
  }
  return null;
}
const plain = (t) => t.replace(/&rsquo;|&apos;/g, "’").replace(/&amp;/g, "&").replace(/&nbsp;/g, " ").replace(/&[lr]dquo;/g, '"').replace(/\s+/g, " ").trim();

/** Calls made by a hook or helper: only its own top-level block of the file, plus the blocks it uses. */
function callsIn(file, names, seen) {
  const s = read(file);
  const starts = [...s.matchAll(/^(?:export\s+)?(?:async\s+)?(?:const|function)\s+(\w+)/gm)];
  const blocks = new Map(starts.map((m, i) => [m[1], s.slice(m.index, starts[i + 1]?.index ?? s.length)]));
  const found = [];
  const queue = [...names];
  while (queue.length) {
    const n = queue.pop();
    const id = `${file}#${n}`;
    if (seen.has(id) || !blocks.has(n)) continue;
    seen.add(id);
    const block = blocks.get(n);
    found.push(...calls(block));
    for (const other of blocks.keys()) if (other !== n && new RegExp(`\\b${other}\\b`).test(block)) queue.push(other);
    for (const i of importsOf(file)) {
      if (i.file.startsWith(path.join(src, "lib"))) continue;
      const used = i.names.filter((x) => new RegExp(`\\b${x}\\b`).test(block));
      if (used.length) found.push(...callsIn(i.file, used, seen));
    }
  }
  return found;
}
const calls = (s) => [...s.matchAll(/\bapi\.(get|post|put|patch|delete)\w*\(\s*["`](\/api\/v1\/[^"`]+)["`]/g)].map(([, m, p]) => `${m.toUpperCase()} ${p}`).filter((k) => known.has(k));

function screenFacts(page) {
  const fields = new Map();
  const buttons = new Set();
  const uses = new Set();
  const seen = new Set([page]);
  const hooks = new Set();
  const queue = [[page, 0]];
  while (queue.length) {
    const [f, depth] = queue.shift();
    const s = read(f);
    for (const k of calls(s)) uses.add(k);
    for (const m of s.matchAll(/<Field\s/g)) {
      const t = tagAt(s, m.index)?.tag ?? "";
      const label = t.match(/\slabel=(?:"([^"]+)"|\{"([^"]+)"\})/);
      const name = label && plain(label[1] ?? label[2]);
      if (name) fields.set(name, { name, required: !!fields.get(name)?.required || /\srequired(?=[\s/>])/.test(t.replace(/\{[^{}]*\}/g, "{}")) });
    }
    for (const m of s.matchAll(/<Button[\s>]/g)) {
      const t = tagAt(s, m.index);
      if (!t || t.tag.endsWith("/>")) continue;
      const inner = s.slice(t.end, s.indexOf("</Button>", t.end));
      const text = plain(inner.replace(/<Kbd>[\s\S]*?<\/Kbd>/g, "").replace(/\{[^{}]*\?\s*"([^"]*)"\s*:\s*"([^"]*)"\}/g, "$2").replace(/<[^>]*>/g, " ").replace(/\{[^{}]*\}/g, " "));
      if (/^[A-Z][\w’,&/ -]{1,40}$/.test(text)) buttons.add(text);
    }
    if (depth > 6) continue;
    for (const i of importsOf(f)) {
      const r = path.relative(src, i.file);
      if (/^(lib|config|styles|types|stores|components)\//.test(r)) continue;
      if (i.file.endsWith(".tsx") && !seen.has(i.file)) {
        seen.add(i.file);
        queue.push([i.file, depth + 1]);
      } else if (i.file.endsWith(".ts")) for (const k of callsIn(i.file, i.names.filter((n) => new RegExp(`\\b${n}\\b`, "g").test(s)), hooks)) uses.add(k);
    }
  }
  return { fields: [...fields.values()], buttons: [...buttons], uses: [...uses].sort() };
}

const walk = (d) => fs.readdirSync(d, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(path.join(d, e.name)) : [path.join(d, e.name)]));
const shape = (r) => r.split("?")[0].replace(/\[[^\]]+\]/g, "[]").replace(/(.)\/$/, "$1");
const files = new Map();
for (const f of walk(path.join(src, "app"))) {
  if (!f.endsWith("/page.tsx")) continue;
  const parts = path.relative(path.join(src, "app"), path.dirname(f)).split(path.sep).filter((p) => p && !p.startsWith("("));
  files.set(shape(`/${parts.join("/")}`), f);
}
// The app is a static build, so "/x/[id]" is served by /x/detail?id=… and "/x/[id]/ledger" by /x/ledger?id=….
const urlFor = (route) => {
  const r = shape(route);
  return [r, r.replace(/\/\[\]/g, "/detail"), r.replace(/\/\[\]/g, "")].find((x) => files.has(x));
};

const features = {};
for (const line of fs.readFileSync(path.join(repo, "docs/product/FEATURES.md"), "utf8").split("\n")) {
  const c = line.split("|").map((x) => x.trim());
  if (/^[A-Z]{3}-\d{2}$/.test(c[1] ?? "")) features[c[1]] = c[2].replace(/\*\*|`/g, "").replace(/\[([^\]]+)\]\([^)]+\)/g, "$1").replace(/⚠/g, "").trim();
}

const pages = [];
let group = "";
for (const line of fs.readFileSync(list, "utf8").split("\n")) {
  const h = line.match(/^## (.+)$/);
  if (h) group = h[1].trim();
  const c = line.split("|").map((x) => x.trim());
  if (c.length <= 9 || !/^`(\/|desktop:|mobile:)/.test(c[2])) continue;
  const route = c[2].replace(/`/g, "");
  const url = route.startsWith("/") ? urlFor(route) : undefined;
  const file = url && files.get(url);
  pages.push({ group, name: c[1], route, about: c[3], features: c[4].match(/[A-Z]{3}-\d{2}/g) ?? [], phase: c[5], backend: c[6], frontend: c[7], roles: c[8], qa: c[9], url: url ?? "", ...(file ? screenFacts(file) : { fields: [], buttons: [], uses: [] }) });
}

const used = new Set(pages.flatMap((p) => p.features));
const lines = (a) => `[\n${a.map((x) => JSON.stringify(x)).join(",\n")}\n]`;
fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, `{"features":${JSON.stringify(Object.fromEntries(Object.entries(features).filter(([k]) => used.has(k))), null, 1)},\n"pages":${lines(pages)},\n"endpoints":${lines(endpoints)}}\n`);
console.log(`[qa] ${pages.length} pages (${pages.filter((p) => p.url).length} found in the web app), ${endpoints.length} endpoints`);
