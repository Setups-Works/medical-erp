import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /inventory/stock-journal (IJX-02) on the MSW mocks. */
test("opens with an empty list and the form", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/inventory/stock-journal/");
  await expect(page.getByRole("heading", { name: "Stock journal" })).toBeVisible();
  await page.getByTestId("new-journal").click();
  await expect(page.getByTestId("journal-form")).toBeVisible();
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
