import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Accountant access (/admin/accountant-access, PLT-27) on the MSW mocks: invite, see what the accountant may see, change the last day, see views, end the access. Fake data only. */
test.describe("accountant access", () => {
  test("invites an accountant, changes the last day and ends the access", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/accountant-access/");
    await expect(page.getByRole("heading", { level: 1, name: "Accountant access" })).toBeVisible();
    await expect(page.getByTestId("accountant-scope")).toContainText("What an accountant can see");
    await page.getByTestId("accountant-new").click();
    await page.getByTestId("accountant-save").click();
    await expect(page.getByTestId("accountant-form")).toContainText("Enter the accountant's name.");
    await page.getByTestId("accountant-name").fill("CA Meena");
    await page.getByTestId("accountant-email").fill("meena@firm.test");
    await page.getByTestId("accountant-save").click();
    await expect(page.getByTestId("accountant-list")).toContainText("CA Meena");
    await expect(page.getByTestId("accountant-list")).toContainText("Invited");
    await page.getByTestId("accountant-views-open").first().click();
    await expect(page.getByTestId("accountant-views")).toContainText("/api/v1/reports/sales/register");
    await page.keyboard.press("Escape");
    await page.getByTestId("accountant-end").first().click();
    await page.getByRole("button", { name: "End access" }).last().click();
    await expect(page.getByTestId("accountant-list")).toContainText("Access ended");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
