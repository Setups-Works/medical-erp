import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Stock valuation happy path (INV-10) on the MSW mocks: the totals strip, group by Branch / Medicine, search, paging,
 * the date that cannot pass today, a past date, the method note, the warning for batches with no cost, empty and error
 * states and the no-permission notice. Runs on the counter-pc and phone projects.
 */
async function openValuation(page: Page) {
  await page.goto("/inventory/valuation/");
  await expect(page.getByRole("heading", { level: 1, name: "Stock valuation" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("valuation-list").locator("li");
const figures = (page: Page) => page.getByTestId("report-figures");

test.describe("stock valuation", () => {
  test("owner sees the value by branch, the totals, the method and the no-cost warning", async ({ page }) => {
    await signUpThroughForm(page);
    await openValuation(page);
    await expect(figures(page)).toContainText("₹2,009.13");
    await expect(figures(page)).toContainText("477.5");
    await expect(figures(page)).toContainText("7 batches");
    await expect(rows(page)).toHaveCount(2);
    await expect(rows(page).filter({ hasText: "Anna Nagar shop" })).toContainText("₹1,200.00");
    await expect(rows(page).filter({ hasText: "Main shop" })).toContainText("₹809.13");
    await expect(rows(page).filter({ hasText: "Main shop" })).toContainText("1 no cost");
    await expect(page.getByTestId("valuation-missing")).toContainText("1 batch has no cost recorded and counts as 0.");
    await expect(page.getByTestId("valuation-method")).toContainText("landed cost");
    await expect(page.getByTestId("valuation-method")).toContainText("FIFO and weighted average are not built");
  });

  test("group by Medicine lists every medicine; search narrows it", async ({ page }) => {
    await signUpThroughForm(page);
    await openValuation(page);
    await page.getByRole("radio", { name: "Medicine" }).click();
    await expect(rows(page)).toHaveCount(5);
    await expect(rows(page).filter({ hasText: "Paracetamol 500 mg Tablet" })).toContainText("₹254.00");
    await expect(rows(page).filter({ hasText: "Amoxicillin" })).toContainText("1 no cost");

    const search = page.getByTestId("valuation-search");
    await search.fill("c");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("cough");
    await expect(rows(page)).toHaveCount(1);
    await expect(figures(page)).toContainText("₹528.13");
    await search.fill("zzzz");
    await expect(page.getByText("No medicines match.")).toBeVisible();
    await search.press("Escape");
    await expect(rows(page)).toHaveCount(5);
  });

  test("the date cannot go past today; a day long ago has no stock", async ({ page }) => {
    await signUpThroughForm(page);
    await openValuation(page);
    await page.getByRole("button", { name: "As on" }).click();
    await page.getByRole("button", { name: "Next year" }).click();
    await expect(page.getByRole("button", { name: /^\d{1,2} [A-Z][a-z]+ \d{4}$/ }).first()).toBeDisabled();
    await page.getByRole("button", { name: "Previous year" }).click();
    await page.getByRole("button", { name: "Previous year" }).click();
    await page.getByRole("button", { name: /^15 [A-Z][a-z]+ \d{4}$/ }).click();
    await expect(page.getByText("No stock on this date.")).toBeVisible();
    await expect(figures(page)).toContainText("₹0.00");
    await expect(page.getByTestId("valuation-missing")).toBeHidden();
  });

  test("a long list pages on the server", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.valuation", "many"));
    await openValuation(page);
    await page.getByRole("radio", { name: "Medicine" }).click();
    await expect(rows(page)).toHaveCount(25);
    await expect(page.getByText("Showing 1–25 of 60")).toBeVisible();
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–50 of 60")).toBeVisible();
  });

  test("no stock says so; a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.valuation", "empty"));
    await openValuation(page);
    await expect(page.getByText("No stock on this date.")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.valuation", "error"));
    await page.reload();
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.valuation"));
    await page.getByTestId("valuation-retry").click();
    await expect(rows(page)).toHaveCount(2);
  });

  test("the group choice works with arrow keys and '/' focuses search", async ({ page }) => {
    await signUpThroughForm(page);
    await openValuation(page);
    await page.getByRole("radio", { name: "Branch" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: "Medicine" })).toBeChecked();
    await page.getByTestId("valuation").focus();
    await page.keyboard.press("/");
    await expect(page.getByTestId("valuation-search")).toBeFocused();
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
    await page.goto("/inventory/valuation/");
    await expect(page.getByText("You don’t have permission to see stock valuation.")).toBeVisible();
    await expect(page.getByTestId("valuation-list")).toBeHidden();
  });
});
