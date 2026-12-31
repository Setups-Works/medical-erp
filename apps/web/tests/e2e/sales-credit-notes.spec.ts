import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Credit notes (RET-02) on the MSW mocks: the honest empty state, thirty made-up notes over two pages with the
 * figures of the whole filtered set, the search, status, settlement and date filters, the date-range message, a details
 * drawer with the totals, "New credit note" opening the sales return form, the "where these are done" block, printing with
 * copy numbers, a failed load with Try again, a person without the permission and the keyboard.
 */
const rowsOf = (page: Page) => page.locator('[data-testid="scn-table"] tbody tr, [data-testid="scn-row"]');
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.salescreditnotes") : sessionStorage.setItem("meno.mock.salescreditnotes", v)), value);
const figures = (page: Page) => page.getByTestId("report-figures");

test.describe("sales credit notes", () => {
  test("an empty list says no credit notes yet, shows zero figures and how one is made", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/credit-notes/");
    await expect(page.getByRole("heading", { level: 1, name: "Credit notes" })).toBeVisible();
    await expect(page.getByText("No credit notes yet. Posting a sales return makes one.")).toBeVisible();
    await expect(figures(page)).toContainText("Credit notes");
    await expect(figures(page)).toContainText("₹0.00");
    await expect(page.getByTestId("scn-how")).toContainText("raised by posting a sales return");
    await expect(page.getByTestId("scn-header-actions").getByRole("button", { name: "New credit note" })).toBeEnabled();
  });

  test("notes show words for status and settlement, walk-in customers, money from the API text and the figures of the whole set", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    await expect(rowsOf(page)).toHaveCount(25);
    // 30 notes: 3 cancelled (10, 20, 30), 3 drafts (5, 15, 25), 24 posted; net value counts the posted ones only.
    await expect(figures(page)).toContainText("30");
    await expect(figures(page)).toContainText("Net value");
    await expect(figures(page)).toContainText("Posted credit notes only");
    await expect(figures(page)).toContainText("Drafts");
    const first = rowsOf(page).first();
    await expect(first).toContainText("CN/26-27/4030");
    await expect(first).toContainText("Posted");
    await expect(first).toContainText("Adjust against outstanding");
    await expect(first).toContainText("₹");
    await expect(page.getByText("Walk-in customer").first()).toBeVisible();
    await expect(page.getByText("Not decided").first()).toBeVisible();
  });

  test("server paging shows the second page of five", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(rowsOf(page)).toHaveCount(5);
    await expect(rowsOf(page).first()).toContainText("CN/26-27/4005");
    await expect(figures(page)).toContainText("30");
  });

  test("status, settlement and search filters narrow the list, settlements come from the API", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("radio", { name: "Cancelled" }).click();
    await expect(rowsOf(page)).toHaveCount(3);
    await page.getByRole("radio", { name: "Draft" }).click();
    await expect(rowsOf(page)).toHaveCount(3);
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByRole("combobox", { name: "Settlement" }).click();
    await expect(page.getByRole("option", { name: "Refund" })).toBeVisible();
    await expect(page.getByRole("option", { name: "Adjust against outstanding" })).toBeVisible();
    await page.getByRole("option", { name: "Use on future bills" }).click();
    await expect(rowsOf(page).first()).toContainText("Use on future bills");
    await page.getByTestId("scn-filters").getByRole("button", { name: "Clear filters" }).click();
    await expect(rowsOf(page)).toHaveCount(25);
    await page.getByTestId("scn-search").fill("zzzz");
    await expect(page.getByText("No credit notes match.")).toBeVisible();
    await page.getByTestId("scn-search").fill("4030");
    await expect(rowsOf(page)).toHaveCount(1);
    await expect(rowsOf(page).first()).toContainText("CN/26-27/4030");
    // The sales return number is searchable too.
    await page.getByTestId("scn-search").fill("sr/26-27/3030");
    await expect(rowsOf(page)).toHaveCount(1);
  });

  test("a one-letter search waits for a second letter", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    await page.getByTestId("scn-search").fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await expect(rowsOf(page)).toHaveCount(25);
  });

  test("a period the wrong way round is refused before any call, and Clear filters brings the list back", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    await expect(rowsOf(page)).toHaveCount(25);
    const filters = page.getByTestId("scn-filters");
    // The pickers stop the wrong order (max / min), so a bad range is reached through a later and an earlier day in turn.
    await filters.getByRole("button", { name: /dated from/i }).click();
    await page.getByRole("button", { name: /^20 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await filters.getByRole("button", { name: /dated to/i }).click();
    await expect(page.getByRole("button", { name: /^19 [A-Z][a-z]+ \d{4}$/ }).first()).toBeDisabled();
    await page.keyboard.press("Escape");
    await filters.getByRole("button", { name: "Clear filters" }).click();
    await expect(rowsOf(page)).toHaveCount(25);
  });

  test("a row opens a drawer with the links and totals, Esc closes it", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    // 4030 is the newest: it names a sales return and an invoice.
    await page.getByTestId("scn-search").fill("4030");
    await expect(rowsOf(page)).toHaveCount(1);
    await rowsOf(page).first().getByTestId("scn-open").click();
    const drawer = page.getByTestId("scn-drawer");
    await expect(drawer).toContainText("Sales return");
    await expect(drawer).toContainText("SR/26-27/3030");
    await expect(drawer).toContainText("INV/26-27/2030");
    await expect(drawer).toContainText("Adjust against outstanding");
    await expect(drawer.getByTestId("scn-drawer-totals")).toContainText("Taxable value");
    // CGST and SGST have amounts, IGST and cess are zero, so they are not listed.
    await expect(drawer.getByTestId("scn-drawer-totals")).toContainText("CGST");
    await expect(drawer.getByTestId("scn-drawer-totals")).toContainText("SGST");
    await expect(drawer.getByTestId("scn-drawer-totals")).not.toContainText("IGST");
    await expect(drawer.getByTestId("scn-drawer-net")).toContainText("₹");
    await expect(drawer.getByTestId("scn-print")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();
  });

  test("a posted note prints: the first is the original, the next says duplicate copy 2", async ({ page }) => {
    await page.addInitScript(() => {
      window.print = () => void sessionStorage.setItem("e2e.printed", String(Number(sessionStorage.getItem("e2e.printed") ?? 0) + 1));
    });
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    await page.getByTestId("scn-search").fill("4030");
    await expect(rowsOf(page)).toHaveCount(1);
    await rowsOf(page).first().getByTestId("scn-open").click();
    await page.getByTestId("scn-print").click();
    await expect(page).toHaveURL(/\/sales\/credit-notes\/print\/\?id=/);
    const sheet = page.getByTestId("credit-note-sheet");
    await expect(sheet).toContainText("CREDIT NOTE");
    await expect(sheet).toContainText("CN/26-27/4030");
    await expect(sheet).toContainText("INV/26-27/2030");
    await expect(sheet).toContainText("GSTIN 33AAAAA0000A1Z5");
    await expect(sheet).toContainText("5 Sample Road");
    await expect(sheet).toContainText("Sample Tablet 500");
    await expect(sheet).toContainText("Authorised signature");
    await expect(page.getByTestId("scn-print-status")).toContainText("Not printed yet");
    await page.getByTestId("scn-print-button").click();
    await expect(page.getByTestId("scn-print-status")).toContainText("Printed as the original.");
    await expect(sheet).not.toContainText("Duplicate copy");
    await expect.poll(() => page.evaluate(() => sessionStorage.getItem("e2e.printed"))).toBe("1");
    await page.reload();
    await page.getByRole("button", { name: "Print duplicate copy 2" }).click();
    await expect(page.getByTestId("scn-print-status")).toContainText("Printed as duplicate copy 2.");
    await expect(sheet.getByTestId("scn-duplicate-mark")).toContainText("Duplicate copy 2");
    await page.keyboard.press("Escape");
    await expect(page).toHaveURL(/\/sales\/credit-notes\/$/);
    // A draft (10th letter 5) has nothing to print, and an unknown note says so.
    await page.goto("/sales/credit-notes/print/?id=00000000-0000-4000-8000-000000070005");
    await expect(page.getByTestId("scn-print-error")).toContainText("Only a posted credit note can be printed.");
    await page.goto("/sales/credit-notes/print/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("scn-print-missing")).toBeVisible();
  });

  test("New credit note and the settlement actions say where they are done", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    const actions = page.getByTestId("scn-actions");
    await expect(page.getByTestId("scn-header-actions").getByRole("button", { name: "New credit note" })).toBeEnabled();
    await expect(actions).toContainText("Where these are done");
    await expect(actions.getByTestId("scn-action-new_credit_note")).toContainText("raised by posting a sales return");
    await expect(actions.getByTestId("scn-action-refund")).toContainText("The settlement is chosen when the sales return is posted");
    await expect(actions.getByTestId("scn-action-adjust_outstanding")).toContainText("Adjust against outstanding");
    await expect(actions.getByTestId("scn-action-carry_forward")).toContainText("Use on future bills");
    await page.getByRole("button", { name: "New credit note" }).click();
    await expect(page).toHaveURL(/\/sales\/returns\/new\/$/);
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto("/sales/credit-notes/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, null);
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByText("No credit notes yet.")).toBeVisible();
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    // The invited billing operator does not have returns.creditnote.view by default (the page is for owner, branch manager, accountant).
    await page.goto("/admin/permissions/");
    await expect(page.getByTestId("permission-matrix").getByRole("checkbox", { name: "Billing operator: See credit notes given to customers" })).not.toBeChecked();
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/sales/credit-notes/");
    await expect(page.getByTestId("scn-denied")).toContainText("You don’t have permission to see credit notes.");
  });

  test("the search is reached with / and the filters work from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/credit-notes/");
    await expect(rowsOf(page)).toHaveCount(25);
    await page.locator("body").press("/");
    await expect(page.getByTestId("scn-search")).toBeFocused();
    await page.keyboard.type("4029");
    await expect(rowsOf(page)).toHaveCount(1);
    await page.getByTestId("scn-search").press("Escape");
    // Status is a radio group: arrow keys move through it.
    await page.getByRole("radio", { name: "All" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: "Draft" })).toBeChecked();
  });
});
