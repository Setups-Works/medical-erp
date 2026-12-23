import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Staff performance (/reports/staff-performance, ANX-08) on the MSW mocks: person, salesman, outlet and counter views, totals and the download. Fake data only. */
test.describe("staff performance", () => {
  test("shows each view with discounts, returns and cancellations", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/staff-performance/");
    await expect(page.getByRole("heading", { level: 1, name: "Staff performance" })).toBeVisible();
    await expect(page.getByTestId("sp-total-sales")).toContainText("350.00");
    await expect(page.getByTestId("sp-table")).toContainText("(6.25%)");
    await expect(page.getByTestId("sp-table")).toContainText("1 · ");
    await page.getByRole("radio", { name: "Salesman" }).click();
    await expect(page.getByTestId("sp-table")).toContainText("Arun");
    await page.getByTestId("sp-search").fill("bal");
    await expect(page.getByTestId("sp-table")).not.toContainText("Arun");
    const download = page.waitForEvent("download");
    await page.getByTestId("sp-export").click();
    expect((await download).suggestedFilename()).toContain("staff-performance");
    await page.getByRole("radio", { name: "Outlet" }).click();
    await page.getByRole("radio", { name: "Counter shifts" }).click();
    await expect(page.getByTestId("sp-counters")).toContainText("Owner");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
