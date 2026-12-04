import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Customer import (PLT-16, ADM-06, /admin/imports?type=customers) on the MSW mocks: reached from the Customers list,
 * the columns and template come from the API, a CSV (synthetic names only) is checked, the row errors read in words,
 * and approving adds the valid rows to the Customers list.
 */
const FILE = [
  "Customer name,Code,Type,GSTIN,Phone",
  "Imported Walk-in Customer,IC1,Customer,,9876543210",
  "Imported Retail Chemists,IR1,retailer,33BBBBB2222B1Z5,9876543211",
  "Imported Odd Type,IX1,Wholesaler,,",
  "Imported Bad Gstin,IG1,,12345,",
].join("\n");

test.describe("customer import", () => {
  test("owner imports customers from the Customers list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByTestId("import-customers").click();
    await expect(page).toHaveURL(/admin\/imports\/\?type=customers/);
    await expect(page.getByRole("heading", { name: "Import centre" })).toBeVisible();
    await expect(page.getByTestId("import-columns")).toContainText("Customer name");
    await expect(page.getByTestId("import-columns")).toContainText("Type");
    const [template] = await Promise.all([page.waitForEvent("download"), page.getByTestId("download-template").click()]);
    expect(template.suggestedFilename()).toBe("customers-template.csv");

    await page.getByTestId("import-file-input").setInputFiles({ name: "customers.csv", mimeType: "text/csv", buffer: Buffer.from(FILE) });
    await page.getByTestId("upload-submit").click();
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    await expect(page.getByTestId("count-total")).toHaveText("4");
    await expect(page.getByTestId("count-valid")).toHaveText("2");
    await expect(page.getByTestId("count-errors")).toHaveText("2");
    const rows = page.getByTestId("rows-table");
    await expect(rows).toContainText("Type must be Customer or Retailer, or left empty.");
    await expect(rows).toContainText("Enter a valid 15 character GSTIN.");

    await page.getByTestId("approve-import").click();
    await page.getByRole("dialog").getByTestId("confirm-action").click();
    await expect(page.getByTestId("job-status")).toHaveText("Imported");
    await expect(page.getByTestId("count-created")).toHaveText("2");

    // The mock keeps the job in sessionStorage, so the new rows are in the list even after a reload.
    await page.goto("/masters/customers/");
    await page.getByTestId("customer-search").fill("Imported");
    await expect(page.getByTestId("customer-row")).toHaveCount(2);
    await expect(page.getByTestId("customer-list")).toContainText("Imported Walk-in Customer");
    await expect(page.getByTestId("customer-list")).toContainText("Imported Retail Chemists");
  });

  test("a person without the permission does not see the link", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/masters/customers/");
    await expect(page.getByTestId("import-customers")).toBeHidden();
  });
});
