// Calculation parity gate (Hub #377). Compares the Java run (backend TestVectorsTest -> target/vector-parity/java.json)
// with the TypeScript run (vitest --reporter=json) against the vectors on disk. Fails when:
//   - either side ran a different number of vectors than exist in contracts/test-vectors/
//   - the TypeScript engine failed or skipped any vector
//   - Java passed + still-pending does not cover every vector, or the two sides name different vectors
// Pending Java vectors (contracts/parity/java-pending.txt) are printed on every run so they stay visible.
// Usage: node scripts/vectors/check-parity.mjs <java.json> <vitest.json>
import fs from "node:fs";
import path from "node:path";

const [javaFile, tsFile] = process.argv.slice(2);
if (!javaFile || !tsFile) {
  console.error("usage: check-parity.mjs <java.json> <vitest.json>");
  process.exit(2);
}
const ROOT = path.resolve(import.meta.dirname, "../../contracts/test-vectors");
const walk = (d) =>
  fs.readdirSync(d, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(path.join(d, e.name)) : e.name.endsWith(".json") ? [path.join(d, e.name)] : []));

const disk = new Set();
for (const f of walk(ROOT)) {
  JSON.parse(fs.readFileSync(f, "utf8")).forEach((c, i) => disk.add(`${path.relative(ROOT, f).split(path.sep).join("/")}#${i}::${c.featureId} · ${c.name}`));
}

const errors = [];
const java = JSON.parse(fs.readFileSync(javaFile, "utf8"));
const vitest = JSON.parse(fs.readFileSync(tsFile, "utf8"));

const ts = new Map();
// vectors.test.ts runs cases in file order, so the position inside each describe block is the index.
for (const file of vitest.testResults) {
  const seen = new Map();
  for (const t of file.assertionResults) {
    const top = t.ancestorTitles.find((a) => a.endsWith(".json"));
    if (!top) continue;
    const i = seen.get(top) ?? 0;
    seen.set(top, i + 1);
    ts.set(`${top}#${i}::${t.title.replace(/ \[draft\]$/, "")}`, t.status);
  }
}

if (ts.size !== disk.size) errors.push(`TypeScript ran ${ts.size} vectors, ${disk.size} exist`);
for (const k of disk) if (!ts.has(k)) errors.push(`TypeScript missed: ${k}`);
for (const [k, s] of ts) if (s !== "passed") errors.push(`TypeScript ${s}: ${k}`);
for (const k of ts.keys()) if (!disk.has(k)) errors.push(`TypeScript ran an unknown vector: ${k}`);

if (java.total !== disk.size) errors.push(`Java ran ${java.total} vectors, ${disk.size} exist`);
const javaSeen = new Set([...java.passed, ...java.pending]);
if (javaSeen.size !== disk.size) errors.push(`Java passed + pending = ${javaSeen.size}, ${disk.size} exist`);
for (const k of disk) if (!javaSeen.has(k)) errors.push(`Java missed: ${k}`);
for (const k of javaSeen) if (!disk.has(k)) errors.push(`Java reported an unknown vector: ${k}`);
if (java.passed.length + java.pending.length !== disk.size) errors.push("Java passed and pending overlap or repeat");

console.log(`vectors on disk: ${disk.size} | TypeScript passed: ${[...ts.values()].filter((s) => s === "passed").length} | Java passed: ${java.passed.length} | Java pending (not implemented yet): ${java.pending.length}`);
if (java.pending.length) console.log(`::warning::Java engine has not implemented ${java.pending.length} of ${disk.size} vectors yet (contracts/parity/java-pending.txt)`);
if (errors.length) {
  console.error(errors.map((e) => `::error::${e}`).join("\n"));
  process.exit(1);
}
console.log("Parity gate OK: every vector accounted for on both sides.");
