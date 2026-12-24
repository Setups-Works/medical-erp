import { readFileSync } from "node:fs";
import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Performance budgets in CI (PLT-43): the browser-side budgets, read from contracts/performance/budgets.json (the item search and bill save budgets are measured on the API by
 * PerformanceBudgetIntegrationTest). Page first load is the navigation timing of the first screen; the POS keystroke is the time from a key press to the next painted frame in the POS search box.
 * A broken budget fails the test and so the build. The runner here is faster than the 4 GB counter PC the budgets are set for, so these catch regressions, not absolute numbers.
 */
const budgets = (JSON.parse(readFileSync(new URL("../../../../contracts/performance/budgets.json", import.meta.url), "utf8")) as { budgets: { code: string; thresholdMs: number }[] }).budgets;
const budget = (code: string) => budgets.find((b) => b.code === code)?.thresholdMs ?? Number.NaN;

test.describe("performance budgets", () => {
  test("the first screen loads inside the page-load budget", async ({ page }) => {
    await page.goto("/login/", { waitUntil: "load" });
    const loadMs = await page.evaluate(() => {
      const nav = performance.getEntriesByType("navigation")[0] as PerformanceNavigationTiming;
      return nav.loadEventEnd - nav.startTime;
    });
    expect(loadMs, "page load in ms").toBeGreaterThan(0);
    expect(loadMs, "page load in ms").toBeLessThanOrEqual(budget("PAGE_LOAD"));
  });

  test("a key press in the POS search box paints inside the keystroke budget", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/");
    const box = page.getByTestId("pos-search");
    await expect(box).toBeVisible();
    // The mock server answers the page's first calls on this same thread (about 20 ms each), which the real app never does: let them finish, then measure typing.
    await page.waitForLoadState("networkidle");
    // Installed in the page: from the key press (keydown) to the first frame after the input was handled.
    await page.evaluate(() => {
      const w = window as unknown as { __keystrokes: number[] };
      w.__keystrokes = [];
      const el = document.querySelector('[data-testid="pos-search"]') as HTMLInputElement;
      let start = 0;
      el.addEventListener("keydown", () => { start = performance.now(); });
      el.addEventListener("input", () => { requestAnimationFrame(() => requestAnimationFrame(() => w.__keystrokes.push(performance.now() - start))); });
    });
    await box.focus();
    for (const key of "paracetamol") await page.keyboard.press(key);
    await expect.poll(() => page.evaluate(() => (window as unknown as { __keystrokes: number[] }).__keystrokes.length)).toBeGreaterThanOrEqual(8);
    const samples = await page.evaluate(() => (window as unknown as { __keystrokes: number[] }).__keystrokes);
    const sorted = [...samples].sort((a, b) => a - b);
    const p95 = sorted[Math.ceil(sorted.length * 0.95) - 1] ?? Number.POSITIVE_INFINITY;
    expect(p95, "POS keystroke p95 in ms").toBeLessThanOrEqual(budget("POS_KEYSTROKE"));
  });
});
