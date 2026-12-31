import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Non-moving stock (/inventory/non-moving, INV-13) on the MSW mocks: dead and slow lines with their value, filters, thresholds. Fake data only. */
test.describe("non-moving stock", () => {
  test("lists dead and slow stock with the value and filters it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/non-moving/");
    await expect(page.getByRole("heading", { level: 1, name: "Non-moving stock" })).toBeVisible();
    await expect(page.getByTestId("nm-list")).toContainText("Old Cough Syrup");
    await expect(page.getByTestId("nm-list")).toContainText("Slow Vitamin C");
    await expect(page.getByRole("term").filter({ hasText: "Dead stock" })).toBeVisible();
    await page.getByRole("radio", { name: "Dead", exact: true }).click();
    await expect(page.getByTestId("nm-list")).not.toContainText("Slow Vitamin C");
    await page.getByTestId("nm-search").fill("vitamin");
    await expect(page.getByText("No stock matches.")).toBeVisible();
  });

  test("a threshold outside the allowed range is refused in the form", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/non-moving/");
    await page.getByTestId("nm-dead-days").fill("5");
    await expect(page.getByText("Enter 30 to 1095 days, or leave it empty.")).toBeVisible();
  });

  test("the dead stock report lists only dead stock", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/dead-stock/");
    await expect(page.getByRole("heading", { level: 1, name: "Dead stock report" })).toBeVisible();
    await expect(page.getByTestId("nm-list")).toContainText("Old Cough Syrup");
    await expect(page.getByTestId("nm-list")).not.toContainText("Slow Vitamin C");
  });
});
