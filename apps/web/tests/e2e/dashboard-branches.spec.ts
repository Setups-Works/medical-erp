import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Branch dashboard (/dashboard/branches, DSH-06, RPT-10, MKT-10) on the MSW mocks. Runs on counter-pc and phone. */
test.describe("branch dashboard", () => {
  test("compares the branches, ranks them by the chosen figure and downloads them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/branches/");
    await expect(page.getByRole("heading", { level: 1, name: "Branch dashboard" })).toBeVisible();
    await expect(page.getByTestId("tile-total-sales")).toContainText("10,500.00");
    await expect(page.getByTestId("branch-table")).toContainText("Anna Nagar shop");
    await expect(page.getByTestId("branch-table")).toContainText("Not known");

    const ranking = page.locator("li").filter({ hasText: /shop/ });
    await expect(ranking.first()).toContainText("Main shop");
    await page.getByRole("radio", { name: "Stock value" }).or(page.getByRole("tab", { name: "Stock value" })).or(page.getByRole("button", { name: "Stock value" })).click();
    await expect(ranking.first()).toContainText("Anna Nagar shop");

    const download = page.waitForEvent("download");
    await page.getByTestId("export-csv").click();
    expect((await download).suggestedFilename()).toContain("branch-comparison");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("says so when the figures can't be loaded", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.branchdashboard", "error"));
    await page.goto("/dashboard/branches/");
    await expect(page.getByRole("button", { name: /try again|retry/i })).toBeVisible({ timeout: 20_000 });
  });
});
