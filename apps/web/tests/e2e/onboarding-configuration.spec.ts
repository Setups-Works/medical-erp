import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

// AUT-02 / AUT-08: billing preferences, grouped, with a live sample bill; the same values show in Settings (PLT-13).
test.describe("billing preferences", () => {
  test("the sample bill follows what is typed, a bad UPI ID blocks the save, a good one saves", async ({ page }) => {
    await signUpThroughForm(page);
    await page.getByTestId("verify-continue").click();
    await page.goto("/onboarding/configuration/");

    await expect(page.getByTestId("config-group-STOCK")).toBeVisible();
    await expect(page.getByTestId("config-group-PRICING")).toBeVisible();
    await expect(page.getByTestId("config-group-PRINTING")).toBeVisible();
    const preview = page.getByTestId("invoice-preview");
    await expect(preview).toContainText("Preview on A4");
    await expect(page.getByTestId("preview-total")).toContainText("118.00");

    // Round-off off: the total is the exact sample amount and the round-off line disappears.
    await page.getByRole("radiogroup", { name: "Round the invoice total to the nearest rupee" }).getByRole("radio", { name: "No" }).click();
    await expect(page.getByTestId("preview-roundoff")).toHaveCount(0);
    await expect(page.getByTestId("preview-total")).toContainText("118.40");

    await page.getByLabel("Bill header lines").fill("Tel 98765 43210");
    await page.getByLabel("Terms and conditions").fill("Goods once sold are not taken back.");
    await expect(page.getByTestId("preview-header")).toHaveText("Tel 98765 43210");
    await expect(page.getByTestId("preview-terms")).toContainText("not taken back");

    // A value that is not a UPI ID is never drawn on the bill and stops the save with a message on the field.
    await page.getByLabel("UPI ID").fill("not a upi");
    await expect(page.getByTestId("preview-upi")).toHaveCount(0);
    await page.getByRole("button", { name: "Save and continue" }).click();
    await expect(page.getByText("That doesn’t look right")).toBeVisible();
    await expect(page).toHaveURL(/\/onboarding\/configuration\/$/);

    await page.getByLabel("UPI ID").fill("e2eshop@okbank");
    await expect(page.getByTestId("preview-upi")).toContainText("e2eshop@okbank");
    await page.getByRole("button", { name: "Save and continue" }).click();
    await expect(page).not.toHaveURL(/\/onboarding\/configuration\/$/);

    // The same values are what the Settings page shows.
    await page.goto("/admin/");
    await expect(page.getByTestId("setting-invoice.upi_id")).toHaveValue("e2eshop@okbank");
    await expect(page.getByTestId("setting-invoice.terms")).toHaveValue("Goods once sold are not taken back.");
  });

  test("can be filled and saved with the keyboard alone", async ({ page }) => {
    await signUpThroughForm(page);
    await page.getByTestId("verify-continue").click();
    await page.goto("/onboarding/configuration/");

    // Header lines -> Terms -> Bank details -> UPI ID, by Tab; Enter in the single-line UPI field saves.
    await page.getByLabel("Bill header lines").focus();
    await page.keyboard.type("Open 8 am to 10 pm");
    await page.keyboard.press("Tab");
    await page.keyboard.type("No returns on opened strips.");
    await page.keyboard.press("Tab");
    await page.keyboard.press("Tab");
    await expect(page.getByLabel("UPI ID")).toBeFocused();
    await page.keyboard.type("keyshop@okbank");
    await expect(page.getByTestId("preview-header")).toHaveText("Open 8 am to 10 pm");
    await expect(page.getByTestId("preview-upi")).toContainText("keyshop@okbank");
    await page.keyboard.press("Enter");
    await expect(page).not.toHaveURL(/\/onboarding\/configuration\/$/);
  });
});
