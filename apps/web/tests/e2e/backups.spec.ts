import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/backups (ADM-08) on the MSW mocks. */
test("shows the last backup and offers the data download", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/backups/");
  await expect(page.getByTestId("backup-status")).toContainText("Last successful backup");
  await expect(page.getByTestId("full-export")).toBeVisible();
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
