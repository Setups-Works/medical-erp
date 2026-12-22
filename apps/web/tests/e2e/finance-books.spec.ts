import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The books: /finance/accounts, /finance/ledger, /finance/trial-balance (ACC-03, ACC-06, ACC-08) on the MSW mocks. Runs on counter-pc and phone. */
test.describe("the books", () => {
  test("chart of accounts lists ledgers, adds one, and opens a ledger", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/accounts/");
    await expect(page.getByRole("heading", { level: 1, name: "Chart of accounts" })).toBeVisible();
    await expect(page.getByTestId("ledger-table")).toContainText("Sample Distributors");
    await expect(page.getByTestId("ledger-table")).toContainText(/1,008\.00\s*Cr/);

    await page.getByTestId("ledger-add").click();
    await page.getByTestId("ledger-name").fill("Shop Rent");
    await page.getByTestId("ledger-save").click();
    await expect(page.getByTestId("ledger-table")).toContainText("Shop Rent");
    await page.getByTestId("ledger-add").click();
    await page.getByTestId("ledger-name").fill("shop rent");
    await page.getByTestId("ledger-save").click();
    await expect(page.getByTestId("ledger-error")).toContainText("already a ledger");

    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await expect(page.getByTestId("ledger-opening")).toContainText(/closing\s*\S*1,008\.00\s*Cr/);
    await expect(page.getByTestId("entries-table")).toContainText("Purchase PI/26-27/00001");
  });

  test("the cash book, bank book and day book show the period's entries and open their vouchers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/ledger/");
    await page.getByRole("radio", { name: "Cash book" }).click();
    await expect(page.getByTestId("book-summary")).toContainText("closing");
    await expect(page.getByTestId("book-entries")).toContainText("1,000.00");
    await page.getByTestId("book-open").first().click();
    await expect(page.getByTestId("voucher-sheet")).toBeVisible();
    await page.keyboard.press("Escape");
    await page.getByRole("radio", { name: "Bank book" }).click();
    await expect(page.getByText("Nothing was received or paid in this period.")).toBeVisible();
    await page.getByRole("radio", { name: "Day book" }).click();
    await expect(page.getByTestId("day-summary")).toContainText("2 vouchers");
    await expect(page.getByTestId("day-entries")).toContainText("Rent");
    await page.getByRole("radio", { name: "Ledger statement" }).click();
    await expect(page.getByTestId("general-ledger")).toBeVisible();
  });

  test("a ledger entry opens its voucher with every line and the document that made it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/ledger/?code=PURCHASE");
    await expect(page.getByTestId("ledger-opening")).toContainText("Purchase");
    await page.getByTestId("entry-open").first().click();
    const sheet = page.getByTestId("voucher-sheet");
    await expect(sheet).toContainText("1,008.00");
    await expect(sheet.getByTestId("voucher-lines")).toContainText("Input CGST");
    await expect(sheet.getByTestId("voucher-lines")).toContainText("Sample Distributors");
    await expect(sheet.getByTestId("voucher-document")).toHaveAttribute("href", /\/purchase\/invoices\//);
    await sheet.getByRole("link", { name: "Input CGST" }).click();
    await expect(page).toHaveURL(/finance\/ledger\/\?id=/);
  });

  test("groups take a sub-group and a ledger of their own, with an opening balance", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/accounts/");
    const chart = page.getByTestId("chart");
    await chart.getByText("Cash-in-hand", { exact: true }).click();
    const name = page.getByRole("dialog").getByRole("textbox", { name: "Name" });

    await page.getByRole("button", { name: "Add a ledger to Cash-in-hand" }).click();
    await name.fill("Till two");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("chart-ledger").filter({ hasText: "Till two" })).toBeVisible();

    await page.getByRole("button", { name: "Opening balance of Till two" }).focus();
    await page.keyboard.press("Enter");
    const amount = page.getByRole("dialog").getByRole("textbox", { name: "Amount" });
    await amount.fill("2500");
    await page.getByRole("dialog").getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("Choose Dr or Cr.")).toBeVisible();
    await page.getByRole("dialog").getByRole("combobox").click();
    await page.getByRole("option", { name: "Dr (debit)" }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Save" }).click();
    await expect(page.getByTestId("chart-ledger").filter({ hasText: "Till two" })).toContainText(/2,500\.00\s*Dr/);

    await page.getByRole("button", { name: "Add a sub-group to Cash-in-hand" }).click();
    await name.fill("Counters");
    await page.keyboard.press("Enter");
    await expect(chart.getByText("Counters", { exact: true })).toBeVisible();

    await page.setViewportSize({ width: 375, height: 812 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("trial balance shows both sides agreeing", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/trial-balance/");
    await expect(page.getByTestId("trial-state")).toHaveText("Balanced");
    await expect(page.getByTestId("trial-debit")).toContainText("954.00");
    await expect(page.getByTestId("trial-credit")).toContainText("954.00");
  });
});
