import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Stock reallocation (/inventory/reallocation, INV-22) on the MSW mocks: suggestions with their reasons and thresholds, a reason filter, and one click making the transfer. Fake data only. */
test.describe("stock reallocation", () => {
  test("suggestions explain themselves and one click makes the transfer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/reallocation/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock reallocation" })).toBeVisible();
    await expect(page.getByTestId("realloc-thresholds")).toContainText("no sale for 90 days");
    await expect(page.getByTestId("realloc-list")).toContainText("Paracetamol 500");
    await expect(page.getByTestId("realloc-why").first()).toContainText("Expires in 40 days");
    await expect(page.getByTestId("realloc-why").nth(1)).toContainText("goes back to the warehouse");
    await page.getByTestId("realloc-create").first().click();
    await expect(page.getByTestId("realloc-sent")).toContainText("Sent: STF/");
  });

  test("filter by reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/reallocation/");
    await page.getByRole("combobox", { name: "Reason" }).click();
    await page.getByRole("option", { name: "Not selling" }).click();
    await expect(page.getByTestId("realloc-qty")).toHaveText("20");
  });
});
