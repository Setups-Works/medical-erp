import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Retail dashboard happy path (DSH-02) on the MSW mocks: today's five tiles with their payment modes and best sellers.
 * A billing operator, one of the four roles on the page, sees it too (the 403 notice is covered by the backend test).
 * Runs on the counter-pc and phone projects.
 */
test.describe("retail dashboard", () => {
  test("owner sees today's five figures", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/retail/");
    await expect(page.getByRole("heading", { level: 1, name: "Retail dashboard" })).toBeVisible();

    await expect(page.getByTestId("retail-tiles").getByRole("heading", { level: 2 })).toHaveCount(5);
    await expect(page.getByTestId("tile-COUNTER_SALES")).toContainText("18,450.00");
    await expect(page.getByTestId("tile-COUNTER_SALES")).toContainText("42 bills");
    await expect(page.getByTestId("tile-COLLECTIONS_BY_MODE").getByTestId("tile-parts")).toContainText("UPI");
    await expect(page.getByTestId("tile-RETURNS")).toContainText("1 return");
    await expect(page.getByTestId("tile-TOP_ITEMS")).toContainText("Paracetamol 500");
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
    await expect(page.getByTestId("retail-tiles").getByRole("heading", { level: 2 })).toHaveCount(5);
    await expect(page.getByText("You don’t have permission to see the retail dashboard.")).toBeHidden();
  });
});
