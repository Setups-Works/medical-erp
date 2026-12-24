import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Cheque management (/finance/cheques, ACC-16) on the MSW mocks: a cheque book for a bank account, writing and printing a cheque, the register, cancelling, voiding. Fake data only. */
test.describe("cheque management", () => {
  test("adds a book, writes and prints a cheque, then cancels it and voids a leaf", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/payment-modes/");
    await page.getByTestId("add-bank").click();
    await page.getByTestId("bank-holder").fill("Sri Medicals");
    await page.getByTestId("bank-ifsc").fill("hdfc0001234");
    await expect(page.getByText("HDFC Bank, Anna Nagar")).toBeVisible();
    await page.getByTestId("bank-number").fill("123456789012");
    await page.getByTestId("bank-confirm").fill("123456789012");
    await page.getByTestId("bank-save").click();

    await page.goto("/finance/cheques/");
    await expect(page.getByRole("heading", { level: 1, name: "Cheque management" })).toBeVisible();
    await expect(page.getByText("No cheque has been issued yet.")).toBeVisible();
    await page.getByRole("tab", { name: "Cheque books" }).click();
    await expect(page.getByTestId("books-empty")).toBeVisible();
    await page.getByTestId("book-add").click();
    await page.getByTestId("book-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("book-bank").click();
    await page.getByRole("option", { name: /HDFC Bank/ }).click();
    await page.getByTestId("book-format").click();
    await page.getByRole("option").first().click();
    await page.getByTestId("book-from").fill("101");
    await page.getByTestId("book-to").fill("105");
    await page.getByTestId("book-save").click();
    await expect(page.getByTestId("book-row")).toContainText("000101 to 000105");

    await page.getByTestId("book-open").click();
    await page.getByTestId("leaf-write").click();
    await page.getByTestId("issue-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("issue-payee").fill("Sample Distributors");
    await page.getByTestId("issue-amount").fill("1250.50");
    await page.getByTestId("issue-save").click();
    await expect(page.getByTestId("leaf-list")).toContainText("Sample Distributors");
    await page.getByTestId("leaf-void").first().click();
    await page.getByTestId("cheque-reason").fill("Spoiled in printing");
    await page.getByTestId("cheque-reason-save").click();
    await expect(page.getByTestId("leaf-list")).toContainText("Void");
    await expect(page.getByRole("heading", { name: "Void leaf" })).toHaveCount(0);
    await page.keyboard.press("Escape");

    await page.getByRole("tab", { name: "Register" }).click();
    await expect(page.getByTestId("cheque-list")).toContainText("000101");
    await page.getByTestId("cheque-print").first().click();
    await expect(page.getByTestId("cheque-leaf")).toContainText("Sample Distributors");
    await expect(page.getByTestId("cheque-leaf")).toContainText("One Thousand Two Hundred Fifty");
    await page.keyboard.press("Escape");
    await page.getByTestId("cheque-cancel").first().click();
    await page.getByTestId("cheque-reason").fill("Payee asked for another");
    await page.getByTestId("cheque-reason-save").click();
    await expect(page.getByTestId("cheque-list")).toContainText("Cancelled");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("shows the platform's leaf format and adds one", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/cheques/");
    await page.getByRole("tab", { name: "Leaf formats" }).click();
    await expect(page.getByTestId("format-row").first()).toContainText("203 x 89 mm");
    await page.getByTestId("format-add").click();
    await page.getByTestId("format-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
  });
});
