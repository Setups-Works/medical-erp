import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Capture prescription (/compliance/prescriptions/new, CMP-03) on the MSW mocks: the register particulars of Rule 65(3)
 * (patient address; drug, quantity, manufacturer, batch and expiry per line), their validation, the saved record read back
 * with a recorded purpose, and the phone width. Every name, address and batch is synthetic test text.
 */
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
const now = new Date();
const firstOfMonth = `1 ${MONTHS[now.getMonth()]} ${now.getFullYear()}`;

async function choose(page: Page, label: string, option: string) {
  await page.getByRole("combobox", { name: label }).click();
  await page.getByRole("option", { name: option, exact: true }).click();
}

async function openCapture(page: Page) {
  await signUpThroughForm(page);
  await page.goto("/compliance/prescriptions/new/");
  await expect(page.getByRole("heading", { level: 1, name: "Capture prescription" })).toBeVisible();
}

test.describe("prescription capture", () => {
  test("records the patient address and drug lines and reads them back with a purpose", async ({ page }) => {
    await openCapture(page);
    await choose(page, "Branch", "Head office");
    await choose(page, "Drug schedule", "Schedule H");
    await page.getByLabel("Patient name").fill("Synthetic Patient");
    await page.getByTestId("rx-patient-address").fill("7 Synthetic Lane, Test Town");

    await page.getByTestId("rx-add-line").click();
    const line = page.getByTestId("rx-line").first();
    // An incomplete line is stopped in the form, before anything is sent.
    await page.getByRole("button", { name: "Save encrypted record" }).click();
    await expect(line.getByText("Enter the drug name.")).toBeVisible();
    await expect(line.getByText("Enter the manufacturer.")).toBeVisible();
    await expect(line.getByText("Enter the batch number.")).toBeVisible();
    await expect(line.getByText("Enter the quantity, up to 4 decimals.")).toBeVisible();
    await expect(line.getByText("Enter the expiry date.")).toBeVisible();

    await line.getByLabel("Drug 1").fill("Synthetic Tablet 10 mg");
    await line.getByLabel("Quantity 1").fill("0");
    await line.getByLabel("Manufacturer 1").fill("Synthetic Maker");
    await line.getByLabel("Batch number 1").fill("B-TEST-1");
    await line.getByRole("button", { name: /Expiry date/ }).click();
    await page.getByRole("button", { name: firstOfMonth, exact: true }).click();
    await page.getByRole("button", { name: "Save encrypted record" }).click();
    await expect(line.getByText("The quantity must be above 0 and at most 1000000.")).toBeVisible();
    await line.getByLabel("Quantity 1").fill("10");
    await page.getByRole("button", { name: "Save encrypted record" }).click();

    await expect(page).toHaveURL(/\/compliance\/prescriptions\/detail\/\?id=/);
    await choose(page, "Recorded access purpose", "Dispensing");
    await expect(page.getByText("7 Synthetic Lane, Test Town")).toBeVisible();
    const row = page.getByTestId("rx-detail-line");
    await expect(row).toHaveCount(1);
    await expect(row).toContainText("Synthetic Tablet 10 mg");
    await expect(row).toContainText("Synthetic Maker");
    await expect(row).toContainText("B-TEST-1");
  });

  test("a capture without address or drugs is still saved, and lines can be removed", async ({ page }) => {
    await openCapture(page);
    await choose(page, "Branch", "Head office");
    await choose(page, "Drug schedule", "Schedule H");
    await page.getByLabel("Patient name").fill("Synthetic Patient");
    await page.getByTestId("rx-add-line").click();
    await expect(page.getByTestId("rx-line")).toHaveCount(1);
    await page.getByRole("button", { name: "Remove drug 1" }).click();
    await expect(page.getByTestId("rx-line")).toHaveCount(0);
    await page.getByRole("button", { name: "Save encrypted record" }).click();
    await expect(page).toHaveURL(/\/compliance\/prescriptions\/detail\/\?id=/);
    await choose(page, "Recorded access purpose", "Pharmacy audit");
    await expect(page.getByText("No drugs recorded on this prescription.")).toBeVisible();
  });

  test("fits a phone screen", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 800 });
    await openCapture(page);
    await page.getByTestId("rx-add-line").click();
    await expect(page.getByTestId("rx-line")).toBeVisible();
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
  });
});
