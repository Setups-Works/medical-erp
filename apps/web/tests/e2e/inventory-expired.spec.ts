import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Expired stock (RPT-05) on the MSW mocks: the expired batches with how long ago, the figures, search and branch filters,
 * the actions that open the expiry return and a stock adjustment, the honest empty state, the error state and the
 * no-permission notice. Runs on the counter-pc and phone projects.
 */
async function openExpired(page: Page) {
  await page.goto("/inventory/expired/");
  await expect(page.getByRole("heading", { level: 1, name: "Expired stock" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("expired-list").locator("li");

test.describe("expired stock", () => {
  test("lists what is past its date, most overdue first, with the figures", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpired(page);
    await expect(rows(page)).toHaveCount(2);
    await expect(rows(page).first()).toContainText("Cetirizine 10 mg Tablet");
    await expect(rows(page).first()).toContainText("30 days past expiry");
    await expect(rows(page).nth(1)).toContainText("PCM-X0");
    await expect(rows(page).nth(1)).toContainText("10 days past expiry");
    const figures = page.getByTestId("report-figures");
    await expect(figures).toContainText("Expired batches");
    await expect(figures).toContainText("₹45.00");
    await expect(page.getByTestId("expired-not-built")).toContainText("expired stock by supplier");
  });

  test("search narrows the list and needs two letters", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpired(page);
    const search = page.getByTestId("expired-search");
    await search.fill("c");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("pcm");
    await expect(rows(page)).toHaveCount(1);
    await search.fill("zzzz");
    await expect(page.getByText("No batches match.")).toBeVisible();
    await search.press("Escape");
    await expect(rows(page)).toHaveCount(2);
  });

  test("the branch filter narrows the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpired(page);
    await page.getByLabel("Branch").click();
    await page.getByRole("option", { name: "Second shop" }).click();
    await expect(page.getByText("No batches match.")).toBeVisible();
  });

  test("the owner can start an expiry return or a write-off", async ({ page }) => {
    await signUpThroughForm(page);
    await openExpired(page);
    await page.getByTestId("expired-return").click();
    await expect(page).toHaveURL(/\/purchase\/returns\/new\/\?type=expiry/);
    await openExpired(page);
    await page.getByTestId("expired-writeoff").click();
    await expect(page).toHaveURL(/\/inventory\/adjustments\/new\/$/);
  });

  test("with no expired stock the empty state says so", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "empty"));
    await openExpired(page);
    await expect(page.getByText("No expired stock. Nothing on the shelves is past its date.")).toBeVisible();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.expiry", "error"));
    await openExpired(page);
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.expiry"));
    await page.getByTestId("expired-retry").click();
    await expect(page.getByTestId("expired-list")).toBeVisible();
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
    await openExpired(page);
    await expect(page.getByText("You don’t have permission to see stock.")).toBeVisible();
    await expect(page.getByTestId("expired-list")).toBeHidden();
  });
});
