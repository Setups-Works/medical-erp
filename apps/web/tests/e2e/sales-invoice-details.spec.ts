import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Sales invoice details (/sales/invoices/detail?id=, POS-20 details, POS-11 share) on the MSW mocks: opened from the list,
 * the header, lines and totals, a walk-in, a cancelled invoice with its reason, Share / Cancel shown disabled as
 * "Not built yet", Reprint opening the print page, an unknown id, a failed load with Try again, a person without the permission and the keyboard.
 * The mocks resolve the same thirty made-up invoices as the list (1 = newest, 3 = walk-in, 10 = cancelled).
 */
const ID = (i: number) => `00000000-0000-4000-8000-0000000100${String(i).padStart(2, "0")}`;
const detail = (i: number) => `/sales/invoices/detail/?id=${ID(i)}`;
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.salesinvoices") : sessionStorage.setItem("meno.mock.salesinvoices", v)), value);

test.describe("sales invoice details", () => {
  test("opens from the list by the invoice number and shows header, lines and totals", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    await page.getByTestId("si-open").first().click();
    await expect(page).toHaveURL(/\/sales\/invoices\/detail\/\?id=/);
    await expect(page.getByTestId("si-title")).toHaveText("INV/26-27/2030");
    await expect(page.getByText("Posted", { exact: true }).first()).toBeVisible();
    await expect(page.getByTestId("si-summary")).toContainText("Sample Customer");
    await expect(page.getByTestId("si-summary")).toContainText("Main shop");
    await expect(page.getByTestId("si-line")).toHaveCount(2);
    await expect(page.getByTestId("si-lines")).toContainText("Amoxycillin 500 Capsule");
    await expect(page.getByTestId("si-lines")).toContainText("B1-2601");
    await expect(page.getByTestId("si-lines")).toContainText("1 + 1 free");
    await expect(page.getByTestId("si-total-gross")).toContainText("₹");
    await expect(page.getByTestId("si-total-cgst")).toBeVisible();
    await expect(page.getByTestId("si-total-sgst")).toBeVisible();
    // Zero GST heads and a zero round-off are not drawn.
    await expect(page.getByTestId("si-total-igst")).toHaveCount(0);
    await expect(page.getByTestId("si-total-cess")).toHaveCount(0);
    await expect(page.getByTestId("si-total-roundOff")).toHaveCount(0);
    await expect(page.getByTestId("si-total-net")).toContainText("₹110.00");
    await expect(page.getByTestId("si-cancelled")).toHaveCount(0);
    await page.getByTestId("si-back").click();
    await expect(page).toHaveURL(/\/sales\/invoices\/$/);
  });

  test("a walk-in reads Walk-in customer", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(detail(3));
    await expect(page.getByTestId("si-customer")).toHaveText("Walk-in customer");
  });

  test("a cancelled invoice shows the notice with its reason", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(detail(10));
    await expect(page.getByText("Cancelled", { exact: true }).first()).toBeVisible();
    await expect(page.getByTestId("si-cancelled")).toContainText("Returned by the customer");
  });

  test("Share on WhatsApp, Share by SMS and Cancel invoice are disabled and say Not built yet; Reprint opens the print page", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto(detail(1));
    const actions = page.getByTestId("si-actions");
    for (const [key, name] of [["share_whatsapp", "Share on WhatsApp"], ["share_sms", "Share by SMS"], ["cancel", "Cancel invoice"]] as const) {
      const item = actions.getByTestId(`si-action-${key}`);
      await expect(item.getByRole("button", { name })).toBeDisabled();
      await expect(item).toContainText("Not built yet");
    }
    await expect(actions.getByTestId("si-action-share_whatsapp")).toContainText("WhatsApp provider");
    await expect(actions.getByTestId("si-action-cancel")).toContainText("credit notes");
    await expect(actions.getByTestId("si-action-reprint").getByRole("button", { name: "Reprint" })).toBeEnabled();
    await actions.getByTestId("si-action-reprint").getByRole("button", { name: "Reprint" }).click();
    await expect(page).toHaveURL(/\/sales\/invoices\/print\/\?id=/);
  });

  test("an unknown invoice says it wasn't found and links back to the list", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/detail/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("si-not-found")).toContainText("This invoice wasn’t found");
    await page.getByRole("link", { name: "Back to sales invoices" }).click();
    await expect(page).toHaveURL(/\/sales\/invoices\/$/);
  });

  test("a failed load shows a friendly error and Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto(detail(1));
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, "many");
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("si-title")).toHaveText("INV/26-27/2030");
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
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
    await page.goto(detail(1));
    await expect(page.getByTestId("si-denied")).toContainText("You don’t have permission to see sales invoices.");
  });

  test("the list's invoice number is a link reached with Tab, and Esc goes back to the list", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "many");
    await page.goto("/sales/invoices/");
    const open = page.getByTestId("si-open").first();
    await open.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("si-details")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page).toHaveURL(/\/sales\/invoices\/$/);
  });
});
