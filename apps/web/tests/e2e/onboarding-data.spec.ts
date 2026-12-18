import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The onboarding data step (/onboarding/data, AUT-10, PLT-16) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("onboarding data step", () => {
  test("the owner must choose a path, sees the imports in order, and start fresh records the step", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/onboarding/data/");
    await expect(page.getByRole("heading", { level: 1, name: "Data import" })).toBeVisible();

    // Nothing is chosen yet: saving says so.
    await page.getByRole("button", { name: "Save and continue" }).click();
    await expect(page.getByText("Choose how to bring in your data.")).toBeVisible();

    // Files: the import types appear in the order masters, stock, bills, balances, each with a template and an Import link.
    await page.getByRole("radio", { name: /Excel or CSV files/ }).click();
    const rows = page.getByTestId("data-types").locator("li");
    await expect(rows).toHaveCount(7);
    await expect(rows.nth(0)).toContainText("Medicines");
    await expect(rows.nth(3)).toContainText("Opening stock");
    await expect(rows.nth(4)).toContainText("Outstanding bills");
    await expect(rows.nth(5)).toContainText("Opening balances");
    await expect(rows.nth(6)).toContainText("Ledger opening balances");
    await expect(page.getByTestId("data-template-ledger_openings")).toBeVisible();
    await expect(page.getByTestId("data-import-opening_stock")).toHaveAttribute("href", /\/admin\/imports\/\?type=opening_stock/);
    await expect(page.getByTestId("data-template-opening_bills")).toBeVisible();
    await expect(page.getByTestId("data-template-opening_balances")).toBeVisible();

    // Moving from other software: says how the Import page can read its column names (a setting, off until confirmed).
    await page.getByRole("radio", { name: /current software/ }).click();
    await expect(page.getByText(/Import files from other pharmacy software/)).toBeVisible();

    // Start fresh: nothing to import, and the step is saved.
    await page.getByRole("radio", { name: /Start fresh/ }).click();
    await expect(page.getByTestId("data-types")).toHaveCount(0);
    await page.getByRole("button", { name: "Save and continue" }).click();
    await expect(page).not.toHaveURL(/\/onboarding\/data\/$/);
    await page.goto("/onboarding/data/");
    await expect(page.getByText("Saved", { exact: true }).first()).toBeVisible();
  });
});
