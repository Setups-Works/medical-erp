import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The cash book (/finance/cash-book, ACC-06) on the MSW mocks: days with opening, receipts, payments and closing; the bank book; an empty period. Fake data only. */
test.describe("cash book", () => {
  test("shows each day's entries with opening and closing, and switches to the bank book", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/cash-book/");
    await expect(page.getByRole("heading", { level: 1, name: "Cash book" })).toBeVisible();
    await expect(page.getByTestId("cash-summary")).toContainText("closing ₹1,250.00 Dr");
    const day = page.getByTestId("cash-day").first();
    await expect(day).toContainText("Opening ₹1,000.00 Dr");
    await expect(day).toContainText("Received ₹500.00 · Paid ₹250.00");
    await expect(day.getByTestId("entry-open")).toHaveCount(2);
    await day.getByTestId("entry-open").first().click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.keyboard.press("Escape");

    await page.goto("/finance/cash-book/?book=BANK");
    await expect(page.getByRole("heading", { level: 1, name: "Bank book" })).toBeVisible();
    await expect(page.getByTestId("cash-empty")).toContainText("bank");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
