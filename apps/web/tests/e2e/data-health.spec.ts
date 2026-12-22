import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/data-health (ADM-14) on the MSW mocks: nothing runs until asked; a finding links to its fix. */
test("runs the checks on request and links a finding to its fix", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/data-health/");
  await expect(page.getByRole("heading", { level: 1, name: "Data health" })).toBeVisible();
  await expect(page.getByText("Run the checks to see what needs fixing.")).toBeVisible();
  await page.getByTestId("health-run").click();
  await expect(page.getByTestId("health-STOCK_LEDGER")).toContainText("No problems");
  await expect(page.getByTestId("health-ITEM_WITHOUT_HSN")).toContainText("1 to fix");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  await page.getByRole("link", { name: "Fix Sample Tablet" }).click();
  await expect(page).toHaveURL(/\/masters\/items\//);
});
