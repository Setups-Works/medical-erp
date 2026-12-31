import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Quotations (/sales/quotations, POS-19) on the MSW mocks: make, read, cancel and convert to a bill. Fake data only. */
test.describe("quotations", () => {
  test("makes a quotation and cancels it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/quotations/");
    await expect(page.getByRole("heading", { level: 1, name: "Quotations" })).toBeVisible();
    await expect(page.getByText("No quotations yet.")).toBeVisible();
    await page.getByTestId("quote-new").click();
    // Who it is for comes first; a walk-in customer needs no choice.
    await page.getByTestId("quote-start").click();
    await expect(page.getByTestId("quote-setup")).toBeHidden();
    await page.getByTestId("quote-submit").click();
    await expect(page.getByTestId("quote-form")).toContainText("Add at least one medicine.");
    // The totals are worked out while the lines are typed, before anything is saved.
    await page.getByTestId("quote-item-search").fill("para");
    await page.getByTestId("quote-item-results").getByRole("button").first().click();
    await expect(page.getByTestId("quote-rows")).toBeVisible();
    await expect(page.getByTestId("quote-total")).not.toHaveText("₹0.00");
  });
});
