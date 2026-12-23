import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CRM-10 /crm/segments on the MSW mocks. */
test("needs a rule, then lists the customers", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/segments/");
  const form = page.getByTestId("segment-form");
  await form.getByLabel("Segment name").fill("Regulars");
  await form.getByRole("button", { name: "Add segment" }).click();
  await expect(form).toContainText("Fill in at least one rule.");
  await form.getByLabel("At least this many bills").fill("3");
  await form.getByRole("button", { name: "Add segment" }).click();
  await page.getByRole("main").getByRole("button", { name: "Open", exact: true }).first().click();
  await expect(page.getByTestId("segment-members")).toContainText("Lakshmi");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
