import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Outstanding reports (/finance/outstanding, ACC-09) on the MSW mocks: receivables first, payables on the other tab. */
test.describe("outstanding reports", () => {
  test("receivables and payables ageing share one page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/outstanding/");
    await expect(page.getByTestId("outstanding-reports")).toBeVisible();
    await expect(page.getByRole("heading", { level: 1, name: "Customer ledger" })).toBeVisible();
    const receivables = page.waitForEvent("download");
    await page.getByTestId("balances-export").click();
    expect((await receivables).suggestedFilename()).toContain("receivables-ageing");
    await page.getByRole("radio", { name: "Payables" }).click();
    await expect(page).toHaveURL(/view=payables/);
    await expect(page.getByRole("heading", { level: 1, name: "Supplier ledger" })).toBeVisible();
    await page.goto("/finance/outstanding/?view=payables");
    await expect(page.getByRole("heading", { level: 1, name: "Supplier ledger" })).toBeVisible();
    const payables = page.waitForEvent("download");
    await page.getByTestId("balances-export").click();
    expect((await payables).suggestedFilename()).toContain("payables-ageing");
  });
});
