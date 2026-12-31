/**
 * What the real desktop app costs: start time, memory per process and processor use at rest, on the built web app and a
 * stand-in API. Run: pnpm --filter web build && pnpm --filter desktop measure
 */
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { createRequire } from "node:module";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const { _electron } = createRequire(join(here, "..", "web", "package.json"))("@playwright/test");
const executablePath = createRequire(join(here, "package.json"))("electron");
const server = createServer((_req, res) => res.writeHead(401, { "content-type": "application/problem+json" }).end(JSON.stringify({ status: 401, code: "AUTH_UNAUTHENTICATED" })));
await new Promise((r) => server.listen(0, "127.0.0.1", r));
const data = mkdtempSync(join(tmpdir(), "meno-desktop-measure-"));
writeFileSync(join(data, "config.json"), JSON.stringify({ apiUrl: `http://127.0.0.1:${server.address().port}` }));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

/** Chromium switches to compare: MEASURE_ARGS="--disable-gpu". MEASURE_RUNS: how many starts (the first ones fill the code cache). */
const extra = (process.env.MEASURE_ARGS ?? "").split(" ").filter(Boolean);
const runs = Number(process.env.MEASURE_RUNS ?? 3);

async function once() {
  const started = Date.now();
  const app = await _electron.launch({ executablePath, args: [here, `--user-data-dir=${data}`, ...extra] });
  const page = await app.firstWindow();
  await page.getByTestId("login-form").waitFor({ timeout: 60_000 });
  const ready = Date.now() - started;
  const usage = () => app.evaluate(({ app }) => app.getAppMetrics().map((m) => ({ type: m.type, mb: Math.round(m.memory.workingSetSize / 1024), cpu: m.cpu.percentCPUUsage, wakeups: m.cpu.idleWakeupsPerSecond })));
  await wait(4_000);
  await usage(); // processor use is counted since the call before
  await wait(8_000);
  const rest = await usage();
  const heap = await page.evaluate(() => Math.round(performance.memory.usedJSHeapSize / 1048576));
  const win = await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().length);
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].minimize());
  await wait(4_000);
  await usage();
  await wait(4_000);
  const minimised = await usage();
  await app.close();
  const sum = (l, k) => l.reduce((a, m) => a + m[k], 0);
  return { ready, totalMb: sum(rest, "mb"), restCpu: +sum(rest, "cpu").toFixed(2), wakeups: Math.round(sum(rest, "wakeups")), minimisedMb: sum(minimised, "mb"), minimisedCpu: +sum(minimised, "cpu").toFixed(2), heapMb: heap, windows: win, processes: rest.map((m) => `${m.type} ${m.mb}`).join(", ") };
}
try {
  for (let i = 0; i < runs; i += 1) console.log(JSON.stringify(await once()));
} finally {
  server.close();
  rmSync(data, { recursive: true, force: true });
}
