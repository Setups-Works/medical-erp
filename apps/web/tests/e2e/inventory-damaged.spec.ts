import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Damage management (MKT-04) on the MSW mocks: the damaged batches with what a breakage claim already covers, the
 * figures, search, branch and "Not yet claimed" filters, the actions that open the damage return, the supplier claims
 * and a write-off, the empty and error states and the no-permission notice. Runs on the counter-pc and phone projects.
 */
async function openDamaged(page: Page) {
  await page.goto("/inventory/damaged/");
  await expect(page.getByRole("heading", { level: 1, name: "Damage management" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("damaged-list").locator("li");

test.describe("damage management", () => {
  test("lists the damaged batches with claim cover and the figures", async ({ page }) => {
    await signUpThroughForm(page);
    await openDamaged(page);
    await expect(rows(page)).toHaveCount(3);
    await expect(rows(page).first()).toContainText("PCM-B2");
    await expect(rows(page).first()).toContainText("Not claimed");
    await expect(rows(page).nth(1)).toContainText("AMX-01");
    await expect(rows(page).nth(1)).toContainText("Fully claimed");
    await expect(rows(page).nth(1)).toContainText("No cost recorded");
    await expect(rows(page).nth(2)).toContainText("CET-77");
    await expect(rows(page).nth(2)).toContainText("1 left to claim");
    const figures = page.getByTestId("report-figures");
    await expect(figures).toContainText("Damaged batches");
    await expect(figures).toContainText("Left to claim");
    await expect(figures).toContainText("₹8.80");
    await expect(page.getByTestId("damaged-note")).toContainText("destroyed is not built yet");
  });

  test("search narrows the list and needs two letters", async ({ page }) => {
    await signUpThroughForm(page);
    await openDamaged(page);
    const search = page.getByTestId("damaged-search");
    await search.fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("amx");
    await expect(rows(page)).toHaveCount(1);
    await search.fill("zzzz");
    await expect(page.getByText("No batches match.")).toBeVisible();
    await search.press("Escape");
    await expect(rows(page)).toHaveCount(3);
  });

  test("Not yet claimed hides the fully claimed batch", async ({ page }) => {
    await signUpThroughForm(page);
    await openDamaged(page);
    await page.getByRole("radio", { name: "Not yet claimed" }).click();
    await expect(rows(page)).toHaveCount(2);
    await expect(page.getByTestId("damaged-list")).not.toContainText("AMX-01");
    await page.getByRole("radio", { name: "All", exact: true }).click();
    await expect(rows(page)).toHaveCount(3);
  });

  test("the branch filter narrows the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openDamaged(page);
    await page.getByLabel("Branch").click();
    await page.getByRole("option", { name: "Second shop" }).click();
    await expect(page.getByText("No batches match.")).toBeVisible();
  });

  test("the owner can claim, open the claims or write off", async ({ page }) => {
    await signUpThroughForm(page);
    await openDamaged(page);
    await page.getByTestId("damaged-return").click();
    await expect(page).toHaveURL(/\/purchase\/returns\/new\/\?type=damage/);
    await openDamaged(page);
    await page.getByTestId("damaged-claims").click();
    await expect(page).toHaveURL(/\/purchase\/claims\/$/);
    await openDamaged(page);
    await page.getByTestId("damaged-writeoff").click();
    await expect(page).toHaveURL(/\/inventory\/adjustments\/new\/$/);
  });

  test("with nothing damaged the empty state says so", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.stock", "empty"));
    await openDamaged(page);
    await expect(page.getByText("No damaged stock. Stock written off with the damage reason appears here once it is approved.")).toBeVisible();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.damaged", "error"));
    await openDamaged(page);
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.damaged"));
    await page.getByTestId("damaged-retry").click();
    await expect(page.getByTestId("damaged-list")).toBeVisible();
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
    await openDamaged(page);
    await expect(page.getByText("You don’t have permission to see damaged stock.")).toBeVisible();
    await expect(page.getByTestId("damaged-list")).toBeHidden();
  });
});
