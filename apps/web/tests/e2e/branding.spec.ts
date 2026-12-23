import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/branding (ADM-20) on the MSW mocks. */
test("validates and saves the accent colour", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/branding/");
  const form = page.getByTestId("branding-form");
  await form.getByLabel("Accent colour").fill("blue");
  await form.getByRole("button", { name: "Save branding" }).click();
  await expect(form).toContainText("Enter a colour as #");
  await form.getByLabel("Accent colour").fill("#1a2b3c");
  await form.getByRole("button", { name: "Save branding" }).click();
  await expect(page.getByTestId("brand-strip")).toBeAttached();
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
