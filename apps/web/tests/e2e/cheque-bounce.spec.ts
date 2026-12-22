import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Cheque bounce (/finance/receipts/bounce?id=, ACC-14) on the MSW mocks: mark a seeded cheque receipt as bounced, see the result and the flag. Fake data only. */
test.describe("cheque bounce", () => {
  test("marks a cheque as bounced and flags the customer", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/receipts/bounce/?id=00000000-0000-4000-8000-0000000000c1");
    await expect(page.getByRole("heading", { level: 1, name: "Cheque bounce" })).toBeVisible();
    await expect(page.getByTestId("bounce-receipt")).toContainText("004512");
    await page.getByTestId("bounce-submit").click();
    await expect(page.getByText("Choose the reason the bank gave.")).toBeVisible();
    await page.getByRole("combobox").click();
    await page.getByRole("option", { name: "Funds insufficient" }).click();
    await page.getByTestId("bounce-note").fill("Returned by the bank");
    await page.getByTestId("bounce-submit").click();
    await expect(page.getByTestId("bounce-result")).toContainText("Funds insufficient");
    await expect(page.getByTestId("bounce-flag")).toContainText("1 bounced cheque");
    await expect(page.getByTestId("bounce-receipt")).toContainText("Reversed");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });

  test("a page without a receipt says where to start", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/receipts/bounce/");
    await expect(page.getByText("choose Bounced")).toBeVisible();
  });
});
