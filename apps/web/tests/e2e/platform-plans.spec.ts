import { expect, test } from "@playwright/test";

/** /platform/plans (LIC-01) on the MSW mocks: staff add a plan and switch it off. Runs on counter-pc and phone. */
test.describe("platform plans", () => {
  test("staff add a plan and switch it off", async ({ page }) => {
    await page.goto("/platform/plans/");
    await page.getByTestId("platform-login-email").fill("admin@meno.test");
    await page.getByTestId("platform-login-password").fill("platform-pass-12");
    await page.getByTestId("platform-login-submit").click();
    await expect(page.getByRole("heading", { level: 1, name: "Plan catalogue" })).toBeVisible();
    await expect(page.getByText("No plans yet.")).toBeVisible();

    await page.getByTestId("plan-add").click();
    await page.getByTestId("plan-save").click();
    await expect(page.getByText("Enter a price with up to 2 decimals.")).toBeVisible();
    await page.getByTestId("plan-code").fill("RETAIL_STD_1Y");
    await page.getByTestId("plan-name").fill("Retail Standard");
    await page.getByTestId("plan-maxUsers").fill("5");
    await page.getByTestId("plan-durationMonths").fill("12");
    await page.getByTestId("plan-graceDays").fill("15");
    await page.getByTestId("plan-listPrice").fill("11999");
    await page.getByTestId("plan-validFrom").fill("2027-04-01");
    await page.getByTestId("plan-save").click();
    const row = page.getByTestId("plan-row");
    await expect(row).toContainText("5 users");
    await expect(row).toContainText("Unlimited devices");
    await expect(row).toContainText("11,999.00");

    await row.getByRole("button", { name: "Edit Retail Standard" }).click();
    await page.getByLabel("Active").uncheck();
    await page.getByTestId("plan-save").click();
    await expect(row).toContainText("Switched off");
  });
});
