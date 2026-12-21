import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Purchase payment (/finance/payments/new?type=supplier, ACC-02) on the MSW mocks: the supplier payment form opens at once and closing it returns to the list. */
test.describe("purchase payment entry", () => {
  test("opens the supplier payment form and returns to the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/payments/new/?type=supplier");
    await expect(page.getByRole("heading", { level: 1, name: "Record a supplier payment" })).toBeVisible();
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page).toHaveURL(/\/finance\/payments\/$/);
  });

  test("an unknown type asks what to record", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/payments/new/?type=other");
    await expect(page.getByText("Choose what to record")).toBeVisible();
  });
});
