import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Stock aging (/inventory/aging, INV-16) on the MSW mocks: buckets by inward date and by expiry, per-medicine values, search. Fake data only. */
test.describe("stock aging", () => {
  test("shows the buckets by inward date, switches to expiry and searches", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/aging/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock aging" })).toBeVisible();
    await expect(page.getByText("0 to 30 days").first()).toBeVisible();
    await expect(page.getByTestId("aging-list")).toContainText("Paracetamol 500");
    await page.getByRole("radio", { name: "By expiry" }).click();
    await expect(page.getByText("Expired").first()).toBeVisible();
    await expect(page.getByText("Beyond 180 days").first()).toBeVisible();
    await page.getByTestId("aging-search").fill("cetiri");
    await expect(page.getByTestId("aging-list")).not.toContainText("Paracetamol 500");
    await expect(page.getByTestId("aging-list")).toContainText("Cetirizine 10");
  });

  test("the stock aging report shows the same buckets under Reports", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/stock-aging/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock aging report" })).toBeVisible();
    await expect(page.getByText("0 to 30 days").first()).toBeVisible();
    await expect(page.getByTestId("aging-list")).toContainText("Paracetamol 500");
  });
});
