import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Offline billing in the desktop app (DSK-02, POS-15) on the MSW mocks: `window.meno` is a stand-in that keeps what the
 * real shell keeps encrypted, and "the server is unreachable" is every /api/ call failing while the flag is set.
 * Synthetic medicines only.
 */
async function desktopShell(page: Page) {
  await page.addInitScript(() => {
    const read = <T,>(key: string, none: T): T => JSON.parse(localStorage.getItem(`e2e.${key}`) ?? JSON.stringify(none)) as T;
    const write = (key: string, value: unknown) => localStorage.setItem(`e2e.${key}`, JSON.stringify(value));
    const slot = (name: string) => ({ save: async (json: string) => (write(name, json), true), load: async () => read<string | null>(name, null), clear: async () => (write(name, null), true) });
    type Bill = { key: string; payload: string };
    Object.assign(window, {
      meno: {
        device: { get: async () => ({ id: "0192f3a4-0000-7000-8000-000000000001", name: "Counter PC" }), set: async () => true, wipe: async () => true },
        offline: {
          add: async (bill: Bill) => (write("bills", [...read<Bill[]>("bills", []), bill]), true),
          // Numbered from the series in the copy, as the desktop app does.
          issue: async ({ docType, ...bill }: Bill & { docType: string }) => {
            const copy = JSON.parse(read<string | null>("catalogue", null) ?? "null") as { catalogue: { extras?: { series: { docType: string; start: string; padding: number }[] } } } | null;
            const series = copy?.catalogue.extras?.series.find((x) => x.docType === docType);
            const next = read<number>(`next.${docType}`, 1);
            write(`next.${docType}`, next + 1);
            const docNo = series ? series.start + String(next).padStart(series.padding, "0") : null;
            const body = JSON.parse(bill.payload) as { offline: object };
            write("bills", [...read<Bill[]>("bills", []), { ...bill, payload: JSON.stringify({ ...body, offline: { ...body.offline, ...(docNo ? { docNo } : {}) } }) }]);
            return { docNo };
          },
          pending: async () => read<Bill[]>("bills", []).map((b) => ({ ...b, deviceId: "0192f3a4-0000-7000-8000-000000000001", issuedAt: new Date().toISOString(), signature: "c3ludGhldGlj" })),
          remove: async (key: string) => (write("bills", read<Bill[]>("bills", []).filter((b) => b.key !== key)), true),
        },
        held: {
          put: async (bill: { key: string; json: string }) => (write("held", [...read<{ key: string }[]>("held", []), bill]), true),
          list: async () => read("held", []),
          remove: async (key: string) => (write("held", read<{ key: string }[]>("held", []).filter((b) => b.key !== key)), true),
        },
        // One part, as the mock server sends it: a refresh brings it only when it changed.
        catalogue: {
          ...slot("catalogue"),
          apply: async (c: { head: string; parts: { no: number; hash: string; items: string }[]; hashes: Record<string, string> }) => {
            const old = JSON.parse(read<string | null>("catalogue", null) ?? "null") as { parts: { no: number; hash: string; count: number }[]; catalogue: { items: unknown[] } } | null;
            const sent = c.parts[0];
            const items = sent ? (JSON.parse(sent.items) as unknown[]) : (old?.catalogue.items ?? []);
            const parts = sent ? [{ no: sent.no, hash: sent.hash, count: items.length }] : (old?.parts ?? []);
            if (parts[0]?.hash !== c.hashes[0]) return false;
            write("catalogue", JSON.stringify({ parts, catalogue: { ...JSON.parse(c.head), items } }));
            return true;
          },
        },
        session: slot("session"),
        onIdleLock: () => () => {},
      },
    });
    const real = window.fetch.bind(window);
    window.fetch = (input, init) => {
      const url = input instanceof Request ? input.url : String(input);
      return localStorage.getItem("e2e.cut") && url.includes("/api/") ? Promise.reject(new TypeError("Failed to fetch")) : real(input, init);
    };
  });
}

const cut = (page: Page, off: boolean) => page.evaluate((v) => (v ? localStorage.setItem("e2e.cut", "1") : localStorage.removeItem("e2e.cut")), off);
const kept = (page: Page) => page.evaluate(() => (JSON.parse(localStorage.getItem("e2e.bills") ?? "[]") as { payload: string }[]).map((b) => JSON.parse(b.payload)));

