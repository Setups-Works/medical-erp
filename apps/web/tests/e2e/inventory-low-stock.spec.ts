import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Low stock and reorder levels happy path (INV-06) on the MSW mocks: the figures, the Low + out / Out of stock / All view,
 * search and the branch filter, the suggested order, the Reorder levels tab, setting, changing and removing a level
 * with the Zod and API messages, a version conflict, empty and error states, the no-permission notice and the keyboard.
 * Runs on the counter-pc and phone projects. Seed: 7 levels, 2 low (Amoxicillin and Paracetamol at Main shop), 2 out
 * (Paracetamol and Cough syrup at Anna Nagar shop), 3 enough.
 */
async function openLowStock(page: Page) {
  await page.goto("/inventory/low-stock/");
  await expect(page.getByRole("heading", { level: 1, name: "Low stock" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("low-list").locator("li");
const levelRows = (page: Page) => page.getByTestId("levels-list").locator("li");
const figure = (page: Page, label: string) => page.getByTestId("report-figures").locator("div").filter({ has: page.getByText(label, { exact: true }) });

test.describe("low stock", () => {
  test("owner sees the figures and the medicines that are low or out, emptiest first, with a suggested order", async ({ page }) => {
    await signUpThroughForm(page);
    await openLowStock(page);
    await expect(figure(page, "Low")).toContainText("2");
    await expect(figure(page, "Out of stock")).toContainText("2");
    await expect(figure(page, "Levels set")).toContainText("7");

    await expect(rows(page)).toHaveCount(4);
    await expect(rows(page).nth(0)).toContainText("Paracetamol 500 mg Tablet");
    await expect(rows(page).nth(0)).toContainText("Anna Nagar shop");
    await expect(rows(page).nth(0)).toContainText("Out of stock");
    await expect(rows(page).nth(0)).toContainText("100"); // 100 maximum, none on hand
    await expect(rows(page).nth(1)).toContainText("Sample Cough Syrup 100 ml");
    await expect(rows(page).nth(1)).toContainText("No suggestion");
    const low = rows(page).filter({ hasText: "Paracetamol 500 mg Tablet" }).filter({ hasText: "Main shop" });
    await expect(low).toContainText("Low");
    await expect(low).toContainText("325"); // 500 maximum - 175 on hand
    await expect(rows(page).filter({ hasText: "Amoxicillin" })).toContainText("50"); // no maximum: the reorder quantity

    await expect(page.getByTestId("low-not-built")).toContainText("Ordering from these suggestions is not built yet");
    await expect(page.getByTestId("low-note")).toContainText("rule to be confirmed");
  });

  test("the view, search and branch filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openLowStock(page);
    await page.getByRole("radio", { name: "Out of stock" }).click();
    await expect(rows(page)).toHaveCount(2);
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rows(page)).toHaveCount(7);
    await expect(rows(page).filter({ hasText: "Cetirizine" })).toContainText("Enough");
    await page.getByRole("radio", { name: "Low + out" }).click();

    const search = page.getByTestId("low-search");
    await search.fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("amox");
    await expect(rows(page)).toHaveCount(1);
    await expect(figure(page, "Levels set")).toContainText("1");
    await search.fill("zzzz");
    await expect(page.getByText("No medicines match.")).toBeVisible();
    await search.press("Escape");
    await expect(rows(page)).toHaveCount(4);

    await page.getByRole("combobox", { name: "Branch" }).click();
    await page.getByRole("option", { name: "Anna Nagar shop" }).click();
    await expect(rows(page)).toHaveCount(2);
    await expect(figure(page, "Levels set")).toContainText("3");
  });

  test("the Reorder levels tab lists every level; a level is changed and the low list follows", async ({ page }) => {
    await signUpThroughForm(page);
    await openLowStock(page);
    await page.getByTestId("tab-levels").click();
    await expect(levelRows(page)).toHaveCount(7);
    const amox = levelRows(page).filter({ hasText: "Amoxicillin" });
    await expect(amox).toContainText("100");
    await expect(amox).toContainText("Not set"); // no maximum
    await amox.getByTestId("level-edit").click();

    const form = page.getByTestId("level-form");
    await expect(form.getByTestId("level-item")).toContainText("Amoxicillin 250 mg Capsule");
    await expect(form.getByTestId("level-min")).toHaveValue("100");
    // Zod, with the API's words.
    await form.getByTestId("level-max").fill("50");
    await form.getByTestId("level-save").click();
    await expect(form.getByText("The maximum can’t be lower than the minimum.").or(form.getByText("The maximum can't be lower than the minimum."))).toBeVisible();
    await form.getByTestId("level-max").fill("");
    await form.getByTestId("level-reorder").fill("0");
    await form.getByTestId("level-save").click();
    await expect(form.getByText("The reorder quantity must be more than zero.")).toBeVisible();
    await form.getByTestId("level-reorder").fill("50");
    await form.getByTestId("level-min").fill("1.23456");
    await form.getByTestId("level-save").click();
    await expect(form.getByText("Use a number with up to 4 decimals, like 10 or 2.5.")).toBeVisible();

    // 60 on hand is above a minimum of 40: no longer low.
    await form.getByTestId("level-min").fill("40");
    await form.getByTestId("level-save").click();
    await expect(form).toBeHidden();
    await expect(levelRows(page).filter({ hasText: "Amoxicillin" })).toContainText("40");
    await page.getByTestId("tab-low").click();
    await expect(rows(page)).toHaveCount(3);
    await expect(figure(page, "Low")).toContainText("1");
  });

  test("a level is set for a medicine and branch, shows as out of stock, and is removed after a question", async ({ page }) => {
    await signUpThroughForm(page);
    await openLowStock(page);
    await page.getByTestId("set-level").click();
    const form = page.getByTestId("level-form");

    await form.getByTestId("level-save").click();
    await expect(form.getByText("Choose the medicine.")).toBeVisible();
    await expect(form.getByText("Choose the branch.")).toBeVisible();
    await expect(form.getByText("Use a number with up to 4 decimals, like 10 or 2.5.")).toBeVisible();

    await form.getByTestId("level-search").fill("m");
    await expect(form.getByText("Type at least 2 letters to search.")).toBeVisible();
    await form.getByTestId("level-search").fill("metformin");
    await form.getByTestId("level-results").getByRole("button", { name: /Metformin 500 Tablet/ }).click();
    await expect(form.getByTestId("level-item")).toContainText("Metformin 500 Tablet");
    await form.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await form.getByTestId("level-min").fill("10");
    await form.getByTestId("level-reorder").fill("30");
    await form.getByTestId("level-save").click();
    await expect(form).toBeHidden();

    // Nothing on hand of it: out of stock, with the reorder quantity as the suggestion.
    await expect(figure(page, "Levels set")).toContainText("8");
    await expect(figure(page, "Out of stock")).toContainText("3");
    await expect(rows(page).filter({ hasText: "Metformin 500 Tablet" })).toContainText("Out of stock");

    await page.getByTestId("tab-levels").click();
    const metformin = levelRows(page).filter({ hasText: "Metformin 500 Tablet" });
    await metformin.getByTestId("level-remove").click();
    await expect(page.getByRole("alertdialog").or(page.getByRole("dialog")).getByText("will no longer appear on Low stock")).toBeVisible();
    await page.getByTestId("confirm-action").click();
    await expect(levelRows(page)).toHaveCount(7);
    await expect(levelRows(page).filter({ hasText: "Metformin" })).toHaveCount(0);
  });

  test("a version conflict offers Reload in the form and says so when removing", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.lowstock", "conflict"));
    await openLowStock(page);
    await page.getByTestId("tab-levels").click();
    const cetirizine = levelRows(page).filter({ hasText: "Cetirizine" });
    await cetirizine.getByTestId("level-edit").click();
    const form = page.getByTestId("level-form");
    await form.getByTestId("level-min").fill("25");
    await form.getByTestId("level-save").click();
    await expect(form.getByText(/Someone else changed this level just now/)).toBeVisible();
    await form.getByTestId("level-reload").click();
    await expect(form.getByTestId("level-min")).toHaveValue("20");
    await form.getByRole("button", { name: "Cancel" }).click();

    await cetirizine.getByTestId("level-remove").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("level-remove-error")).toContainText("Someone else changed this level just now");
    await expect(levelRows(page)).toHaveCount(7);
  });

  test("no levels set says how to start; a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.lowstock", "empty"));
    await openLowStock(page);
    await expect(page.getByText("No reorder levels are set yet. Set a level for a medicine")).toBeVisible();
    await expect(figure(page, "Levels set")).toContainText("0");

    await page.evaluate(() => sessionStorage.setItem("meno.mock.lowstock", "error"));
    await page.reload();
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.lowstock"));
    await page.getByTestId("low-retry").click();
    await expect(rows(page)).toHaveCount(4);
  });

  test("the list pages on the server", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.lowstock", "many"));
    await openLowStock(page);
    await expect(rows(page)).toHaveCount(25);
    await expect(page.getByText("Showing 1–25 of 64")).toBeVisible();
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–50 of 64")).toBeVisible();
  });

  test("the keyboard opens the drawer and Esc closes it; search takes '/'", async ({ page }) => {
    await signUpThroughForm(page);
    await openLowStock(page);
    await page.keyboard.press("/");
    await expect(page.getByTestId("low-search")).toBeFocused();
    await page.getByTestId("set-level").focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("level-form")).toBeVisible();
    await expect(page.getByTestId("level-search")).toBeFocused();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("level-form")).toBeHidden();
    await page.getByRole("radio", { name: "Low + out" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: "Out of stock" })).toBeChecked();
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
    await page.goto("/inventory/low-stock/");
    await expect(page.getByText("You don’t have permission to see low stock.")).toBeVisible();
    await expect(page.getByTestId("low-list")).toBeHidden();
    await expect(page.getByTestId("set-level")).toBeHidden();
  });
});
