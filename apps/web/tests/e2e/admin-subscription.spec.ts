import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /admin/subscription (PLT-14) on the MSW mocks: no plan yet, start a trial from the list, usage bars with their levels
 * (nearly full near the limit), switching keeps the trial dates, a paid plan can't be changed, a server error offers a retry.
 * Fake data only; the mock plans are documented in lib/mocks/handlers.ts.
 */
async function open(page: Page, switches?: string) {
  await signUpThroughForm(page);
  if (switches) await page.evaluate((v) => sessionStorage.setItem("meno.mock.plans", v), switches);
  await page.goto("/admin/subscription/");
  await expect(page.getByRole("heading", { level: 1, name: "Subscription" })).toBeVisible();
}

test.describe("subscription management", () => {
  test("starts a trial, shows the bars and switches plan keeping the dates", async ({ page }) => {
    await open(page);
    await expect(page.getByTestId("sub-current")).toContainText("No plan yet");
    await page.getByTestId("plan-BOTH_GROWTH").getByRole("button", { name: "Start 14-day trial" }).click();
    await expect(page.getByTestId("sub-current")).toContainText("Growth");
    await expect(page.getByTestId("sub-current")).toContainText("Trial");
    await expect(page.getByTestId("meter-USERS")).toContainText("1 of 10");
    await expect(page.getByTestId("meter-INVOICES")).toContainText("no limit");
    const dates = await page.getByTestId("sub-dates").innerText();
    await page.getByTestId("plan-BOTH_BASIC").getByRole("button", { name: "Switch to this plan" }).click();
    await expect(page.getByTestId("sub-current")).toContainText("Basic");
    await expect(page.getByTestId("sub-dates")).toHaveText(dates);
  });

  test("a bar near its limit is marked and a plan that doesn't fit is disabled", async ({ page }) => {
    await open(page, "busy");
    await page.getByTestId("plan-BOTH_BASIC").getByRole("button", { name: "Start 14-day trial" }).click();
    await expect(page.getByTestId("meter-INVOICES")).toHaveAttribute("data-level", "WARN");
    await expect(page.getByTestId("meter-INVOICES")).toContainText("never blocked");
    await expect(page.getByTestId("plan-BOTH_TINY").getByRole("button")).toBeDisabled();
    // The mock business sells retail and wholesale, so a retail-only plan can't be taken.
    await expect(page.getByTestId("plan-RETAIL_STARTER").getByRole("button")).toBeDisabled();
    await expect(page.getByTestId("plan-RETAIL_STARTER")).toContainText("For Retail businesses only.");
  });

  test("a paid plan can't be changed here and an error offers a retry", async ({ page }) => {
    await open(page, "paid");
    await expect(page.getByTestId("sub-current")).toContainText("Active");
    await expect(page.getByTestId("plan-RETAIL_STARTER").getByRole("button")).toBeDisabled();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.plans", "error"));
    await page.reload();
    await expect(page.getByRole("button", { name: "Try again" })).toBeVisible();
  });
});
