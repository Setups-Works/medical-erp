import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Replacement management (RET-07, /returns/replacements) on the MSW mocks: promise replacement goods for a customer's
 * returned line, record the invoice they went out on until it is fulfilled, and cancel a promise. Synthetic data.
 */
test.describe("Replacements", () => {
  test("promises a replacement, limits it to what was returned and fulfils it from an invoice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/returns/replacements/");
    await expect(page.getByTestId("rpl-note")).toContainText("A return is either replaced or credited");
    await expect(page.getByTestId("rpl-list")).toContainText("RPL/26-27/000001");

    await page.getByTestId("rpl-new").click();
    await page.getByTestId("rpl-customer-picker-search").fill("Demo");
    await page.getByTestId("rpl-customer-picker-results").getByRole("button", { name: /Demo Regular Customer/ }).click();
    await expect(page.getByTestId("rpl-return-lines")).toContainText("left to replace 6");
    await page.getByTestId("rpl-qty").fill("7");
    await expect(page.getByText("At most 6.")).toBeVisible();
    await page.getByTestId("rpl-create").click();
    await expect(page.getByText("Check the highlighted fields.")).toBeVisible();
    await page.getByTestId("rpl-qty").fill("6");
    await page.getByTestId("rpl-create").click();
    await expect(page.getByText(/Replacement RPL\/26-27\/000002 saved/)).toBeVisible();

    // The drawer opens on the new one: record a supply that is more than the invoice has, then fulfil it in two steps.
    await expect(page.getByTestId("rpl-drawer")).toContainText("Nothing supplied yet.");
    await page.getByTestId("rpl-supply").click();
    await page.getByTestId("rpl-invoice-pick").first().check();
    await page.getByTestId("rpl-supply-qty").fill("5");
    await page.getByTestId("rpl-supply-submit").click();
    await expect(page.getByText(/only 4 of Paracetamol 500/i)).toBeVisible();
    await page.getByTestId("rpl-supply-qty").fill("4");
    await page.getByTestId("rpl-supply-submit").click();
    await expect(page.getByTestId("rpl-supplies")).toContainText("4 × Paracetamol 500 on invoice INV/26-27/000020");
    await expect(page.getByTestId("rpl-cancel")).toHaveCount(0);
  });

  test("cancels an open promise with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/returns/replacements/");
    await page.getByTestId("rpl-open").first().click();
    await page.getByTestId("rpl-cancel").click();
    await page.getByTestId("rpl-cancel-submit").click();
    await expect(page.getByText("Give a reason.").first()).toBeVisible();
    await page.getByTestId("rpl-reason").fill("Credit note instead");
    await page.getByTestId("rpl-cancel-submit").click();
    await expect(page.getByText(/Replacement RPL\/26-27\/000001 cancelled/)).toBeVisible();
    await page.keyboard.press("Escape");
    await page.getByRole("radio", { name: "Cancelled" }).click();
    await expect(page.getByTestId("rpl-list")).toContainText("RPL/26-27/000001");
  });
});
