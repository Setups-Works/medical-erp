import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Every dropdown has a search bar, and the customer and supplier boxes list everyone before anything is typed. */
test.beforeEach(async ({ page }) => {
  await signUpThroughForm(page);
});

test("the supplier box lists everyone, narrows on typing and never picks from an empty box", async ({ page }) => {
  await page.goto("/purchase/invoices/new/");
  const box = page.getByTestId("purchase-supplier-picker-search");
  const results = page.getByTestId("purchase-supplier-picker-results");
  await box.click();
  await expect(results.getByRole("button", { name: /Sample Distributors/ })).toBeVisible();
  await box.press("Enter");
  await expect(box).toBeVisible();
  await box.fill("sample");
  await expect(results.getByRole("button", { name: /Demo Pharma Traders/ })).toHaveCount(0);
  await results.getByRole("button", { name: /Sample Distributors/ }).click();
  await expect(box).toHaveCount(0);
});

test("a dropdown is searched and chosen from the keyboard", async ({ page }) => {
  await page.goto("/admin/company/");
  const kind = page.getByRole("combobox", { name: "Kind of business" });
  await kind.focus();
  await page.keyboard.press("h");
  await expect(page.getByLabel("Search this list")).toHaveValue("h");
  await page.keyboard.type("osp");
  await expect(page.getByRole("option")).toHaveCount(1);
  await page.keyboard.press("Enter");
  await expect(kind).toContainText("Hospital pharmacy");
  await expect(kind).toBeFocused();
});

test("when the permissions can't be read the menu says so and comes back", async ({ page }) => {
  test.skip(test.info().project.name === "phone", "the sidebar is hidden on a phone");
  let fail = true;
  await page.route("**/api/v1/auth/me", (route) => (fail ? route.fulfill({ status: 429, json: { status: 429, title: "Busy" } }) : route.fallback()));
  await page.goto("/notifications/");
  await expect(page.getByTestId("menu-failed")).toBeVisible();
  await expect(page.getByTestId("sidebar").getByRole("button", { name: "CRM & Engagement" })).toHaveCount(0);
  fail = false;
  await page.getByRole("button", { name: "Load the menu again" }).click();
  await expect(page.getByTestId("sidebar").getByRole("button", { name: "Sales" })).toBeVisible();
});
