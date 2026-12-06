import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Retail dashboard happy path (DSH-02) on the MSW mocks: today every tile is "Not available yet" with the server's
 * reason and no tile shows a number. A billing operator, one of the four roles on the page, sees it too (the 403 notice is covered by the backend test). Runs on the counter-pc
 * and phone projects.
 */
test.describe("retail dashboard", () => {
  test("owner sees five tiles, each not available yet, none showing 0", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/retail/");
    await expect(page.getByRole("heading", { level: 1, name: "Retail dashboard" })).toBeVisible();

    const tiles = page.getByTestId("retail-tiles").locator("li");
    await expect(tiles).toHaveCount(5);
    for (const title of ["Counter sales", "Bills today", "Collections by mode", "Returns", "Top items"]) {
      await expect(page.getByRole("heading", { level: 2, name: title })).toBeVisible();
    }
    await expect(page.getByTestId("tile-unavailable")).toHaveCount(5);
    await expect(page.getByTestId("tile-unavailable").first()).toHaveText("Not available yet");
    await expect(page.getByTestId("tile-COUNTER_SALES")).toContainText("Needs counter bills");
    await expect(page.getByTestId("tile-COLLECTIONS_BY_MODE")).toContainText("payment modes");
    await expect(page.getByTestId("tile-value")).toHaveCount(0);
  });

  test("the keyboard reaches a control on the page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/retail/");
    await expect(page.getByTestId("retail-dashboard")).toBeVisible();
    await page.keyboard.press("Tab");
    const focused = await page.evaluate(() => document.activeElement?.tagName ?? "BODY");
    expect(focused).not.toBe("BODY");
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.retail", "error"));
    await page.goto("/dashboard/retail/");
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByText("Couldn’t load the retail dashboard.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.retail"));
    await page.getByTestId("retail-retry").click();
    await expect(page.getByTestId("retail-tiles")).toBeVisible();
  });

  test("a billing operator (OW BM PH BO) sees the dashboard too", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/dashboard/retail/");
    await expect(page.getByTestId("retail-tiles").locator("li")).toHaveCount(5);
    await expect(page.getByText("You don’t have permission to see the retail dashboard.")).toBeHidden();
  });
});
