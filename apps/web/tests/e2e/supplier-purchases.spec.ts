import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier transactions (RPT-03) on the MSW mocks: the owner opens a supplier's purchase history from its details, sees
 * the totals (posted only), the invoice list with a reversed one, the item-wise view, the filters, a supplier with no
 * purchases, a friendly not-found, and Esc back to the supplier. The invoices are synthetic.
 */
test.describe("supplier purchases", () => {
  test("owner opens the purchase history from the supplier and sees totals and invoices", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await page.getByTestId("supplier-purchases-link").click();

    await expect(page.getByRole("heading", { level: 1, name: "Purchases from Sample Distributors" })).toBeVisible();
    const figures = page.getByTestId("report-figures");
    await expect(figures).toContainText("2"); // two posted invoices; the reversed one is not counted
    await expect(figures).toContainText("₹3,000.00");
    await expect(figures).toContainText("₹150.00");
    await expect(figures).toContainText("₹3,150.00");

    const table = page.getByTestId("purchase-invoices");
    await expect(table.getByRole("row")).toHaveCount(4); // header + 3 invoices
    await expect(table).toContainText("PI/26-27/000003");
    await expect(table).toContainText("Reversed");
    await expect(table).toContainText("SD-0871");
  });

  test("filters narrow the invoices and the item view shows what was bought", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/purchases/?id=00000000-0000-4000-8000-000000000a01");
    await expect(page.getByTestId("purchase-invoices")).toBeVisible();

    await page.getByRole("radio", { name: "Reversed" }).click();
    const table = page.getByTestId("purchase-invoices");
    await expect(table.getByRole("row")).toHaveCount(2);
    await expect(table).toContainText("PI/26-27/000003");
    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(table.getByRole("row")).toHaveCount(4);

    await page.getByRole("radio", { name: "Items" }).click();
    const items = page.getByTestId("purchase-items");
    await expect(items).toContainText("Paracetamol 500 mg Tablet");
    await expect(items).toContainText("30.000");
    await expect(items).toContainText("₹3,000.00");
  });

  test("a supplier with no purchases says so, and Esc returns to the supplier", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/purchases/?id=00000000-0000-4000-8000-000000000a02");
    await expect(page.getByRole("heading", { level: 1, name: "Purchases from Demo Pharma Traders" })).toBeVisible();
    await expect(page.getByText("No purchases from this supplier yet.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Demo Pharma Traders" })).toBeVisible();
  });

  test("an unknown supplier shows a friendly not-found with a way back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/purchases/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("supplier-not-found")).toContainText(/This supplier doesn.t exist/);
    await page.getByRole("link", { name: "Back to suppliers" }).click();
    await expect(page.getByRole("heading", { name: "Suppliers" })).toBeVisible();
  });
});
