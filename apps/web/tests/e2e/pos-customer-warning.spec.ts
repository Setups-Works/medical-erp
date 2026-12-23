import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** POS billing: choosing a customer runs the sale check (PTY-15), on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("POS customer sale check", () => {
  test("a customer whose GSTIN was cancelled warns the counter, an active one does not, and walk-in clears it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/");
    const box = page.getByTestId("pos-customer");

    // The picker is folded away until it is asked for (F3 on the counter PC).
    await box.getByTestId("pos-customer-open").click();
    await page.getByTestId("pos-customer-picker-search").fill("placeholder");
    await page.getByTestId("pos-customer-picker-results").getByRole("button").first().click();
    await expect(box.getByTestId("pos-customer-name")).toContainText("Placeholder Chemists");
    await expect(box.getByTestId("pos-customer-warning")).toContainText("cancelled");

    await box.getByTestId("pos-customer-clear").click();
    await expect(box.getByTestId("pos-customer-warning")).toHaveCount(0);
    await box.getByTestId("pos-customer-open").click();
    await page.getByTestId("pos-customer-picker-search").fill("example");
    await page.getByTestId("pos-customer-picker-results").getByRole("button", { name: /Example Medicals/ }).click();
    await expect(box.getByTestId("pos-customer-name")).toContainText("Example Medicals");
    await expect(box.getByTestId("pos-customer-warning")).toHaveCount(0);
  });
});
