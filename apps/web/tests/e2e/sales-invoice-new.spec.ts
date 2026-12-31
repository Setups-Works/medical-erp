import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** New sales invoice (/sales/invoices/new): a dialog asks who it is for, then the billing screen. Fake data only. */
test.describe("new sales invoice", () => {
  test("asks for the customer first and won't start without the branch and pharmacist", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/invoices/new/");
    const dialog = page.getByTestId("wi-party-dialog");
    await expect(dialog).toBeVisible();
    await expect(dialog.getByText("Leave empty for a walk-in.")).toBeVisible();
    await page.getByTestId("wi-create").click();
    await expect(dialog.getByRole("alert").first()).toBeVisible();
    await expect(dialog).toBeVisible();
    await dialog.getByRole("button", { name: "Cancel" }).click();
    await expect(page).toHaveURL(/\/sales\/invoices\/$/);
  });

  test("a walk-in invoice opens the billing screen with its totals and extras, also at 375 px", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.pharmacists", "sample"));
    await page.goto("/sales/invoices/new/");
    await page.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option").first().click();
    await page.getByRole("combobox", { name: /Pharmacist on duty/ }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("wi-create").click();
    await expect(page.getByTestId("wi-party-dialog")).toBeHidden();
    await expect(page.getByTestId("wi-party-name")).toHaveText("Walk-in customer");
    await expect(page.getByTestId("wi-total")).toHaveText("₹0.00");
    // Nobody owes anything on a walk-in bill.
    await expect(page.getByTestId("unpaid-bills")).toHaveCount(0);
    await page.getByTestId("wi-open-charges").click();
    await expect(page.getByTestId("invoice-charges")).toBeVisible();
  });

  test("adds a pharmacist without leaving the invoice and picks them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/invoices/new/");
    await page.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("sales-add-pharmacist").click();
    await page.getByTestId("pharmacist-name").fill("Test Pharmacist");
    await page.getByTestId("pharmacist-reg-no").fill("TEST-9001");
    await page.getByRole("combobox", { name: /State pharmacy council/ }).click();
    await page.getByRole("option", { name: "Tamil Nadu" }).click();
    await page.getByTestId("pharmacist-save").click();
    await expect(page.getByTestId("sheet")).toBeHidden();
    await expect(page).toHaveURL(/\/sales\/invoices\/new/);
    await expect(page.getByRole("combobox", { name: /Pharmacist on duty/ })).toContainText("Test Pharmacist");
  });
});
