import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Stock movement history happy path (INV-02 / RPT-04) on the MSW mocks: the default period and its Inward / Outward / Net /
 * Movements strip, In and Out in words, the direction and type filters (types come from the API), search, the medicine link,
 * the dates (a period the wrong way round, a period longer than the API allows), paging, the honest empty state, a friendly
 * error with Try again, the no-permission notice and the keyboard. Runs on the counter-pc and phone projects.
 */
async function openMovements(page: Page) {
  await page.goto("/inventory/movements/");
  await expect(page.getByRole("heading", { level: 1, name: "Stock movement" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("movement-list").locator("li");
const filters = (page: Page) => page.getByTestId("movement-filters");
const figures = (page: Page) => page.getByTestId("report-figures");

test.describe("stock movement", () => {
  test("owner sees the last period, newest first, with the summary of the whole period", async ({ page }) => {
    await signUpThroughForm(page);
    await openMovements(page);
    await expect(rows(page)).toHaveCount(25);
    await expect(figures(page)).toContainText("544");
    await expect(figures(page)).toContainText("67");
    await expect(figures(page)).toContainText("+477");
    await expect(figures(page)).toContainText("47");
    await expect(page.getByText("Showing 1–25 of 47")).toBeVisible();
    // The opening stock of 45 days ago is outside the default period.
    await expect(page.getByText("Opening stock")).toBeHidden();
  });

  test("every quantity says In or Out in words, and a stock adjustment shows its document number", async ({ page }) => {
    await signUpThroughForm(page);
    await openMovements(page);
    await page.getByRole("combobox", { name: "Type" }).click();
    await page.getByRole("option", { name: "Adjustment" }).click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText("Paracetamol 500 mg Tablet");
    await expect(rows(page).first()).toContainText("PCM-B2");
    await expect(rows(page).first()).toContainText("Stock adjustment ADJ/26-27/000001");
    await expect(rows(page).first().getByTestId("movement-qty")).toHaveText("−2");
    await expect(rows(page).first()).toContainText("Out");
  });

  test("the type choices come from the API and the direction filter narrows the list and the summary", async ({ page }) => {
    await signUpThroughForm(page);
    await openMovements(page);
    await page.getByRole("combobox", { name: "Type" }).click();
    for (const word of ["All types", "Purchase received", "Sale", "Sales return", "Transfer in", "Opening stock", "Stock count"]) {
      await expect(page.getByRole("option", { name: word, exact: true })).toBeVisible();
    }
    await page.keyboard.press("Escape");

    await page.getByRole("radio", { name: "Outward" }).click();
    await expect(figures(page)).toContainText("38"); // 37 sales and 1 adjustment
    await expect(rows(page).first().getByText("Out", { exact: true })).toBeVisible();
    await page.getByRole("radio", { name: "Inward" }).click();
    await expect(page.getByText("Showing 1–9 of 9")).toBeVisible();
    await expect(rows(page)).toHaveCount(9);
    await expect(rows(page).first().getByText("In", { exact: true })).toBeVisible();
    await page.getByRole("radio", { name: "All", exact: true }).click();
    await expect(page.getByText("Showing 1–25 of 47")).toBeVisible();
  });

  test("search by medicine, code or batch; a short search is explained; the medicine opens the stock overview", async ({ page }) => {
    await signUpThroughForm(page);
    await openMovements(page);
    const search = page.getByTestId("movement-search");
    await search.fill("c");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("cough");
    await expect(rows(page)).toHaveCount(3);
    await expect(rows(page).filter({ hasText: "Stock count" })).toContainText("+1.5");
    await search.fill("PCM-B2");
    await expect(rows(page)).toHaveCount(3); // purchase, sale and the adjustment
    await search.fill("zzzz");
    await expect(page.getByText("No stock movements match these filters.")).toBeVisible();
    await search.press("Escape");
    await expect(page.getByText("Showing 1–25 of 47")).toBeVisible();

    await search.fill("cough");
    await expect(rows(page)).toHaveCount(3);
    await rows(page).first().getByTestId("movement-item-link").click();
    await expect(page).toHaveURL(/\/inventory\/stock\/\?q=MED-004$/);
  });

  test("a period the wrong way round is explained, and a period longer than the API allows shows the API's words", async ({ page }) => {
    await signUpThroughForm(page);
    await openMovements(page);
    await expect(rows(page)).toHaveCount(25);

    // Too long: pick a From two years back; the server's limit message is shown as it is.
    await filters(page).getByRole("button", { name: "From" }).click();
    await page.getByRole("button", { name: "Previous year" }).click();
    await page.getByRole("button", { name: "Previous year" }).click();
    await page.getByRole("button", { name: /^1 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await expect(page.getByText("Pick a period of at most 366 days.")).toBeVisible();
    await expect(page.getByTestId("movement-reset-dates")).toBeVisible();
    await page.getByTestId("movement-reset-dates").click();
    await expect(rows(page)).toHaveCount(25);
    await expect(page.getByTestId("movement-reset-dates")).toBeHidden();

    // Wrong way round: an end a year back, then a start after it.
    await filters(page).getByRole("button", { name: "To" }).click();
    await page.getByRole("button", { name: "Previous year" }).click();
    await page.getByRole("button", { name: /^15 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await expect(page.getByText("No stock movements in this period.")).toBeVisible();
    await filters(page).getByRole("button", { name: "From" }).click();
    await page.getByRole("button", { name: "Next year" }).click();
    await page.getByRole("button", { name: /^1 [A-Z][a-z]+ \d{4}$/ }).first().click();
    await expect(page.getByText("The 'from' date must not be after the 'to' date.").first()).toBeVisible();
    await expect(rows(page)).toHaveCount(0);
  });

  test("the calendar cannot pick a day after today", async ({ page }) => {
    await signUpThroughForm(page);
    await openMovements(page);
    await filters(page).getByRole("button", { name: "To" }).click();
    await page.getByRole("button", { name: "Next year" }).click();
    await expect(page.getByRole("button", { name: /^\d{1,2} [A-Z][a-z]+ \d{4}$/ }).first()).toBeDisabled();
  });

  test("a long list pages on the server and the summary stays the whole period's", async ({ page }) => {
    await signUpThroughForm(page);
    await openMovements(page);
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–47 of 47")).toBeVisible();
    await expect(rows(page)).toHaveCount(22);
    await expect(figures(page)).toContainText("+477");

    await page.evaluate(() => sessionStorage.setItem("meno.mock.movements", "many"));
    await page.reload();
    await expect(page.getByText("Showing 1–25 of 107")).toBeVisible();
  });

  test("no movements says so honestly; a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.movements", "empty"));
    await openMovements(page);
    await expect(page.getByText("No stock movements in this period. Movements appear when stock is received, sold, adjusted or counted.")).toBeVisible();
    await expect(figures(page)).toContainText("Movements");

    await page.evaluate(() => sessionStorage.setItem("meno.mock.movements", "error"));
    await page.reload();
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.movements"));
    await page.getByTestId("movement-retry").click();
    await expect(rows(page)).toHaveCount(25);
  });

  test("the direction choice works with arrow keys and '/' focuses search", async ({ page }) => {
    await signUpThroughForm(page);
    await openMovements(page);
    await page.getByRole("radio", { name: "All", exact: true }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: "Inward" })).toBeChecked();
    await page.getByTestId("movements").focus();
    await page.keyboard.press("/");
    await expect(page.getByTestId("movement-search")).toBeFocused();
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
    await page.goto("/inventory/movements/");
    await expect(page.getByText("You don’t have permission to see stock movements.")).toBeVisible();
    await expect(page.getByTestId("movement-list")).toBeHidden();
  });
});
