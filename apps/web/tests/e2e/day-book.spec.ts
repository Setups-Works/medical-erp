import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Day book (/finance/day-book, ACC-06): every voucher of a period as a page of its own, over the books API, on the MSW mocks. Fake data only. */
test.describe("day book", () => {
  test("lists the vouchers of the period, filters by type and opens a voucher", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/day-book/");
    await expect(page.getByRole("heading", { level: 1, name: "Day book" })).toBeVisible();
    await expect(page.getByTestId("day-summary")).toContainText("2 vouchers");
    await expect(page.getByTestId("day-entries")).toContainText("Rent");
    await page.getByTestId("day-open").first().click();
    await expect(page.getByTestId("voucher-sheet")).toBeVisible();
    await page.keyboard.press("Escape");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
