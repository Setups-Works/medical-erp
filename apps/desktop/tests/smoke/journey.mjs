/**
 * How long a signed-in person waits: first start, later starts, the billing screen, moving between pages, memory, and a
 * restart without a connection. The real app on the built web app and a stand-in API (standIn.mjs).
 * Run: pnpm --filter web build && pnpm --filter desktop journey
 * LATENCY_MS (60): the server's distance. RUNS (5): later starts. SLOW_CPU (1): 4 is an old counter PC, for the page moves.
 */
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { startStandIn } from "./standIn.mjs";

const here = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const { _electron } = createRequire(join(here, "..", "web", "package.json"))("@playwright/test");
const executablePath = createRequire(join(here, "package.json"))("electron");
const latencyMs = Number(process.env.LATENCY_MS ?? 60);
const runs = Number(process.env.RUNS ?? 5);
const slow = Number(process.env.SLOW_CPU ?? 1);
const PAGES = ["/sales/pos/", "/sales/invoices/", "/masters/items/", "/inventory/stock/", "/purchase/invoices/", "/masters/customers/", "/dashboard/"];

const api = await startStandIn({ latencyMs });
const data = mkdtempSync(join(tmpdir(), "meno-desktop-journey-"));
writeFileSync(join(data, "config.json"), JSON.stringify({ apiUrl: api.origin }));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const median = (l) => [...l].sort((a, b) => a - b)[Math.floor(l.length / 2)];

async function start() {
  const spawned = Date.now();
  api.calls.length = 0;
  const app = await _electron.launch({ executablePath, args: [here, `--user-data-dir=${data}`] });
  const page = await app.firstWindow();
  await page.getByTestId("sidebar").waitFor({ timeout: 60_000 });
  const framed = Date.now() - spawned;
  const at = await page.evaluate(() => ({ origin: performance.timeOrigin, fcp: performance.getEntriesByName("first-contentful-paint")[0]?.startTime ?? 0 }));
  const created = await app.evaluate(() => process.getCreationTime());
  const wall = (t) => Math.round(t - created);
  return { app, page, times: { load: wall(at.origin), firstPaint: wall(at.origin + at.fcp), frame: framed - Math.round(created - spawned) }, spawned, created };
}

/** From the click (the app's own route change) until the page is there and nothing on it says "loading" any more. */
function move(page, route) {
  return page.evaluate(async (route) => {
    const from = performance.now();
    const before = performance.getEntriesByType("resource").length;
    window.next.router.push(route);
    const busy = () => location.pathname !== route || !document.querySelector("main")?.innerText.trim() || document.querySelector('main [aria-busy="true"], main .animate-pulse, main [data-slot="skeleton"]') || (route === "/sales/pos/" && !document.querySelector('[data-testid="pos-search"]'));
    let done = performance.now();
    for (let quiet = 0; quiet < 6 && performance.now() - from < 20_000; ) {
      await new Promise((r) => requestAnimationFrame(r));
      if (busy()) quiet = 0;
      else if (quiet++ === 0) done = performance.now();
    }
    return { ms: Math.round(done - from), files: performance.getEntriesByType("resource").length - before };
  }, route);
}

const memory = (app) => app.evaluate(({ app }) => app.getAppMetrics().map((m) => ({ type: m.type, mb: Math.round(m.memory.workingSetSize / 1024) })));

const out = { latencyMs, slow, starts: [] };
try {
  for (let i = 0; i <= runs; i += 1) {
    const { app, page, times, created } = await start();
    if (i === 0) {
      // The shop answered the branch question before, and this computer is a registered counter.
      await page.evaluate(() => {
        localStorage.setItem("meno.activeBranch", "all");
        return window.meno.device.set({ id: "0192f3a4-0000-7000-8000-000000000001", name: "Counter" });
      });
    }
    // Straight to billing, as a person at the counter goes.
    const pos = await move(page, "/sales/pos/");
    times.billing = Math.round(Date.now() - created);
    times.calls = api.calls.length;
    if (process.env.VERBOSE) console.log(api.calls.map((c) => `${Math.round(c.at - created)} ${c.method} ${c.path}`).join("\n"));
    out.starts.push(times);
    console.log(i === 0 ? "first" : "later", JSON.stringify(times), JSON.stringify(pos));
    await wait(i === 0 ? 6_000 : 2_500); // the code cache and the offline copy are written after the page is up
    if (i === runs) {
      if (slow > 1) await (await page.context().newCDPSession(page)).send("Emulation.setCPUThrottlingRate", { rate: slow });
      out.firstVisit = {};
      out.secondVisit = {};
      for (const kind of ["firstVisit", "secondVisit"]) {
        if (kind === "firstVisit") { await page.reload(); await page.getByTestId("sidebar").waitFor(); await wait(2_000); }
        for (const p of PAGES) { const m = await move(page, p); out[kind][p] = m.ms; await wait(400); }
      }
      const m = await memory(app);
      out.memory = { total: m.reduce((n, x) => n + x.mb, 0), by: m.map((x) => `${x.type} ${x.mb}`).join(", ") };
    }
    await app.close();
  }
  // The connection is down before the app starts.
  api.setting.down = true;
  const { app, page, times, created } = await start();
  await move(page, "/sales/pos/");
  times.billing = Math.round(Date.now() - created);
  await page.getByTestId("pos-search").fill("dolo");
  out.offline = times;
  await app.close();
} finally {
  api.close();
  rmSync(data, { recursive: true, force: true });
}
const later = out.starts.slice(1);
out.first = out.starts[0];
out.later = Object.fromEntries(Object.keys(later[0]).map((k) => [k, median(later.map((s) => s[k]))]));
delete out.starts;
console.log(JSON.stringify(out, null, 1));
