import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier details happy path (PTY-01) on the MSW mocks: the owner opens a supplier from the list, sees the profile and
 * business values, an inactive supplier, the not-built-yet block, a friendly not-found, and uses the keyboard.
 * The suppliers are synthetic.
 */
test.describe("supplier details", () => {
  test("owner opens a supplier from the list and sees its profile", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");

    await page.getByRole("link", { name: "Sample Distributors" }).click();
    await expect(page.getByRole("heading", { level: 1, name: "Sample Distributors" })).toBeVisible();
    const profile = page.getByTestId("supplier-profile");
    await expect(profile).toContainText("SUP-001");
    await expect(profile).toContainText("33AAAAA0000A1Z5");
    await expect(profile).toContainText("Tamil Nadu (33)");
    await expect(profile).toContainText("+919800000001");
    await expect(profile.getByText("Print name").locator("xpath=following-sibling::dd")).toHaveText("—");
    const business = page.getByTestId("supplier-business");
    await expect(business).toContainText("30 days");
    await expect(business).toContainText("Active");
    await expect(business).toContainText("Last updated");
    await expect(page.getByText("Inactive", { exact: true })).toHaveCount(0);

    // What the API cannot hold yet is said plainly; there is no edit.
    const notBuilt = page.getByTestId("supplier-not-built");
    await expect(notBuilt).toContainText("Not built yet");
    for (const t of ["More than one bank account", "Tax details (PAN, TDS, MSME)", "Outstanding balance"]) await expect(notBuilt).toContainText(t);
    await expect(page.getByRole("button", { name: /edit/i })).toHaveCount(0);
  });

  test("a supplier without credit days or state name shows 'Not set' and dashes", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("link", { name: "Test Healthcare Agencies" }).click();
    await expect(page.getByTestId("supplier-business")).toContainText("Not set");
    await expect(page.getByTestId("supplier-profile")).toContainText("Kerala (32)");
  });

  test("an inactive supplier carries an Inactive badge", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("radio", { name: "Inactive" }).click();
    await page.getByRole("link", { name: "Closed Sample Agency" }).click();
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Closed Sample Agency");
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Inactive");
    await expect(page.getByTestId("supplier-business")).toContainText("0 days");
  });

  test("an unknown supplier shows a friendly not-found with a way back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/detail/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("supplier-not-found")).toContainText("This supplier doesn't exist");
    await page.getByRole("link", { name: "Back to suppliers" }).click();
    await expect(page.getByRole("heading", { name: "Suppliers" })).toBeVisible();
  });

  test("the keyboard opens a supplier and Esc returns to the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    const link = page.getByRole("link", { name: "Demo Pharma Traders" });
    await link.focus();
    await expect(link).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("supplier-details")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { name: "Suppliers" })).toBeVisible();
    await expect(page.getByTestId("supplier-list")).toBeVisible();
  });

  test("owner adds the supplier's bank account and only the last four digits show", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByRole("link", { name: "Sample Distributors" }).click();

    await page.getByTestId("supplier-bank-edit").click();
    await page.getByTestId("supplier-bank-holder").fill("Sample Distributors");
    await page.getByTestId("supplier-bank-ifsc").fill("ZZZZ0000000");
    await page.getByTestId("supplier-bank-name").fill("Sample Bank");
    await page.getByTestId("supplier-bank-branch").fill("Main");
    await page.getByTestId("supplier-bank-number").fill("123456789012");
    await page.getByTestId("supplier-bank-confirm").fill("123456789012");
    await page.getByTestId("supplier-bank-save").click();

    const card = page.getByTestId("supplier-bank");
    await expect(card).toContainText("ending 9012");
    await expect(card).not.toContainText("123456789012");
  });
});
