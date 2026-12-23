import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Salesman report (/reports/salesmen, WHS-09) on the MSW mocks: the totals, each salesman's commission, the no-salesman row, search, the active filter and the download. Fake data only. */
test.describe("salesman report", () => {
  test("shows each salesman's sales, returns and commission", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/salesmen/");
    await expect(page.getByRole("heading", { level: 1, name: "Salesman report" })).toBeVisible();
    await expect(page.getByTestId("sr-total-commission")).toContainText("5.50");
    await expect(page.getByTestId("sr-table")).toContainText("Arun");
    await expect(page.getByTestId("sr-table")).toContainText("No salesman");
    await expect(page.getByTestId("sr-table")).toContainText("not set");
    await page.getByTestId("sr-active").check();
    await expect(page.getByTestId("sr-table")).not.toContainText("Chitra");
    await page.getByTestId("sr-search").fill("aru");
    await expect(page.getByTestId("sr-table")).not.toContainText("Bala");
    const download = page.waitForEvent("download");
    await page.getByTestId("sr-export").click();
    expect((await download).suggestedFilename()).toContain("salesman-commission");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
