import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Sales returns history (RET-01, read only) on the MSW mocks: the honest empty state, thirty made-up returns over two pages
 * with the figures of the whole filtered set, the search, status, reason and date filters, the date-range message, a details
 * drawer with lines and totals, "New sales return" a link to the new-return form and "Exchange" disabled as "Not built yet" with the API's reason, a failed
 * load with Try again, a person without the permission and the keyboard. Creating a draft is in sales-return-new.spec.ts.
 */
const rowsOf = (page: Page) => page.locator('[data-testid="sr-table"] tbody tr, [data-testid="sr-row"]');
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.salesreturns") : sessionStorage.setItem("meno.mock.salesreturns", v)), value);
const figures = (page: Page) => page.getByTestId("report-figures");

test.describe("sales returns", () => {
  test("an empty list says no returns yet, shows zero figures and the disabled actions", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/returns/");
    await expect(page.getByRole("heading", { level: 1, name: "Sales returns" })).toBeVisible();
    await expect(page.getByText("No sales returns yet. Returns appear here once counter billing and returns are in.")).toBeVisible();
    await expect(figures(page)).toContainText("Returns");
    await expect(figures(page)).toContainText("₹0.00");
    await expect(page.getByTestId("sr-not-built")).toContainText("Exchange is not built yet");
    await expect(page.getByTestId("sr-header-actions").getByRole("link", { name: "New sales return" })).toHaveAttribute("href", "/sales/returns/new/");
    await expect(page.getByTestId("sr-header-actions").getByRole("button", { name: "Exchange" })).toBeDisabled();
  });

  test("returns show words for status, walk-in customers, money from the API text and the figures of the whole set", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    await expect(rowsOf(page)).toHaveCount(25);
    // 30 returns: 3 cancelled (10, 20, 30), 3 drafts (5, 15, 25), 24 posted; net refunded counts the posted ones only.
    await expect(figures(page)).toContainText("30");
    await expect(figures(page)).toContainText("Net refunded");
    await expect(figures(page)).toContainText("Posted returns only");
    await expect(figures(page)).toContainText("Drafts");
    const first = rowsOf(page).first();
    await expect(first).toContainText("SR/26-27/3030");
    await expect(first).toContainText("Posted");
    await expect(first).toContainText("₹");
    await expect(page.getByText("Walk-in customer").first()).toBeVisible();
    await expect(page.getByText("Draft").first()).toBeVisible();
  });

  test("server paging shows the second page of five", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(rowsOf(page)).toHaveCount(5);
    await expect(rowsOf(page).first()).toContainText("SR/26-27/3005");
    await expect(figures(page)).toContainText("30");
  });

  test("status, reason and search filters narrow the list, reasons come from the API", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("radio", { name: "Cancelled" }).click();
    await expect(rowsOf(page)).toHaveCount(3);
    await page.getByRole("radio", { name: "Draft" }).click();
    await expect(rowsOf(page)).toHaveCount(3);
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("combobox", { name: "Reason" }).click();
    await expect(page.getByRole("option", { name: "Customer changed mind" })).toBeVisible();
    await page.getByRole("option", { name: "Damaged" }).click();
    await expect(rowsOf(page).first()).toContainText("Damaged");
    await page.getByTestId("sr-filters").getByRole("button", { name: "Clear filters" }).click();
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByTestId("sr-search").fill("zzzz");
    await expect(page.getByText("No sales returns match.")).toBeVisible();
    await page.getByTestId("sr-search").fill("3030");
    await expect(rowsOf(page)).toHaveCount(1);
    await expect(rowsOf(page).first()).toContainText("SR/26-27/3030");
    // The invoice number is searchable too.
    await page.getByTestId("sr-search").fill("inv/26-27/2030");
    await expect(rowsOf(page)).toHaveCount(1);
  });

  test("a one-letter search waits for a second letter", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    await page.getByTestId("sr-search").fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await expect(rowsOf(page)).toHaveCount(25);
  });

  test("a period the wrong way round is refused before any call, and Clear filters brings the list back", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    await expect(rowsOf(page)).toHaveCount(25);
    const filters = page.getByTestId("sr-filters");
    // The pickers stop the wrong order (max / min), so a bad range is reached through a later and an earlier day in turn.
    await filters.getByRole("button", { name: /returned from/i }).click();
    await page.getByRole("button", { name: /^20 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await filters.getByRole("button", { name: /returned to/i }).click();
    await expect(page.getByRole("button", { name: /^19 [A-Z][a-z]+ \d{4}$/ }).first()).toBeDisabled();
    await page.keyboard.press("Escape");
    await filters.getByRole("button", { name: "Clear filters" }).click();
    await expect(rowsOf(page)).toHaveCount(25);
  });

  test("a row opens a drawer with the lines and totals, Esc closes it", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    // 3030 is the newest (odd numbered returns name an invoice).
    await page.getByTestId("sr-search").fill("3030");
    await expect(rowsOf(page)).toHaveCount(1);
    await rowsOf(page).first().getByTestId("sr-open").click();
    const drawer = page.getByTestId("sr-drawer");
    await expect(drawer).toContainText("Against invoice");
    await expect(drawer).toContainText("INV/26-27/2030");
    await expect(drawer.getByTestId("sr-drawer-lines")).toContainText("Sample Tablet 500");
    await expect(drawer.getByTestId("sr-drawer-lines")).toContainText("Saleable, goes back to stock");
    await expect(drawer.getByTestId("sr-drawer-totals")).toContainText("Taxable value");
    await expect(drawer.getByTestId("sr-drawer-net")).toContainText("₹");
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();
  });

  test("New sales return is a link to the form and Exchange is disabled and says Not built yet with the API's reason", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    const actions = page.getByTestId("sr-actions");
    await expect(page.getByTestId("sr-header-actions").getByRole("link", { name: "New sales return" })).toHaveAttribute("href", "/sales/returns/new/");
    await expect(page.getByTestId("sr-header-actions").getByRole("button", { name: "Exchange" })).toBeDisabled();
    await expect(actions).toContainText("Not built yet");
    await expect(actions.getByTestId("sr-action-new_return")).toHaveCount(0);
    await expect(actions.getByTestId("sr-action-exchange")).toContainText("An exchange is not built yet");
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto("/sales/returns/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, null);
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByText("No sales returns yet.")).toBeVisible();
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    // The invited billing operator has the permission by default, so the owner takes it away first.
    await page.goto("/admin/permissions/");
    const cell = page.getByTestId("permission-matrix").getByRole("checkbox", { name: "Billing operator: See sales returns from customers" });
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
    await page.goto("/sales/returns/");
    await expect(page.getByTestId("sr-denied")).toContainText("You don’t have permission to see sales returns.");
  });

  test("the search is reached with / and the filters work from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.locator("body").press("/");
    await expect(page.getByTestId("sr-search")).toBeFocused();
    await page.keyboard.type("3029");
    await expect(rowsOf(page)).toHaveCount(1);
    await page.getByTestId("sr-search").press("Escape");
    // Status is a radio group: arrow keys move through it.
    await page.getByRole("radio", { name: "All" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: "Draft" })).toBeChecked();
  });
});
