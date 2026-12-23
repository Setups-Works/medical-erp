import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CRM-08 / PTY-08 at the counter, on the MSW mocks. */
test("gives the member discount, then points on top", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/sales/pos/");
  await page.getByTestId("pos-search").fill("acme");
  await page.getByRole("list", { name: "Matching medicines" }).getByRole("button").first().click();
  await expect(page.getByTestId("pos-line")).toHaveCount(1);
  await page.keyboard.press("F3");
  await page.getByTestId("pos-customer-picker-search").fill("example");
  await page.getByTestId("pos-customer-picker-results").getByRole("button").first().click();
  const benefits = page.getByTestId("pos-benefits");
  await expect(benefits).toContainText("Gold");
  await benefits.getByRole("button", { name: "Give 5% member discount" }).click();
  await expect(page.getByTestId("pos-bill-discount")).toHaveValue("5");
  await benefits.getByRole("button", { name: /Use \d+ points/ }).click();
  await expect(benefits).toContainText("used on this bill");
  await expect(page.getByTestId("pos-bill-discount")).not.toHaveValue("5");
});
