import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /purchase/invoices/new (PUR-02, PUR-07, PUR-08, PRC-01) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("purchase invoice entry", () => {
  test("owner enters a bill, posts it into stock and reverses it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/invoices/new/");
    await expect(page.getByRole("heading", { level: 1, name: "Create purchase invoice" })).toBeVisible();

    // Saving nothing says what is missing.
    await page.getByTestId("purchase-save").click();
    await expect(page.getByText("Choose a supplier.")).toBeVisible();

    await page.getByTestId("purchase-supplier-picker-results").getByRole("button").first().click();
    await page.getByTestId("purchase-number").fill("SI-100");
    await page.getByTestId("purchase-medicine-picker-search").fill("para");
    await page.getByTestId("purchase-medicine-picker-results").getByRole("button").first().click();
    await page.getByTestId("line-0-batchNo").fill("B1");
    await page.getByTestId("line-0-expiry").fill("13/2099");
    await page.getByTestId("line-0-qty").fill("10");
    await page.getByTestId("line-0-rate").fill("100");
    await page.getByTestId("line-0-mrp").fill("150");
    await page.getByTestId("line-0-sellingRate").fill("151");
    await page.getByTestId("purchase-save").click();
    await expect(page.getByText("MM/YYYY", { exact: true })).toBeVisible();
    await expect(page.getByText("Not above MRP.")).toBeVisible();
    await page.getByTestId("line-0-expiry").fill("12/2099");
    await page.getByTestId("line-0-sellingRate").fill("140");
    await page.getByTestId("purchase-save").click();

    await expect(page.getByTestId("purchase-status")).toHaveText("DRAFT");
    await expect(page.getByTestId("total-total")).toContainText("1,120.00");
    await page.getByTestId("purchase-post").click();
    await expect(page.getByTestId("purchase-status")).toHaveText("POSTED");
    await page.getByTestId("purchase-reason").fill("Wrong bill");
    await page.getByTestId("purchase-reverse").click();
    await expect(page.getByTestId("purchase-status")).toHaveText("REVERSED");
  });

  test("attaches the supplier's bill to a saved invoice and keeps a rate contract", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/invoices/new/");
    await page.getByTestId("purchase-supplier-picker-results").getByRole("button").first().click();

    // A contract can be added as soon as a supplier is chosen.
    await page.getByTestId("contract-add").click();
    await page.getByTestId("contract-medicine-search").fill("para");
    await page.getByTestId("contract-medicine-results").getByRole("button").first().click();
    await page.getByLabel("Agreed rate (PTR)").fill("90");
    await page.getByTestId("contract-save").click();
    await expect(page.getByTestId("contract-row")).toHaveCount(1);

    await page.getByTestId("purchase-number").fill("SI-ATT");
    await page.getByTestId("purchase-freight").fill("60.50");
    await page.getByTestId("purchase-medicine-picker-search").fill("para");
    await page.getByTestId("purchase-medicine-picker-results").getByRole("button").first().click();
    await page.getByTestId("line-0-batchNo").fill("B1");
    await page.getByTestId("line-0-expiry").fill("12/2099");
    await page.getByTestId("line-0-qty").fill("10");
    await page.getByTestId("line-0-rate").fill("100");
    await page.getByTestId("line-0-mrp").fill("150");
    await page.getByTestId("purchase-save").click();
    await expect(page.getByTestId("purchase-status")).toHaveText("DRAFT");

    await page.getByTestId("attachment-file").setInputFiles({ name: "bill.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.4 test") });
    await expect(page.getByTestId("attachment-row")).toContainText("bill.pdf");
    await page.getByTestId("attachment-row").getByRole("button", { name: "Remove" }).click();
    await expect(page.getByTestId("attachment-row")).toHaveCount(0);
  });
});
