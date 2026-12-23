import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Sales performance (/reports/sales-performance, ANX-03, WHS-09) on the MSW mocks: the four views, the status filter and the download. Fake data only. */
test.describe("sales performance", () => {
  test("switches between customers, salesmen, medicines and suppliers and filters by status", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/sales-performance/");
    await expect(page.getByRole("heading", { level: 1, name: "Sales performance" })).toBeVisible();
    await expect(page.getByTestId("sp-table")).toContainText("Ravi Medicals");
    await expect(page.getByTestId("sp-unassigned")).toContainText("40.00");
    await page.getByRole("radio", { name: /Dormant/ }).click();
    await expect(page.getByTestId("sp-table")).toContainText("Sita Pharma");
    await expect(page.getByTestId("sp-table")).not.toContainText("Ravi Medicals");
    await page.getByRole("radio", { name: "Salesmen" }).click();
    await expect(page.getByTestId("sp-table")).toContainText("Arun");
    await expect(page.getByTestId("sp-table")).toContainText("Bala");
    await page.getByRole("radio", { name: "Medicines" }).click();
    await expect(page.getByTestId("sp-table")).toContainText("Paracetamol 500");
    await page.getByRole("radio", { name: "Suppliers" }).click();
    await expect(page.getByTestId("sp-table")).toContainText("Acme Distributors");
    const download = page.waitForEvent("download");
    await page.getByTestId("sp-export").click();
    expect((await download).suggestedFilename()).toContain("sales-performance");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
