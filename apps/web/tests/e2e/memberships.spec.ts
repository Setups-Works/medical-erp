import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CRM-08 /crm/memberships on the MSW mocks. */
test("adds a plan", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/memberships/");
  const form = page.getByTestId("plan-form");
  await form.getByRole("button", { name: "Add plan" }).click();
  await expect(form).toContainText("Enter a name.");
  await form.getByLabel("Plan name").fill("Gold");
  await form.getByLabel("Fee").fill("500");
  await form.getByRole("button", { name: "Add plan" }).click();
  await expect(page.getByRole("main")).toContainText("Gold");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
