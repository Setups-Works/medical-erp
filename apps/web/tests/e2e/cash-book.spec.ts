import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The cash book, bank book and day book as routes of their own (ACC-06) on the MSW mocks. Fake data only. */
test.describe("cash and day book pages", () => {
  test("the cash book opens a voucher and switches to the bank book", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/cash-book/");
    await expect(page.getByRole("heading", { level: 1, name: "Cash book" })).toBeVisible();
    await expect(page.getByTestId("book-summary")).toContainText("closing");
    await page.getByTestId("book-open").first().click();
    await expect(page.getByTestId("voucher-sheet")).toBeVisible();
    await page.keyboard.press("Escape");
    await page.getByRole("radio", { name: "Bank book" }).click();
    await expect(page).toHaveURL(/book=BANK/);
    await expect(page.getByRole("heading", { level: 1, name: "Bank book" })).toBeVisible();
    await expect(page.getByText("Nothing was received or paid in this period.")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("the bank book is a route of its own", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/bank-book/");
    await expect(page.getByRole("heading", { level: 1, name: "Bank book" })).toBeVisible();
    await expect(page.getByRole("radio", { name: "Cash book" })).toHaveCount(0);
    await expect(page.getByText("Nothing was received or paid in this period.")).toBeVisible();
  });

  test("the bank dashboard marks an entry as cleared and takes it back (ACX-08)", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/bank-book/");
    await expect(page.getByTestId("bank-accounts")).toContainText("700.00 Dr");
    await expect(page.getByTestId("bank-cheques")).toContainText("post-dated");
    await expect(page.getByTestId("bank-entries")).toContainText("Rent");
    await page.getByRole("checkbox", { name: /Cheque from Ravi Medicals/ }).check();
    await page.getByTestId("bank-mark").click();
    await expect(page.getByTestId("bank-entries")).not.toContainText("Cheque from Ravi Medicals");
    await page.getByRole("radio", { name: "Cleared", exact: true }).click();
    await page.getByRole("checkbox", { name: /Cheque from Ravi Medicals/ }).check();
    await page.getByTestId("bank-unmark").click();
    await expect(page.getByTestId("bank-entries")).not.toContainText("Cheque from Ravi Medicals");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("the day book lists the period's vouchers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/day-book/");
    await expect(page.getByRole("heading", { level: 1, name: "Day book" })).toBeVisible();
    await expect(page.getByTestId("day-summary")).toContainText("2 vouchers");
  });
});
