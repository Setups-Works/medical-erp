import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Customer receipts (/finance/receipts?type=collection, ACC-01) on the MSW mocks. Runs on counter-pc and phone. */
test.describe("customer receipts", () => {
  test("shows the empty list, then asks for the customer first", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/receipts/?type=collection");
    await expect(page.getByRole("heading", { level: 1, name: "Customer receipts" })).toBeVisible();
    await expect(page.getByText("No receipts yet.")).toBeVisible();
    await page.getByTestId("record-receipt").click();
    const dialog = page.getByTestId("receipt-details");
    await dialog.getByTestId("receipt-start").click();
    await expect(dialog.getByRole("alert").first()).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("receipt-list")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("a chosen customer shows what they owe, by age, with the oldest open invoices", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/receipts/?type=collection&customer=00000000-0000-4000-8000-000000000b03");
    await expect(page.getByTestId("collection-panel")).toBeVisible();
    await expect(page.getByTestId("collection-figures")).toContainText("Outstanding");
    await expect(page.getByTestId("collection-ageing")).toBeVisible();
    await expect(page.getByTestId("collection-invoices")).toBeVisible();
    await expect(page.getByTestId("collection-full-link")).toHaveAttribute("href", /\/masters\/customers\/outstanding\/\?id=/);
    await expect(page.getByTestId("record-receipt")).toBeVisible();
  });

  test("records a receipt kept on account and reverses it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/receipts/?type=collection");
    await page.getByTestId("record-receipt").click();
    const dialog = page.getByTestId("receipt-details");
    await dialog.getByTestId("receipt-picker-search").fill("Demo Regular");
    await dialog.getByRole("button", { name: /Demo Regular Customer/ }).click();
    await dialog.getByTestId("receipt-start").click();
    await page.getByTestId("receipt-amount").fill("250");
    await page.getByTestId("receipt-form").getByRole("combobox", { name: "Payment mode" }).click();
    await page.getByRole("option", { name: "Cash" }).click();
    await page.getByTestId("receipt-review-button").click();
    await page.getByTestId("receipt-confirm").click();
    await expect(page.getByTestId("receipt-list")).toContainText("RCT000001");

    await page.getByTestId("receipt-list").getByText("RCT000001").click();
    await page.getByRole("button", { name: /Reverse/ }).click();
    const confirm = page.getByRole("dialog").last();
    await confirm.getByRole("textbox").fill("Entered twice");
    await confirm.getByRole("button", { name: /Reverse/ }).click();
    await expect(page.getByTestId("receipt-list")).toContainText("Reversed");
  });
});
