import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CRM-04 /crm/loyalty/transactions on the MSW mocks. */
test("shows the points history", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/loyalty/transactions/");
  await expect(page.getByRole("main")).toContainText("Lakshmi");
  await expect(page.getByRole("main")).toContainText("Earned");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
