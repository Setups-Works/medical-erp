import { expect, test } from "@playwright/test";

/** /trust (SEC-18) on the MSW mocks: public, and honest about the penetration test. */
test("shows the trust centre without signing in", async ({ page }) => {
  await page.goto("/trust/");
  await expect(page.getByRole("heading", { level: 1, name: "Trust centre" })).toBeVisible();
  await expect(page.getByTestId("trust-vapt")).toContainText("No independent penetration test has been completed yet.");
  await expect(page.getByRole("heading", { name: "Sub-processors" })).toBeVisible();
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
