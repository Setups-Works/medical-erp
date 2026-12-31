import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/billing (ADM-10) on the MSW mocks. */
test("shows Marunthagam's invoices with the balance and payments", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/billing/");
  await expect(page.getByRole("heading", { level: 1, name: "Billing & invoices" })).toBeVisible();
  await expect(page.getByTestId("bill-row")).toContainText("MN/26-27/00001");
  await expect(page.getByTestId("bill-row")).toContainText("Due");
  await expect(page.getByTestId("bill-row")).toContainText("UPI-1");
  await page.getByRole("button", { name: /online/ }).click();
  await expect(page.getByRole("link", { name: "Open payment page" })).toHaveAttribute("href", "https://rzp.io/rzp/mock");
  await expect(page.getByRole("button", { name: "Check payment" })).toBeVisible();
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
