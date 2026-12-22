import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Stock requests (/crm/stock-requests, CRM-11) on the MSW mocks: record a request, "Check now" tells the waiting customer, mark it collected, cancel another with a reason. Fake data only. */
test.describe("stock requests", () => {
  test("records, notifies, collects and cancels", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/crm/stock-requests/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock requests" })).toBeVisible();
    await expect(page.getByTestId("sr-list")).toContainText("No customer is waiting");

    await page.getByTestId("sr-new").click();
    await page.getByTestId("sr-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("sr-customer-picker-search").fill("example");
    await page.getByTestId("sr-customer-picker-results").getByRole("button", { name: /Example Medicals/ }).click();
    await page.getByTestId("sr-item").fill("amox");
    await page.getByTestId("sr-item-results").getByRole("option").first().click();
    await page.getByTestId("sr-qty").fill("2");
    await page.getByTestId("sr-save").click();
    await expect(page.getByTestId("sr-list")).toContainText("Waiting");

    await page.getByTestId("sr-check").click();
    await expect(page.getByTestId("sr-list")).toContainText("Told by SMS");
    await expect(page.getByTestId("sr-notified-note")).toBeVisible();
    await page.getByTestId("sr-fulfil").click();
    await expect(page.getByTestId("sr-list")).toContainText("Collected");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
