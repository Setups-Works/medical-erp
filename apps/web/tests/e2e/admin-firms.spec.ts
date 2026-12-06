import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Firms (/admin/firms, PLT-02) on the MSW mocks: the owner sees the main firm, adds a firm with its own GSTIN (told about
 * a typing mistake and a mismatch first), sees it listed, finds the registration of the main firm fixed, and switches the
 * new firm off and on. The firms and GSTINs are synthetic.
 */
async function pick(page: Page, scope: Page | Locator, label: string, option: string) {
  await scope.getByRole("combobox", { name: label }).click();
  await page.getByRole("option", { name: option, exact: true }).click();
}

test.describe("firms", () => {
  test("owner adds a firm with its own GSTIN, edits and switches it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/firms/");
    await expect(page.getByRole("heading", { name: "Firms" })).toBeVisible();
    const list = page.getByTestId("firm-list");
    await expect(list).toContainText("Demo Medicals");
    await expect(list).toContainText("Main firm");
    await expect(list).toContainText("33AAJCN0778N1ZZ");

    await page.getByTestId("add-firm").click();
    const form = page.getByTestId("firm-form");
    await pick(page, form, "GST registration", "Regular");
    await pick(page, form, "Edition", "Wholesale");
    await form.getByLabel("GSTIN").fill("29AAJCN0778N1ZA"); // wrong last character
    await form.getByLabel("Legal name").fill("Karnataka Distributors");
    await form.getByLabel("PAN").fill("AAJCN0778N");
    await form.getByLabel("Address line 1").fill("2 Sample Road");
    await form.getByLabel("PIN code").fill("560001");
    await form.getByLabel("City").fill("Bengaluru");
    await pick(page, form, "State", "29 - Karnataka");
    await form.getByRole("button", { name: "Add firm" }).click();
    await expect(form.getByText("This GSTIN has a typing mistake: the last character doesn't match.")).toBeVisible();

    await form.getByLabel("GSTIN").fill("29AAJCN0778N1ZO");
    await pick(page, form, "State", "33 - Tamil Nadu");
    await form.getByRole("button", { name: "Add firm" }).click();
    await expect(form.getByText("The state must match the GSTIN (its first two digits).")).toBeVisible();

    await pick(page, form, "State", "29 - Karnataka");
    await form.getByRole("button", { name: "Add firm" }).click();
    await expect(form).toBeHidden();
    await expect(list).toContainText("Karnataka Distributors");
    await expect(list).toContainText("Wholesale");
    await expect(list).toContainText("Books 2026-27");

    // The same GSTIN again is the API's answer.
    await page.getByTestId("add-firm").click();
    await pick(page, form, "GST registration", "Regular");
    await pick(page, form, "Edition", "Retail");
    await form.getByLabel("GSTIN").fill("29AAJCN0778N1ZO");
    await form.getByLabel("Legal name").fill("Again");
    await form.getByLabel("PAN").fill("AAJCN0778N");
    await form.getByLabel("Address line 1").fill("3 Road");
    await form.getByLabel("PIN code").fill("560001");
    await form.getByLabel("City").fill("Bengaluru");
    await pick(page, form, "State", "29 - Karnataka");
    await form.getByRole("button", { name: "Add firm" }).click();
    await expect(form.getByText("Another firm of this business already has this GSTIN.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    // Edit: contact details change, the registration is fixed.
    await page.getByRole("button", { name: "Edit Karnataka Distributors" }).click();
    await expect(form.getByTestId("firm-locked-hint")).toBeVisible();
    await expect(form.getByLabel("GSTIN")).toHaveAttribute("readonly", "");
    await form.getByLabel("Phone").fill("9876543210");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form).toBeHidden();

    // The main firm can't be switched off; the new one can, and back on.
    await expect(page.getByRole("button", { name: /Switch off Demo Medicals/ })).toHaveCount(0);
    await page.getByRole("button", { name: "Switch off Karnataka Distributors" }).click();
    await expect(list.getByText("Switched off")).toBeVisible();
    await page.getByRole("button", { name: "Switch on Karnataka Distributors" }).click();
    await expect(list.getByText("Switched off")).toBeHidden();
  });
});
