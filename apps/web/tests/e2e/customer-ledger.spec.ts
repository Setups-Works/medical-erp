import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const RETAILER = "00000000-0000-4000-8000-000000000b03";
const LEDGER = `/masters/customers/ledger/?id=${RETAILER}`;
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.customerledger", v), value);

/**
 * Customer ledger (PTY-06, customer side) on the MSW mocks: the owner opens a customer's ledger from its details, sees the
 * plain-words banner (receipts are not recorded), the totals, entries with a running balance and Dr / Cr words, the branch
 * filter, paging with a running balance that carries over, an opening balance with no entries, an empty ledger, a merged
 * customer, the error and no-permission states, and Esc back to the customer. The documents are synthetic.
 */
test.describe("customer ledger", () => {
  test("owner opens the ledger from the customer and sees banner, totals and entries", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Example Medicals" }).click();
    await page.getByTestId("customer-ledger-link").click();

    await expect(page.getByRole("heading", { level: 1, name: "Ledger of Example Medicals" })).toBeVisible();
    await expect(page.getByTestId("ledger-receipts-banner")).toContainText("Receipts from customers are not recorded yet");
    const figures = page.getByTestId("report-figures");
    await expect(figures).toContainText("₹3,750.00");
    await expect(figures).toContainText("₹300.00");
    await expect(figures).toContainText("₹3,450.00 Dr");

    const table = page.getByTestId("ledger-entries");
    await expect(table.getByRole("row")).toHaveCount(6); // header + 5 documents
    await expect(table).toContainText("CN/26-27/000001");
    await expect(table).toContainText("Credit note");
    await expect(table.getByRole("row").nth(5)).toContainText("₹3,450.00 Dr");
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
    await expect(table).toContainText("INV/26-27/000004");
    await expect(page.getByTestId("ledger-notes")).toContainText("not to a branch");

    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(table.getByRole("row")).toHaveCount(6);
  });

  test("many entries page, and the second page carries the running balance on", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "many");
    await page.goto(LEDGER);
    const table = page.getByTestId("ledger-entries");
    await expect(table.getByRole("row")).toHaveCount(51); // header + a full page of 50
    await page.getByRole("button", { name: "Next", exact: true }).click();
    // 120 older invoices of 10.00: the 51st entry is a 10.00 invoice, so the balance has not restarted from zero.
    await expect(table.getByRole("row").nth(1)).toContainText("₹510.00 Dr");
  });

  test("a customer with only an opening balance, and one with nothing at all", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/ledger/?id=00000000-0000-4000-8000-000000000b04");
    await expect(page.getByRole("heading", { level: 1, name: "Ledger of Test Pharmacy Stores" })).toBeVisible();
    await expect(page.getByTestId("ledger-opening")).toContainText("₹1,500.00 Dr");
    await expect(page.getByTestId("report-figures")).toContainText("₹1,500.00 Dr");
    await expect(page.getByText("No invoices or credit notes for this customer yet.")).toBeVisible();

    await page.goto("/masters/customers/ledger/?id=00000000-0000-4000-8000-000000000b05");
    await expect(page.getByText("No invoices or credit notes for this customer yet.")).toBeVisible();
    await expect(page.getByTestId("report-figures")).toContainText("₹0.00");
  });

  test("a merged customer shows who it was merged into and nothing to list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "merged");
    await page.goto(LEDGER);
    await expect(page.getByTestId("party-merged-banner")).toContainText("Merged into Demo Regular Customer");
    await expect(page.getByText("No invoices or credit notes for this customer yet.")).toBeVisible();
  });

  test("an error shows Try again, no permission and an unknown customer are plain, and Esc goes back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "error");
    await page.goto(LEDGER);
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByTestId("ledger-retry")).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId("ledger-receipts-banner")).toBeVisible(); // the banner does not depend on the data
    await useMock(page, "sample");
    await page.getByTestId("ledger-retry").click();
    await expect(page.getByTestId("ledger-entries")).toBeVisible();

    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Example Medicals" })).toBeVisible();

    await useMock(page, "forbidden");
    await page.goto(LEDGER);
    await expect(page.getByText(/don.t have permission to see customer ledgers/)).toBeVisible();

    await useMock(page, "sample");
    await page.goto("/masters/customers/ledger/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("customer-not-found")).toContainText(/This customer doesn.t exist/);
    await page.getByRole("link", { name: "Back to customers" }).click();
    await expect(page.getByRole("heading", { name: "Customers" })).toBeVisible();
  });

  test("without an id it says what to do", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/ledger/");
    await expect(page.getByText(/Pick a customer from the/)).toBeVisible();
  });
});
