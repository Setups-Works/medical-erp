import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Add medicine (CAT-01 to CAT-04, CAT-14, CAT-25) and Barcodes on the MSW mocks. The mocks keep state in memory, so the
 * spec moves between pages by clicking (a reload would start from the synthetic list again). Synthetic medicines only.
 */
test.describe("add medicine and barcodes", () => {
  test("price and buying defaults are checked, saved and shown on the medicine", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByTestId("item-add-link").click();
    await page.getByTestId("add-name").fill("Defaults Tablet 10");

    await page.getByRole("tab", { name: "Pricing & tax" }).click();
    await page.getByTestId("add-saleDiscountPct").fill("9");
    await page.getByTestId("add-maxDiscountPct").fill("8");
    await page.keyboard.press("Control+s");
    await expect(page.getByText("The usual sale discount can't be above the maximum discount.")).toBeVisible();
    await page.getByTestId("add-saleDiscountPct").fill("5");

    await page.getByRole("tab", { name: "Stock & barcodes" }).click();
    await page.getByTestId("add-leadTimeDays").fill("4");
    await page.keyboard.press("Control+s");
    await expect(page.getByRole("heading", { name: "Defaults Tablet 10" })).toBeVisible();
    const card = page.getByTestId("item-defaults");
    await expect(card).toContainText("Maximum discount");
    await expect(card).toContainText("4 days");
  });

  test("owner adds a medicine with barcodes, then finds and removes one on the Barcodes page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByTestId("item-add-link").click();
    await expect(page.getByTestId("add-item-form")).toBeVisible();

    await page.getByTestId("add-name").fill("Vitamin C 500 Chewable");

    // GST is shown from the HSN, never typed.
    await page.getByRole("tab", { name: "Pricing & tax" }).click();
    await page.getByTestId("add-hsn").fill("1234");
    await expect(page.getByTestId("add-gst")).toContainText("2.25%");

    // A barcode with a wrong check digit is refused before saving.
    await page.getByRole("tab", { name: "Stock & barcodes" }).click();
    await page.getByTestId("add-barcode-input").fill("4006381333932");
    await page.getByTestId("add-barcode").click();
    await expect(page.getByTestId("add-barcode-error")).toBeVisible();

    // A valid one is added (Enter, like a scanner) and an own-label barcode is requested.
    await page.getByTestId("add-barcode-input").fill("4006381333931");
    await page.getByTestId("add-barcode-input").press("Enter");
    await expect(page.getByText("4006381333931")).toBeVisible();
    await page.getByTestId("add-generate").check();

    await page.keyboard.press("Control+s");
    await expect(page.getByRole("heading", { name: "Vitamin C 500 Chewable" })).toBeVisible();

    // Back to the list by Esc, then to Barcodes.
    await page.keyboard.press("Escape");
    await page.getByTestId("barcodes-link").click();
    await expect(page.getByRole("heading", { name: "Barcodes" })).toBeVisible();

    await page.getByTestId("barcode-search").fill("Vitamin");
    await expect(page.getByTestId("barcode-row")).toHaveCount(2);
    await expect(page.getByTestId("barcode-list")).toContainText("Own label");

    // Scan a code to find its medicine.
    await page.getByTestId("barcode-scan-input").fill("4006381333931");
    await page.getByTestId("barcode-scan-input").press("Enter");
    await expect(page.getByTestId("barcode-scan-result")).toContainText("Vitamin C 500 Chewable");

    // Remove it.
    await page.getByRole("button", { name: "Remove barcode 4006381333931" }).click();
    await page.getByRole("button", { name: "Remove", exact: true }).click();
    await expect(page.getByTestId("barcode-row")).toHaveCount(1);
  });

  test("a barcode already on another medicine is refused", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByTestId("item-add-link").click();
    await page.getByTestId("add-name").fill("Zinc 50 Tablet");
    await page.getByRole("tab", { name: "Stock & barcodes" }).click();
    await page.getByTestId("add-barcode-input").fill("8901234567890");
    await page.getByTestId("add-barcode-input").press("Enter");
    await page.keyboard.press("Control+s");
    await expect(page.getByText(/already on another medicine/)).toBeVisible();
  });
});
