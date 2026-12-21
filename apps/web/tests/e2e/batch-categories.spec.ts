import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Batch categories (/masters/batch-categories, IJX-03) on the MSW mocks: starts empty, the "not built yet" banner, adding
 * with the API's answers for a taken code and name, editing (the code is fixed), deactivating and reactivating after a
 * confirmation, the Active / Inactive tabs with counts, search, a failed load and the no-permission notice. Runs on the
 * counter-pc and phone projects (no sideways scrolling). The categories are synthetic.
 */
async function openScreen(page: Page, sample = false) {
  if (sample) await page.evaluate(() => sessionStorage.setItem("meno.mock.batchcategories", "sample"));
  await page.goto("/masters/batch-categories/");
  await expect(page.getByRole("heading", { level: 1, name: "Batch categories" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("batch-category-list").locator("li");
const noSidewaysScroll = async (page: Page) => {
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(1);
};

test.describe("batch categories", () => {
  test("starts empty, shows the stock with no category, and has no sideways scroll", async ({ page }) => {
    await signUpThroughForm(page);
    await openScreen(page);
    await expect(page.getByTestId("stock-by-category-list").locator("li")).toHaveCount(1);
    await expect(page.getByTestId("stock-category-none")).toContainText("No category");
    await expect(page.getByText("No batch categories yet.")).toBeVisible();
    await expect(page.getByTestId("tab-active")).toHaveText("Active (0)");
    await expect(page.getByTestId("tab-inactive")).toHaveText("Inactive (0)");
    await noSidewaysScroll(page);
  });

  test("owner adds a category, a taken code and name are refused, then it is edited, deactivated and reactivated", async ({ page }) => {
    await signUpThroughForm(page);
    await openScreen(page);
    const form = page.getByTestId("batch-category-form");

    // Nothing filled in: the Zod messages.
    await page.getByTestId("add-batch-category").click();
    await form.getByRole("button", { name: "Add category" }).click();
    await expect(form.getByText("Enter a category code.")).toBeVisible();
    await expect(form.getByText("Enter the category name.")).toBeVisible();
    await form.getByLabel(/^Code/).fill("a b");
    await form.getByRole("button", { name: "Add category" }).click();
    await expect(form.getByText("Use 1 to 30 letters, digits, hyphens, underscores or slashes.")).toBeVisible();

    // A good one: the code is upper-cased on the way.
    await form.getByLabel(/^Code/).fill("cold-chain");
    await form.getByLabel(/^Name/).fill("Cold chain");
    await form.getByLabel(/^Description/).fill("Keep at 2 to 8 degrees");
    await form.getByRole("button", { name: "Add category" }).click();
    await expect(form).toBeHidden();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText("COLD-CHAIN");
    await expect(rows(page).first()).toContainText("Keep at 2 to 8 degrees");
    await expect(page.getByTestId("tab-active")).toHaveText("Active (1)");

    // The same code, then the same name ignoring case and spaces: the API's answers, under the fields.
    await page.getByTestId("add-batch-category").click();
    await form.getByLabel(/^Code/).fill("COLD-chain");
    await form.getByLabel(/^Name/).fill("Something else");
    await form.getByRole("button", { name: "Add category" }).click();
    await expect(form.getByText("A batch category with this code already exists.")).toBeVisible();
    await form.getByLabel(/^Code/).fill("CC2");
    await form.getByLabel(/^Name/).fill("COLDCHAIN");
    await form.getByRole("button", { name: "Add category" }).click();
    await expect(form.getByText("A batch category with this name already exists.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    // Edit: the code is shown and fixed.
    await page.getByRole("button", { name: "Edit Cold chain" }).click();
    await expect(form.getByText("COLD-CHAIN")).toBeVisible();
    await expect(form.getByLabel(/^Code/)).toHaveCount(0);
    await form.getByLabel(/^Name/).fill("Cold chain (2-8 C)");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form).toBeHidden();
    await expect(rows(page).first()).toContainText("Cold chain (2-8 C)");

    // Deactivate after a confirmation (Cancel first keeps it), then it is under Inactive.
    await page.getByRole("button", { name: "Deactivate Cold chain (2-8 C)" }).click();
    await expect(page.getByRole("dialog")).toContainText("Nothing is deleted");
    await page.getByRole("button", { name: "Cancel" }).click();
    await expect(rows(page)).toHaveCount(1);
    await page.getByRole("button", { name: "Deactivate Cold chain (2-8 C)" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByText("No active batch categories.")).toBeVisible();
    await expect(page.getByTestId("tab-active")).toHaveText("Active (0)");
    await expect(page.getByTestId("tab-inactive")).toHaveText("Inactive (1)");
    await page.getByTestId("tab-inactive").click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText("Inactive");

    // Reactivate.
    await page.getByRole("button", { name: "Reactivate Cold chain (2-8 C)" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByText("No inactive batch categories.")).toBeVisible();
    await page.getByTestId("tab-active").click();
    await expect(rows(page)).toHaveCount(1);
    await noSidewaysScroll(page);
  });

  test("tabs show counts and search narrows them", async ({ page }) => {
    await signUpThroughForm(page);
    await openScreen(page, true);
    await expect(rows(page)).toHaveCount(3);
    await expect(page.getByTestId("tab-active")).toHaveText("Active (3)");
    await expect(page.getByTestId("tab-inactive")).toHaveText("Inactive (1)");
    await page.getByTestId("batch-category-search").fill("high");
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText("High value");
    await expect(page.getByTestId("tab-active")).toHaveText("Active (1)");
    await expect(page.getByTestId("tab-inactive")).toHaveText("Inactive (0)");
    await page.getByTestId("batch-category-search").fill("zzz");
    await expect(page.getByText("No batch categories match.")).toBeVisible();
    await page.getByTestId("batch-category-search").press("Escape");
    await expect(rows(page)).toHaveCount(3);
    await page.getByTestId("tab-inactive").click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText("OLD-GROUP");
    await noSidewaysScroll(page);
  });

  test("a change someone else made first is explained and the list refreshes", async ({ page }) => {
    await signUpThroughForm(page);
    await openScreen(page, true);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.batchcategories", "sample,conflict"));
    await page.getByRole("button", { name: "Deactivate Narcotics" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByRole("dialog")).toContainText("Someone else changed this category.");
  });

  test("a batch is given a category on Batch details and the stock by category follows", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.batchcategories", "sample"));
    await page.goto("/inventory/batches/detail/?id=00000000-0000-4000-8000-0000000d0101");
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Batch PCM-A1");
    const card = page.getByTestId("batch-category-card");
    await expect(page.getByTestId("batch-category-current")).toContainText("No category.");
    // Only active categories are offered ("Old group" is switched off).
    await card.getByRole("combobox", { name: "Category" }).click();
    await expect(page.getByRole("option", { name: "Old group (OLD-GROUP)" })).toHaveCount(0);
    await page.getByRole("option", { name: "Cold chain (COLD-CHAIN)" }).click();
    await page.getByTestId("batch-category-save").click();
    await expect(page.getByTestId("batch-category-current")).toContainText("Cold chain (COLD-CHAIN)");

    await page.goto("/masters/batch-categories/");
    const cold = page.getByTestId("stock-category-COLD-CHAIN");
    await expect(cold).toContainText("1 batches");
    await expect(cold).toContainText("120 on hand");
    await expect(cold).toContainText("₹180.00");
    await expect(page.getByTestId("stock-category-HIGH-VALUE")).toContainText("0 batches");
    await expect(page.getByTestId("stock-category-none")).toBeVisible();

    // Take it off again.
    await page.goto("/inventory/batches/detail/?id=00000000-0000-4000-8000-0000000d0101");
    await card.getByRole("combobox", { name: "Category" }).click();
    await page.getByRole("option", { name: "No category" }).click();
    await page.getByTestId("batch-category-save").click();
    await expect(page.getByTestId("batch-category-current")).toContainText("No category.");
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.batchcategories", "error"));
    await page.goto("/masters/batch-categories/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.batchcategories"));
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("batch-category-list")).toBeVisible();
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
    await page.goto("/masters/batch-categories/");
    await expect(page.getByText("You don’t have permission to see batch categories.")).toBeVisible();
    await expect(page.getByTestId("batch-category-list")).toBeHidden();
    await expect(page.getByTestId("add-batch-category")).toBeHidden();
  });
});
