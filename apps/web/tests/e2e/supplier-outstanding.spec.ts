import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const SUPPLIER = "00000000-0000-4000-8000-000000000a01";
const OUTSTANDING = `/masters/suppliers/outstanding/?id=${SUPPLIER}`;
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.supplieroutstanding", v), value);

/**
 * Supplier outstanding (PTY-06 + ACC-09) on the MSW mocks: the owner opens it from the supplier's details, sees the
 * plain-words banner (payments are included), the totals, the ageing and the open bills with their age in words,
 * the branch filter, paging, an opening balance with no bills, an empty supplier, the error state with Try again, the
 * links to the details and the ledger, and Esc back to the supplier. The documents are the ledger's synthetic ones.
 */
test.describe("supplier outstanding", () => {
  test("owner opens it from the supplier and sees banner, totals, ageing and the open bills", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await page.getByTestId("supplier-outstanding-link").click();

    await expect(page.getByRole("heading", { level: 1, name: "Outstanding for Sample Distributors" })).toBeVisible();
    await expect(page.getByTestId("outstanding-payments-banner")).toContainText("Payments recorded on the Payments page are included");
    const figures = page.getByTestId("outstanding-figures");
    await expect(figures).toContainText("₹3,750.00"); // billed
    await expect(figures).toContainText("₹300.00"); // debit notes
    await expect(figures).toContainText("₹3,450.00 Cr"); // outstanding
    await expect(figures).toContainText("₹3,200.00"); // overdue
    await expect(figures).toContainText("₹250.00"); // not yet due

    const ageing = page.getByTestId("outstanding-ageing");
    await expect(ageing).toContainText("1 to 30 days");
    await expect(ageing).toContainText("₹2,700.00");
    await expect(ageing).toContainText("30 days of credit");

    const table = page.getByTestId("outstanding-bills");
    await expect(table.getByRole("row")).toHaveCount(5); // header + 4 open bills (the debit note partly cleared the oldest)
    const first = table.getByRole("row").nth(1);
    await expect(first).toContainText("PI/26-27/000001");
    await expect(first).toContainText("₹1,000.00");
    await expect(first).toContainText("₹300.00"); // settled by debit notes
    await expect(first).toContainText("₹700.00"); // open
    await expect(first).toContainText("Over 90 days");
    await expect(table.getByRole("row").nth(3)).toContainText("1 to 30 days");
    await expect(table.getByRole("row").nth(4)).toContainText("Not due");
    await expect(page.getByTestId("outstanding-notes")).toContainText("Payment reminders for a supplier are set");
  });

  test("links go to the supplier and to its ledger", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(OUTSTANDING);
    await page.getByTestId("outstanding-ledger-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Ledger of Sample Distributors" })).toBeVisible();
    await page.goto(OUTSTANDING);
    await page.getByTestId("outstanding-details-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Sample Distributors" })).toBeVisible();
  });

  test("the branch filter narrows the bills and says the opening balance is left out", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(OUTSTANDING);
    const table = page.getByTestId("outstanding-bills");
    await expect(table).toBeVisible();

    await page.getByRole("combobox", { name: "Branch" }).click();
    await page.getByRole("option", { name: "Anna Nagar shop" }).click();
    await expect(table.getByRole("row")).toHaveCount(2);
    await expect(table).toContainText("PI/26-27/000004");
    await expect(page.getByTestId("outstanding-notes")).toContainText("not to a branch");

    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(table.getByRole("row")).toHaveCount(5);
  });

  test("many open bills page, and the totals stay for the whole set", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await useMock(page, "many");
    await page.goto(OUTSTANDING);
    const table = page.getByTestId("outstanding-bills");
    await expect(table.getByRole("row")).toHaveCount(51); // header + a full page of 50
    await expect(page.getByTestId("outstanding-figures")).toContainText("₹4,650.00 Cr"); // 3,450 + 120 bills of 10.00
    await page.getByRole("button", { name: "Next", exact: true }).click();
    // The 300.00 debit note clears the 30 oldest bills of 10.00, so 124 - 30 = 94 are open: 50 + 44.
    await expect(table.getByRole("row")).toHaveCount(45);
  });

  test("a supplier with only an opening balance, and one with nothing at all", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/outstanding/?id=00000000-0000-4000-8000-000000000a03");
    await expect(page.getByRole("heading", { level: 1, name: "Outstanding for Example Wholesale Medicals" })).toBeVisible();
    await expect(page.getByTestId("outstanding-opening")).toContainText("₹1,500.00 Cr");
    await expect(page.getByText("Nothing is outstanding for this supplier.")).toBeVisible();

    await page.goto("/masters/suppliers/outstanding/?id=00000000-0000-4000-8000-000000000a02");
    await expect(page.getByText("Nothing is outstanding for this supplier.")).toBeVisible();
    await expect(page.getByTestId("outstanding-figures")).toContainText("₹0.00");
  });

  test("an error shows Try again, an unknown supplier a friendly not-found, and Esc goes back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await useMock(page, "error");
    await page.goto(OUTSTANDING);
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByTestId("outstanding-retry")).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId("outstanding-payments-banner")).toBeVisible(); // the banner does not depend on the data
    await useMock(page, "sample");
    await page.getByTestId("outstanding-retry").click();
    await expect(page.getByTestId("outstanding-bills")).toBeVisible();

    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Sample Distributors" })).toBeVisible();

    await page.goto("/masters/suppliers/outstanding/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("supplier-not-found")).toContainText(/This supplier doesn.t exist/);
    await page.getByRole("link", { name: "Back to suppliers" }).click();
    await expect(page.getByRole("heading", { name: "Suppliers" })).toBeVisible();
  });

  test("without an id it says what to do", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/outstanding/");
    await expect(page.getByText(/Pick a supplier from the/)).toBeVisible();
  });
});
