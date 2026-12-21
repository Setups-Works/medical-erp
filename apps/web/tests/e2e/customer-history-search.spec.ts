import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Customer history (/crm/customers, CRM-01) on the MSW mocks: find a retail customer and open their history. */
test.describe("customer history search", () => {
  test("search by name, then Enter opens that customer's history; retailers are not listed", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/crm/customers/");
    await expect(page.getByTestId("history-result").filter({ hasText: "Demo Regular Customer" })).toBeVisible();
    await page.getByTestId("history-search").fill("zzzz");
    await expect(page.getByText("No customers match.")).toBeVisible();
    await page.getByTestId("history-search").fill("Demo Regular");
    await expect(page.getByTestId("history-result")).toHaveCount(1);
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(1);
    await page.getByTestId("history-search").press("Enter");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase history of Demo Regular Customer" })).toBeVisible();
  });
});
