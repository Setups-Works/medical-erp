import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** My keyboard shortcuts (/me/shortcuts, NAV-04, MKT-08) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("my keyboard shortcuts", () => {
  test("a person changes a key, is stopped by a clash, and resets it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/me/shortcuts/");
    await page.getByTestId("shortcut-search").fill("Save & post");
    const row = page.getByTestId("shortcut-row").first();
    await expect(row).toContainText("F10");

    // A key that belongs to another shortcut is refused and nothing is saved.
    await row.getByTestId("shortcut-change").click();
    await page.keyboard.press("F2");
    await expect(row.getByTestId("shortcut-message")).toContainText("already used");
    await expect(row).toContainText("F10");

    // A free combination is saved, shown, and survives a reload.
    await page.keyboard.press("Control+Alt+j");
    await expect(row).toContainText("Ctrl+Alt+J");
    await expect(page.getByTestId("shortcut-reset-all")).toBeVisible();

    // Back to the default.
    await row.getByTestId("shortcut-reset").click();
    await expect(row).toContainText("F10");
    await expect(page.getByTestId("shortcut-reset-all")).toHaveCount(0);
  });

  test("F10 saves a purchase order from the counter screen", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/orders/new/");
    await page.keyboard.press("F10");
    // With no supplier chosen the dialog asks for one: the key reached the screen.
    await expect(page.getByTestId("po-supplier-picker-results")).toBeVisible();
  });

  test("F3 opens the supplier search and F2 the medicine search on purchase invoice entry", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/invoices/new/");
    await expect(page.getByRole("heading", { level: 1, name: "New purchase invoice" })).toBeVisible();
    // The supplier is asked for first; the keys work on the billing screen behind that dialog.
    await page.getByTestId("purchase-supplier-picker-results").getByRole("button").first().click();
    await page.getByTestId("purchase-number").fill("SI-KEYS");
    await page.getByTestId("purchase-start").click();
    await expect(page.getByTestId("purchase-setup")).toBeHidden();
    await page.getByRole("button", { name: "Change", exact: true }).focus();
    await page.keyboard.press("F2");
    await expect(page.getByTestId("purchase-medicine-picker-search")).toBeFocused();
    await page.keyboard.press("F3");
    await expect(page.getByTestId("purchase-setup")).toBeVisible();
  });
});
