import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Batch-wise sales and traceability (RPT-14) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("batch-wise sales report", () => {
  test("owner sees the honest empty state, then batches, and who received one", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/reports/sales/batches/");
    await expect(page.getByRole("heading", { level: 1, name: "Batch-wise sales" })).toBeVisible();
    await expect(page.getByText("No batch has been sold yet.")).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.batchsales", "sample"));
    await page.goto("/reports/sales/batches/");
    await expect(page.getByText("Paracetamol 500")).toBeVisible();
    await expect(page.getByText("Amoxicillin 250")).toBeVisible();

    await page.getByTestId("batch-search").fill("ab-07");
    await expect(page.getByText("Paracetamol 500")).toHaveCount(0);
    await page.getByTestId("batch-search").fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await page.getByTestId("batch-search").fill("");

    await page.getByRole("button", { name: "Who received Paracetamol 500 batch PB-01" }).click();
    const sheet = page.getByTestId("sheet");
    await expect(sheet.getByText("Ravi Medicals")).toBeVisible();
    await expect(sheet.getByText("Walk-in Meena")).toBeVisible();
    await expect(sheet.getByText("Walk-in (no name)")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(sheet).toHaveCount(0);
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.batchsales", "error"));
    await page.goto("/reports/sales/batches/");
    await expect(page.getByText(/Something went wrong on our side/)).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.batchsales"));
    await page.getByTestId("batch-retry").click();
    await expect(page.getByTestId("batch-sales")).toBeVisible();
  });
});
