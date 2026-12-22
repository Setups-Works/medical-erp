import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Journal, contra, receipt and payment vouchers (/finance/journal, ACX-01) on the MSW mocks: post a contra, see Dr = Cr checked, a template fills the narration, reverse. Fake data only. */
test.describe("journal vouchers", () => {
  test("adds a narration template, posts a contra and a journal, then reverses one", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/journal/");
    await expect(page.getByRole("heading", { level: 1, name: "Journal entries" })).toBeVisible();
    await expect(page.getByText("No voucher yet.")).toBeVisible();

    await page.getByRole("tab", { name: "Narration templates" }).click();
    await page.getByTestId("template-add").click();
    await page.getByTestId("template-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("template-name").fill("Cash deposit");
    await page.getByTestId("template-text").fill("Cash deposited in the bank");
    await page.getByTestId("template-save").click();
    await expect(page.getByTestId("template-row")).toContainText("Cash deposit");

    await page.getByRole("tab", { name: "Vouchers" }).click();
    await page.getByTestId("journal-new-contra").click();
    await page.getByTestId("journal-template").click();
    await page.getByRole("option", { name: "Cash deposit" }).click();
    await expect(page.getByTestId("journal-narration")).toHaveValue("Cash deposited in the bank");
    await page.getByTestId("journal-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("journal-ledger").first().click();
    await page.getByRole("option", { name: "Bank Account" }).click();
    await page.getByTestId("journal-ledger").nth(1).click();
    await page.getByRole("option", { name: "Cash", exact: true }).click();
    await page.getByTestId("journal-amount").first().fill("1000");
    await page.getByTestId("journal-amount").nth(1).fill("900");
    await page.getByTestId("journal-save").click();
    await expect(page.getByRole("alert").first()).toContainText("equal");
    await page.getByTestId("journal-amount").nth(1).fill("1000");
    await expect(page.getByTestId("journal-totals")).toContainText("1,000.00");
    await page.getByTestId("journal-save").click();
    await expect(page.getByTestId("journal-list")).toContainText("CTR/26-27/00001");

    await page.getByTestId("journal-list").getByText("CTR/26-27/00001").click();
    await expect(page.getByTestId("journal-lines")).toContainText("Bank Account");
    await page.getByTestId("journal-reverse").click();
    await page.getByTestId("journal-reverse-reason").fill("Deposited the next day");
    await page.getByTestId("journal-reverse-save").click();
    await expect(page.getByTestId("journal-sheet")).toContainText("Reversed");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
