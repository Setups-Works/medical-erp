import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** RPT-21 vouchers on /reports/commissions, on the MSW mocks. */
test("validates an agent's voucher", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/reports/commissions/");
  const card = page.getByTestId("commission-vouchers");
  await expect(card).toContainText("No commission voucher has been posted.");
  await card.getByRole("combobox", { name: "Paid to" }).click();
  await page.getByRole("option", { name: "Agent" }).click();
  await card.getByRole("button", { name: "Post voucher" }).click();
  await expect(card).toContainText("Enter the agent's name.");
  await card.getByRole("combobox", { name: "Commission on" }).click();
  await page.getByRole("option", { name: "Purchases" }).click();
  await card.getByRole("button", { name: "Post voucher" }).click();
  await expect(card).toContainText("Enter the purchase amount.");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
