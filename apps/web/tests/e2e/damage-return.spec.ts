import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Damage return (RET-04, MKT-04, /purchase/returns/new?type=damage) on the MSW mocks: the purchase return form with the
 * reason locked to the API's "breakage" option and any batch with stock listed (not only expired ones). The damaged-stock
 * bucket (MKT-04) and posting are not built, and the page says so.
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

    await expect(page.getByTestId("prn-damage-note")).toContainText("damaged-stock bucket is not built yet");
    await expect(page.getByTestId("prn-damage-note").getByRole("link", { name: "Supplier claims" })).toHaveAttribute("href", "/purchase/claims/");
    await expect(page.getByTestId("prn-expiry-note")).toHaveCount(0);

    // Not limited to expired batches: search a medicine and an in-date batch is offered.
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
