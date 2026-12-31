/**
 * The desktop app opens from the session kept on this computer (ADR-0035). In the real window: it opens before the server has
 * answered, a refusal ends it, another person's sign-in never shows under the first one's name, a bill made with no connection
 * after such a start is sent once, and Tally's keys open their screens but never leave a bill.
 * Each part has its own app and stand-in, so they run side by side. Run: pnpm --filter web build && pnpm --filter desktop smoke:kept
 */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { startStandIn } from "./standIn.mjs";

const here = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const { _electron } = createRequire(join(here, "..", "web", "package.json"))("@playwright/test");
const executablePath = createRequire(join(here, "package.json"))("electron");
const until = async (what, test, ms = 15_000) => {
  for (const end = Date.now() + ms; Date.now() < end; await new Promise((r) => setTimeout(r, 50))) if (await test()) return;
  assert.fail(what);
};

/** A counter that was signed in yesterday: registered, with its offline copy. */
async function counter(run) {
  const api = await startStandIn({ latencyMs: 20, medicines: 300 });
  const data = mkdtempSync(join(tmpdir(), "meno-desktop-kept-"));
  writeFileSync(join(data, "config.json"), JSON.stringify({ apiUrl: api.origin }));
  let app;
  const start = async () => {
    await app?.close();
    app = await _electron.launch({ executablePath, args: [here, `--user-data-dir=${data}`] });
    return app.firstWindow();
  };
  try {
    let page = await start();
    await page.getByTestId("sidebar").waitFor();
    await page.evaluate(async () => {
      localStorage.setItem("meno.activeBranch", "all");
      await window.meno.device.publicKey(); // registration makes the key the bills are signed with
      return window.meno.device.set({ id: "0192f3a4-0000-7000-8000-000000000001", name: "Counter" });
    });
    await page.reload();
    await until("the session is kept", () => page.evaluate(async () => JSON.parse((await window.meno.session.kept())?.session ?? "{}").edition !== undefined));
    await run({ api, start, app: () => app });
  } finally {
    await app?.close();
    api.close();
    rmSync(data, { recursive: true, force: true });
  }
}

const parts = {
  "opens before the server answers, and no call goes out without its token": ({ api, start }) => {
    return (async () => {
      api.setting.latencyMs = 3_000;
      api.calls.length = 0;
      const page = await start();
      await page.getByTestId("sidebar").waitFor();
      assert.deepEqual([...new Set(api.calls.map((c) => c.path))], ["/api/v1/auth/refresh"]);
      api.setting.latencyMs = 20;
      await until("the pages ask for their data", () => api.calls.length > 5);
      assert.deepEqual(api.calls.filter((c) => !c.token && !c.path.endsWith("/auth/refresh")).map((c) => c.path), []);
      assert.equal(api.calls.filter((c) => c.path === "/api/v1/auth/me").length, 1, "what the person may do is asked for afresh");
    })();
  },
  "a refused session ends at the sign-in page, with nothing kept": async ({ api, start }) => {
    api.state.sessionUserId = null;
    const page = await start();
    await page.getByTestId("login-form").waitFor();
    assert.equal(await page.evaluate(() => window.meno.session.load()), null);
  },
  "another person's sign-in opens as that person": async ({ api, start }) => {
    const other = { ...api.user, id: randomUUID(), email: "second@bench.test", mobile: "9000000001", fullName: "Second Person" };
    api.state.users.push(other);
    api.state.sessionUserId = other.id;
    const page = await start();
    await until("the second person's name", () => page.evaluate(() => /Second/.test(document.body.innerText) && !/Synthetic Owner/.test(document.body.innerText)).catch(() => false));
    await until("the second person is kept", () => page.evaluate(async (id) => JSON.parse((await window.meno.session.load()) ?? "{}").user?.id === id, other.id).catch(() => false));
  },
  "a bill made with no connection is sent once when it returns": async ({ api, start }) => {
    api.setting.down = true;
    let page = await start();
    await page.getByTestId("sidebar").waitFor();
    await page.evaluate(() => window.next.router.push("/sales/pos/"));
    await page.getByTestId("pos-search").fill("acme");
    await page.getByTestId("pos-result").first().click();
    await page.getByTestId("pos-line").waitFor();
    await page.keyboard.press("F10");
    await until("the bill is kept", async () => (await page.evaluate(() => window.meno.offline.pending())).length === 1);
    // It is still there after another start with no connection.
    page = await start();
    await page.getByTestId("sidebar").waitFor();
    assert.equal((await page.evaluate(() => window.meno.offline.pending())).length, 1);
    api.calls.length = 0;
    api.setting.down = false;
    await until("the bill is sent", async () => (await page.evaluate(() => window.meno.offline.pending())).length === 0, 60_000);
    assert.equal(api.calls.filter((c) => c.method === "POST" && c.path === "/api/v1/pos/offline-bills").length, 1);
  },
  "Tally's keys open their screens and never leave a bill": async ({ start, app }) => {
    const page = await start();
    await page.getByTestId("sidebar").waitFor();
    const at = (path) => until(path, () => page.evaluate((p) => location.pathname === p, path));
    await at("/dashboard/");
    await page.keyboard.press("F7");
    await at("/finance/journal/");
    await page.keyboard.press("Alt+F5");
    await at("/purchase/debit-notes/");
    await page.evaluate(() => window.next.router.push("/sales/pos/"));
    await page.getByTestId("pos-search").waitFor();
    for (const key of ["F5", "Alt+F7", "Control+F8", "Control+q"]) await page.keyboard.press(key);
    await new Promise((r) => setTimeout(r, 500));
    assert.equal(await page.evaluate(() => location.pathname), "/sales/pos/");
    const menu = await app().evaluate(({ Menu }) => Menu.getApplicationMenu().items.map((i) => i.label.replace("&", "")));
    for (const m of ["Vouchers", "Tools"]) assert.ok(menu.includes(m), `${m} in ${menu}`);
  },
};

const results = await Promise.allSettled(Object.entries(parts).map(([name, run]) => counter(run).then(() => console.log(`ok  ${name}`), (e) => { console.log(`NOT ${name}: ${e.message.split("\n").slice(0, 6).join(" ")}`); throw e; })));
if (results.some((r) => r.status === "rejected")) process.exit(1);
console.log("desktop kept-session smoke passed");
process.exit(0);
