import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CRM-03 /crm on the MSW mocks. */
test("shows the engagement figures", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/");
  await expect(page.getByTestId("crm-tiles")).toContainText("Refills due");
  await expect(page.getByTestId("crm-tiles")).toContainText("Open complaints");
  await expect(page.getByTestId("crm-tiles")).toContainText("12");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
