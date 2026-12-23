import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** PTY-08 /crm/loyalty on the MSW mocks. */
test("turns the programme on with a rate", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/loyalty/");
  const form = page.getByTestId("loyalty-form");
  await form.getByRole("checkbox").check();
  await form.getByRole("button", { name: "Save rules" }).click();
  await expect(form).toContainText("Enter the points earned per 100.");
  await form.getByLabel("Points earned for every 100 billed").fill("1");
  await form.getByRole("button", { name: "Save rules" }).click();
  await expect(form).toContainText("Saved.");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
