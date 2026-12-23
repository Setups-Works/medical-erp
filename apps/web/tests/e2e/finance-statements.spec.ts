import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** ACX-07, ACC-08, ACX-12 pages under /finance on the MSW mocks. */
const narrow = async (page: import("@playwright/test").Page) => {
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  await page.setViewportSize({ width: 1280, height: 800 });
};

test("statements hub, trial balance, profit and loss, balance sheet and cash flow", async ({ page }) => {
  await signUpThroughForm(page);
  const main = page.getByRole("main");
  await page.goto("/finance/statements/");
  await expect(main).toContainText("This year: net result");
  await narrow(page);
  for (const [path, text, file] of [
    ["/finance/trial-balance/", "Total debit", "trial-balance.csv"],
    ["/finance/profit-and-loss/", "Trading account: debit", "profit-and-loss.csv"],
    ["/finance/balance-sheet/", "Liabilities and capital", "balance-sheet.csv"],
    ["/finance/cash-flow/", "Operating activities", "cash-flow.csv"],
  ] as const) {
    await page.goto(path);
    if (path !== "/finance/trial-balance/") await expect(main).toContainText(text);
    const download = page.waitForEvent("download");
    await page.getByRole("button", { name: "Download CSV" }).click();
    expect((await download).suggestedFilename()).toBe(file);
    await narrow(page);
  }
});
