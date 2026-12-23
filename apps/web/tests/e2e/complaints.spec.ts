import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CRM-02 /crm/complaints on the MSW mocks. */
test("logs a complaint", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/crm/complaints/");
  const form = page.getByTestId("complaint-form");
  await form.getByRole("button", { name: "Log complaint" }).click();
  await expect(form).toContainText("Describe the complaint.");
  await form.getByLabel("From (customer or retailer)").fill("Ravi");
  await form.getByRole("combobox", { name: "What went wrong" }).click();
  await page.getByRole("option", { name: "Damaged" }).click();
  await form.getByLabel("Details").fill("Broken strip");
  await form.getByRole("button", { name: "Log complaint" }).click();
  await expect(page.getByRole("main")).toContainText("Ravi");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
