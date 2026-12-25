import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

test.describe("new sales invoice", () => {
  test("opens as a real form and has print, tax and line controls", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/invoices/new");
    await expect(page.getByRole("heading", { level: 1, name: "New sales invoice" })).toBeVisible();
    await expect(page.getByText(/GST follows the company.s registration/)).toBeVisible();
    await expect(page.getByText("TCS %")).toBeVisible();
    await expect(page.getByText("TDS %")).toBeVisible();
    await expect(page.getByText("Pharmacist on duty")).toBeVisible();
    await expect(page.getByTestId("sales-batch-picker-search")).toBeVisible();
  });

  test("works at 375 px and rejects an incomplete submit", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await signUpThroughForm(page);
    await page.goto("/sales/invoices/new");
    await page.getByRole("button", { name: "Create and post" }).click();
    await expect(page.getByText("Choose a branch.")).toBeVisible();
  });

  test("adds a pharmacist without leaving the invoice and picks them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/invoices/new");
    await page.getByRole("combobox", { name: "Branch" }).click();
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