test.describe("Offline billing in the desktop app", () => {
  test.beforeEach(async ({ page }) => {
    // Sign-up, the counter and a reload: three cold routes on a dev server.
    test.slow();
    await desktopShell(page);
    await signUpThroughForm(page);
    await page.goto("/sales/pos/");
    await expect(page.getByTestId("pos-search")).toBeVisible();
    // The copy and who is signed in are on the computer.
    await page.waitForFunction(() => ["e2e.catalogue", "e2e.session"].every((k) => (localStorage.getItem(k) ?? "null") !== "null"));
  });

  test("bills from the copy after a restart without a connection, then sends the bill when it returns", async ({ page }) => {
    await cut(page, true);
    await page.reload();
    await expect(page.getByTestId("pos-offline-note")).toBeVisible();
    await expect(page.getByTestId("sync-state")).toContainText("Offline");

    await page.getByTestId("pos-search").fill("acme");
    await expect(page.getByTestId("pos-result")).toHaveCount(1);
    await page.getByTestId("pos-result").first().click();
    await page.getByTestId("pos-qty").fill("2");
    await expect(page.getByTestId("pos-total-grand")).toHaveText(/224\.00/);
    await page.getByTestId("pos-received").fill("300");
    await page.getByTestId("pos-pay").click();

    await expect(page.getByRole("dialog")).toContainText("Bill D1/");
    await expect(page.getByRole("dialog")).toContainText("76.00");
    expect(await kept(page)).toMatchObject([{ offline: { priced: true, total: "224.00" }, lines: [{ qty: "2" }] }]);
    await page.getByTestId("pos-new-bill").click();
    await expect(page.getByTestId("sync-waiting")).toContainText("1");

    // The waiting bill has taken its stock: 8 of the first batch's 10 are left.
    await page.getByTestId("pos-search").fill("acme");
    await page.getByTestId("pos-result").first().click();
    await page.getByTestId("pos-qty").fill("9");
    await expect(page.getByTestId("pos-price-problem")).toContainText("only 8 left");

    await cut(page, false);
    await expect(page.getByTestId("sync-state")).toContainText("Online", { timeout: 20_000 });
    await expect(page.getByTestId("sync-waiting")).toHaveCount(0, { timeout: 20_000 });
    expect(await kept(page)).toEqual([]);
  });

  /** One strip of the first medicine that matches. */
  const addMedicine = async (page: Page) => {
    await page.getByTestId("pos-search").fill("acme");
    await page.getByTestId("pos-result").first().click();
    await page.getByTestId("pos-qty").fill("1");
    await expect(page.getByTestId("pos-total-grand")).toHaveText(/112\.00/);
  };

  test("sells on credit within the limit and takes goods back without a connection", async ({ page }) => {
    await cut(page, true);
    await page.reload();
    await expect(page.getByTestId("pos-offline-note")).toBeVisible();

    // Asha may still buy for 300: two bills of 112 fit, the third doesn't.
    for (const [i, fits] of [true, true, false].entries()) {
      await addMedicine(page);
      await page.getByTestId("pos-customer-open").click();
      await page.getByLabel("Find a customer").fill("asha");
      await page.getByRole("button", { name: /Asha Synthetic/ }).click();
      await page.getByTestId("pos-mode-CREDIT").click();
      await page.getByTestId("pos-pay").click();
      if (!fits) {
        await expect(page.getByText("Asha Synthetic has ₹76.00 left")).toBeVisible();
        break;
      }
      await expect(page.getByRole("dialog")).toContainText(`0000${i + 1}`);
      await page.getByTestId("pos-new-bill").click();
    }
    await page.getByTestId("pos-clear").click();
    expect((await kept(page)).map((b) => b.payments[0].tender)).toEqual(["CREDIT", "CREDIT"]);

    // Credit bills are not refunded in cash; the bill already synced is.
    await page.getByTestId("pos-search").press("F12");
    await expect(page.getByTestId("pos-return-bill")).toHaveCount(1);
    await page.getByTestId("pos-return-bill").click();
    await page.getByTestId("pos-return-qty").fill("3");
    await expect(page.getByTestId("pos-return-problem")).toContainText("Only 2");
    await page.getByTestId("pos-return-qty").fill("1");
    await page.getByLabel("Reason", { exact: true }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("pos-return-save").click();
    await expect(page.getByRole("dialog")).toContainText("Credit note R1/");
    await expect(page.getByRole("dialog")).toContainText("Please give back ₹50.00");
    expect((await kept(page)).at(-1)).toMatchObject({ kind: "RETURN", returnLines: [{ lineNo: 1, qty: "1", saleable: true }], offline: { total: "50.00" } });
    await page.getByTestId("pos-new-bill").click();
  });

  test("holds a bill on the computer, recalls it, and hands it to the branch when the connection returns", async ({ page }) => {
    await cut(page, true);
    await page.reload();
    await addMedicine(page);
    await page.getByTestId("pos-hold").click();
    await expect(page.getByText("Bill held on this computer")).toBeVisible();
    await expect(page.getByTestId("pos-total-grand")).not.toHaveText(/112/);

    await page.getByTestId("pos-search").press("F7");
    await page.getByTestId("pos-recall-local").click();
    await expect(page.getByTestId("pos-total-grand")).toHaveText(/112\.00/);
    await page.getByTestId("pos-hold").click();
    const waiting = () => page.evaluate(() => (JSON.parse(localStorage.getItem("e2e.held") ?? "[]") as unknown[]).length);
    await expect.poll(waiting).toBe(1);

    await cut(page, false);
    await expect.poll(waiting, { timeout: 20_000 }).toBe(0);
    await expect(page.getByTestId("sync-state")).toContainText("Online", { timeout: 20_000 });
    await page.getByTestId("pos-search").press("F7");
    await expect(page.getByTestId("pos-recall-bill").first()).toBeVisible();
  });

  test("a bill typed after a restart without a connection is still there when it returns", async ({ page }) => {
    await cut(page, true);
    await page.reload();
    await addMedicine(page);
    await expect(page.getByTestId("pos-offline-counter")).toBeVisible();

    await cut(page, false);
    await expect(page.getByTestId("sync-state")).toContainText("Online", { timeout: 20_000 });
    // The branch's own settings are loaded, without asking and without losing the bill.
    await expect(page.getByTestId("pos-offline-counter")).toHaveCount(0);
    await expect(page.getByTestId("pos-error")).toHaveCount(0);
    await expect(page.getByTestId("pos-qty")).toHaveValue("1");
    await expect(page.getByTestId("pos-total-grand")).toHaveText(/112\.00/);
  });

  test("Sync now works from the keyboard", async ({ page }) => {
    test.skip(test.info().project.name === "phone", "Shortcuts belong to the counter PC");
    await page.evaluate(() => localStorage.setItem("e2e.catalogue", "null"));
    await page.keyboard.press("Control+Alt+s");
    await page.waitForFunction(() => (localStorage.getItem("e2e.catalogue") ?? "null") !== "null");
  });
});
