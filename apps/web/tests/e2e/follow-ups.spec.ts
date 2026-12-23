import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CRM-06 /crm/reminders?type=follow-up on the MSW mocks. */
test("needs what and when", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/reminders/?type=follow-up");
  const form = page.getByTestId("follow-up-form");
  await form.getByRole("button", { name: "Add follow-up" }).click();
  await expect(form).toContainText("Say what to do.");
  await expect(form).toContainText("Choose a date.");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
