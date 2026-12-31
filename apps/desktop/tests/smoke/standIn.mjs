/**
 * A signed-in stand-in for marunthagam-api, for measuring the desktop app: the web app's own mock handlers behind a real
 * HTTP port on this computer, with a synthetic shop that is already live. LATENCY_MS is added to every answer, like a
 * server across the internet. The offline copy is grown to MEDICINES, as a real shop's is. Synthetic data only.
 */
import { randomUUID } from "node:crypto";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const here = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const web = join(here, "..", "web");

/** The handlers are TypeScript with the web app's path names; esbuild comes with vitest. */
async function loadHandlers() {
  const vitest = createRequire(join(here, "package.json")).resolve("vitest/package.json");
  const vite = createRequire(vitest).resolve("vite/package.json");
  const esbuild = createRequire(vite)("esbuild");
  const dir = mkdtempSync(join(web, "node_modules", ".stand-in-"));
  try {
    const entry = join(web, "src", "lib", "mocks", "handlers.ts");
    const db = join(web, "src", "lib", "mocks", "db.ts");
    writeFileSync(join(dir, "entry.ts"), `export { builtHandlers, proposedHandlers } from ${JSON.stringify(entry)};\nexport { db } from ${JSON.stringify(db)};\nexport { getResponse } from "msw";\n`);
    const out = join(dir, "handlers.mjs");
    await esbuild.build({ entryPoints: [join(dir, "entry.ts")], outfile: out, bundle: true, platform: "node", format: "esm", tsconfig: join(web, "tsconfig.json"), nodePaths: [join(web, "node_modules")], logLevel: "error", banner: { js: 'import { createRequire as __cr } from "node:module"; const require = __cr(import.meta.url);' } });
    const memory = new Map();
    const storage = { getItem: (k) => memory.get(k) ?? null, setItem: (k, v) => void memory.set(k, String(v)), removeItem: (k) => void memory.delete(k) };
    globalThis.sessionStorage ??= storage;
    globalThis.localStorage ??= storage;
    return await import(pathToFileURL(out).href);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

/** `medicines` in parts of 100, from the few the mock knows. */
function grow(answer, medicines, held) {
  const model = grow.model ?? (grow.model = answer.parts[0]?.items);
  if (!model) return answer;
  const parts = [];
  for (let no = 0; no * 100 < medicines; no += 1) {
    const hash = `s${medicines}-${no}`;
    if (held.some((p) => p.no === no && p.hash === hash)) continue;
    const items = Array.from({ length: 100 }, (_, i) => {
      const m = model[i % model.length];
      const n = no * 100 + i;
      return { ...m, id: `${n.toString(16).padStart(8, "0")}${m.id.slice(8)}`, name: n < model.length ? m.name : `${m.name} ${n}`, code: `M${n}`, barcodes: [String(8900000000000 + n)] };
    });
    parts.push({ no, hash, items });
  }
  return { ...answer, parts };
}

export async function startStandIn({ latencyMs = 0, medicines = 10_000 } = {}) {
  const { builtHandlers, proposedHandlers, db, getResponse } = await loadHandlers();
  const handlers = [...proposedHandlers, ...builtHandlers];
  const state = db.get();
  const tenantId = randomUUID();
  const user = { id: randomUUID(), tenantId, email: "owner@bench.test", password: randomUUID(), fullName: "Synthetic Owner", mobile: "9000000000", roles: ["OWNER"], emailVerified: true, mobileVerified: true };
  state.tenants[tenantId] = { id: tenantId, name: "Synthetic Medicals", stateCode: "33", licences: {}, branches: [], settings: {}, progress: {}, live: true };
  state.users.push(user);
  state.sessionUserId = user.id;
  const calls = [];
  const setting = { latencyMs, down: false };
  const server = createServer(async (req, res) => {
    if (setting.down) return void req.socket.destroy();
    const chunks = [];
    for await (const c of req) chunks.push(c);
    const body = Buffer.concat(chunks);
    const at = Date.now();
    calls.push({ at, method: req.method, path: req.url, token: Boolean(req.headers.authorization) });
    const request = new Request(`http://${req.headers.host}${req.url}`, { method: req.method, headers: req.headers, body: body.length ? body : undefined });
    let answer = await getResponse(handlers, request).catch(() => undefined);
    let bytes = answer ? Buffer.from(await answer.arrayBuffer()) : Buffer.from("{}");
    if (answer?.ok && req.url.startsWith("/api/v1/pos/offline-catalogue/changes")) bytes = Buffer.from(JSON.stringify(grow(JSON.parse(bytes.toString("utf8")), medicines, JSON.parse(body.toString("utf8")).parts ?? [])));
    const wait = setting.latencyMs - (Date.now() - at);
    if (wait > 0) await new Promise((r) => setTimeout(r, wait));
    const headers = Object.fromEntries(answer ? answer.headers : [["content-type", "application/problem+json"]]);
    delete headers["content-length"];
    res.writeHead(answer?.status ?? 404, headers).end(bytes);
  });
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  return { origin: `http://127.0.0.1:${server.address().port}`, calls, setting, state, user, close: () => (server.closeAllConnections(), server.close()) };
}
