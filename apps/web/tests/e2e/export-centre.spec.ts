import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Export centre (/admin/exports; RPT-11, ADM-07, SEC-11) on the MSW mocks: ask for an export, see it as a job and download it, schedule a report by email, and read the data classes. Fake data only. */
test.describe("export centre", () => {
  test("asks for an export, lists it and downloads the file", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/exports/");
    await expect(page.getByRole("heading", { level: 1, name: "Export centre" })).toBeVisible();
    await page.getByTestId("export-source").click();
    await page.getByRole("option", { name: /Manufacturer-wise sales and stock/ }).click();
    await page.getByRole("radio", { name: "Excel" }).click();
    await page.getByTestId("export-submit").click();
    await expect(page.getByTestId("export-list")).toContainText("Manufacturer-wise sales and stock");
    await expect(page.getByTestId("export-list")).toContainText("Ready");
    const download = page.waitForEvent("download");
    await page.getByTestId("export-download").first().click();
    expect((await download).suggestedFilename()).toContain("manufacturer-sales");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("schedules a report by email and refuses restricted data", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/exports/");
    await page.getByTestId("export-tab-schedules").click();
    await page.getByTestId("schedule-new").click();
    await page.getByTestId("schedule-save").click();
    await expect(page.getByTestId("schedule-form")).toContainText("Enter a name.");
    await page.getByTestId("schedule-name").fill("Weekly manufacturers");
    await page.getByTestId("schedule-source").click();
    await expect(page.getByRole("option", { name: /Customer outstanding/ })).toHaveCount(0);
    await page.getByRole("option", { name: /Manufacturer-wise sales and stock/ }).click();
    await page.getByTestId("schedule-recipients").fill("boss@example.test");
    await page.getByTestId("schedule-save").click();
    await expect(page.getByTestId("schedule-list")).toContainText("Weekly manufacturers");
    await page.getByTestId("schedule-toggle").click();
    await expect(page.getByTestId("schedule-list")).toContainText("Paused");
  });

  test("shows which fields are restricted", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/exports/");
    await page.getByTestId("export-tab-classes").click();
    await expect(page.getByTestId("export-fields")).toContainText("Doctor");
    await expect(page.getByTestId("export-classes")).toContainText("Restricted: health");
  });
});
