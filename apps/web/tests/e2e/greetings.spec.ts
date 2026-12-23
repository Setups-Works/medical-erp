import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CRM-12 /crm/greetings on the MSW mocks. */
test("lists dates and validates a festival", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/greetings/");
  await expect(page.getByRole("main")).toContainText("Lakshmi");
  const form = page.getByTestId("festival-form");
  await form.getByRole("button", { name: "Add festival" }).click();
  await expect(form).toContainText("Enter a name.");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
