import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Sales invoice list (POS-20, read only) on the MSW mocks: the honest empty state, thirty made-up invoices over two pages
 * with the figures of the whole filtered set, the status, search and date filters, the API's date-range message, Reprint /
 * Share / Cancel shown disabled as "Not built yet", a failed load with Try again, a person without the permission and the
 * keyboard. Counter billing is not built, so nothing can be created here.
 */
const rowsOf = (page: Page) => page.locator('[data-testid="si-table"] tbody tr, [data-testid="si-row"]');
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.salesinvoices") : sessionStorage.setItem("meno.mock.salesinvoices", v)), value);
const figures = (page: Page) => page.getByTestId("report-figures");

test.describe("sales invoices", () => {
  test("an empty list says no invoices yet, shows zero figures and offers no create button", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/invoices/");
    await expect(page.getByRole("heading", { level: 1, name: "Sales invoices" })).toBeVisible();
    await expect(page.getByText("No sales invoices yet. Invoices appear here once counter billing is in.")).toBeVisible();
    await expect(figures(page)).toContainText("Invoices");
    await expect(figures(page)).toContainText("₹0.00");
    await expect(page.getByTestId("si-not-built")).toContainText("Not built yet");
    await expect(page.getByRole("button", { name: /new (sales )?invoice/i })).toHaveCount(0);
    await expect(page.getByRole("link", { name: /new (sales )?invoice/i })).toHaveCount(0);
  });

  test("invoices show words for status, walk-in customers, money from the API text and the figures of the whole set", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    await expect(rowsOf(page)).toHaveCount(25);
    // 30 invoices, 3 cancelled (10, 20, 30); net = sum of the 27 others, cancelled ones left out.
    await expect(figures(page)).toContainText("30");
    await expect(figures(page)).toContainText("Net sales");
    await expect(figures(page)).toContainText("Cancelled invoices left out");
    const first = rowsOf(page).first();
    await expect(first).toContainText("INV/26-27/2030");
    await expect(first).toContainText("Posted");
    await expect(page.getByText("Walk-in customer").first()).toBeVisible();
    await expect(page.getByText("33ABCDE1234F1Z5").first()).toBeVisible();
    await expect(first).toContainText("₹");
  });

  test("the invoice number links to the invoice's own page", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    const link = page.getByTestId("si-open").first();
    await expect(link).toHaveAttribute("href", /\/sales\/invoices\/detail\/\?id=00000000-0000-4000-8000-000000010001$/);
  });

  test("server paging shows the second page of five", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(rowsOf(page)).toHaveCount(5);
    await expect(rowsOf(page).first()).toContainText("INV/26-27/2005");
    // The figures cover the whole filtered set, not the page.
    await expect(figures(page)).toContainText("30");
  });

  test("status, search and date filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("radio", { name: "Cancelled" }).click();
    await expect(rowsOf(page)).toHaveCount(3);
    await expect(rowsOf(page).first()).toContainText("Cancelled");
    await page.getByRole("radio", { name: "Posted" }).click();
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("radio", { name: "All" }).click();
    await page.getByTestId("si-search").fill("zzzz");
    await expect(page.getByText("No sales invoices match.")).toBeVisible();
    await page.getByTestId("si-search").fill("2030");
    await expect(rowsOf(page)).toHaveCount(1);
    await expect(rowsOf(page).first()).toContainText("INV/26-27/2030");
    await page.getByTestId("si-search").fill("33abcde1234f1z5");
    await expect(rowsOf(page).first()).toContainText("Example Retailers");
  });

  test("a one-letter search waits for a second letter", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    await page.getByTestId("si-search").fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await expect(rowsOf(page)).toHaveCount(25);
  });

  test("a period of over a year shows the API's message with no Try again, and Clear filters brings the list back", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    await expect(rowsOf(page)).toHaveCount(25);
    const dates = page.getByTestId("si-dates");
    // An end this month, then a start two years back: both given, so the server's longest period applies.
    await dates.getByRole("button", { name: /invoice date to/i }).click();
    await page.getByRole("button", { name: /^15 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await dates.getByRole("button", { name: /invoice date from/i }).click();
    await page.getByRole("button", { name: "Previous year" }).click();
    await page.getByRole("button", { name: "Previous year" }).click();
    await page.getByRole("button", { name: /^1 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await expect(page.getByTestId("si-range-error")).toContainText("Pick a period of at most 366 days.");
    await expect(page.getByRole("button", { name: "Try again" })).toHaveCount(0);
    await dates.getByRole("button", { name: "Clear filters" }).click();
    await expect(rowsOf(page)).toHaveCount(25);
  });

  test("Reprint, Share and Cancel are disabled and say Not built yet with the API's reason", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    const actions = page.getByTestId("si-actions");
    for (const [key, name] of [["reprint", "Reprint"], ["share", "Share"], ["cancel", "Cancel invoice"]] as const) {
      const item = actions.getByTestId(`si-action-${key}`);
      await expect(item.getByRole("button", { name })).toBeDisabled();
      await expect(item).toContainText("Not built yet");
    }
    await expect(actions.getByTestId("si-action-reprint")).toContainText("Reprinting needs the print layouts");
    await expect(actions.getByTestId("si-action-cancel")).toContainText("credit notes");
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto("/sales/invoices/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, null);
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByText("No sales invoices yet.")).toBeVisible();
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    // The invited billing operator has the permission by default, so the owner takes it away first.
    await page.goto("/admin/permissions/");
    const cell = page.getByTestId("permission-matrix").getByRole("checkbox", { name: "Billing operator: See sales invoices" });
    await expect(cell).toBeChecked();
    await cell.click();
    await expect(cell).not.toBeChecked();
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/sales/invoices/");
    await expect(page.getByTestId("si-denied")).toContainText("You don’t have permission to see sales invoices.");
  });

  test("the search is reached with / and the filters work from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.locator("body").press("/");
    await expect(page.getByTestId("si-search")).toBeFocused();
    await page.keyboard.type("2029");
    await expect(rowsOf(page)).toHaveCount(1);
    await page.getByTestId("si-search").press("Escape");
    // Status is a radio group: arrow keys move through it.
    await page.getByRole("radio", { name: "All" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: "Posted" })).toBeChecked();
  });
});
