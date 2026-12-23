import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/retention (ADM-09, CMP-07) on the MSW mocks. */
test("refuses a period below the legal minimum and lists deletion requests", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/retention/");
  await expect(page.getByRole("heading", { level: 1, name: "Data retention" })).toBeVisible();
  const card = page.getByTestId("retention-GST_RECORDS");
  await card.getByLabel("Keep for (years)").fill("2");
  await expect(card).toContainText("Enter 6 to 30 years.");
  await card.getByLabel("Keep for (years)").fill("8");
  await card.getByRole("button", { name: "Save GST records" }).click();
  await expect(card).toContainText("Saved.");
  await expect(page.getByTestId("deletion-row")).toContainText("Sample Customer");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
