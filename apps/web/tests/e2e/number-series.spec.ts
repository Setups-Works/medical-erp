import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Number series happy path (PLT-05) on the MSW mocks: the owner reads the list, filters it, adds a series with the live
 * preview, is told about a too-long format and a repeated series, edits one, finds a locked series with its prefix and
 * digits fixed, and uses the keyboard. A person without the permission is turned away. Branches, years and series are
 * synthetic.
 */
async function pick(page: Page, scope: Page | Locator, label: string, option: string) {
  await scope.getByRole("combobox", { name: label }).click();
  await page.getByRole("option", { name: option, exact: true }).click();
}

test.describe("number series", () => {
  test("owner sees the series and filters them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/number-series/");
    await expect(page.getByRole("heading", { name: "Number series" })).toBeVisible();
    const list = page.getByTestId("number-series-list");
    await expect(list).toContainText("AM/26-27/000001");
    await expect(list).toContainText("PU/26-27/000042");
    await expect(list.getByText("Locked")).toBeVisible();
    await expect(list.getByText("SR/25-26/000118")).toBeHidden(); // inactive: hidden under Active

    await page.getByRole("radio", { name: "Inactive" }).click();
    await expect(list.getByText("SR/25-26/000118")).toBeVisible();
    await expect(list.getByText("Inactive")).toBeVisible();
    await page.getByRole("radio", { name: "Active", exact: true }).click();

    await pick(page, page, "Branch", "Anna Nagar");
    await expect(list.getByText("AN/26-27/00001")).toBeVisible();
    await expect(list.getByText("AM/26-27/000001")).toBeHidden();
    await pick(page, page, "Branch", "All");
    await pick(page, page, "Document type", "Purchase invoice");
    await expect(list.getByText("PU/26-27/000042")).toBeVisible();
    await expect(list.getByText("AM/26-27/000001")).toBeHidden();
  });

  test("owner adds a series with a live preview and is told about problems", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/number-series/");
    const list = page.getByTestId("number-series-list");
    const form = page.getByTestId("number-series-form");
    await expect(list).toBeVisible();

    await page.getByTestId("add-number-series").click();
    await pick(page, form, "Branch", "Anna Nagar");
    await pick(page, form, "Document type", "Sales return");
    await pick(page, form, "Financial year", "2026-27");
    await form.getByLabel("Prefix").fill("sr");
    await expect(form.getByTestId("series-preview")).toHaveText("SR/26-27/000001");
    await expect(form.getByTestId("series-length")).toContainText("15 of 16 characters");

    // Too long: shown as you type, in words, and refused on save.
    await form.getByLabel("Prefix").fill("SRRETURN12");
    await expect(form.getByTestId("series-length")).toContainText("23 of 16 characters (too long)");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form.getByText("This format is longer than 16 characters, the GST limit.")).toBeVisible();

    // Fix it, add it.
    await form.getByLabel("Prefix").fill("SR");
    await form.getByLabel("Start number").fill("25");
    await expect(form.getByTestId("series-preview")).toHaveText("SR/26-27/000025");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form).toBeHidden();
    await expect(list).toContainText("SR/26-27/000025");

    // The same branch, document type and year again is refused by the API.
    await page.getByTestId("add-number-series").click();
    await pick(page, form, "Branch", "Anna Nagar");
    await pick(page, form, "Document type", "Sales return");
    await pick(page, form, "Financial year", "2026-27");
    await form.getByLabel("Prefix").fill("SRX");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("This branch already has a series for this document type and financial year.")).toBeVisible();

    // A prefix used by another series in the same year is shown under the field.
    await pick(page, form, "Document type", "Credit note");
    await form.getByLabel("Prefix").fill("AM");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form.getByText("Another series already uses this prefix in this financial year.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
  });

  test("owner edits an unused series; a used one keeps its prefix and digits", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/number-series/");
    const list = page.getByTestId("number-series-list");
    const form = page.getByTestId("number-series-form");

    await list.getByRole("button", { name: "Edit Sales invoice, Head office, 2026-27" }).click();
    await expect(form.getByRole("combobox", { name: "Branch" })).toBeDisabled();
    await expect(form.getByLabel("Prefix")).toBeEnabled();
    await form.getByLabel("Prefix").fill("amx");
    await form.getByLabel("Digits").fill("4");
    await form.getByLabel("Next number").fill("12");
    await expect(form.getByTestId("series-preview")).toHaveText("AMX/26-27/0012");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(list).toContainText("AMX/26-27/0012");

    // Locked: numbers have been issued.
    await list.getByRole("button", { name: "Edit Purchase invoice, Head office, 2026-27" }).click();
    await expect(form.getByLabel("Prefix")).toBeDisabled();
    await expect(form.getByLabel("Digits")).toBeDisabled();
    await expect(form.getByTestId("series-locked-hint")).toContainText("Numbers have been issued");
    // The next number can go up, never down.
    await form.getByLabel("Next number").fill("10");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form.getByText(/can only go up/)).toBeVisible();
    await form.getByLabel("Next number").fill("50");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(list).toContainText("PU/26-27/000050");
  });

  test("keyboard: open the form, pick from a list and close with Esc", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/number-series/");
    const form = page.getByTestId("number-series-form");
    // The button stays disabled until the form options have loaded; on a slow runner Enter on a disabled button does nothing.
    const add = page.getByTestId("add-number-series");
    await expect(add).toBeEnabled();
    await add.focus();
    await page.keyboard.press("Enter");
    await expect(form).toBeVisible();
    await form.getByRole("combobox", { name: "Branch" }).focus();
    await page.keyboard.press("Enter");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(form.getByRole("combobox", { name: "Branch" })).toContainText(/Head office|Anna Nagar/);
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/admin/number-series/");
    await expect(page.getByText("You don’t have permission to change number series.")).toBeVisible();
    await expect(page.getByTestId("add-number-series")).toBeHidden();
  });
});
