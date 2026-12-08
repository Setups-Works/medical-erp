import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Batch recalls (INV-20) on the MSW mocks: the blocked and recalled batches with their reason, a recall showing up after
 * it is made on the batch, the filters, the empty and error states and the no-permission notice. Runs on the counter-pc
 * and phone projects.
 */
async function openRecalls(page: Page) {
  await page.goto("/inventory/recalls/");
  await expect(page.getByRole("heading", { level: 1, name: "Batch recalls" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("recall-list").locator("li");

test.describe("batch recalls", () => {
  test("lists what is blocked, and a row opens the batch where a recall is made", async ({ page }) => {
    await signUpThroughForm(page);
    await openRecalls(page);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("CSY-12");
    await expect(rows(page)).toContainText("Blocked");
    await expect(rows(page)).toContainText("Seal damaged in transit");
    await expect(page.getByTestId("report-figures")).toContainText("12.5");
    await expect(page.getByTestId("recall-not-built")).toContainText("who bought a batch");

    await rows(page).getByRole("button").click();
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Batch CSY-12");
    await page.getByTestId("batch-reason").fill("Maker notice");
    await page.getByTestId("batch-move-RECALLED").click();
    await expect(page.getByText("This batch is recalled: Maker notice")).toBeVisible();

    await openRecalls(page);
    await expect(rows(page)).toContainText("Recalled");
    await expect(rows(page)).toContainText("Maker notice");
  });

  test("the status and search filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openRecalls(page);
    await page.getByRole("radio", { name: "Recalled" }).click();
    await expect(page.getByText("No batches match.")).toBeVisible();
    await page.getByRole("radio", { name: "All", exact: true }).click();
    await page.getByTestId("recall-search").fill("csy");
    await expect(rows(page)).toHaveCount(1);
  });

  test("with nothing blocked the empty state says so", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "empty"));
    await openRecalls(page);
    await expect(page.getByText("No batch is blocked or recalled.")).toBeVisible();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "error"));
    await openRecalls(page);
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.stock"));
    await page.getByTestId("recall-retry").click();
    await expect(page.getByTestId("recall-list")).toBeVisible();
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
    await openRecalls(page);
    await expect(page.getByText("You don’t have permission to see stock.")).toBeVisible();
    await expect(page.getByTestId("recall-list")).toBeHidden();
  });
});
