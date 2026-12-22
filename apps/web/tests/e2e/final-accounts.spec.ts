import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Financial reports (/reports/financial, ACX-07) on the MSW mocks: the trading and profit and loss accounts, the balance sheet that balances, the group register. Fake data only. */
test.describe("financial reports", () => {
  test("shows the statements and the balance sheet balances", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/financial/");
    await expect(page.getByRole("heading", { level: 1, name: "Financial reports" })).toBeVisible();
    await expect(page.getByTestId("final-trading")).toContainText("Opening stock");
    await expect(page.getByTestId("final-gross")).toContainText("700.00");
    await expect(page.getByTestId("final-net")).toContainText("600.00");
    await page.getByRole("tab", { name: "Balance sheet" }).click();
    await expect(page.getByTestId("final-balanced")).toHaveText("Balanced");
    await expect(page.getByTestId("final-balance")).toContainText("Stock in hand");
    await page.getByRole("tab", { name: "Group register" }).click();
    await expect(page.getByTestId("final-groups")).toContainText("Sales Accounts");
    await page.getByRole("tab", { name: "Other reports" }).click();
    await expect(page.getByTestId("final-more")).toContainText("Trial balance");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
