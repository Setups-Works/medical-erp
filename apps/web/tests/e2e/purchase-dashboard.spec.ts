import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Purchase dashboard happy path (PUR-12) on the MSW mocks: open orders and pending lines show their counts; the other
 * two tiles say where to look. Someone without the permission gets the friendly notice. Runs on the counter-pc
 * and phone projects.
 */
test.describe("purchase dashboard", () => {
  test("owner sees four tiles: order figures are live, payables and price changes say where to look", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase dashboard" })).toBeVisible();

    const tiles = page.getByTestId("purchase-tiles").locator("li");
    await expect(tiles).toHaveCount(4);
    for (const title of ["Open purchase orders", "Pending goods received", "Payables due", "Price changes"]) {
      await expect(page.getByRole("heading", { level: 2, name: title })).toBeVisible();
    }
    await expect(page.getByTestId("tile-unavailable")).toHaveCount(2);
    await expect(page.getByTestId("tile-unavailable").first()).toHaveText("Not available yet");
    await expect(page.getByTestId("tile-PAYABLES_DUE")).toContainText("Open a supplier");
    await expect(page.getByTestId("tile-PRICE_CHANGES")).toContainText("Price analysis");
    await expect(page.getByTestId("tile-value")).toHaveCount(2);
  });

  test("the keyboard reaches a control on the page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/");
    await expect(page.getByTestId("purchase-dashboard")).toBeVisible();
    await page.keyboard.press("Tab");
    const focused = await page.evaluate(() => document.activeElement?.tagName ?? "BODY");
    expect(focused).not.toBe("BODY");
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.purchase", "error"));
    await page.goto("/purchase/");
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByText("Couldn’t load the purchase dashboard.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.purchase"));
    await page.getByTestId("purchase-retry").click();
    await expect(page.getByTestId("purchase-tiles")).toBeVisible();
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
    await page.goto("/purchase/");
    await expect(page.getByText("You don’t have permission to see the purchase dashboard.")).toBeVisible();
    await expect(page.getByTestId("purchase-tiles")).toBeHidden();
  });
});
