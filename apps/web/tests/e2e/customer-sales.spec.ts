import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Customer-wise sales (/reports/sales/customers, RPT-02, ANX-03) on the MSW mocks: the summary, statuses, the status filter and the download. Fake data only. */
test.describe("customer-wise sales", () => {
  test("shows each customer against the period before and filters by status", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/sales/customers/");
    await expect(page.getByRole("heading", { level: 1, name: "Customer-wise sales" })).toBeVisible();
    await expect(page.getByTestId("cs-total")).toContainText("700.00");
    await expect(page.getByTestId("cs-table")).toContainText("Ravi Medicals");
    await expect(page.getByTestId("cs-table")).toContainText("+200.00%");
    await page.getByRole("radio", { name: /Dormant/ }).click();
    await expect(page.getByTestId("cs-table")).toContainText("Sita Pharma");
    await expect(page.getByTestId("cs-table")).not.toContainText("Ravi Medicals");
    const download = page.waitForEvent("download");
    await page.getByTestId("cs-export").click();
    expect((await download).suggestedFilename()).toContain("sales-by-customer-performance");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
