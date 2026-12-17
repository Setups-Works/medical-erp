import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const SUPPLIER = "00000000-0000-4000-8000-000000000a01";
const LEDGER = `/masters/suppliers/ledger/?id=${SUPPLIER}`;
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.supplierledger", v), value);

/**
 * Supplier ledger (PTY-06) on the MSW mocks: the owner opens a supplier's ledger from its details, sees the plain-words
 * banner (payments are included), the totals, the ageing, entries with a running balance and Dr / Cr words, the
 * branch filter, paging with a running balance that carries over, an opening balance with no entries, an empty ledger, the
 * error state with Try again, and Esc back to the supplier. The documents are synthetic; "today" in the mock is fixed.
 */
test.describe("supplier ledger", () => {
  test("owner opens the ledger from the supplier and sees banner, totals, ageing and entries", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await page.getByTestId("supplier-ledger-link").click();

    await expect(page.getByRole("heading", { level: 1, name: "Ledger of Sample Distributors" })).toBeVisible();
    await expect(page.getByTestId("ledger-payments-banner")).toContainText("Payments recorded on the Payments page are included");
    const figures = page.getByTestId("report-figures");
    await expect(figures).toContainText("₹3,750.00");
    await expect(figures).toContainText("₹300.00");
    await expect(figures).toContainText("₹3,450.00 Cr");

    const ageing = page.getByTestId("ledger-ageing");
    await expect(ageing).toContainText("₹250.00"); // not yet due
    await expect(ageing).toContainText("₹500.00"); // 1 to 30 days
    await expect(ageing).toContainText("₹2,700.00"); // over 90 days, after the debit note clears the oldest bill first
    await expect(ageing).toContainText("30 days of credit");

    const table = page.getByTestId("ledger-entries");
    await expect(table.getByRole("row")).toHaveCount(6); // header + 5 documents
    await expect(table).toContainText("DN/26-27/000001");
    await expect(table).toContainText("Debit note");
    await expect(table.getByRole("row").nth(5)).toContainText("₹3,450.00 Cr");
    await expect(page.getByTestId("ledger-opening")).toContainText("₹0.00");
  });

  test("the branch filter narrows the entries and says the opening balance is left out", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(LEDGER);
    await expect(page.getByTestId("ledger-entries")).toBeVisible();

    await page.getByRole("combobox", { name: "Branch" }).click();
    await page.getByRole("option", { name: "Anna Nagar shop" }).click();
    const table = page.getByTestId("ledger-entries");
    await expect(table.getByRole("row")).toHaveCount(2);
    await expect(table).toContainText("PI/26-27/000004");
    await expect(page.getByTestId("ledger-notes")).toContainText("not to a branch");

    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(table.getByRole("row")).toHaveCount(6);
  });

  test("many entries page, and the second page carries the running balance on", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await useMock(page, "many");
    await page.goto(LEDGER);
    const table = page.getByTestId("ledger-entries");
    await expect(table.getByRole("row")).toHaveCount(51); // header + a full page of 50
    await page.getByRole("button", { name: "Next", exact: true }).click();
    // 120 older bills of 10.00: the 51st entry is a 10.00 bill, so the balance has not restarted from zero.
    await expect(table.getByRole("row").nth(1)).toContainText("₹510.00 Cr");
  });

  test("a supplier with only an opening balance, and one with nothing at all", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/ledger/?id=00000000-0000-4000-8000-000000000a03");
    await expect(page.getByRole("heading", { level: 1, name: "Ledger of Example Wholesale Medicals" })).toBeVisible();
    await expect(page.getByTestId("ledger-opening")).toContainText("₹1,500.00 Cr");
    await expect(page.getByTestId("report-figures")).toContainText("₹1,500.00 Cr");
    await expect(page.getByText("No bills, debit notes or payments for this supplier yet.")).toBeVisible();

    await page.goto("/masters/suppliers/ledger/?id=00000000-0000-4000-8000-000000000a02");
    await expect(page.getByText("No bills, debit notes or payments for this supplier yet.")).toBeVisible();
    await expect(page.getByTestId("report-figures")).toContainText("₹0.00");
  });

  test("an error shows Try again, an unknown supplier a friendly not-found, and Esc goes back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await useMock(page, "error");
    await page.goto(LEDGER);
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByTestId("ledger-retry")).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId("ledger-payments-banner")).toBeVisible(); // the banner does not depend on the data
    await useMock(page, "sample");
    await page.getByTestId("ledger-retry").click();
    await expect(page.getByTestId("ledger-entries")).toBeVisible();

    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Sample Distributors" })).toBeVisible();

    await page.goto("/masters/suppliers/ledger/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("supplier-not-found")).toContainText(/This supplier doesn.t exist/);
    await page.getByRole("link", { name: "Back to suppliers" }).click();
    await expect(page.getByRole("heading", { name: "Suppliers" })).toBeVisible();
  });

  test("without an id it says what to do", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/ledger/");
    await expect(page.getByText(/Pick a supplier from the/)).toBeVisible();
  });
});
