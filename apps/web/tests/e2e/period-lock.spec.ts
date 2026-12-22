import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Period lock (/finance/period-lock, PLT-23) on the MSW mocks: lock a month, see it listed, refuse an overlap, unlock with a reason and see it as history. Fake data only. */
test.describe("period lock", () => {
  test("locks a month and unlocks it with a reason", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/finance/period-lock/");
    await expect(page.getByRole("heading", { level: 1, name: "Period lock" })).toBeVisible();
    await expect(page.getByText("No period is locked.")).toBeVisible();
    await page.getByTestId("lock-new").click();
    await page.getByTestId("lock-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("lock-company").click();
    await page.getByRole("option", { name: "Example Medicals" }).click();
    await page.getByTestId("lock-month").click();
    await page.getByRole("option").first().click();
    await page.getByTestId("lock-note").fill("Month end");
    await page.getByTestId("lock-save").click();
    await expect(page.getByTestId("lock-list")).toContainText("Locked");
    await expect(page.getByTestId("lock-list")).toContainText("Month end");

    await page.getByTestId("lock-unlock").first().click();
    await page.getByTestId("unlock-save").click();
    await expect(page.getByTestId("unlock-error")).toBeVisible();
    await page.getByTestId("unlock-reason").fill("A late supplier bill must be booked");
    await page.getByTestId("unlock-save").click();
    await expect(page.getByText("No period is locked.")).toBeVisible();
    await page.getByRole("radio", { name: "Unlocked (history)" }).click();
    await expect(page.getByTestId("lock-list")).toContainText("A late supplier bill must be booked");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
