import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Inventory dashboard happy path (DSH-04) on the MSW mocks: stock value and the expiry counts have values and link to the
 * stock overview; the other tiles are "Not available yet" with the server's reason. Runs on the counter-pc and phone projects.
 */
test.describe("inventory dashboard", () => {
  test("owner sees six tiles: four with values, two not available yet, none showing 0", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/inventory/");
    await expect(page.getByRole("heading", { level: 1, name: "Inventory dashboard" })).toBeVisible();

    const tiles = page.getByTestId("inventory-tiles").locator("li");
    await expect(tiles).toHaveCount(6);
    for (const title of ["Stock value", "Low stock", "Near expiry", "Expired", "Dead stock", "Pending GRNs"]) {
      await expect(tiles.getByRole("heading", { level: 2, name: title })).toBeVisible();
    }
    // Stock value is money in rupees; the expiry tiles count batches; Low stock counts medicines at or below their reorder level.
    await expect(page.getByTestId("tile-STOCK_VALUE").getByTestId("tile-value")).toHaveText("₹2,009.13");
    await expect(page.getByTestId("tile-NEAR_EXPIRY").getByTestId("tile-value")).toHaveText("2");
    await expect(page.getByTestId("tile-NEAR_EXPIRY")).toContainText("batches");
    await expect(page.getByTestId("tile-EXPIRED").getByTestId("tile-value")).toHaveText("2");

    // The rest say they are not available yet, with the server's reason.
    await expect(page.getByTestId("tile-LOW_STOCK").getByTestId("tile-value")).toHaveText("4");
    await expect(page.getByTestId("tile-LOW_STOCK")).toContainText("medicines at or below their reorder level");
    await expect(page.getByTestId("tile-unavailable")).toHaveCount(2);
    await expect(page.getByTestId("tile-unavailable").first()).toHaveText("Not available yet");
    await expect(page.getByTestId("tile-DEAD_STOCK")).toContainText("no-movement days are to be confirmed");
    await expect(page.getByTestId("tile-PENDING_GRNS")).toContainText("Needs purchase receipts");
  });

  test("the value tiles lead to the stock overview", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/inventory/");
    await page.getByTestId("tile-link-EXPIRED").click();
    await expect(page).toHaveURL(/\/inventory\/stock\/\?view=EXPIRED$/);
    await expect(page.getByRole("radio", { name: "Expired" })).toBeChecked();
    await expect(page.getByTestId("stock-list").locator("li")).toHaveCount(2);
  });

  test("the Low stock tile leads to the Low stock page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/inventory/");
    await page.getByTestId("tile-link-LOW_STOCK").click();
    await expect(page).toHaveURL(/\/inventory\/low-stock\/$/);
    await expect(page.getByRole("heading", { level: 1, name: "Low stock" })).toBeVisible();
    await expect(page.getByTestId("low-list").locator("li")).toHaveCount(4);
  });

  test("the keyboard reaches a control on the page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/inventory/");
    await expect(page.getByTestId("inventory-dashboard")).toBeVisible();
    await page.keyboard.press("Tab");
    const focused = await page.evaluate(() => document.activeElement?.tagName ?? "BODY");
    expect(focused).not.toBe("BODY");
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.inventory", "error"));
    await page.goto("/dashboard/inventory/");
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByText("Couldn’t load the inventory dashboard.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.inventory"));
    await page.getByTestId("inventory-retry").click();
    await expect(page.getByTestId("inventory-tiles")).toBeVisible();
  });
});
