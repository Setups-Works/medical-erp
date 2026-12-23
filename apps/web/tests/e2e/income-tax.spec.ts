import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Income-tax overview (/dashboard/income-tax, ACX-10) on the MSW mocks. "Today" there is 23 Dec 2026. Fake data only. */
test.describe("income-tax overview", () => {
  test("figures, estimate, payment and removal", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/income-tax/");
    await expect(page.getByRole("heading", { level: 1, name: "Income-tax overview" })).toBeVisible();
    await expect(page.getByTestId("tile-TURNOVER")).toContainText("20% more than a year before");
    await expect(page.getByTestId("tile-PROFIT")).toContainText("10% less than a year before");
    await expect(page.getByTestId("tax-next")).toHaveCount(0);

    await page.getByTestId("tax-estimate").click();
    await page.getByTestId("tax-estimate-save").click();
    await expect(page.getByText("Enter an amount like 2500 or 2500.50.")).toBeVisible();
    await page.getByTestId("tax-estimate-amount").fill("110000");
    await page.getByTestId("tax-estimate-deducted").fill("10000");
    await page.getByTestId("tax-estimate-deducted").press("Enter");
    await expect(page.getByTestId("tax-next")).toContainText("75,000.00 was due by 15 Dec 2026");

    await page.getByTestId("tax-pay").click();
    await page.getByTestId("tax-pay-amount").fill("0");
    await page.getByTestId("tax-pay-save").click();
    await expect(page.getByText("Enter an amount above 0.")).toBeVisible();
    await page.getByTestId("tax-pay-amount").fill("75000");
    await page.getByTestId("tax-pay-challan").fill("00123");
    await page.getByTestId("tax-pay-save").click();
    await expect(page.getByTestId("tax-next")).toContainText("Next: pay ₹25,000.00 by 15 Mar 2027");
    await expect(page.getByTestId("tax-instalments")).toContainText("Paid late");
    await expect(page.getByTestId("tax-payments")).toContainText("00123");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);

    await page.getByRole("button", { name: /Remove the payment/ }).click();
    await page.getByRole("button", { name: "Remove", exact: true }).click();
    await expect(page.getByTestId("tax-payments")).toContainText("No payments recorded for this year.");
  });

  test("a small estimate needs no advance tax, and another year can be opened", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/income-tax/");
    await page.getByTestId("tax-estimate").click();
    await page.getByTestId("tax-estimate-amount").fill("9000");
    await page.getByTestId("tax-estimate-save").click();
    await expect(page.getByTestId("tax-not-needed")).toContainText("no advance tax is payable");
    await page.getByRole("combobox", { name: "Tax year" }).click();
    await page.getByRole("option", { name: "Tax year 2025-26" }).click();
    await expect(page.getByText(/Income-tax Act 1961/)).toBeVisible();
    await expect(page.getByTestId("tax-not-needed")).toHaveCount(0);
  });
});
