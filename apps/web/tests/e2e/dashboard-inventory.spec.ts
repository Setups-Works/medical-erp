import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Inventory dashboard happy path (DSH-04) on the MSW mocks: today every tile is "Not available yet" with the server's
 * reason and no tile shows a number. Runs on the counter-pc and phone projects.
 */
test.describe("inventory dashboard", () => {
  test("owner sees six tiles, each not available yet, none showing 0", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/inventory/");
    await expect(page.getByRole("heading", { level: 1, name: "Inventory dashboard" })).toBeVisible();
    await expect(page.getByText("Figures appear here once batches, the stock ledger")).toBeVisible();

    const tiles = page.getByTestId("inventory-tiles").locator("li");
    await expect(tiles).toHaveCount(6);
    for (const title of ["Stock value", "Low stock", "Near expiry", "Expired", "Dead stock", "Pending GRNs"]) {
      await expect(page.getByRole("heading", { level: 2, name: title })).toBeVisible();
    }
    await expect(page.getByTestId("tile-unavailable")).toHaveCount(6);
    await expect(page.getByTestId("tile-unavailable").first()).toHaveText("Not available yet");
    await expect(page.getByTestId("tile-STOCK_VALUE")).toContainText("Needs batches and the stock ledger");
    await expect(page.getByTestId("tile-NEAR_EXPIRY")).toContainText("near-expiry window is to be confirmed");
    // Nothing is shown as a number.
    await expect(page.getByTestId("tile-value")).toHaveCount(0);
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
