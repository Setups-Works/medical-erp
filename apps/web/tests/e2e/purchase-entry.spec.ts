import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /purchase/invoices/new (PUR-02, PUR-07, PUR-08, PRC-01) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("purchase invoice entry", () => {
  test("owner enters a bill, posts it into stock and reverses it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/invoices/new/");
    await expect(page.getByRole("heading", { level: 1, name: "New purchase invoice" })).toBeVisible();

    // Starting with nothing says what is missing.
    await page.getByTestId("purchase-start").click();
    await expect(page.getByText("Choose a supplier.")).toBeVisible();

    await page.getByTestId("purchase-supplier-picker-results").getByRole("button").first().click();
    await page.getByTestId("purchase-number").fill("SI-100");
    await page.getByTestId("purchase-start").click();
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

    await page.getByTestId("purchase-number").fill("SI-ATT");
    await page.getByTestId("purchase-start").click();

    // A contract can be added as soon as a supplier is chosen.
    await page.getByTestId("contract-add").click();
    await page.getByTestId("contract-medicine-search").fill("para");
    await page.getByTestId("contract-medicine-results").getByRole("button").first().click();
    await page.getByLabel("Agreed rate (PTR)").fill("90");
    await page.getByTestId("contract-save").click();
    await expect(page.getByTestId("contract-row")).toHaveCount(1);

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

  test("shows live totals, checks the supplier's bill total and moves through the line by keyboard", async ({ page }, info) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/invoices/new/");
    // The supplier box has focus, so its list is open; Enter takes the first match.
    await expect(page.getByTestId("purchase-supplier-picker-results")).toBeVisible();
    // No GSTIN: this supplier bills no GST, so the total is known while typing.
    await page.getByTestId("purchase-supplier-picker-search").fill("Test Healthcare");
    await expect(page.getByTestId("purchase-supplier-picker-results").getByRole("button")).toHaveCount(1);
    await page.getByTestId("purchase-supplier-picker-search").press("Enter");
    await expect(page.getByTestId("purchase-supplier").getByTestId("purchase-supplier-name")).toHaveText("Test Healthcare Agencies");
    // The screen says why GST is 0% instead of leaving it unexplained.
    await expect(page.getByRole("dialog").getByTestId("supplier-no-gst")).toContainText("Test Healthcare Agencies has no GSTIN");
    await expect(page.getByTestId("purchase-number")).toBeFocused();
    await page.keyboard.type("SI-101");
    await page.getByTestId("purchase-start").click();
    await expect(page.getByTestId("purchase-medicine-picker-search")).toBeFocused();

    await page.getByTestId("purchase-medicine-picker-search").fill("para");
    await expect(page.getByTestId("purchase-medicine-picker-results")).toBeVisible();
    await page.getByTestId("purchase-medicine-picker-search").press("Enter");
    await expect(page.getByTestId("line-0-batchNo")).toBeFocused();
    await page.getByTestId("line-0-qty").fill("10");
    await page.getByTestId("line-0-rate").fill("100");
    await page.getByTestId("line-0-schemePct").fill("10");
    await expect(page.getByTestId("estimate-taxable")).toHaveText("₹900.00");
    await expect(page.getByTestId("estimate-total")).toHaveText("₹900.00");
    await page.getByTestId("purchase-bill-total").fill("950");
    await expect(page.getByTestId("bill-check")).toContainText("₹50.00");
    await page.getByTestId("purchase-bill-total").fill("900");
    await expect(page.getByTestId("bill-check")).toContainText("Matches");

    if (info.project.name === "counter-pc") {
      await page.getByTestId("line-0-batchNo").press("Enter");
      await expect(page.getByTestId("line-0-expiry")).toBeFocused();
      await page.getByTestId("line-0-sellingRate").press("Enter");
      await expect(page.getByTestId("purchase-medicine-picker-search")).toBeFocused();
      await page.getByTestId("line-0-qty").press("Control+Delete");
      await expect(page.getByTestId("purchase-line")).toHaveCount(0);
    }

    // Leaving with typed work asks first.
    await page.getByRole("button", { name: "Cancel", exact: true }).click();
    await expect(page.getByText("Leave without saving?")).toBeVisible();
    await page.getByTestId("confirm-action").click();
    await expect(page).toHaveURL(/\/purchase\/invoices\/$/);
  });
});
