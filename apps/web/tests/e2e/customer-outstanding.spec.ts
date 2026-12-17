import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const RETAILER = "00000000-0000-4000-8000-000000000b03";
const OPENING_ONLY = "00000000-0000-4000-8000-000000000b04";
const OUTSTANDING = `/masters/customers/outstanding/?id=${RETAILER}`;
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.customeroutstanding", v), value);

/**
 * Customer outstanding (PTY-06 + ACC-09, customer side) on the MSW mocks: the owner opens it from the customer's details, sees
 * the plain-words banner (receipts are not recorded), the totals, the ageing and the open invoices with their age in words,
 * the branch filter, paging, an opening balance with no invoices, an empty customer, a merged customer, the error, not-found and
 * no-permission states, the links to the details and the ledger, and Esc back to the customer. The documents are the customer
 * ledger's synthetic ones.
 */
test.describe("customer outstanding", () => {
  test("owner opens it from the customer and sees banner, totals, ageing and the open invoices", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Example Medicals" }).click();
    await page.getByTestId("customer-outstanding-link").click();

    await expect(page.getByRole("heading", { level: 1, name: "Outstanding for Example Medicals" })).toBeVisible();
    await expect(page.getByTestId("outstanding-receipts-banner")).toContainText("Receipts from customers are not recorded yet");
    const figures = page.getByTestId("outstanding-figures");
    await expect(figures).toContainText("₹3,750.00"); // invoiced
    await expect(figures).toContainText("₹300.00"); // credit notes
    await expect(figures).toContainText("₹3,450.00 Dr"); // outstanding
    await expect(figures).toContainText("₹3,200.00"); // overdue
    await expect(figures).toContainText("₹250.00"); // not yet due

    const ageing = page.getByTestId("outstanding-ageing");
    await expect(ageing).toContainText("1 to 30 days");
    await expect(ageing).toContainText("₹2,700.00");
    await expect(ageing).toContainText("30 days of credit");

    const table = page.getByTestId("outstanding-invoices");
    await expect(table.getByRole("row")).toHaveCount(5); // header + 4 open invoices (the credit note partly cleared the oldest)
    const first = table.getByRole("row").nth(1);
    await expect(first).toContainText("INV/26-27/000001");
    await expect(first).toContainText("₹1,000.00");
    await expect(first).toContainText("₹300.00"); // settled by credit notes
    await expect(first).toContainText("₹700.00"); // open
    await expect(first).toContainText("Over 90 days");
    await expect(table.getByRole("row").nth(3)).toContainText("1 to 30 days");
    await expect(table.getByRole("row").nth(4)).toContainText("Not due");
    await expect(page.getByTestId("outstanding-notes")).toContainText("Payment reminders are not available yet");
  });

  test("links go to the customer and to its ledger", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(OUTSTANDING);
    await page.getByTestId("outstanding-ledger-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Ledger of Example Medicals" })).toBeVisible();
    await page.goto(OUTSTANDING);
    await page.getByTestId("outstanding-details-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Example Medicals" })).toBeVisible();
  });

  test("the branch filter narrows the invoices and says the opening balance is left out", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(OUTSTANDING);
    const table = page.getByTestId("outstanding-invoices");
    await expect(table).toBeVisible();

    await page.getByRole("combobox", { name: "Branch" }).click();
    await page.getByRole("option", { name: "Anna Nagar shop" }).click();
    await expect(table.getByRole("row")).toHaveCount(2);
    await expect(table).toContainText("INV/26-27/000004");
    await expect(page.getByTestId("outstanding-notes")).toContainText("not to a branch");

    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(table.getByRole("row")).toHaveCount(5);
  });

  test("many open invoices page, and the totals stay for the whole set", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "many");
    await page.goto(OUTSTANDING);
    const table = page.getByTestId("outstanding-invoices");
    await expect(table.getByRole("row")).toHaveCount(51); // header + a full page of 50
    await expect(page.getByTestId("outstanding-figures")).toContainText("₹4,650.00 Dr"); // 3,450 + 120 invoices of 10.00
    await page.getByRole("button", { name: "Next", exact: true }).click();
    // The 300.00 credit note clears the 30 oldest invoices of 10.00, so 124 - 30 = 94 are open: 50 + 44.
    await expect(table.getByRole("row")).toHaveCount(45);
  });

  test("a customer with only an opening balance, and one with nothing at all", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(`/masters/customers/outstanding/?id=${OPENING_ONLY}`);
    await expect(page.getByRole("heading", { level: 1, name: "Outstanding for Test Pharmacy Stores" })).toBeVisible();
    await expect(page.getByTestId("outstanding-opening")).toContainText("₹1,500.00 Dr");
    await expect(page.getByText("Nothing is outstanding for this customer.")).toBeVisible();

    await page.goto("/masters/customers/");
    await useMock(page, "empty");
    await page.goto(OUTSTANDING);
    await expect(page.getByText("Nothing is outstanding for this customer.")).toBeVisible();
    await expect(page.getByTestId("outstanding-figures")).toContainText("₹0.00");
  });

  test("a merged customer says so and lists nothing", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "merged");
    await page.goto(OUTSTANDING);
    await expect(page.getByTestId("party-merged-link")).toBeVisible();
    await expect(page.getByText("Nothing is outstanding for this customer.")).toBeVisible();
  });

  test("an error shows Try again, an unknown customer a friendly not-found, and Esc goes back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "error");
    await page.goto(OUTSTANDING);
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByTestId("outstanding-retry")).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId("outstanding-receipts-banner")).toBeVisible(); // the banner does not depend on the data
    await useMock(page, "sample");
    await page.getByTestId("outstanding-retry").click();
    await expect(page.getByTestId("outstanding-invoices")).toBeVisible();

    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Example Medicals" })).toBeVisible();

    await page.goto("/masters/customers/outstanding/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("customer-not-found")).toContainText(/This customer doesn.t exist/);
    await page.getByRole("link", { name: "Back to customers" }).click();
    await expect(page.getByRole("heading", { name: "Customers" })).toBeVisible();
  });

  test("no permission and no id say what to do", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "forbidden");
    await page.goto(OUTSTANDING);
    await expect(page.getByText(/You don.t have permission to see what customers owe/)).toBeVisible();

    await useMock(page, "sample");
    await page.goto("/masters/customers/outstanding/");
    await expect(page.getByText(/Pick a customer from the/)).toBeVisible();
  });
});
