import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Settings home happy path (PLT-13) on the MSW mocks: the owner sees the admin tiles, changes a business setting (only
 * that key is sent, the API's message shows under a bad value), sets and clears a role's discount limit, and a person
 * without the permissions sees none of it. Settings and roles are the mocks' own data, no real business data.
 */
test.describe("settings home", () => {
  test("owner sees the tiles and opens one", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/");
    await expect(page.getByRole("heading", { name: "Settings", level: 1 })).toBeVisible();
    const tiles = page.getByTestId("admin-tiles");
    for (const name of ["Users", "Roles", "Permissions", "Number series", "GST configuration", "Import centre", "Audit log"]) {
      await expect(tiles.getByRole("link", { name, exact: false }).filter({ has: page.getByText(name, { exact: true }) })).toBeVisible();
    }
    await expect(page.getByRole("navigation", { name: "Users and roles" })).toBeHidden();
    await tiles.getByTestId("admin-tile-admin-number-series").click();
    await expect(page).toHaveURL(/\/admin\/number-series\/$/);
  });

  test("owner changes a business setting and is told about a bad value", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/");
    const form = page.getByTestId("business-settings-form");
    await expect(form.getByText("Stock", { exact: true })).toBeVisible();
    await expect(form.getByText("Pricing and rounding")).toBeVisible();
    await expect(form.getByText("Printing", { exact: true })).toBeVisible();
    const save = page.getByTestId("save-settings");
    await expect(save).toBeDisabled();

    const days = page.getByTestId("setting-stock.near_expiry_days");
    await days.fill("400");
    await save.click();
    await expect(form.getByText("Enter a whole number from 1 to 365.")).toBeVisible();

    await days.fill("60");
    await page.getByTestId("setting-pricing.mrp_inclusive").uncheck();
    await save.click();
    await expect(page.getByText("Settings saved.")).toBeVisible();
    await expect(days).toHaveValue("60");
    await expect(page.getByTestId("setting-pricing.mrp_inclusive")).not.toBeChecked();
    await expect(save).toBeDisabled();

    await page.reload();
    await expect(page.getByTestId("setting-stock.near_expiry_days")).toHaveValue("60");
  });

  test("owner sets and clears a discount limit", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/");
    const row = page.getByTestId("discount-limit-PHARMACIST");
    const input = row.getByRole("textbox");
    await expect(input).toHaveValue("");
    await input.fill("12.345");
    await row.getByRole("button", { name: "Save" }).click();
    await expect(row.getByText("Enter a percentage from 0 to 100 with at most 2 decimals.")).toBeVisible();

    await input.fill("12.5");
    await input.press("Enter");
    await expect(page.getByText("Discount limit saved for Pharmacist.")).toBeVisible();
    await expect(input).toHaveValue("12.50");

    await input.fill("");
    await row.getByRole("button", { name: "Save" }).click();
    await expect(input).toHaveValue("");
  });

  test("a person without the permissions sees no tiles or settings", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/admin/");
    await expect(page.getByText("There is nothing here for you yet.")).toBeVisible();
    await expect(page.getByTestId("business-settings-form")).toBeHidden();
    await expect(page.getByTestId("discount-limits")).toBeHidden();
  });

  test("the page fits a 375 px phone without scrolling sideways", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 800 });
    await signUpThroughForm(page);
    await page.goto("/admin/");
    await expect(page.getByTestId("business-settings-form")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
