import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Batch stock happy path (INV-01) on the MSW mocks: every batch earliest expiry first with MRP, cost and value, search by
 * batch no, the view / branch / status filters, a batch opening its medicine's drawer, the honest empty state, the
 * error state, the no-permission notice, paging and the keyboard. Runs on the counter-pc and phone projects.
 */
async function openBatches(page: Page, query = "") {
  await page.goto(`/inventory/batches/${query}`);
  await expect(page.getByRole("heading", { level: 1, name: "Batch stock" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("batch-list").locator("li");

test.describe("batch stock", () => {
  test("owner sees every batch, earliest expiry first, with cost, value and totals", async ({ page }) => {
    await signUpThroughForm(page);
    await openBatches(page);
    await expect(rows(page)).toHaveCount(8);
    await expect(rows(page).first()).toContainText("CET-77");
    await expect(rows(page).first()).toContainText("Expired");
    await expect(rows(page).first()).toContainText("Second shop");

    const figures = page.getByTestId("report-figures");
    await expect(figures).toContainText("₹2,009.13");
    await expect(figures).toContainText("477.5");
    await expect(figures.getByText("Batches")).toBeVisible();

    const fresh = rows(page).filter({ hasText: "PCM-A1" });
    await expect(fresh).toContainText("Paracetamol 500 mg Tablet");
    await expect(fresh).toContainText("120");
    await expect(fresh).toContainText("₹180.00");
    await expect(fresh).toContainText("₹2.50");
    // No cost recorded is said in words, never shown as 0; a blocked batch is flagged.
    await expect(rows(page).filter({ hasText: "AMX-01" })).toContainText("No cost recorded");
    await expect(rows(page).filter({ hasText: "CSY-12" })).toContainText("Blocked");
    await expect(page.getByTestId("batch-valuation-note")).toHaveText("Valued at each batch’s landed cost, else its purchase rate (rule to be confirmed).");
  });

  test("search finds a batch by its number, and needs two letters", async ({ page }) => {
    await signUpThroughForm(page);
    await openBatches(page);
    const search = page.getByTestId("batch-search");
    await search.fill("p");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("pcm-b2");
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("Near expiry");
    await search.fill("zzzz");
    await expect(page.getByText("No batches match.")).toBeVisible();
    await search.press("Escape");
    await expect(rows(page)).toHaveCount(8);
  });

  test("the view, branch and status filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openBatches(page);
    await page.getByRole("radio", { name: "In stock" }).click();
    await expect(rows(page)).toHaveCount(7);
    await page.getByRole("radio", { name: "Near expiry" }).click();
    await expect(rows(page)).toHaveCount(2);
    await page.getByRole("radio", { name: "All" }).click();

    await page.getByLabel("Branch").click();
    await page.getByRole("option", { name: "Second shop" }).click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("CET-77");
    await page.getByLabel("Branch").click();
    await page.getByRole("option", { name: "All branches" }).click();

    await page.getByLabel("Status").click();
    await page.getByRole("option", { name: "Blocked" }).click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("CSY-12");

    await openBatches(page, "?view=EXPIRED");
    await expect(page.getByRole("radio", { name: "Expired" })).toBeChecked();
    await expect(rows(page)).toHaveCount(2);
  });

  test("a batch opens its medicine's drawer from the keyboard, Esc closes it", async ({ page }) => {
    await signUpThroughForm(page);
    await openBatches(page);
    const row = page.getByRole("button", { name: /AMX-01/ });
    await row.focus();
    await page.keyboard.press("Enter");
    const drawer = page.getByTestId("sheet");
    await expect(drawer.getByRole("heading", { name: "Amoxicillin 250 mg Capsule" })).toBeVisible();
    await expect(drawer.getByTestId("stock-batch")).toHaveCount(1);
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();
  });

  test("the list pages on the server", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "many"));
    await openBatches(page);
    await expect(rows(page)).toHaveCount(25);
    await expect(page.getByText("Showing 1–25 of 60")).toBeVisible();
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–50 of 60")).toBeVisible();
  });

  test("with nothing received yet the empty state is honest", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "empty"));
    await openBatches(page);
    await expect(page.getByText("No batches yet. Batches appear here once purchases are received.")).toBeVisible();
    await expect(page.getByTestId("report-figures")).toContainText("₹0.00");
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "error"));
    await openBatches(page);
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.stock"));
    await page.getByTestId("batch-retry").click();
    await expect(page.getByTestId("batch-list")).toBeVisible();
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
    await page.goto("/inventory/batches/");
    await expect(page.getByText("You don’t have permission to see stock.")).toBeVisible();
    await expect(page.getByTestId("batch-list")).toBeHidden();
  });
});
