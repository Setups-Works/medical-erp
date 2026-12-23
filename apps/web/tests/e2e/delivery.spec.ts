import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /delivery (DLV-01) on the MSW mocks. */
test("shows orders and riders and validates a new order", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/delivery/");
  await expect(page.getByRole("heading", { level: 1, name: "Home delivery" })).toBeVisible();
  await expect(page.getByTestId("delivery-row")).toContainText("Out for delivery");
  await expect(page.getByTestId("delivery-riders")).toContainText("Sample Rider");
  const form = page.getByTestId("delivery-form");
  await form.getByRole("button", { name: "Take order" }).click();
  await expect(form).toContainText("Enter a 10-digit mobile number.");
  await page.getByRole("button", { name: "Delivered", exact: true }).click();
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
