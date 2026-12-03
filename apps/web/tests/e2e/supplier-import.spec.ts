import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier import (PLT-16, ADM-06, /admin/imports?type=suppliers) on the MSW mocks: reached from the Suppliers list,
 * the columns and template come from the API, a CSV (synthetic firms only) is checked, the row errors read in words,
 * and approving adds the valid rows.
 */
const FILE = [
  "Supplier name,Code,GSTIN,Phone,Credit days",
  "Alpha Distributors,A1,33BBBBB2222B1Z5,9876543210,30",
  "Beta Agencies,,,,",
  ",NONAME,,,",
  "Gamma Traders,G1,,12345,x",
].join("\n");

test.describe("supplier import", () => {
  test("owner imports suppliers from the Suppliers list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByTestId("import-suppliers").click();
    await expect(page).toHaveURL(/admin\/imports\/\?type=suppliers/);
    await expect(page.getByRole("heading", { name: "Import centre" })).toBeVisible();
    await expect(page.getByTestId("import-columns")).toContainText("Supplier name");
    await expect(page.getByTestId("import-columns")).toContainText("GSTIN");
    const [template] = await Promise.all([page.waitForEvent("download"), page.getByTestId("download-template").click()]);
    expect(template.suggestedFilename()).toBe("suppliers-template.csv");

    await page.getByTestId("import-file-input").setInputFiles({ name: "suppliers.csv", mimeType: "text/csv", buffer: Buffer.from(FILE) });
    await page.getByTestId("upload-submit").click();
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    await expect(page.getByTestId("count-total")).toHaveText("4");
    await expect(page.getByTestId("count-valid")).toHaveText("2");
    await expect(page.getByTestId("count-errors")).toHaveText("2");
    const rows = page.getByTestId("rows-table");
    await expect(rows).toContainText("Supplier name is required.");
    await expect(rows).toContainText("Enter a 10 digit mobile number starting with 6 to 9.");

    await page.getByTestId("approve-import").click();
    await page.getByRole("dialog").getByTestId("confirm-action").click();
    await expect(page.getByTestId("job-status")).toHaveText("Imported");
    await expect(page.getByTestId("count-created")).toHaveText("2");
  });
});
