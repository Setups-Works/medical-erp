import { expect, test } from "@playwright/test";
import { readFile } from "node:fs/promises";
import { signUpThroughForm } from "./fixtures";

/**
 * Medicine export (CAT-18) on the MSW mocks: the owner opens it from the Medicines list, sees the columns and the CSV note,
 * downloads with the keyboard (the file name comes from the server), hits the "too many medicines" and permission errors.
 * Synthetic medicines only.
 */
test.describe("medicine export", () => {
  test("owner downloads the CSV", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByTestId("item-export-link").click();
    await expect(page).toHaveURL(/\/masters\/items\/export\/$/);
    await expect(page.getByRole("heading", { name: "Export medicines" })).toBeVisible();
    await expect(page.getByTestId("export-columns")).toContainText("Medicine name");
    await expect(page.getByTestId("export-columns")).toContainText("HSN code");
    await expect(page.getByTestId("export-note")).toContainText("opens in Excel");

    const [excel] = await Promise.all([page.waitForEvent("download"), page.getByRole("button", { name: "Download Excel" }).click()]);
    expect(excel.suggestedFilename()).toMatch(/^medicines-\d{8}\.xlsx$/);
    await page.getByRole("radio", { name: "CSV" }).click();
    await page.getByRole("radio", { name: "All" }).click();
    await page.getByTestId("export-download").focus();
    const [download] = await Promise.all([page.waitForEvent("download"), page.keyboard.press("Enter")]);
    expect(download.suggestedFilename()).toMatch(/^medicines-\d{8}\.csv$/);
    const text = await readFile(await download.path(), "utf8");
    expect(text.startsWith("﻿Medicine name,Code,Print name,Brand,Generic name,Composition,Manufacturer,Dosage form,Pack type,Pack quantity,Pack label,Schedule,Rx required,HSN code")).toBe(true);
    expect(text).toContain("Paracetamol 650 Tablet");
    await expect(page.getByTestId("export-done")).toContainText("medicines-");
  });

  test("a filter narrows the file", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/export/");
    await page.getByTestId("export-search").fill("para");
    await page.getByRole("radio", { name: "CSV" }).click();
    const [download] = await Promise.all([page.waitForEvent("download"), page.getByTestId("export-download").click()]);
    const text = await readFile(await download.path(), "utf8");
    expect(text).toContain("Paracetamol 650 Tablet");
    expect(text).not.toContain("ORS Powder");
  });

  test("too many medicines asks to narrow the filters", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.export", "too-large"));
    await page.goto("/masters/items/export/");
    await page.getByTestId("export-download").click();
    await expect(page.getByTestId("export-error")).toContainText("Narrow the filters");
    await expect(page.getByTestId("export-download")).toBeEnabled();
  });

  test("a refused download shows a permission message", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.export", "denied"));
    await page.goto("/masters/items/export/");
    await page.getByTestId("export-download").click();
    await expect(page.getByTestId("export-error")).toContainText("permission");
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/masters/items/export/");
    await expect(page.getByTestId("export-denied")).toBeVisible();
    await expect(page.getByTestId("export-download")).toBeHidden();
  });
});
