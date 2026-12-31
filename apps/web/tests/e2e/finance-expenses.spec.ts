import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /finance/expenses and /finance/income (ACC-05, ACX-02) on the MSW mocks. Runs on counter-pc and phone. */
test.describe("expenses and income", () => {
  test("records an expense from the keyboard and reverses it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/expenses/");
    await expect(page.getByRole("heading", { level: 1, name: "Expenses" })).toBeVisible();
    await page.getByTestId("entry-add").click();
    const sheet = page.getByRole("dialog");
    await sheet.getByRole("button", { name: "Save" }).click();
    await expect(sheet.getByText("Choose a cash or bank ledger.")).toBeVisible();
    await sheet.getByRole("textbox", { name: "Amount" }).fill("1500.50");
    await sheet.getByRole("combobox", { name: "Expense ledger" }).click();
    await page.getByRole("option", { name: "Rent" }).click();
    await sheet.getByRole("combobox", { name: "Paid from" }).click();
    await page.getByRole("option", { name: "Cash" }).click();
    // Enter moves to the next field and saves on the last one.
    await sheet.getByRole("textbox", { name: "Note" }).press("Enter");
    await expect(page.getByTestId("entry-table")).toContainText("1,500.50");
    await expect(page.getByTestId("entry-total")).toContainText("1,500.50");

    await page.getByRole("button", { name: "Reverse Rent 1500.50" }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Reverse", exact: true }).click();
    await expect(page.getByTestId("entry-table")).toContainText("Reversed");
    await expect(page.getByTestId("entry-total")).toContainText("0.00");

    await page.setViewportSize({ width: 375, height: 812 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("records an income entry into the cash ledger, shows it in the register and reverses it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/income/");
    await expect(page.getByRole("heading", { level: 1, name: "Income" })).toBeVisible();
    await page.getByTestId("entry-add").click();
    const sheet = page.getByRole("dialog");
    await sheet.getByRole("button", { name: "Save" }).click();
    await expect(sheet.getByText("Choose a cash or bank ledger.")).toBeVisible();
    await sheet.getByRole("textbox", { name: "Amount" }).fill("250.00");
    await sheet.getByRole("combobox", { name: "Income ledger" }).click();
    await page.getByRole("option").first().click();
    await sheet.getByRole("combobox", { name: "Received into" }).click();
    await page.getByRole("option", { name: "Cash" }).click();
    // Enter moves to the next field and saves on the last one.
    await sheet.getByRole("textbox", { name: "Note" }).press("Enter");
    await expect(page.getByTestId("entry-table")).toContainText("250.00");
    await expect(page.getByTestId("entry-total")).toContainText("250.00");

    await page.getByRole("button", { name: /^Reverse .* 250\.00$/ }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Reverse", exact: true }).click();
    await expect(page.getByTestId("entry-table")).toContainText("Reversed");
    await expect(page.getByTestId("entry-total")).toContainText("0.00");

    await page.setViewportSize({ width: 375, height: 812 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
