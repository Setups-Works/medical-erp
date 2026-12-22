import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Financial dashboard (/dashboard/finance, DSH-05) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("financial dashboard", () => {
  test("owner sees the month's figures and what isn't available yet", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/finance/");
    await expect(page.getByRole("heading", { level: 1, name: "Financial dashboard" })).toBeVisible();
    await expect(page.getByTestId("tile-SALES_THIS_MONTH")).toContainText("0.00");
    await expect(page.getByTestId("tile-CASH")).not.toContainText("Not available yet");
    await expect(page.getByTestId("tile-RECEIVABLES")).not.toContainText("Not available yet");
    await expect(page.getByTestId("tile-PAYABLES")).not.toContainText("Not available yet");
    await expect(page.getByTestId("tile-GST_LIABILITY")).not.toContainText("Not available yet");
    await expect(page.getByTestId("tile-EXPENSES")).not.toContainText("Not available yet");
    await expect(page.getByText("No sales this month.")).toBeVisible();
  });

  test("a figure opens the page it comes from (ACX-13)", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/finance/");
    await page.getByTestId("tile-link-RECEIVABLES").click();
    await expect(page).toHaveURL(/\/finance\/ledgers\/customers\/$/);
    await page.goto("/dashboard/finance/");
    await page.getByTestId("tile-link-EXPENSES").click();
    await expect(page).toHaveURL(/\/finance\/expenses\/$/);
  });
});
