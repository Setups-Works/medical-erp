import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

test.describe("purchase price analysis", () => {
  test("shows the analysis screen and date filters", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/price-analysis/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase price analysis" })).toBeVisible();
    await expect(page.getByTestId("price-analysis-filters")).toBeVisible();
  });

  test("works at 375 px", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await signUpThroughForm(page);
    await page.goto("/purchase/price-analysis/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase price analysis" })).toBeVisible();
  });
});
