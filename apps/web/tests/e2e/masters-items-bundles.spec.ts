import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Bundles / kits (CAT-26) happy path on the MSW mocks: the list with tab counts and search, the "billing is not built"
 * banner, adding a bundle (field messages, a repeated medicine, a taken name), editing the components of an active bundle,
 * making it inactive and active again, a failed load and the no-permission notice. Desktop and phone (no sideways scroll).
 * The medicines and bundles are synthetic.
 */
async function openBundles(page: Page) {
  await page.goto("/masters/items/bundles/");
  await expect(page.getByRole("heading", { level: 1, name: "Bundles / kits" })).toBeVisible();
  await expect(page.getByTestId("bundle-list")).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("bundle-list").locator("li");

/** Picks a medicine in the nth component row of the open form (search, then Enter picks the first match). */
async function pick(page: Page, n: number, search: string) {
  const row = page.getByTestId("bundle-row").nth(n);
  await row.getByPlaceholder("Search name, salt or code").fill(search);
  await expect(row.getByRole("option").filter({ hasText: search }).first()).toBeVisible();
  await row.getByPlaceholder("Search name, salt or code").press("Enter");
  await expect(row.getByTestId(`bundle-item-${n}-chosen`)).toContainText(search);
}

test.describe("bundles / kits", () => {
  test("owner sees the bundles with counts, searches, and is told billing is not built", async ({ page }) => {
    await signUpThroughForm(page);
    await openBundles(page);
    await expect(page.getByTestId("bundle-not-built")).toContainText("Selling a bundle and taking stock from its components needs billing, which is not built yet.");
    await expect(rows(page)).toHaveCount(2); // the inactive one is under its own tab
    await expect(rows(page).filter({ hasText: "Cold and flu kit" })).toContainText("Paracetamol 650 Tablet × 1");
    await expect(page.getByRole("radio", { name: "Active (2)" })).toBeVisible();
    await expect(page.getByRole("radio", { name: "Inactive (1)" })).toBeVisible();

    await page.getByTestId("bundle-search").fill("ors powder");
    await expect(rows(page)).toHaveCount(2); // found by a component's name
    await page.getByTestId("bundle-search").fill("cold-kit");
    await expect(rows(page)).toHaveCount(1);
    await page.getByTestId("bundle-search").press("Escape");
    await expect(rows(page)).toHaveCount(2);

    await page.getByRole("radio", { name: /^Inactive/ }).click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("Old travel kit");
    await expect(rows(page)).toContainText("Inactive");
  });

  test("a row opens the details drawer with the components, and Escape closes it", async ({ page }) => {
    await signUpThroughForm(page);
    await openBundles(page);
    await rows(page).filter({ hasText: "Fever care kit" }).getByRole("button").click();
    const details = page.getByTestId("bundle-details");
    await expect(details).toContainText("Fever care kit");
    await expect(page.getByTestId("bundle-component-list").locator("li")).toHaveCount(2);
    await expect(page.getByTestId("bundle-component-list")).toContainText("× 0.5");
    await expect(details).toContainText("not built yet");
    await page.keyboard.press("Escape");
    await expect(details).toBeHidden();
  });

  test("owner adds a bundle: messages first, then a repeated medicine and a taken name, then it is saved", async ({ page }) => {
    await signUpThroughForm(page);
    await openBundles(page);
    await page.getByTestId("new-bundle").click();
    const form = page.getByTestId("bundle-form");

    // Nothing filled in: the Zod messages.
    await form.getByTestId("bundle-save").click();
    await expect(form.getByText("Enter the bundle name.")).toBeVisible();
    await expect(form.getByText("Choose a medicine.").first()).toBeVisible();

    // A bad quantity and a bad code.
    await form.getByRole("textbox", { name: "Name", exact: true }).fill("Cold and flu kit");
    await form.getByRole("textbox", { name: "Code (optional)", exact: true }).fill("a b");
    await pick(page, 0, "Amoxycillin");
    await pick(page, 1, "Amoxycillin");
    await page.getByTestId("bundle-row").nth(0).getByLabel("Quantity of medicine 1").fill("0");
    await form.getByTestId("bundle-save").click();
    await expect(form.getByText("Use 1 to 30 letters, digits, dots, hyphens, underscores or slashes.")).toBeVisible();
    await expect(form.getByText("Enter a quantity above 0 and below 100000, with up to 4 decimals.")).toBeVisible();
    await expect(form.getByText("This medicine is already in the bundle.")).toBeVisible();

    // Fix them; the name is already taken (the API's answer, under the field).
    await form.getByRole("textbox", { name: "Code (optional)", exact: true }).fill("");
    await page.getByTestId("bundle-row").nth(0).getByLabel("Quantity of medicine 1").fill("2");
    await page.getByTestId("bundle-item-1-chosen").getByRole("button").click();
    await pick(page, 1, "Cetirizine");
    await form.getByTestId("bundle-save").click();
    await expect(form.getByText("Another bundle already has this name.")).toBeVisible();

    // A new name saves and shows the details.
    await form.getByRole("textbox", { name: "Name", exact: true }).fill("Allergy kit");
    await form.getByTestId("bundle-save").click();
    await expect(page.getByTestId("bundle-details")).toContainText("Allergy kit");
    await expect(page.getByTestId("bundle-component-list")).toContainText("Amoxycillin 500 Capsule");
    await expect(page.getByTestId("bundle-component-list")).toContainText("× 2");
    await page.keyboard.press("Escape");
    await expect(rows(page).filter({ hasText: "Allergy kit" })).toHaveCount(1);
  });

  test("owner edits the components of an active bundle, then makes it inactive and active again", async ({ page }) => {
    await signUpThroughForm(page);
    await openBundles(page);
    await rows(page).filter({ hasText: "Fever care kit" }).getByRole("button").click();
    await page.getByTestId("bundle-edit").click();
    const form = page.getByTestId("bundle-form");
    await expect(form.getByRole("textbox", { name: "Name", exact: true })).toHaveValue("Fever care kit");
    await form.getByTestId("bundle-add-row").click();
    await pick(page, 2, "Cetirizine");
    await form.getByTestId("bundle-save").click();
    await expect(page.getByTestId("bundle-component-list").locator("li")).toHaveCount(3);

    // Make inactive asks first; the bundle leaves the Active tab.
    await page.getByTestId("bundle-toggle-active").click();
    await expect(page.getByRole("alertdialog").or(page.getByRole("dialog")).last()).toContainText("Make this bundle inactive?");
    await page.getByRole("button", { name: "Make inactive" }).last().click();
    await expect(page.getByTestId("bundle-details")).toContainText("Inactive");
    await page.keyboard.press("Escape");
    await expect(rows(page).filter({ hasText: "Fever care kit" })).toHaveCount(0);
    await page.getByRole("radio", { name: /^Inactive/ }).click();
    await expect(rows(page).filter({ hasText: "Fever care kit" })).toHaveCount(1);

    // Back to active.
    await rows(page).filter({ hasText: "Fever care kit" }).getByRole("button").click();
    await page.getByTestId("bundle-toggle-active").click();
    await page.getByRole("button", { name: "Make active" }).last().click();
    await expect(page.getByTestId("bundle-details")).toContainText("Active");
  });

  test("a bundle with an inactive medicine can't be made active again", async ({ page }) => {
    await signUpThroughForm(page);
    await openBundles(page);
    await page.getByRole("radio", { name: /^Inactive/ }).click();
    await rows(page).filter({ hasText: "Old travel kit" }).getByRole("button").click();
    await expect(page.getByTestId("bundle-component-list")).toContainText("Cough Syrup DX");
    await expect(page.getByTestId("bundle-component-list")).toContainText("Inactive");
    await page.getByTestId("bundle-toggle-active").click();
    await page.getByRole("button", { name: "Make active" }).last().click();
    await expect(page.getByText("Cough Syrup DX is inactive, so it can't be part of a bundle.")).toBeVisible();
  });

  test("an empty business sees the empty state, a failed load recovers with Try again", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.bundles", "empty"));
    await openBundles(page);
    await expect(page.getByTestId("bundle-list")).toContainText("No bundles yet.");
    await page.evaluate(() => sessionStorage.setItem("meno.mock.bundles", "error"));
    await page.goto("/masters/items/bundles/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.bundles"));
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("bundle-list")).toBeVisible();
  });

  test("the page never scrolls sideways", async ({ page }) => {
    await signUpThroughForm(page);
    await openBundles(page);
    await page.getByTestId("new-bundle").click();
    await expect(page.getByTestId("bundle-form")).toBeVisible();
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
  });

  test("a person without the permission gets a friendly notice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/masters/items/bundles/");
    await expect(page.getByText("You don’t have permission to see bundles.")).toBeVisible();
    await expect(page.getByTestId("bundle-list")).toBeHidden();
    await expect(page.getByTestId("new-bundle")).toBeHidden();
  });
});
