import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Batch details (INV-01, INV-02, INV-20) on the MSW mocks: the way in from Batch stock, facts and history, block /
 * recall / release with a reason, the same batch in another branch, a missing batch and the no-permission notice.
 * Runs on the counter-pc and phone projects.
 */
const id = (n: number) => `00000000-0000-4000-8000-0000000d${String(n).padStart(4, "0")}`;

async function openBatch(page: Page, batchId: string) {
  await page.goto(`/inventory/batches/detail/?id=${batchId}`);
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
}

test.describe("batch details", () => {
  test("opens from batch stock and shows the batch and its history", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/batches/");
    await page.getByTestId("batch-list").locator("li").filter({ hasText: "PCM-A1" }).getByRole("button").click();
    await page.getByTestId("stock-batch").filter({ hasText: "PCM-A1" }).getByTestId("stock-batch-link").click();
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Batch PCM-A1");
    const facts = page.getByTestId("batch-facts");
    await expect(facts).toContainText("120");
    await expect(facts).toContainText("₹180.00");
    await expect(facts).toContainText("₹2.50");
    // 1 receipt and 30 sales, 25 to a page
    await expect(page.getByTestId("batch-movement")).toHaveCount(25);
    await expect(page.getByText("Showing 1–25 of 31")).toBeVisible();
    await expect(page.getByTestId("batch-not-built")).toContainText("See who bought it");
    await page.getByTestId("batch-back").click();
    await expect(page.getByRole("heading", { level: 1, name: "Batch stock" })).toBeVisible();
  });

  test("owner blocks, recalls and releases a batch with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await openBatch(page, id(201));
    await page.getByTestId("batch-move-BLOCKED").click();
    await expect(page.getByText("Give a reason of at least 3 characters.")).toBeVisible();

    await page.getByTestId("batch-reason").fill("Seal broken");
    await page.getByTestId("batch-move-BLOCKED").click();
    await expect(page.getByText("This batch is blocked: Seal broken")).toBeVisible();
    await expect(page.getByTestId("batch-move-BLOCKED")).toBeHidden();

    await page.getByTestId("batch-reason").fill("Maker notice");
    await page.getByTestId("batch-move-RECALLED").click();
    await expect(page.getByText("This batch is recalled: Maker notice")).toBeVisible();
    await expect(page.getByTestId("batch-move-RECALLED")).toBeHidden();

    await page.getByTestId("batch-reason").fill("Notice withdrawn");
    await page.getByTestId("batch-move-ACTIVE").click();
    await expect(page.getByTestId("batch-move-BLOCKED")).toBeVisible();
    await expect(page.getByText(/^This batch is/)).toBeHidden();
  });

  test("changes the MRP and lists the packs to relabel", async ({ page }) => {
    await signUpThroughForm(page);
    await openBatch(page, id(201));
    const card = page.getByTestId("mrp-card");
    await page.getByTestId("mrp-save").click();
    await expect(card).toContainText("Enter a price with up to 2 decimals");
    await page.getByTestId("mrp-reason").fill("Company price list");
    await page.getByTestId("mrp-new").fill("9");
    await page.getByTestId("mrp-save").click();
    await expect(card).toContainText("higher than the one on the pack");
    await page.getByTestId("mrp-new").fill("7.25");
    await page.getByTestId("mrp-ptr").fill("8");
    await page.getByTestId("mrp-save").click();
    await expect(card).toContainText("The PTR can't be more than the MRP.");
    await page.getByTestId("mrp-ptr").fill("");
    await page.getByTestId("mrp-save").click();
    await expect(page.getByTestId("batch-facts")).toContainText("₹7.25");
    await expect(page.getByTestId("mrp-relabel")).toContainText("60");

    await page.getByTestId("batch-back").click();
    await expect(page.getByTestId("batch-list")).toContainText("7.25");
  });

  test("shows the same batch in another branch", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.batch", "twin"));
    await openBatch(page, id(201));
    await expect(page.getByTestId("batch-elsewhere")).toContainText("Second shop");
  });

  test("a batch that isn't there says so, and Esc goes back", async ({ page }) => {
    await signUpThroughForm(page);
    await openBatch(page, id(9999));
    await expect(page.getByTestId("batch-not-found")).toContainText("This batch doesn't exist.");
    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Batch stock" })).toBeVisible();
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
    await openBatch(page, id(201));
    await expect(page.getByText("You don’t have permission to see stock.")).toBeVisible();
    await expect(page.getByTestId("batch-facts")).toBeHidden();
  });
});
