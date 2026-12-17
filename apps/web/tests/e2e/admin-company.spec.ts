import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Company profile (/admin/company) on the MSW mocks: the owner sees the business name and the main firm with its
 * registration fixed, is told about a bad PIN before saving, changes the legal name and address, and sees them
 * saved. The names and GSTIN are synthetic.
 */
async function pick(page: Page, scope: Page | Locator, label: string, option: string) {
  await scope.getByRole("combobox", { name: label }).click();
  await page.getByRole("option", { name: option, exact: true }).click();
}

test.describe("company profile", () => {
  test("owner changes the business details and the main firm's address", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/company/");
    await expect(page.getByRole("heading", { name: "Company profile" })).toBeVisible();
    const form = page.getByTestId("company-profile-form");
    await expect(form.getByLabel("Legal name")).toHaveValue("Demo Medicals Private Limited");
    await expect(form.getByTestId("registration-locked")).toContainText("33AAJCN0778N1ZZ");
    await expect(form.getByRole("button", { name: "Save" })).toBeDisabled(); // nothing changed yet

    // A typing mistake is told before anything is sent.
    await form.getByLabel("PIN code").fill("012345");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form.getByText("Enter a 6-digit PIN code that doesn't start with 0.")).toBeVisible();

    await form.getByLabel("PIN code").fill("600002");
    await form.getByLabel("Legal name").fill("Demo Medicals Pvt Ltd");
    await form.getByLabel("Address line 1").fill("5 Sample Road");
    await form.getByLabel("Phone").fill("9876543210");
    await pick(page, form, "Kind of business", "Both retail and wholesale");
    await pick(page, form, "Branches", "1");
    await pick(page, form, "Medicines stocked", "Fewer than 2,000 medicines");
    await pick(page, form, "Software used before", "Paper / none");
    await pick(page, form, "Language", "English");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("Saved.")).toBeVisible();

    // The form starts again from the saved values (nothing left to save); the registration is untouched.
    await expect(form.getByRole("button", { name: "Save" })).toBeDisabled();
    await expect(form.getByLabel("Legal name")).toHaveValue("Demo Medicals Pvt Ltd");
    await expect(form.getByLabel("PIN code")).toHaveValue("600002");
    await expect(form.getByLabel("Phone")).toHaveValue("9876543210");
    await expect(form.getByTestId("registration-locked")).toContainText("33AAJCN0778N1ZZ");
  });
});
