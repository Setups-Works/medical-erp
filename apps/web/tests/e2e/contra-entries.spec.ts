import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Contra entries (/finance/contra, ACX-01): the journal screen fixed to the contra kind, on the MSW mocks. Fake data only. */
test.describe("contra entries", () => {
  test("posts a cash to bank contra and shows only contra vouchers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/contra/");
    await expect(page.getByRole("heading", { level: 1, name: "Contra entries" })).toBeVisible();
    await expect(page.getByText("No contra entry yet.")).toBeVisible();
    await expect(page.getByTestId("journal-new-journal")).toHaveCount(0);
    await page.getByTestId("journal-new-contra").click();
    await page.getByTestId("journal-narration").fill("Cash deposited");
    await page.getByTestId("journal-ledger").first().click();
    await page.getByRole("option", { name: "Bank Account" }).click();
    await page.getByTestId("journal-ledger").nth(1).click();
    await page.getByRole("option", { name: "Cash", exact: true }).click();
    await page.getByTestId("journal-amount").first().fill("2500");
    await page.getByTestId("journal-amount").nth(1).fill("2500");
    await page.getByTestId("journal-save").click();
    await expect(page.getByTestId("journal-list")).toContainText("CTR/26-27/00001");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
