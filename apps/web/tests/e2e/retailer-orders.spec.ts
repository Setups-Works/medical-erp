import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Retailer orders (/wholesale/retailer-orders, WHS-01 inbox) on the MSW mocks: the sales orders that came in by phone or WhatsApp. Fake data only. */
test.describe("retailer orders", () => {
  test("opens on the drafts to confirm, with a way-it-came-in filter", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/retailer-orders/");
    await expect(page.getByRole("heading", { level: 1, name: "Retailer orders" })).toBeVisible();
    await expect(page.getByTestId("inbox-source")).toBeVisible();
    await expect(page.getByText("Orders retailers have called or messaged in.")).toBeVisible();
  });
});
