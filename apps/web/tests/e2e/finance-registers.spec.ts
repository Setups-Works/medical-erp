import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** ACX-06, ACX-04, ACX-05, ACX-18, ACC-07 pages under /finance on the MSW mocks. */
test("tax sections, assets, loans, forecast and bank reconciliation", async ({ page }) => {
  await signUpThroughForm(page);
  const main = page.getByRole("main");
  for (const [path, text, button, error] of [
    ["/finance/tds-sections/", "Add a section rate", "Add section", "Enter the code."],
    ["/finance/assets/", "No assets yet", "Add asset", "Enter the name."],
    ["/finance/loans/", "No loans yet", "Add loan", "Enter the lender."],
    ["/finance/cash-forecast/", "Running total", "", ""],
    ["/finance/bank-reconciliation/", "Bank account", "", ""],
  ] as const) {
    await page.goto(path);
    await expect(main).toContainText(text);
    if (button) {
      await page.getByRole("button", { name: button }).click();
      await expect(main).toContainText(error);
    }
    await page.setViewportSize({ width: 375, height: 812 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
    await page.setViewportSize({ width: 1280, height: 800 });
  }
});
