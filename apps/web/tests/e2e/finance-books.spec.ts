import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The books: /finance/accounts, /finance/ledger, /finance/trial-balance (ACC-03, ACC-06, ACC-08) on the MSW mocks. Runs on counter-pc and phone. */
test.describe("the books", () => {
  test("chart of accounts lists ledgers, adds one, and opens a ledger", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/accounts/");
    await expect(page.getByRole("heading", { level: 1, name: "Chart of accounts" })).toBeVisible();
    await expect(page.getByTestId("ledger-table")).toContainText("Sample Distributors");
    await expect(page.getByTestId("ledger-table")).toContainText(/1,008\.00\s*Cr/);

    await page.getByTestId("ledger-add").click();
    await page.getByTestId("ledger-name").fill("Shop Rent");
    await page.getByTestId("ledger-save").click();
    await expect(page.getByTestId("ledger-table")).toContainText("Shop Rent");
    await page.getByTestId("ledger-add").click();
    await page.getByTestId("ledger-name").fill("shop rent");
    await page.getByTestId("ledger-save").click();
    await expect(page.getByTestId("ledger-error")).toContainText("already a ledger");

    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await expect(page.getByTestId("ledger-opening")).toContainText(/closing\s*\S*1,008\.00\s*Cr/);
    await expect(page.getByTestId("entries-table")).toContainText("Purchase PI/26-27/00001");
  });

  test("trial balance shows both sides agreeing", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/trial-balance/");
    await expect(page.getByTestId("trial-state")).toHaveText("Balanced");
    await expect(page.getByTestId("trial-debit")).toContainText("954.00");
    await expect(page.getByTestId("trial-credit")).toContainText("954.00");
  });
});
