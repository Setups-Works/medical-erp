import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /dashboard (RPT-01, DSH-01, DSH-08, ANX-05) and command search (NAV-02, Ctrl+K) on the MSW mocks: the owner's widgets in
 * their groups with figures, the highlights in plain words, empty and error states, and the search box opening with
 * Ctrl+K, finding a screen and opening it with the keyboard. Fake data only; the mock library is in lib/mocks/handlers.ts.
 */
async function openHome(page: Page, switches?: string) {
  await signUpThroughForm(page);
  if (switches) await page.evaluate((v) => sessionStorage.setItem("meno.mock.home", v), switches);
  await page.evaluate(() => sessionStorage.setItem("meno.landed", "1"));
  await page.goto("/dashboard/");
  await expect(page.getByTestId("dashboard")).toBeVisible();
}

test.describe("home dashboard", () => {
  test("shows the widget groups with figures and the highlights", async ({ page }) => {
    await openHome(page);
    await expect(page.getByTestId("tile-TODAY_SALES")).toContainText("18,450.00");
    await expect(page.getByTestId("tile-INVOICES")).toContainText("42");
    await expect(page.getByTestId("tile-FAST_MOVING")).toContainText("Paracetamol 500");
    await expect(page.getByTestId("group-Stock")).toBeVisible();
    await expect(page.getByTestId("insight-SALES_TREND")).toContainText("down 32.5%");
    await expect(page.getByTestId("insight-ITEM_TREND")).toContainText("Sales of Paracetamol 500 are down 41.0%");
  });

  test("an empty day shows zeros and no highlights", async ({ page }) => {
    await openHome(page, "empty");
    await expect(page.getByTestId("tile-TODAY_SALES")).toContainText("0.00");
    await expect(page.getByTestId("tile-FAST_MOVING")).toContainText("Nothing yet");
    await expect(page.getByTestId("dashboard-insights")).toBeHidden();
  });

  test("a server error offers a retry", async ({ page }) => {
    await openHome(page, "error");
    await expect(page.getByRole("button", { name: "Try again" })).toBeVisible();
  });

  test("Ctrl+K opens command search, finds a screen and opens it from the keyboard", async ({ page }) => {
    await openHome(page);
    await page.keyboard.press("Control+k");
    await expect(page.getByTestId("command-palette")).toBeVisible();
    await expect(page.getByTestId("command-input")).toBeFocused();
    await page.getByTestId("command-input").fill("number series");
    await expect(page.getByRole("option", { name: /Number Series/i })).toBeVisible();
    await page.keyboard.press("Enter");
    await expect(page).toHaveURL(/\/admin\/number-series\//);
    await page.getByTestId("search-button").click();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("command-palette")).toBeHidden();
  });
});
