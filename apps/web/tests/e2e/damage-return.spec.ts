import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Damage return (RET-04, MKT-04, /purchase/returns/new?type=damage) on the MSW mocks: the purchase return form with the
 * reason locked to the API's "breakage" option and any batch with stock listed (not only expired ones). The goods come from
 * damaged stock (MKT-04) or from the shelf.
 */
test.describe("damage return", () => {
  test("the damage variant locks the reason to breakage and lists batches with stock", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/returns/new/?type=damage");
    await expect(page.getByRole("heading", { level: 1, name: "Damage return" })).toBeVisible();
    await expect(page.getByText(/Broken or damaged batches go back to the supplier/)).toBeVisible();

    const reason = page.getByRole("combobox", { name: /Reason/ });
    await expect(reason).toBeDisabled();
    await expect(reason).toContainText("Breakage");

    await expect(page.getByTestId("prn-damage-note")).toContainText("returned by a customer");
    await expect(page.getByTestId("prn-damage-note").getByRole("link", { name: "Supplier claims" })).toHaveAttribute("href", "/purchase/claims/");
    await expect(page.getByTestId("prn-expiry-note")).toHaveCount(0);

    // Goods come from damaged stock first, never more than is there.
    await page.getByTestId("prn-damaged-picker-search").fill("PCM");
    await page.getByTestId("prn-damaged-picker-results").getByRole("button").first().click();
    await expect(page.getByTestId("prn-lines")).toContainText("5 damaged");

    // Still on the shelf: search a medicine and an in-date batch is offered. Changing the place clears the list.
    await page.getByRole("radio", { name: "Still on the shelf" }).click();
    await expect(page.getByTestId("prn-lines")).toHaveCount(0);
    await page.getByTestId("batch-search").fill("PCM");
    await expect(page.getByTestId("batch-results")).toContainText("PCM-A1");
  });

  test("fits at 375 px", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await signUpThroughForm(page);
    await page.goto("/purchase/returns/new/?type=damage");
    await expect(page.getByRole("heading", { level: 1, name: "Damage return" })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(1);
  });
});
