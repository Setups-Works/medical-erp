import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Sales return details (/sales/returns/detail?id=, RET-01 "Return history") on the MSW mocks: opened from the list, header,
 * lines with the "back in stock" wording, totals that hide zero taxes, a cancelled notice, a walk-in, the disabled "Not built
 * yet" actions, a return that isn't there, a failed load with Try again, a person without the permission and the keyboard.
 * Mock ids: 0300NN is the NNth newest return (01 posted with an invoice, 02 three lines, 03 walk-in, 05 draft with notes,
 * 10 cancelled).
 */
const idOf = (n: number) => `00000000-0000-4000-8000-0000000300${String(n).padStart(2, "0")}`;
const urlOf = (n: number) => `/sales/returns/detail/?id=${idOf(n)}`;
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.salesreturns") : sessionStorage.setItem("meno.mock.salesreturns", v)), value);
const lines = (page: Page) => page.getByTestId("sr-line");

test.describe("sales return details", () => {
  test("the number in the list opens the page with the header, lines and totals", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    await page.getByTestId("sr-search").fill("3030");
    await page.getByTestId("sr-open-page").first().click();
    await expect(page).toHaveURL(/\/sales\/returns\/detail\/\?id=/);
    await expect(page.getByTestId("sr-title")).toHaveText("SR/26-27/3030");
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Posted");
    const summary = page.getByTestId("sr-summary");
    await expect(summary).toContainText("Main shop");
    await expect(summary).toContainText("Sample Customer");
    await expect(summary).toContainText("Wrong item given");
    await expect(page.getByTestId("sr-invoice")).toContainText("INV/26-27/2030");
    // The invoice is plain text, not a link.
    await expect(page.getByTestId("sr-invoice").getByRole("link")).toHaveCount(0);
    await expect(lines(page)).toHaveCount(2);
    await expect(lines(page).first()).toContainText("Sample Tablet 500");
    await expect(lines(page).first()).toContainText("B-1001");
    await expect(lines(page).first()).toContainText("₹");
    await expect(page.getByTestId("sr-net")).toContainText("₹");
  });

  test("each line says in words whether it goes back to stock, with a note that nothing is restocked yet", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(2));
    await expect(lines(page)).toHaveCount(3);
    await expect(lines(page).nth(0)).toContainText("Goes back to stock");
    await expect(lines(page).nth(1)).toContainText("Not saleable, stays out");
    await expect(lines(page).nth(1)).toContainText("No batch");
    await expect(lines(page).nth(2)).toContainText("Needs inspection");
    await expect(page.getByTestId("sr-restock-note")).toContainText("only when the return is posted");
  });

  test("totals show CGST and SGST only when they are not zero, round off and net", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(1));
    const totals = page.getByTestId("sr-totals");
    await expect(totals).toContainText("Taxable value");
    await expect(page.getByTestId("sr-total-cgst")).toContainText("₹1.20");
    await expect(page.getByTestId("sr-total-sgst")).toContainText("₹1.20");
    await expect(page.getByTestId("sr-total-igst")).toHaveCount(0);
    await expect(page.getByTestId("sr-total-cess")).toHaveCount(0);
    await expect(totals).toContainText("Round off");
    await expect(page.getByTestId("sr-net")).toContainText("₹");
  });

  test("a walk-in return reads Walk-in customer and a draft shows its notes", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(3));
    await expect(page.getByTestId("sr-customer")).toHaveText("Walk-in customer");
    await page.goto(urlOf(5));
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Draft");
    await expect(page.getByTestId("sr-notes")).toContainText("Customer will come back tomorrow.");
    await expect(page.getByTestId("sr-invoice")).toContainText("INV/26-27/2026");
  });

  test("a return with no invoice says None", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(2));
    await expect(page.getByTestId("sr-summary")).toContainText("Against invoice");
    await expect(page.getByTestId("sr-summary")).toContainText("None");
  });

  test("a cancelled return shows a notice with the reason", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(10));
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Cancelled");
    await expect(page.getByTestId("sr-cancelled")).toContainText("This return was cancelled");
    await expect(page.getByTestId("sr-cancelled")).toContainText("Entered by mistake.");
    await page.goto(urlOf(1));
    await expect(page.getByTestId("sr-cancelled")).toHaveCount(0);
  });

  test("a walk-in draft is posted by refund and shows its credit note", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(15));
    const area = page.getByTestId("sr-post");
    // A walk-in has no account, so refund is the only choice and is already picked.
    await expect(area.getByRole("combobox")).toContainText("Refund");
    await area.getByRole("button", { name: "Post return" }).click();
    await expect(area).toContainText("This can’t be undone.");
    await area.getByRole("button", { name: "Post now" }).click();
    await expect(page.getByTestId("sr-credit-note")).toHaveText("CN/26-27/000001");
    await expect(page.getByTestId("sr-post")).toHaveCount(0);
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Posted");
  });

  test("a line nobody inspected is flagged and posting is refused", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(5));
    const area = page.getByTestId("sr-post");
    await expect(page.getByTestId("sr-post-pending")).toContainText("Inspect them");
    await area.getByRole("combobox").click();
    await page.getByRole("option", { name: "Refund" }).click();
    await area.getByRole("button", { name: "Post return" }).click();
    await area.getByRole("button", { name: "Post now" }).click();
    await expect(page.getByTestId("sr-post-error")).toContainText("Inspect the pending lines first");
  });

  test("Print and Cancel return are disabled under Not built yet", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(5));
    const area = page.getByTestId("sr-not-built");
    await expect(area).toContainText("Not built yet");
    for (const name of ["Print", "Cancel return"]) {
      await expect(area.getByRole("button", { name })).toBeDisabled();
    }
    await expect(area.getByRole("link", { name: "Back to sales returns" })).toBeVisible();
  });

  test("a return that isn't there says so and links back", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(`/sales/returns/detail/?id=00000000-0000-4000-8000-0000000399ff`);
    await expect(page.getByTestId("sr-not-found")).toContainText("This return wasn't found");
    await page.getByTestId("sr-not-found").getByRole("link", { name: "Back to sales returns" }).click();
    await expect(page).toHaveURL(/\/sales\/returns\/$/);
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto(urlOf(1));
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, "many");
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("sr-title")).toHaveText("SR/26-27/3030");
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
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
    await page.goto(urlOf(1));
    await expect(page.getByTestId("sr-denied")).toContainText("You don’t have permission to see sales returns.");
  });

  test("Esc goes back to the list and the back link is reachable from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(urlOf(1));
    await expect(page.getByTestId("sr-title")).toBeVisible();
    await page.getByTestId("sr-back").focus();
    await expect(page.getByTestId("sr-back")).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page).toHaveURL(/\/sales\/returns\/$/);
    await page.goto(urlOf(1));
    await expect(page.getByTestId("sr-title")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page).toHaveURL(/\/sales\/returns\/$/);
  });

  test("the drawer in the list keeps working and has an Open full page link", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/returns/");
    await page.getByTestId("sr-search").fill("3030");
    await page.getByTestId("sr-open").first().click();
    await page.getByTestId("sr-drawer-full").click();
    await expect(page).toHaveURL(/\/sales\/returns\/detail\/\?id=/);
    await expect(page.getByTestId("sr-title")).toHaveText("SR/26-27/3030");
  });
});
