import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/license (LIC-09) on the MSW mocks. */
test("shows the license, usage and history", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/license/");
  await expect(page.getByTestId("license-summary")).toBeVisible();
  await expect(page.getByTestId("license-banner")).toContainText("ends in 5 days");
  await expect(page.getByTestId("license-history")).toContainText("No license key has been activated yet.");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
