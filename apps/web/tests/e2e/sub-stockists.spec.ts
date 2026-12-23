import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Sub-stockists (WHS-18) on the MSW mocks: the empty list and the add form's validation. Fake data only. */
test("sub-stockists: empty list and required retailer", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/wholesale/sub-stockists/");
  await expect(page.getByRole("heading", { level: 1, name: "Sub-stockists" })).toBeVisible();
  await expect(page.getByText("No sub-stockists yet.")).toBeVisible();
  await page.getByTestId("substockist-add").click();
  await page.getByTestId("substockist-commission").fill("101");
  await page.getByTestId("substockist-save").click();
  await expect(page.getByText("Choose a retailer.")).toBeVisible();
  await expect(page.getByText("Enter a percent from 0 to 100 with up to 2 decimals.")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
