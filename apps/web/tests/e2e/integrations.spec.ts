import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** ADM-01 /admin/integrations on the MSW mocks. */
test("shows each connection and what is not available", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/integrations/");
  await expect(page.getByTestId("integration-WhatsApp Business")).toContainText("Not set up");
  await expect(page.getByTestId("integration-Payment links")).toContainText("no payment provider chosen");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
