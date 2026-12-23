import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Customer and product intelligence (/reports/intelligence, ANX-04, ANX-10) on the MSW mocks. Fake data only. */
test("customers, refills and medicines with their reasons and bills", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/reports/intelligence/");
  await expect(page.getByRole("heading", { level: 1, name: "Customer and product intelligence" })).toBeVisible();
  await expect(page.getByTestId("intel-customers")).toContainText("Usually comes every 30 days, now away 70 days.");
  await page.getByRole("radio", { name: /Near credit limit/ }).click();
  await expect(page.getByTestId("intel-customers")).not.toContainText("Meena Test");
  await page.getByRole("row", { name: /Corner Medicals/ }).press("Enter");
  await expect(page.getByTestId("intel-bills")).toContainText("INV/26-27/000101");
  await page.keyboard.press("Escape");
  const download = page.waitForEvent("download");
  await page.getByTestId("intel-export").click();
  expect((await download).suggestedFilename()).toContain("customer-flags");
  await page.getByRole("tab", { name: "Refills" }).click();
  await expect(page.getByTestId("intel-refills")).toContainText("Metformin 500");
  await page.getByRole("tab", { name: "Medicines" }).click();
  await expect(page.getByTestId("intel-value-DEAD")).toContainText("1,200.00");
  await page.getByRole("row", { name: /Cough Syrup/ }).press("Enter");
  await expect(page.getByTestId("intel-months")).toContainText("Dec 2026");
  await page.keyboard.press("Escape");
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
