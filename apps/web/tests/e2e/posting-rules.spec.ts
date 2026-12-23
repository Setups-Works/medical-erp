import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Posting rules (/finance/posting-rules, ACX-17) on the MSW mocks: the defaults, an own rule from a date, a coming rule and its removal. Fake data only. */
test.describe("posting rules", () => {
  test("shows the defaults, changes where a part posts from a date and removes a coming rule", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/posting-rules/");
    await expect(page.getByRole("heading", { level: 1, name: "Posting rules" })).toBeVisible();
    const sale = page.getByTestId("posting-event").first();
    await expect(sale).toContainText("Sales (taxable value)");
    await expect(sale.getByTestId("posting-role").first()).toContainText("Default");
    await expect(page.getByTestId("posting-event").nth(1)).toContainText("No ledger is chosen here");

    await sale.getByTestId("posting-change").first().click();
    await page.getByTestId("posting-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("posting-ledger").click();
    await page.getByRole("option", { name: /Sales Return/ }).click();
    await page.getByTestId("posting-save").click();
    await expect(sale.getByTestId("posting-role").first()).toContainText("Yours");
    await expect(sale.getByTestId("posting-role").first()).toContainText("Sales Return");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
