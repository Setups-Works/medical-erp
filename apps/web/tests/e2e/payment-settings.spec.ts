import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Payment settings (/admin/payment-modes, ADM-02) on the MSW mocks. Runs on the counter-pc and phone projects. Fake data only. */
test.describe("payment settings", () => {
  test("owner sets the UPI ID and adds a payment mode", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/payment-modes/");
    await expect(page.getByRole("heading", { level: 1, name: "Payment settings" })).toBeVisible();

    await page.getByTestId("upi-input").fill("not-a-upi");
    await page.getByTestId("upi-save").click();
    await expect(page.getByText("Enter a UPI ID like name@bank.")).toBeVisible();
    await page.getByTestId("upi-input").fill("shop@bank");
    await page.getByTestId("upi-input").press("Enter");
    await expect(page.getByText("Saved.")).toBeVisible();

    await expect(page.getByText("No payment modes yet.")).toBeVisible();
    await page.getByTestId("add-master").click();
    await page.getByTestId("master-code").fill("cash");
    await page.getByTestId("master-name").fill("Cash");
    await page.getByTestId("master-save").click();
    await expect(page.getByTestId("master-row")).toContainText("CASH");
  });
});
