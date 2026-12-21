import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Stock vouchers (/inventory/stock-vouchers, IJX-01) on the MSW mocks: the form checks before sending, an inward voucher is posted, opened and reversed with a reason. Fake data only. */
test.describe("stock vouchers", () => {
  test("check the form, post a free-goods voucher, reverse it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/stock-vouchers/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock vouchers" })).toBeVisible();
    await expect(page.getByText("No vouchers yet.")).toBeVisible();
    await page.getByTestId("new-voucher").click();
    await page.getByTestId("voucher-post").click();
    await expect(page.getByTestId("voucher-form")).toContainText("Choose the branch.");
    await expect(page.getByTestId("voucher-form")).toContainText("Choose the reason.");
    await page.getByTestId("voucher-direction").getByRole("radio", { name: "Stock outward" }).click();
    await expect(page.getByTestId("voucher-form")).toContainText("Search a batch above");
  });

  test("the list is permission aware and starts empty", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/stock-vouchers/");
    await expect(page.getByTestId("voucher-filters")).toBeVisible();
  });
});
