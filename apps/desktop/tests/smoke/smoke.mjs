/**
 * Starts the real desktop app on the built web app and a stand-in API, and checks what only a real window can show:
 * the pages load, text recognition may run, links to the app's own pages open, the clipboard works, the addresses that go
 * on a bill are the public ones, and single sign-on comes back signed in. No real server, printer or account is used.
 * Run: pnpm --filter web build && pnpm --filter desktop smoke
 */
import assert from "node:assert/strict";
import { mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { createRequire } from "node:module";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
// Playwright belongs to apps/web; Electron to this package.
const { _electron } = createRequire(join(here, "..", "web", "package.json"))("@playwright/test");
const executablePath = createRequire(join(here, "package.json"))("electron");

const seen = [];
let signedIn = false;
const server = createServer((req, res) => {
  const url = new URL(req.url, "http://localhost");
  seen.push({ path: url.pathname, cookie: req.headers.cookie ?? "" });
  const go = (to, cookie) => res.writeHead(303, { location: to, ...(cookie ? { "set-cookie": cookie } : {}) }).end();
  if (url.pathname === "/api/v1/auth/sso/shop_1/start") return go(`${origin}/provider`, "meno_sso=state; Path=/api/v1/auth/sso; HttpOnly");
  if (url.pathname === "/provider") return res.writeHead(200, { "content-type": "text/html" }).end(`<a id="ok" href="/api/v1/auth/sso/oidc/callback?code=1&state=1">Continue</a>`);
  if (url.pathname === "/api/v1/auth/sso/oidc/callback") return go("https://web.example.test/dashboard/", "meno_refresh=signed-in; Path=/api/v1/auth; HttpOnly");
  const json = (status, body, headers) => res.writeHead(status, { "content-type": "application/json", ...headers }).end(JSON.stringify(body));
  if (signedIn && url.pathname === "/api/v1/auth/refresh") return json(200, { accessToken: "token" }, { "set-cookie": "meno_refresh=next; Path=/api/v1/auth; HttpOnly" });
  if (signedIn && url.pathname === "/api/v1/notifications") return json(200, { items: [{ id: "1", title: "Low stock" }] });
  res.writeHead(url.pathname.startsWith("/api/") ? 401 : 404, { "content-type": "application/problem+json" }).end(JSON.stringify({ status: 401, title: "Not signed in", code: "AUTH_UNAUTHENTICATED" }));
});
await new Promise((r) => server.listen(0, "127.0.0.1", r));
const origin = `http://127.0.0.1:${server.address().port}`;

const data = mkdtempSync(join(tmpdir(), "meno-desktop-smoke-"));
writeFileSync(join(data, "config.json"), JSON.stringify({ apiUrl: origin }));
const { MENO_API_URL: _a, MENO_WEB_URL: _w, MENO_DESKTOP_DEV_URL: _d, ...env } = process.env;
const app = await _electron.launch({ executablePath, args: [here, `--user-data-dir=${data}`, "--use-fake-device-for-media-stream"], env });
const step = async (name, run) => {
  await run();
  console.log(`ok  ${name}`);
};
try {
  const page = await app.firstWindow();
  await step("the web app opens at its own address", async () => {
    await page.waitForURL("meno://app/login/**", { timeout: 60_000 });
    await page.getByTestId("login-form").waitFor();
  });
  await step("text recognition may load its engine", async () => {
    const status = await page.evaluate(
      () =>
        new Promise((resolve, reject) => {
          const worker = new Worker("/ocr/worker.min.js");
          worker.onerror = (e) => reject(new Error(`worker: ${e.message}`));
          worker.onmessage = ({ data: m }) => m.status !== "progress" && resolve(`${m.status} ${m.status === "reject" ? m.data : ""}`.trim());
          worker.postMessage({ workerId: "w", jobId: "j", action: "load", payload: { options: { lstmOnly: true, corePath: "/ocr", logging: false } } });
        }),
    );
    assert.equal(status, "resolve");
  });
  await step("a link to one of the app's pages opens a second window", async () => {
    const opened = app.waitForEvent("window");
    await page.evaluate(() => {
      const a = Object.assign(document.createElement("a"), { href: "/forgot-password/", target: "_blank", rel: "noreferrer" });
      document.body.append(a);
      a.click();
    });
    const second = await opened;
    await second.waitForURL("meno://app/forgot-password/");
    await second.close();
  });
  await step("copying and notices are allowed, the position and the microphone refused", async () => {
    await page.bringToFront();
    // Pretend devices, so this computer's own microphone is never asked for. Asks only: nothing is put on the clipboard of the computer running this.
    const asked = await page.evaluate(async () => {
      const limit = (p) => Promise.race([p, new Promise((r) => setTimeout(() => r("no answer"), 5_000))]);
      return {
        position: await limit(new Promise((r) => navigator.geolocation.getCurrentPosition(() => r("allowed"), (e) => r(e.code === 1 ? "refused" : `code ${e.code}`)))),
        microphone: await limit(navigator.mediaDevices.getUserMedia({ audio: true }).then(() => "allowed", (e) => e.name)),
        notices: await limit(Notification.requestPermission()),
        copying: await limit(navigator.permissions.query({ name: "clipboard-write" }).then((r) => r.state)),
      };
    });
    assert.deepEqual(asked, { position: "refused", microphone: "NotAllowedError", notices: "granted", copying: "granted" });
  });
  await step("the web address is checked, kept and handed to the page", async () => {
    const result = await page.evaluate(async () => {
      const app = window.meno.app;
      return { before: app.addresses(), bad: await app.setWebAddress("meno://app"), good: await app.setWebAddress("https://web.example.test/x"), after: app.addresses() };
    });
    const kept = { web: "https://web.example.test", api: origin };
    assert.deepEqual(result, { before: { web: null, api: origin }, bad: null, good: kept, after: kept });
  });
  await step("single sign-on opens its own window and comes back signed in", async () => {
    await page.getByTestId("desktop-sso").click();
    await page.getByTestId("desktop-sso-link").fill("https://web.example.test/login/?sso=shop_1");
    await page.getByTestId("desktop-sso-go").click();
    const opened = app.waitForEvent("window");
    // Not Playwright's click: it waits for the page to move, and the app stops that move on purpose.
    await page.getByTestId("sso-start").evaluate((a) => a.click());
    const provider = await opened;
    await provider.locator("#ok").waitFor();
    assert.equal(await provider.evaluate(() => typeof window.meno), "undefined");
    seen.length = 0;
    const closed = provider.waitForEvent("close");
    await provider.locator("#ok").click().catch(() => undefined);
    await closed;
    // The app asks for its session again, now with the cookie the round trip set.
    for (let i = 0; i < 100 && !seen.some((r) => r.cookie.includes("meno_refresh=signed-in")); i += 1) await new Promise((r) => setTimeout(r, 100));
    assert.ok(seen.some((r) => r.path.startsWith("/api/v1/auth/") && r.cookie.includes("meno_refresh=signed-in")), "the sign-in cookie reaches the API");
  });
  await step("a passkey is asked for in the browser and only this computer's answer comes back", async () => {
    // Stands in for the computer's browser, so none opens.
    await app.evaluate(({ shell }) => void (shell.openExternal = async (url) => void (globalThis.__opened = url)));
    const answer = page.evaluate(() => window.meno.passkey.ask({ kind: "get", options: { challenge: "abc" } }));
    let opened;
    while (!(opened = await app.evaluate(() => globalThis.__opened))) await new Promise((r) => setTimeout(r, 50));
    const [address, hash] = opened.split("#");
    assert.equal(address, "https://web.example.test/passkey/");
    const q = JSON.parse(Buffer.from(hash, "base64url").toString("utf8"));
    const given = { credentialId: "Y3JlZA", clientDataJSON: "Y2xpZW50", authenticatorData: "YXV0aA", signature: "c2ln" };
    const send = (state) => fetch(`http://127.0.0.1:${q.port}/passkey?${new URLSearchParams({ state, answer: Buffer.from(JSON.stringify(given)).toString("base64url") })}`);
    assert.equal((await send("someone-else")).status, 404);
    assert.equal((await send(q.state)).status, 200);
    assert.deepEqual(await answer, { ok: true, answer: given });
  });
  await step("the offline copy and waiting bills are kept in the encrypted database", async () => {
    const id = "0192f3a4-0000-7000-8000-000000000001";
    const meds = (part, name) => JSON.stringify(Array.from({ length: 40 }, (_, i) => ({ id: `${part}-${i}`, name, batches: [1, 2].map((b) => ({ id: `${part}-${i}-${b}`, batchNo: `B${b}`, expiryDate: "2028-01-31", mrp: "112.00", rate: "112.00", onHandQty: "10" })) })));
    const all = Array.from({ length: 250 }, (_, no) => ({ no, hash: `h${no}`, items: meds(no, "Synthetic medicine") }));
    const result = await page.evaluate(
      async ([id, all, one]) => {
        const head = JSON.stringify({ tenantId: id, branchId: id });
        const hashes = Object.fromEntries(all.map((p) => [p.no, p.hash]));
        const timed = async (run) => {
          const at = performance.now();
          const value = await run();
          return [value, Math.round(performance.now() - at)];
        };
        const whole = await timed(() => window.meno.catalogue.save(JSON.stringify({ catalogue: { tenantId: id, branchId: id, items: all.flatMap((p) => JSON.parse(p.items)) } })));
        const parts = await timed(() => window.meno.catalogue.apply({ head, parts: all, hashes, reset: true }));
        const changed = await timed(() => window.meno.catalogue.apply({ head, parts: [{ no: 0, hash: "new", items: one }], hashes: { ...hashes, 0: "new" }, reset: false }));
        const loaded = await timed(() => window.meno.catalogue.load());
        const linked = (await window.meno.device.publicKey(), await window.meno.device.set({ id, name: "Counter" }));
        const bill = await timed(() => window.meno.offline.add({ key: id, payload: "{}" }));
        return { whole, parts, changed, count: JSON.parse(loaded[0]).catalogue.items.length, first: JSON.parse(loaded[0]).catalogue.items[0].name, load: loaded[1], linked, bill, waiting: (await window.meno.offline.pending()).length };
      },
      [id, all, meds(0, "Changed medicine")],
    );
    assert.deepEqual([result.whole[0], result.parts[0], result.changed[0], result.linked, result.bill[0]], [true, true, true, true, true]);
    assert.deepEqual([result.count, result.first, result.waiting], [10_000, "Changed medicine", 1]);
    for (const f of readdirSync(join(data, "vault"))) assert.ok(!readFileSync(join(data, "vault", f)).includes("medicine"), `${f} is encrypted`);
    console.log(`    20,000 batches: whole ${result.whole[1]} ms, one part ${result.changed[1]} ms, read ${result.load} ms; a bill ${result.bill[1]} ms`);
  });
  await step("alerts go on after the window closes, with its memory given back", async () => {
    const megabytes = () => app.evaluate(({ app }) => Math.round(app.getAppMetrics().reduce((n, m) => n + m.memory.workingSetSize, 0) / 1024));
    assert.equal(await page.evaluate(() => window.meno.closedAlerts.set(true)), true);
    const before = await megabytes();
    signedIn = true;
    seen.length = 0;
    await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().forEach((w) => w.close()));
    for (let i = 0; i < 150 && !seen.some((r) => r.path === "/api/v1/notifications"); i += 1) await new Promise((r) => setTimeout(r, 100));
    assert.ok(seen.some((r) => r.path === "/api/v1/notifications"), "it looks for alerts with no window open");
    console.log(`    ${before} MB with the window, ${await megabytes()} MB without`);
    const opened = app.waitForEvent("window");
    await app.evaluate(({ app }) => void app.emit("activate"));
    await (await opened).waitForURL("meno://app/**");
  });
  console.log("desktop smoke passed");
} finally {
  await app.close();
  server.close();
  rmSync(data, { recursive: true, force: true });
}
