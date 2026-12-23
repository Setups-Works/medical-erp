import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Manufacturer-wise reports (/reports/manufacturers, RPT-20) on the MSW mocks: the totals, the rows with returns, expiry and the no-manufacturer row, search and the download. Fake data only. */
test.describe("manufacturer-wise reports", () => {
  test("shows sales, returns, stock and expiry per manufacturer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/manufacturers/");
    await expect(page.getByRole("heading", { level: 1, name: "Manufacturer-wise reports" })).toBeVisible();
    await expect(page.getByTestId("mr-total-stock-value")).toContainText("89.00");
    await expect(page.getByTestId("mr-table")).toContainText("Acme Pharma");
    await expect(page.getByTestId("mr-table")).toContainText("(50.00%)");
    await expect(page.getByTestId("mr-table")).toContainText("No manufacturer");
    await page.getByTestId("mr-search").fill("beta");
    await expect(page.getByTestId("mr-table")).not.toContainText("Acme Pharma");
    const download = page.waitForEvent("download");
    await page.getByTestId("mr-export").click();
    expect((await download).suggestedFilename()).toContain("manufacturer-wise");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
