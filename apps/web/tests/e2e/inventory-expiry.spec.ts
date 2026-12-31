import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Expiry dashboard happy path (INV-05) on the MSW mocks: window tabs with counts from the API's summary, the batch table in
 * words, search, paging, the actions that open their pages, honest empty states, the link to the Stock overview and the
 * no-permission notice. Runs on the counter-pc and phone projects.
 */
async function openExpiry(page: Page) {
  await page.goto("/inventory/expiry/");
  await expect(page.getByRole("heading", { level: 1, name: "Expiry dashboard" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("expiry-list").locator("li");

test.describe("expiry dashboard", () => {
  test("windows come from the API with counts, and an empty window says so", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpiry(page);
    for (const name of ["Next 30 days (0)", "Next 60 days (2)", "Next 90 days (2)", "Expired (2)"]) await expect(page.getByRole("radio", { name })).toBeVisible();
    await expect(page.getByRole("radio", { name: "Next 30 days (0)" })).toBeChecked();
    await expect(page.getByText("Nothing expires in the next 30 days.")).toBeVisible();
    await expect(page.getByTestId("expiry-window-note")).toContainText("expire within 30 days");
  });

  test("a window lists its batches with the expiry in words, quantity and value", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpiry(page);
    await page.getByRole("radio", { name: /Next 60 days/ }).click();
    await expect(rows(page)).toHaveCount(2);
    const paracetamol = rows(page).filter({ hasText: "Paracetamol 500 mg Tablet" });
    await expect(paracetamol).toContainText("PCM-B2");
    await expect(paracetamol).toContainText("Expires in 45 days");
    await expect(paracetamol).toContainText("₹56.00");
    await expect(page.getByTestId("report-figures")).toContainText("Batches");

    await page.getByRole("radio", { name: /Expired/ }).click();
    await expect(rows(page)).toHaveCount(2);
    await expect(rows(page).filter({ hasText: "PCM-X0" })).toContainText("Expired");
    await expect(page.getByTestId("expiry-window-note")).toContainText("past their expiry date");
  });

  test("batches with no cost say so, and a batch due today is worded", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.expiry", "soon"));
    await openExpiry(page);
    await expect(page.getByRole("radio", { name: "Next 30 days (2)" })).toBeChecked();
    await expect(rows(page)).toHaveCount(2);
    await expect(rows(page).filter({ hasText: "AMX-02" })).toContainText("No cost recorded");
    await expect(rows(page).filter({ hasText: "AMX-02" })).toContainText("Expires in 12 days");
    await expect(rows(page).filter({ hasText: "CSY-13" })).toContainText("Expires today");
  });

  test("search needs two letters and narrows the list; the window choice works with arrow keys", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpiry(page);
    await page.getByRole("radio", { name: /Next 60 days/ }).click();
    const search = page.getByTestId("expiry-search");
    await search.fill("c");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("cough");
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("Sample Cough Syrup 100 ml");
    await search.fill("zzzz");
    await expect(page.getByText("No batches match.")).toBeVisible();
    await search.press("Escape");
    await expect(rows(page)).toHaveCount(2);

    await page.getByRole("radio", { name: /Next 60 days/ }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("radio", { name: /Next 90 days/ })).toBeChecked();
  });

  test("each action opens the page that does it", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpiry(page);
    const actions = page.getByTestId("expiry-actions");
    for (const [key, label] of [["RETURN_TO_SUPPLIER", "Return to supplier"], ["DISCOUNT", "Discount"], ["TRANSFER", "Transfer"]] as const) {
      const row = page.getByTestId(`expiry-action-${key}`);
      await expect(row.getByRole("button", { name: label })).toBeEnabled();
    }
    await expect(actions).toContainText("Make a purchase return");
    await actions.getByRole("button", { name: "Transfer" }).click();
    await expect(page).toHaveURL(/\/inventory\/transfers\//);
  });

  test("a medicine links to the Stock overview, searched for it", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpiry(page);
    await page.getByRole("radio", { name: /Next 60 days/ }).click();
    await rows(page).filter({ hasText: "Sample Cough Syrup" }).getByTestId("expiry-item-link").click();
    await expect(page).toHaveURL(/\/inventory\/stock\/\?q=MED-004/);
    await expect(page.getByTestId("stock-search")).toHaveValue("MED-004");
    await expect(page.getByTestId("stock-list").locator("li")).toHaveCount(1);
  });

  test("the list pages on the server", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.expiry", "many"));
    await openExpiry(page);
    await expect(rows(page)).toHaveCount(25);
    await expect(page.getByText("Showing 1–25 of 60")).toBeVisible();
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–50 of 60")).toBeVisible();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.expiry", "error"));
    await openExpiry(page);
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.expiry"));
    await page.getByTestId("expiry-retry").click();
    await expect(page.getByText("Nothing expires in the next 30 days.")).toBeVisible();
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
    await page.goto("/inventory/expiry/");
    await expect(page.getByText("You don’t have permission to see stock.")).toBeVisible();
    await expect(page.getByTestId("expiry-list")).toBeHidden();
  });
});
