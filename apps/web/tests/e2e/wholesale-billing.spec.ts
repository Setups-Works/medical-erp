import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * New wholesale invoice (/wholesale/billing, WHS-03) on the MSW mocks: the retailer is chosen in a dialog that shows their
 * details and unpaid bills, then the billing screen takes the lines with free goods and keeps the unpaid bills at the bottom.
 * Fake data only.
 */
test.describe("new wholesale invoice", () => {
  test("needs a retailer before it starts", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/billing/");
    await expect(page.getByRole("heading", { name: "New wholesale invoice" }).first()).toBeVisible();
    await page.getByTestId("wi-create").click();
    await expect(page.getByTestId("wi-party-dialog").getByRole("alert").first()).toBeVisible();
  });

  test("shows overdue and due bills in the dialog and under the lines, and bills with free goods", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => {
      sessionStorage.setItem("meno.mock.pharmacists", "sample");
      sessionStorage.setItem("meno.mock.customeroutstanding", "many");
    });
    await page.goto("/wholesale/billing/");
    await page.getByTestId("sales-party-picker-search").fill("Example Medicals");
    await page.getByTestId("sales-party-picker-results").getByRole("button", { name: /Example Medicals/ }).click();
    await expect(page.getByTestId("wi-party-facts")).toBeVisible();

    const inDialog = page.getByTestId("unpaid-bills-dialog");
    await expect(inDialog.getByTestId("unpaid-overdue-count")).toHaveText(/^[1-9]\d* bills?$/);
    await expect(inDialog.getByTestId("unpaid-overdue")).toHaveText(/^₹[\d,]*[1-9][\d,]*\.\d\d$/);
    const overdue = await inDialog.getByTestId("unpaid-overdue").innerText();
    const count = await inDialog.getByTestId("unpaid-overdue-count").innerText();

    await page.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option").first().click();
    await page.getByRole("combobox", { name: /Pharmacist on duty/ }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("wi-create").click();
    await expect(page.getByTestId("wi-party-dialog")).toBeHidden();

    // The same figures stay at the bottom of the billing screen; the list folds away.
    const strip = page.getByTestId("unpaid-bills");
    await expect(strip.getByTestId("unpaid-overdue")).toHaveText(overdue);
    await expect(strip.getByTestId("unpaid-overdue-count")).toHaveText(count);
    await expect(strip.getByTestId("unpaid-bill").first()).toContainText("overdue");
    await strip.getByTestId("unpaid-toggle").click();
    await expect(strip.getByTestId("unpaid-bill")).toHaveCount(0);
    await expect(strip.getByTestId("unpaid-overdue")).toHaveText(overdue);

    await page.getByTestId("sales-batch-picker-search").fill("tab");
    await page.getByTestId("sales-batch-picker-results").getByRole("button").first().click();
    await page.getByTestId("line-0-qty").fill("10");
    await page.getByTestId("line-0-freeQty").fill("2");
    await expect(page.getByTestId("wi-total")).not.toHaveText("₹0.00");
  });
});
