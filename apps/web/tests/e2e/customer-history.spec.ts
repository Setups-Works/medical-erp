import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const REGULAR = "00000000-0000-4000-8000-000000000b02";
const RETAILER = "00000000-0000-4000-8000-000000000b03";
const HISTORY = `/crm/customers/detail/?id=${REGULAR}`;
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.customerhistory", v), value);

/**
 * Customer purchase history, "customer 360" (CRM-01) on the MSW mocks: the owner opens it from the customer's details and sees the
 * header figures, the outstanding card, the Bills (with a date range and paging), Returns, Prescriptions and doctors (nothing is read
 * until an access purpose is chosen) and Refill pattern tabs; a viewer without the prescription permission has no such tab; empty,
 * merged, error, not-found (also a retailer) and no-permission states; the links to details, ledger and outstanding; Esc back.
 * Only "Demo Regular Customer" has documents, so every figure here is the synthetic sample's.
 */
test.describe("customer purchase history", () => {
  test("owner opens it from the customer and sees the figures, the outstanding card and the bills", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Demo Regular Customer" }).click();
    await page.getByTestId("customer-history-link").click();

    await expect(page.getByRole("heading", { level: 1, name: "Purchase history of Demo Regular Customer" })).toBeVisible();
    await expect(page.getByTestId("history-customer")).toContainText("CUS-002");
    await expect(page.getByTestId("history-customer")).toContainText("Regulars");
    const figures = page.getByTestId("history-figures");
    await expect(figures).toContainText("₹1,235.75"); // total billed: bills less credit notes
    await expect(figures).toContainText("₹272.15"); // average bill
    await expect(figures).toContainText("First 01 Aug 2026");
    await expect(figures).toContainText("₹125.00 in credit notes");
    const outstanding = page.getByTestId("history-outstanding");
    await expect(outstanding).toContainText("₹1,280.75 Dr");
    await expect(outstanding).toContainText("money paid at billing are taken off");

    const table = page.getByTestId("history-bills-table");
    await expect(table.getByRole("row")).toHaveCount(6); // header + 5 bills
    const first = table.getByRole("row").nth(1);
    await expect(first).toContainText("INV/26-27/000011");
    await expect(first).toContainText("₹125.50");
    await expect(first).toContainText("Cash");
    await expect(page.getByTestId("history-bills-total")).toContainText("5 bills in all");
    await expect(page.getByTestId("history-more")).toContainText("Send refill reminders from Reminders");
  });

  test("the bill number opens the invoice and the outstanding link opens the outstanding page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(HISTORY);
    await page.getByTestId("history-bill-link").first().click();
    await expect(page).toHaveURL(/\/sales\/invoices\/detail\/\?id=/);

    await page.goto(HISTORY);
    await page.getByTestId("history-outstanding-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Outstanding for Demo Regular Customer" })).toBeVisible();
  });

  test("the ledger and details links go to the customer's other pages", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(HISTORY);
    await page.getByTestId("history-ledger-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Ledger of Demo Regular Customer" })).toBeVisible();
    await page.goto(HISTORY);
    await page.getByTestId("history-details-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Demo Regular Customer" })).toBeVisible();
  });

  test("a wrong way round date range is explained and Clear filters brings the bills back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(HISTORY);
    const table = page.getByTestId("history-bills-table");
    await expect(table.getByRole("row")).toHaveCount(6);

    const bills = page.getByTestId("history-bills");
    await bills.getByRole("button", { name: "From" }).click();
    await page.getByRole("button", { name: /^1 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await bills.getByRole("button", { name: "To" }).click();
    await page.getByRole("button", { name: "Previous month" }).click();
    await page.getByRole("button", { name: /^15 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await expect(page.getByText("The 'from' date can't be after the 'to' date.")).toBeVisible();
    await expect(page.getByText("No bills in this period.")).toBeVisible();

    await bills.getByRole("button", { name: "Clear filters" }).click();
    await expect(table.getByRole("row")).toHaveCount(6);
  });

  test("returns tab lists the credit notes with how each was settled", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(HISTORY);
    await page.getByTestId("history-tab-returns").click();
    const table = page.getByTestId("history-returns-table");
    await expect(table.getByRole("row")).toHaveCount(3);
    await expect(table.getByRole("row").nth(1)).toContainText("CN/26-27/000021");
    await expect(table.getByRole("row").nth(1)).toContainText("Adjust outstanding");
    await expect(table.getByRole("row").nth(2)).toContainText("Refund");
    await expect(page.getByTestId("history-returns-total")).toContainText("₹125.00");
  });

  test("prescriptions need a purpose first, then show the records and the doctors without patient details", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(HISTORY);
    await page.getByTestId("history-tab-prescriptions").click();
    await expect(page.getByTestId("history-prescriptions-choose")).toContainText("Choose an access purpose");
    await expect(page.getByTestId("history-prescriptions-table")).toHaveCount(0);

    await page.getByRole("combobox", { name: "Access purpose" }).click();
    await page.getByRole("option", { name: "Customer request" }).click();
    const doctors = page.getByTestId("history-doctors-table");
    await expect(doctors.getByRole("row")).toHaveCount(3); // header + 2 doctors
    await expect(doctors.getByRole("row").nth(1)).toContainText("Dr Sample Physician");
    await expect(doctors.getByRole("row").nth(1)).toContainText("2");
    const table = page.getByTestId("history-prescriptions-table");
    await expect(table.getByRole("row")).toHaveCount(4);
    await expect(table.getByRole("row").nth(1)).toContainText("RX-1003");
    await expect(page.getByTestId("history-prescriptions")).not.toContainText("Patient name");
    await expect(page.getByTestId("history-rx-link").first()).toHaveAttribute("href", /purpose=CUSTOMER_REQUEST/);
  });

  test("refill pattern lists medicines bought again, with the typical gap and the disclaimer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(HISTORY);
    await page.getByTestId("history-tab-refill").click();
    const table = page.getByTestId("history-refill-table");
    await expect(table.getByRole("row")).toHaveCount(3);
    await expect(table.getByRole("row").nth(1)).toContainText("Sample Paracetamol 500 mg Tablet");
    await expect(table.getByRole("row").nth(1)).toContainText("about every 30 days");
    await expect(table.getByRole("row").nth(1)).toContainText("29 Nov 2026");
    await expect(page.getByTestId("history-refill-note")).toContainText("does not tell you when a customer will run out");
    await expect(page.getByTestId("history-refill")).toContainText("12 months");
  });

  test("without the prescription permission that tab is simply not there", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "noprescriptions");
    await page.goto(HISTORY);
    await expect(page.getByTestId("history-tab-bills")).toBeVisible();
    await expect(page.getByTestId("history-tab-refill")).toBeVisible();
    await expect(page.getByTestId("history-tab-prescriptions")).toHaveCount(0);
  });

  test("many bills page, and the totals stay for the whole set", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "many");
    await page.goto(HISTORY);
    const table = page.getByTestId("history-bills-table");
    await expect(table.getByRole("row")).toHaveCount(26); // header + a full page of 25
    await expect(page.getByTestId("history-bills-total")).toContainText("65 bills");
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(table.getByRole("row")).toHaveCount(26);
  });

  test("a customer with nothing, and a merged customer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "empty");
    await page.goto(HISTORY);
    await expect(page.getByText("No bills for this customer yet.")).toBeVisible();
    await expect(page.getByTestId("history-figures")).toContainText("No bills yet");
    await page.getByTestId("history-tab-refill").click();
    await expect(page.getByText("No medicine was bought on enough different days to show a pattern.")).toBeVisible();

    await useMock(page, "merged");
    await page.goto(HISTORY);
    await expect(page.getByTestId("party-merged-link")).toBeVisible();
    await expect(page.getByTestId("history-tabs")).toHaveCount(0);
  });

  test("an error shows Try again, an unknown customer or a retailer a friendly not-found, and Esc goes back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "error");
    await page.goto(HISTORY);
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByTestId("history-retry")).toBeVisible({ timeout: 15_000 });
    await useMock(page, "sample");
    await page.getByTestId("history-retry").click();
    await expect(page.getByTestId("history-bills")).toBeVisible();

    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Demo Regular Customer" })).toBeVisible();

    for (const id of ["00000000-0000-4000-8000-0000000000ff", RETAILER]) {
      await page.goto(`/crm/customers/detail/?id=${id}`);
      await expect(page.getByTestId("customer-not-found")).toContainText(/doesn.t exist/);
    }
    await page.getByRole("link", { name: "Back to customers" }).click();
    await expect(page.getByRole("heading", { name: "Customers" })).toBeVisible();
  });

  test("no permission and no id say what to do; a retailer's details have no History button", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await useMock(page, "forbidden");
    await page.goto(HISTORY);
    await expect(page.getByText(/You don.t have permission to see customer history/)).toBeVisible();

    await useMock(page, "sample");
    await page.goto("/crm/customers/detail/");
    await expect(page.getByRole("link", { name: "Find a customer" })).toBeVisible();

    await page.goto(`/masters/customers/detail/?id=${RETAILER}`);
    await expect(page.getByRole("heading", { level: 1, name: "Example Medicals" })).toBeVisible();
    await expect(page.getByTestId("customer-history-link")).toHaveCount(0);
  });
});
