import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Purchase payment (/finance/payments/new?type=supplier, ACC-02) on the MSW mocks: the supplier is asked for first and closing returns to the list. */
test.describe("purchase payment entry", () => {
  test("opens the supplier payment form and returns to the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/payments/new/?type=supplier");
    await expect(page.getByRole("dialog", { name: "Record payment" })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page).toHaveURL(/\/finance\/payments\/$/);
  });

  test("an unknown type asks what to record", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/payments/new/?type=other");
    await expect(page.getByText("Choose what to record")).toBeVisible();
  });
});
