import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Stock overview happy path (RPT-04, INV-10) on the MSW mocks: totals, search, the view filter, a medicine's drawer with
 * batches and movement history, the honest empty state, the no-permission notice and paging. Runs on the counter-pc and
 * phone projects.
 */
async function openStock(page: Page, query = "") {
  await page.goto(`/inventory/stock/${query}`);
  await expect(page.getByRole("heading", { level: 1, name: "Stock overview" })).toBeVisible();
}

test.describe("stock overview", () => {
  test("owner sees totals, medicines, expiry words and the valuation note", async ({ page }) => {
    await signUpThroughForm(page);
    await openStock(page);
    const rows = page.getByTestId("stock-list").locator("li");
    await expect(rows).toHaveCount(5);

    const figures = page.getByTestId("report-figures");
    await expect(figures).toContainText("₹2,009.13");
    await expect(figures).toContainText("477.5");
    await expect(figures.getByText("Medicines")).toBeVisible();

    const paracetamol = rows.filter({ hasText: "Paracetamol 500 mg Tablet" });
    await expect(paracetamol).toContainText("175");
    await expect(paracetamol).toContainText("₹254.00");
    await expect(paracetamol).toContainText("Expired");
    await expect(rows.filter({ hasText: "Sample Cough Syrup" })).toContainText("Near expiry");
    // No cost recorded is said in words, never shown as 0.
    await expect(rows.filter({ hasText: "Amoxicillin" })).toContainText("No cost recorded");
    await expect(page.getByTestId("stock-valuation-note")).toHaveText("Valued at each batch’s landed cost (rule to be confirmed).");
  });

  test("search needs two letters, then narrows the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openStock(page);
    const search = page.getByTestId("stock-search");
    await search.fill("p");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await expect(page.getByTestId("stock-list").locator("li")).toHaveCount(5);
    await search.fill("vitamin");
    await expect(page.getByTestId("stock-list").locator("li")).toHaveCount(1);
    await expect(page.getByTestId("stock-list")).toContainText("Demo Vitamin D3 Capsule");
    await search.fill("zzzz");
    await expect(page.getByText("No medicines match.")).toBeVisible();
    // Esc clears the box and the list comes back.
    await search.press("Escape");
    await expect(page.getByTestId("stock-list").locator("li")).toHaveCount(5);
  });

  test("the view filter shows near-expiry and expired stock, and a dashboard link opens it", async ({ page }) => {
    await signUpThroughForm(page);
    await openStock(page);
    await page.getByRole("radio", { name: "Near expiry" }).click();
    const rows = page.getByTestId("stock-list").locator("li");
    await expect(rows).toHaveCount(2);
    await page.getByRole("radio", { name: "Expired" }).click();
    await expect(rows).toHaveCount(2);
    await expect(page.getByTestId("stock-list")).toContainText("Cetirizine 10 mg Tablet");
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rows).toHaveCount(5);

    await openStock(page, "?view=EXPIRED");
    await expect(page.getByRole("radio", { name: "Expired" })).toBeChecked();
    await expect(page.getByTestId("stock-list").locator("li")).toHaveCount(2);
  });

  test("a medicine opens a drawer with its batches and movement history, Esc closes it", async ({ page }) => {
    await signUpThroughForm(page);
    await openStock(page);
    await page.getByRole("button", { name: /Paracetamol 500 mg Tablet/ }).click();
    const drawer = page.getByTestId("sheet");
    await expect(drawer.getByRole("heading", { name: "Paracetamol 500 mg Tablet" })).toBeVisible();

    const batches = drawer.getByTestId("stock-batch");
    await expect(batches).toHaveCount(4);
    await expect(batches.filter({ hasText: "PCM-X0" })).toContainText("Expired");
    await expect(batches.filter({ hasText: "PCM-B2" })).toContainText("Near expiry");
    await expect(batches.filter({ hasText: "PCM-A1" })).toContainText("₹180.00");
    await expect(drawer.getByText("Valued at each batch’s landed cost (rule to be confirmed).")).toBeVisible();

    await drawer.getByRole("tab", { name: "Movement history" }).click();
    const moves = drawer.getByTestId("stock-movement");
    await expect(moves.first()).toBeVisible();
    await expect(moves).toHaveCount(25);
    await expect(drawer.getByTestId("stock-movements")).toContainText("Purchase received");
    await expect(drawer.getByTestId("stock-movements")).toContainText("−1");
    await expect(drawer.getByTestId("stock-movements")).toContainText("Sale");
    await drawer.getByRole("button", { name: "Next", exact: true }).click();
    await expect(drawer.getByText("Showing 26–37 of 37")).toBeVisible();
    // Oldest last: the first purchase put 150 on the shelf.
    await expect(drawer.getByTestId("stock-movements")).toContainText("+150");

    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();
  });

  test("a batch with no cost says so", async ({ page }) => {
    await signUpThroughForm(page);
    await openStock(page);
    await page.getByRole("button", { name: /Amoxicillin 250 mg Capsule/ }).click();
    const batch = page.getByTestId("sheet").getByTestId("stock-batch");
    await expect(batch).toHaveCount(1);
    await expect(batch).toContainText("No cost recorded");
    await expect(batch).toContainText("Not recorded");
  });

  test("the list pages on the server", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "many"));
    await openStock(page);
    await expect(page.getByTestId("stock-list").locator("li")).toHaveCount(25);
    await expect(page.getByText("Showing 1–25 of 60")).toBeVisible();
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–50 of 60")).toBeVisible();
  });

  test("with nothing received yet the empty state is honest", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "empty"));
    await openStock(page);
    await expect(page.getByText("No stock yet. Stock appears here once purchases are received.")).toBeVisible();
    await expect(page.getByTestId("report-figures")).toContainText("₹0.00");
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "error"));
    await openStock(page);
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.stock"));
    await page.getByTestId("stock-retry").click();
    await expect(page.getByTestId("stock-list")).toBeVisible();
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
    await page.goto("/inventory/stock/");
    await expect(page.getByText("You don’t have permission to see stock.")).toBeVisible();
    await expect(page.getByTestId("stock-list")).toBeHidden();
  });

  test("the keyboard opens a medicine: Tab to a row, Enter opens the drawer", async ({ page }) => {
    await signUpThroughForm(page);
    await openStock(page);
    const row = page.getByRole("button", { name: /Amoxicillin 250 mg Capsule/ });
    await row.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("sheet").getByRole("heading", { name: "Amoxicillin 250 mg Capsule" })).toBeVisible();
  });
});
