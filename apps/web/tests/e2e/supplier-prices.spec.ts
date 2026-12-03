import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier price list (PTY-11) on the MSW mocks: the owner opens a supplier's price list from its details, sees agreed
 * and last rates side by side, adds, changes and removes an agreed rate, gets a friendly message for a bad rate, a
 * supplier with no prices, a not-found, and Esc back to the supplier. Medicines and rates are synthetic.
 */
const SUPPLIER = "/masters/suppliers/prices/?id=00000000-0000-4000-8000-000000000a01";

test.describe("supplier prices", () => {
  test("owner opens the price list from the supplier and sees agreed and last rates", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await page.getByTestId("supplier-prices-link").click();

    await expect(page.getByRole("heading", { level: 1, name: "Price list: Sample Distributors" })).toBeVisible();
    const table = page.getByTestId("price-table");
    await expect(table.getByRole("row")).toHaveCount(3); // header + 2 medicines
    const amox = table.getByRole("row", { name: /Amoxycillin 500 Capsule/ });
    await expect(amox).toContainText("₹98.50");
    await expect(amox).toContainText("₹97.00");
    await expect(amox).toContainText("PI/26-27/000001");
    const pcm = table.getByRole("row", { name: /Paracetamol 650 Tablet/ });
    await expect(pcm).toContainText("Not set");
    await expect(pcm).toContainText("₹12.50");
  });

  test("set, change and remove an agreed rate", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(SUPPLIER);
    const table = page.getByTestId("price-table");
    const pcm = table.getByRole("row", { name: /Paracetamol 650 Tablet/ });

    await pcm.getByTestId("price-edit").click();
    await page.getByTestId("agreed-rate-input").fill("0");
    await page.getByTestId("agreed-rate-save").click();
    await expect(page.getByText("Enter a rate above 0, with up to 4 decimals.")).toBeVisible();
    await page.getByTestId("agreed-rate-input").fill("11.75");
    await page.getByTestId("agreed-rate-save").click();
    await expect(pcm).toContainText("₹11.75");

    await pcm.getByTestId("price-edit").click();
    await expect(page.getByTestId("agreed-rate-input")).toHaveValue("11.75");
    await page.getByTestId("agreed-rate-input").fill("11.5");
    await page.getByTestId("agreed-rate-save").click();
    await expect(pcm).toContainText("₹11.50");

    await pcm.getByTestId("price-remove").click();
    await page.getByTestId("confirm-action").click();
    await expect(pcm).toContainText("Not set");
  });

  test("add an agreed rate for a medicine that was never bought", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(SUPPLIER);
    await page.getByTestId("add-agreed-rate").click();
    await page.getByTestId("agreed-rate-search").fill("metformin");
    await page.getByTestId("agreed-rate-results").getByRole("button", { name: /Metformin 500 Tablet/ }).click();
    await page.getByTestId("agreed-rate-input").fill("22");
    await page.getByTestId("agreed-rate-save").click();
    await expect(page.getByTestId("price-table").getByRole("row", { name: /Metformin 500 Tablet/ })).toContainText("₹22.00");
  });

  test("search narrows the list; a supplier with no rates says so; Esc returns to the supplier", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(SUPPLIER);
    await page.getByTestId("price-search").fill("amox");
    await expect(page.getByTestId("price-table").getByRole("row")).toHaveCount(2);
    await page.getByTestId("price-search").fill("");

    await page.goto("/masters/suppliers/prices/?id=00000000-0000-4000-8000-000000000a02");
    await expect(page.getByRole("heading", { level: 1, name: "Price list: Demo Pharma Traders" })).toBeVisible();
    await expect(page.getByText(/No rates yet/)).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Demo Pharma Traders" })).toBeVisible();
  });

  test("an unknown supplier shows a friendly not-found with a way back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/prices/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("supplier-not-found")).toContainText(/This supplier doesn.t exist/);
    await page.getByRole("link", { name: "Back to suppliers" }).click();
    await expect(page.getByRole("heading", { name: "Suppliers" })).toBeVisible();
  });
});
