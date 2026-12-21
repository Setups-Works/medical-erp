import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Counter billing (/sales/pos) on the MSW mocks, synthetic medicines only: search by manufacturer, the first-expiry
 * batch, a later batch with its reason, the server's totals, a split payment with change, a scan, loose quantity, the
 * keyboard, and the phone width.
 */
test.describe("POS billing", () => {
  test.beforeEach(async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/");
    await expect(page.getByTestId("pos-search")).toBeVisible();
  });

  test("bills with the keyboard: search, add, change the quantity, pay and get change", async ({ page }) => {
    await page.getByTestId("pos-search").fill("acme");
    await expect(page.getByTestId("pos-batch").first()).toContainText("First expiry");
    await page.getByTestId("pos-search").press("Enter");
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
    await page.getByTestId("pos-qty").fill("2");
    await expect(page.getByTestId("pos-total-grand")).toHaveText(/224\.00/);
    await expect(page.getByTestId("pos-total-taxable")).toHaveText(/200\.00/);
    await expect(page.getByTestId("pos-total-cgst")).toHaveText(/12\.00/);

    await page.keyboard.press("F9");
    await page.getByTestId("pos-pay-UPI").fill("100");
    await page.getByTestId("pos-pay-CASH").fill("200");
    await expect(page.getByTestId("pos-change")).toHaveText(/76\.00/);
    await page.keyboard.press("F10");
    await expect(page.getByTestId("pos-done")).toContainText("give change");
    await expect(page.getByTestId("pos-line")).toHaveCount(0);
    await expect(page.getByTestId("pos-search")).toBeFocused();
  });

  test("a later batch needs a reason, and a short stock is explained", async ({ page }) => {
    await page.getByTestId("pos-search").fill("paracetamol");
    await page.getByTestId("pos-batch").nth(1).click();
    await expect(page.getByTestId("pos-pay")).toBeDisabled();
    await page.getByTestId("pos-fefo-reason").fill("Customer asked for the longer date");
    await expect(page.getByTestId("pos-pay")).toBeEnabled();
    await page.getByTestId("pos-qty").fill("11");
    await expect(page.getByText("has only 10 left")).toBeVisible();
    await expect(page.getByTestId("pos-pay")).toBeDisabled();
  });

  test("a scanned barcode adds the first-expiry batch, which can be sold loose", async ({ page }) => {
    await page.getByTestId("pos-search").focus();
    await page.keyboard.type("8901234567890", { delay: 0 });
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("pos-line")).toContainText("EARLY");
    await page.getByTestId("pos-loose").check();
    await page.getByTestId("pos-qty").fill("5");
    await expect(page.getByTestId("pos-total-grand")).toHaveText(/56\.00/);
    await page.getByTestId("pos-remove").click();
    await expect(page.getByTestId("pos-line")).toHaveCount(0);
  });

  test("works at phone width", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await page.getByTestId("pos-search").fill("cough");
    await page.getByTestId("pos-batch").first().click();
    await expect(page.getByTestId("pos-total-grand")).toHaveText(/84\.00/);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
  });
});

test.describe("pos kits", () => {
  test("a kit found by name adds one line per component, labelled with the kit", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/");
    await page.getByTestId("pos-search").fill("kit");
    await expect(page.getByTestId("pos-kits")).toContainText("Fever care kit");
    await page.getByTestId("pos-kit").click();
    await expect(page.getByTestId("pos-line").first()).toBeVisible();
    await expect(page.getByTestId("pos-line-kit").first()).toHaveText("In Fever care kit");
  });
});
