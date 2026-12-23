import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Data and residency (/admin/data; PLT-37) on the MSW mocks: where data lives, the retention rules, and leaving with an export and a certificate. Fake data only. */
test.describe("data and residency", () => {
  test("shows regions and rules, and walks through leaving", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/data/");
    await expect(page.getByRole("heading", { level: 1, name: "Data & residency" })).toBeVisible();
    await expect(page.getByTestId("dr-not-ok")).toBeVisible();
    await expect(page.getByTestId("dr-locations")).toContainText("Outside India");
    await expect(page.getByTestId("dr-rules")).toContainText("Books of account and vouchers");

    await page.getByTestId("dr-reason").fill("Closing the shop");
    await page.getByTestId("dr-request").click();
    await expect(page.getByTestId("dr-erase")).toBeDisabled();
    await page.getByTestId("dr-export").click();
    await expect(page.getByTestId("dr-exit")).toContainText("12 files");
    await expect(page.getByTestId("dr-download")).toBeVisible();
    await page.getByTestId("dr-confirm").fill("Demo Pharmacy");
    // Still in the cooling-off period: the button stays off.
    await expect(page.getByTestId("dr-erase")).toBeDisabled();
    await page.getByTestId("dr-cancel").click();
    await page.getByRole("button", { name: "Cancel the request" }).last().click();
    await expect(page.getByTestId("dr-request")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
