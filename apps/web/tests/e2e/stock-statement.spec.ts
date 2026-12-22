import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Stock and sales statement (WHS-17, /wholesale/stock-sales-statement) on the MSW mocks: the month's statement per
 * company with totals, filters (company, medicine text), the CSV download, and the email to a company (one with an
 * address on its record is sent, one without is refused in words). Companies and medicines are synthetic.
 */
test.describe("Stock and sales statement", () => {
  test("shows the month per company, filters it, downloads the file and emails a company", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/stock-sales-statement/");
    await expect(page.getByTestId("stmt-table")).toBeVisible();
    await expect(page.getByTestId("stmt-company-row").first()).toContainText("Demo Remedies Ltd");
    await expect(page.getByTestId("stmt-company-row").nth(1)).toContainText("Sample Labs Pvt Ltd");
    await expect(page.getByTestId("stmt-totals")).toContainText("All medicines");
    await expect(page.getByTestId("stmt-note")).toContainText("Closing is always the ledger");

    // One company: only its medicines, and the email button wakes up.
    await expect(page.getByTestId("stmt-email")).toBeDisabled();
    await page.getByTestId("stmt-company-picker-search").fill("Demo");
    await page.getByTestId("stmt-company-picker-results").getByRole("button", { name: /Demo Remedies/ }).click();
    await expect(page.getByTestId("stmt-company")).toHaveText("Demo Remedies Ltd");
    await expect(page.getByTestId("stmt-company-row")).toHaveCount(1);

    // A medicine search narrows it; too few letters says so.
    await page.getByTestId("stmt-search").fill("p");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await page.getByTestId("stmt-search").fill("zzzzz");
    await expect(page.getByTestId("stmt-empty")).toContainText("No medicines match");
    await page.getByTestId("stmt-search").fill("");

    const download = page.waitForEvent("download");
    await page.getByTestId("stmt-export").click();
    expect((await download).suggestedFilename()).toMatch(/^stock-sales-statement-\d{4}-\d{2}/);

    await page.getByTestId("stmt-email").click();
    await page.getByTestId("stmt-send-confirm").click();
    await expect(page.getByText(/sent to Demo Remedies Ltd/)).toBeVisible();

    // A company with no email address on its record can't be sent to.
    await page.getByTestId("stmt-company-clear").click();
    await page.getByTestId("stmt-company-picker-search").fill("Sample");
    await page.getByTestId("stmt-company-picker-results").getByRole("button", { name: /Sample Labs/ }).click();
    await page.getByTestId("stmt-email").click();
    await expect(page.getByRole("dialog")).toContainText("no email address");
    await page.getByTestId("stmt-send-confirm").click();
    await expect(page.getByTestId("stmt-send-error")).toContainText("no email address");
  });

  test("an earlier month can be picked, and the month list stops at this month", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/stock-sales-statement/");
    await page.getByTestId("stmt-month").click();
    const options = page.getByRole("option");
    await expect(options).toHaveCount(24);
    await options.nth(1).click();
    await expect(page.getByTestId("stmt-table")).toBeVisible();
    await expect(page.getByTestId("stmt-note")).not.toContainText("still running");
  });
});
