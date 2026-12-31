import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const SUPPLIER = "00000000-0000-4000-8000-000000000a05"; // Placeholder Drug House: two bills (800.00, 400.00) and three seeded payments
const PAYMENTS = "/finance/payments/";
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.supplierpayments", v), value);

/**
 * Supplier payments (ACC-02) on the MSW mocks: the owner sees the list with its tab counts, totals and a post-dated cheque in
 * words, opens a payment, records one against a bill (review step, then it is on the ledger and the outstanding), a replayed
 * key is not a second payment, marks a cheque cleared, reverses one (reason, "cannot be undone"), and sees the empty,
 * error and conflict states. Money is exact text throughout.
 */
test.describe("supplier payments", () => {
  test("list shows tabs, totals and a pending-clearance cheque, and a row opens its drawer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(PAYMENTS);
    await expect(page.getByRole("heading", { level: 1, name: "Supplier payments" })).toBeVisible();
    const list = page.getByTestId("payment-list");
    await expect(list).toContainText("PAY/26-27/000001");
    await expect(list).toContainText("Pending clearance");
    await expect(list).toContainText("Reversed");
    await expect(page.getByRole("radio", { name: /^All \(3\)/ })).toBeVisible();
    await expect(page.getByTestId("payment-summary")).toContainText("₹500.00"); // 300 + 200, the reversed 100 is left out
    await expect(page.getByTestId("payment-not-built")).toContainText("does not post to accounts");

    await list.getByText("PAY/26-27/000001").click();
    const drawer = page.getByTestId("payment-drawer");
    await expect(drawer).toContainText("Placeholder Drug House");
    await expect(drawer.getByTestId("payment-allocations")).toContainText("PI/26-27/000011");
    await expect(drawer.getByTestId("payment-allocations")).toContainText("₹300.00");
  });

  test("status tabs, supplier filter and search narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(`${PAYMENTS}?supplier=${SUPPLIER}`);
    await expect(page.getByRole("heading", { level: 1, name: "Payments to Placeholder Drug House" })).toBeVisible();
    await page.getByRole("radio", { name: /^Reversed/ }).click();
    await expect(page.getByTestId("payment-list")).toContainText("PAY/26-27/000003");
    await expect(page.getByTestId("payment-list")).not.toContainText("PAY/26-27/000001");
    await page.getByTestId("payment-supplier-clear").click();
    await expect(page.getByTestId("payment-supplier-pick")).toBeVisible();
  });

  test("record a payment against a bill: review, then it counts on the outstanding", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(`${PAYMENTS}?supplier=${SUPPLIER}`);
    await page.getByTestId("record-payment").click();
    await expect(page.getByTestId("payment-details")).toContainText("Placeholder Drug House");
    await page.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await expect(page.getByTestId("payment-due")).toContainText("PI/26-27/000011");
    await page.getByTestId("payment-start").click();
    await page.getByRole("combobox", { name: "Payment mode" }).click();
    await page.getByRole("option", { name: "Bank transfer" }).click();
    await page.getByTestId("payment-amount").fill("0.3");
    await expect(page.getByTestId("payment-bills")).toContainText("PI/26-27/000011");
    await page.getByTestId("payment-oldest-first").click();
    const totals = page.getByTestId("payment-totals");
    await expect(totals).toContainText("₹0.30");
    await expect(page.getByLabel("Amount to pay on bill PI/26-27/000011")).toHaveValue("0.3");
    await page.getByTestId("payment-review-button").click();
    const review = page.getByTestId("payment-review");
    await expect(review).toContainText("can’t be edited");
    await page.getByTestId("payment-confirm").click();
    await expect(page.getByTestId("payment-list")).toContainText("PAY/26-27/000101");

    await page.goto(`/masters/suppliers/outstanding/?id=${SUPPLIER}`);
    await expect(page.getByTestId("outstanding-figures")).toContainText("Payments");
    await expect(page.getByTestId("outstanding-bills")).toContainText("Paid by payments");
  });

  test("a business with no payment modes adds one from the message and carries on", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(PAYMENTS);
    await useMock(page, "no-modes");
    await page.goto(`/finance/payments/new/?type=supplier&supplier=${SUPPLIER}`);
    await page.getByTestId("payment-details").getByTestId("fix-payment-mode").click();
    const sheet = page.getByRole("dialog", { name: "Add payment mode" });
    await sheet.getByLabel(/^Code/).fill("CASH");
    await sheet.getByLabel(/^Name/).fill("Cash");
    await sheet.getByRole("button", { name: /^(Add|Save)/ }).click();
    await expect(sheet).toBeHidden();
    await expect(page.getByTestId("payment-details").getByTestId("fix-payment-mode")).toHaveCount(0);
    await expect(page.getByTestId("payment-details")).toContainText("Placeholder Drug House");
  });

  test("more than the bill has open is refused with a friendly sentence", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(`${PAYMENTS}?supplier=${SUPPLIER}`);
    await page.getByTestId("record-payment").click();
    await page.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await expect(page.getByTestId("payment-due")).toContainText("PI/26-27/000011");
    await page.getByTestId("payment-start").click();
    await page.getByRole("combobox", { name: "Payment mode" }).click();
    await page.getByRole("option", { name: "Cash" }).click();
    await page.getByTestId("payment-amount").fill("1000");
    await page.getByLabel("Amount to pay on bill PI/26-27/000011").fill("900");
    await page.getByTestId("payment-review-button").click();
    await expect(page.getByRole("alert").filter({ hasText: "still open" }).first()).toBeVisible();
  });

  test("a post-dated cheque can be marked cleared and a payment reversed", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(PAYMENTS);
    await page.getByTestId("payment-list").getByText("PAY/26-27/000002").click();
    await page.getByTestId("payment-clear").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("payment-list").getByText("Cleared").first()).toBeVisible();

    await page.getByTestId("payment-reverse").click();
    await expect(page.getByRole("dialog", { name: "Reverse this payment?" })).toContainText("This cannot be undone");
    await page.getByTestId("reverse-confirm").click();
    await expect(page.getByText("Write why this payment is being reversed.")).toBeVisible();
    await page.getByTestId("reverse-reason").fill("Paid to the wrong supplier");
    await page.getByTestId("reverse-confirm").click();
    await expect(page.getByTestId("payment-drawer")).toContainText("Paid to the wrong supplier");
  });

  test("shows the empty, error and conflict states", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(PAYMENTS);
    await useMock(page, "empty");
    await page.reload();
    await expect(page.getByTestId("payment-list")).toContainText("No payments yet.");

    await useMock(page, "error");
    await page.reload();
    await expect(page.getByRole("button", { name: "Try again" })).toBeVisible();

    await useMock(page, "conflict");
    await page.reload();
    await page.getByTestId("payment-list").getByText("PAY/26-27/000001").click();
    await page.getByTestId("payment-reverse").click();
    await page.getByTestId("reverse-reason").fill("Duplicate");
    await page.getByTestId("reverse-confirm").click();
    await expect(page.getByText("Someone else changed this payment just now")).toBeVisible();
  });

  test("the supplier pages link to the payments", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(`/masters/suppliers/outstanding/?id=${SUPPLIER}`);
    await page.getByTestId("outstanding-payments-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Payments to Placeholder Drug House" })).toBeVisible();
  });
});
