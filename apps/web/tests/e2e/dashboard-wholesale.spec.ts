import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Wholesale dashboard (/dashboard/wholesale, DSH-03) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("wholesale dashboard", () => {
  test("owner sees the sales tiles and what is not available yet", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/wholesale/");
    await expect(page.getByRole("heading", { level: 1, name: "Wholesale dashboard" })).toBeVisible();
    await expect(page.getByTestId("tile-BILLS_TODAY")).toContainText("0");
    await expect(page.getByTestId("tile-RECEIVABLES")).toContainText("Not available yet");
    await expect(page.getByText("No wholesale sales this month.")).toBeVisible();
  });
});
