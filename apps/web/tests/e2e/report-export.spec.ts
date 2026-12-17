import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Report downloads (RPT-16) on the MSW mocks: the button is on the report pages and saves the file the API answers with. */
test.describe("report downloads", () => {
  test("item-wise sales downloads a CSV file", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/sales/items/");
    const download = page.waitForEvent("download");
    await page.getByTestId("sales-items-export").click();
    expect((await download).suggestedFilename()).toBe("sales-items-20261213.csv");
    await expect(page.getByText("Downloaded sales-items-20261213.csv.")).toBeVisible();
  });

  test("the stock report asks for the file from the stock list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/stock/");
    const download = page.waitForEvent("download");
    await page.getByTestId("stock-report-export").click();
    expect((await download).suggestedFilename()).toBe("stock-20261213.csv");
  });

  test("purchase history downloads the view on screen", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/purchase/");
    await page.getByRole("radio", { name: "By supplier" }).click();
    const download = page.waitForEvent("download");
    await page.getByTestId("purchase-export").click();
    expect((await download).suggestedFilename()).toBe("purchase-suppliers-20261213.csv");
  });
});
