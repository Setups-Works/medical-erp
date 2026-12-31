import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Branch settings (/admin/branches, PLT-03) on the MSW mocks: the owner sees the branches with their firm and licences,
 * adds a branch (told about a repeated code), edits its contact details, sets its own licences (told about a bad FSSAI
 * number) and uses the keyboard. Branches, firms and licence numbers are synthetic.
 */
async function pick(page: Page, scope: Page | Locator, label: string, option: string) {
  await scope.getByRole("combobox", { name: label }).click();
  await page.getByRole("option", { name: option, exact: true }).click();
}

test.describe("branch settings", () => {
  test("owner adds a branch, edits it and sets its licences", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/branches/");
    await expect(page.getByRole("heading", { name: "Branches" })).toBeVisible();
    const list = page.getByTestId("branch-list");
    await expect(list).toContainText("Head office");
    await expect(list).toContainText("Demo Medicals");
    await expect(list).toContainText("Retail drug licence TN-R-0001");

    await page.getByTestId("add-branch").click();
    const form = page.getByTestId("branch-form");
    await expect(form.getByTestId("branch-state")).toContainText("Tamil Nadu");
    await form.getByLabel("Branch name").fill("Velachery");
    await form.locator("input[name=code]").fill("an"); // taken by Anna Nagar
    await form.getByLabel("Address line 1").fill("5 Sample Lane");
    await form.getByLabel("PIN code").fill("600042");
    await form.getByLabel("City").fill("Chennai");
    await form.getByRole("button", { name: "Add branch" }).click();
    await expect(form.getByText("This branch code is in use.")).toBeVisible();
    await form.locator("input[name=code]").fill("VL");
    await form.getByRole("button", { name: "Add branch" }).click();
    await expect(form).toBeHidden();
    await expect(list).toContainText("Velachery");

    // Edit: phone is kept as 10 digits in the form and shown with +91 in the list.
    await page.getByRole("button", { name: "Edit Velachery" }).click();
    await form.getByLabel("Phone").fill("9876543210");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form).toBeHidden();
    await expect(list).toContainText("+919876543210");

    // Licences: FSSAI must have 14 digits.
    await page.getByRole("button", { name: "Licences of Velachery" }).click();
    const licences = page.getByTestId("branch-licences-form");
    await licences.getByLabel("FSSAI licence").fill("123456");
    await licences.getByRole("button", { name: "Save licences" }).click();
    await expect(licences.getByText("FSSAI licence number has 14 digits.")).toBeVisible();
    await licences.getByLabel("FSSAI licence").fill("12345678901234");
    await licences.getByRole("button", { name: "Save licences" }).click();
    await expect(licences).toBeHidden();
    await expect(list).toContainText("FSSAI licence 12345678901234");

    // Switching off: refused while something is open, allowed for an empty branch, and it can come back.
    await page.getByRole("button", { name: "Switch off Anna Nagar" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByText("batches in stock: 3")).toBeVisible();
    await page.keyboard.press("Escape");
    await page.getByRole("button", { name: "Switch off Velachery" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(list.getByTestId("branch-row").filter({ hasText: "Velachery" })).toContainText("Switched off");
    await page.getByRole("button", { name: "Switch on Velachery" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByRole("button", { name: "Switch off Velachery" })).toBeVisible();

    // Esc closes a form.
    await page.getByRole("button", { name: "Edit Velachery" }).click();
    await expect(form).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
  });
});
