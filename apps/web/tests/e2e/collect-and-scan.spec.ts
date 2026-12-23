import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Phone-first field work on the MSW mocks: collect a payment and share the receipt (MOB-03); scan into a stock count (MOB-05). Fake data only. */
const noSideScroll = () => document.documentElement.scrollWidth - document.documentElement.clientWidth;

test.describe("collect payments", () => {
  test("records a payment against an invoice and offers the receipt to share", async ({ page }) => {
    // No share sheet: the fallback is what a desktop browser shows.
    await page.addInitScript(() => Object.defineProperty(Navigator.prototype, "share", { value: undefined }));
    await signUpThroughForm(page);
    await page.goto("/wholesale/collect/");
    await expect(page.getByRole("heading", { level: 1, name: "Collect payments" })).toBeVisible();
    await page.getByTestId("collect-search").fill("Demo Regular");
    await page.getByRole("button", { name: /Demo Regular Customer/ }).click();

    await page.getByTestId("collect-review-button").click();
    await expect(page.getByTestId("collect-form").getByRole("alert").first()).toBeVisible();

    const form = page.getByTestId("collect-form");
    const branch = form.getByRole("combobox", { name: "Branch" });
    if (await branch.isVisible()) {
      await branch.click();
      await page.getByRole("option", { name: "Main shop" }).click();
    }
    await page.getByTestId("collect-amount").fill("250");
    await page.getByTestId("collect-oldest-first").click();
    await expect(page.getByLabel("Amount for invoice INV000041")).toHaveValue("250");
    await form.getByRole("combobox", { name: "Received by" }).click();
    await page.getByRole("option", { name: "Cash" }).click();
    expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
    await page.getByTestId("collect-review-button").press("Enter");
    await page.getByTestId("collect-confirm").click();

    await expect(page.getByTestId("collect-receipt-text")).toContainText("RCT000001");
    await expect(page.getByTestId("collect-receipt-text")).toContainText("Invoice INV000041");
    await page.getByTestId("collect-share").click();
    await expect(page.getByRole("link", { name: "Send on WhatsApp" })).toHaveAttribute("href", /wa\.me/);
    await page.getByTestId("collect-next").click();
    await expect(page.getByTestId("collect-today")).toContainText("RCT000001");
  });
});

test.describe("scan into a stock count", () => {
  test("a typed or scanned barcode adds one to the batch; an unknown code changes nothing", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/audit/");
    await page.getByTestId("new-count").click();
    await page.getByTestId("count-branch").click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await page.getByTestId("count-start").click();
    const code = page.getByTestId("count-code");
    await code.fill("8901234567890");
    await code.press("Enter");
    await expect(page.getByTestId("count-scan-status")).toContainText("1 counted");
    await code.fill("8901234567890");
    await code.press("Enter");
    await expect(page.getByTestId("count-input").first()).toHaveValue("2");
    await code.fill("0000000000000");
    await code.press("Enter");
    await expect(page.getByTestId("count-scan-status")).toContainText("No medicine has the code");
    expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
    await page.getByTestId("count-save").click();
    await expect(page.getByTestId("count-summary")).toContainText("1 of 2 counted");
  });
});
