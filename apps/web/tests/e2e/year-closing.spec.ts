import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Financial year closing (/finance/year-closing, PLT-04) on the MSW mocks: closing is blocked until the next year starts, then closes with a carry-forward and reopens with a reason. Fake data only. */
test.describe("year closing", () => {
  test("starts the next year, closes the ended year and reopens it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/year-closing/");
    await expect(page.getByRole("heading", { level: 1, name: "Financial year closing" })).toBeVisible();
    await expect(page.getByTestId("year-blocker").first()).toContainText("Start the next financial year first");
    await expect(page.getByTestId("year-close").first()).toBeDisabled();
    await page.getByTestId("year-start").click();
    await expect(page.getByTestId("year-row")).toHaveCount(2);
    await expect(page.getByTestId("year-close").last()).toBeEnabled();
    await page.getByTestId("year-close").last().click();
    await page.getByTestId("year-close-note").fill("Audited");
    await page.getByTestId("year-close-save").click();
    await expect(page.getByTestId("year-list")).toContainText("Net profit");
    await page.getByTestId("year-view").click();
    await expect(page.getByTestId("closing-figures")).toContainText("700.00");
    await expect(page.getByTestId("closing-stock")).toContainText("Sample medicine");
    await page.keyboard.press("Escape");
    await page.getByTestId("year-reopen").click();
    await page.getByTestId("year-reopen-save").click();
    await expect(page.getByTestId("year-reopen-error")).toBeVisible();
    await page.getByTestId("year-reopen-reason").fill("A late supplier bill");
    await page.getByTestId("year-reopen-save").click();
    await expect(page.getByTestId("year-list")).toContainText("Reopened");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
