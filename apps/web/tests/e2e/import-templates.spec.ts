import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const VALID_XLSX_HEADER = Buffer.from("PK\x03\x04mock-workbook", "utf8");

// PLT-32: download smart Excel templates, validate uploaded workbook by row, download failed rows only.
test.describe("import templates", () => {
  test("lists templates, downloads .xlsx, validates errors by row, and downloads failed rows", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/imports/templates/");

    await expect(page.getByRole("heading", { name: "Import templates" })).toBeVisible();
    await expect(page.getByTestId("template-card-ITEMS")).toBeVisible();
    await expect(page.getByTestId("template-card-SUPPLIERS")).toBeVisible();

    const [download] = await Promise.all([
      page.waitForEvent("download"),
      page.getByTestId("download-active-template").click(),
    ]);
    expect(download.suggestedFilename()).toBe("meno-items-template.xlsx");

    await page.getByTestId("template-card-SUPPLIERS").click();
    await expect(page.getByText("Supplier (vendor) master — columns")).toBeVisible();

    // Non-xlsx file fails validation immediately.
    await page.getByTestId("import-file-input").setInputFiles({
      name: "suppliers.csv",
      mimeType: "text/csv",
      buffer: Buffer.from("vendorName\nTest", "utf8"),
    });
    await expect(page.getByText("Upload an .xlsx file created from a Marunthagam import template.")).toBeVisible();

    // Upload a workbook with errors and check the row-numbered error table + failed-rows export.
    await page.getByTestId("import-file-input").setInputFiles({
      name: "suppliers-draft.xlsx",
      mimeType: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
      buffer: VALID_XLSX_HEADER,
    });
    await page.getByTestId("validate-workbook-btn").click();

    await expect(page.getByTestId("validation-summary")).toBeVisible();
    await expect(page.getByTestId("validation-errors-card")).toBeVisible();
    await expect(page.getByRole("cell", { name: "3", exact: true })).toBeVisible();

    const [failedDownload] = await Promise.all([
      page.waitForEvent("download"),
      page.getByTestId("download-failed-rows-btn").click(),
    ]);
    expect(failedDownload.suggestedFilename()).toBe("meno-suppliers-failed-rows.xlsx");

    // Upload a clean workbook and verify success state.
    await page.getByTestId("import-file-input").setInputFiles({
      name: "valid-suppliers.xlsx",
      mimeType: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
      buffer: VALID_XLSX_HEADER,
    });
    await page.getByTestId("validate-workbook-btn").click();
    await expect(page.getByText("Workbook is ready")).toBeVisible();
  });

  test("the page fits a 375 px phone without scrolling sideways", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 800 });
    await signUpThroughForm(page);
    await page.goto("/admin/imports/templates/");
    await expect(page.getByTestId("validate-workbook-btn")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
