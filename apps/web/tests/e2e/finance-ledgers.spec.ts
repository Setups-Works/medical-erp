import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /finance/ledgers/customers and /suppliers (PTY-06) on the MSW mocks: receivables and payables with ageing. Fake data only. */
test.describe("finance ledgers", () => {
  test("receivables list owing customers largest first with ageing and a link to the outstanding page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/ledgers/customers/");
    await expect(page.getByRole("heading", { level: 1, name: "Customer ledger" })).toBeVisible();
    await expect(page.getByTestId("balances-total")).toContainText("9,500.00");
    await expect(page.getByTestId("balances-ageing")).toContainText("Over 90 days");
    await expect(page.getByTestId("balance-name").first()).toHaveText("Ravi Medicals");
    await page.getByTestId("balances-search").fill("old");
    await expect(page.getByTestId("balance-name")).toHaveCount(1);
    await page.getByTestId("balance-name").click();
    await expect(page).toHaveURL(/\/masters\/customers\/outstanding\/\?id=/);
  });

  test("payables list suppliers we owe, and an empty business says so", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/ledgers/suppliers/");
    await expect(page.getByRole("heading", { level: 1, name: "Supplier ledger" })).toBeVisible();
    await expect(page.getByTestId("balance-name")).toHaveText("Big Pharma");
    await page.evaluate(() => sessionStorage.setItem("meno.mock.balances", "empty"));
    await page.goto("/finance/ledgers/suppliers/");
    await expect(page.getByText("You don’t owe any supplier anything.")).toBeVisible();
  });
});
