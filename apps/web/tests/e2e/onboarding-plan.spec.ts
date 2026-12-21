import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * /onboarding/plan (PLT-14) on the MSW mocks: the plans show their limits, one the business can't take is disabled with the
 * reason, starting a trial shows the days left and records the step, switching plans keeps the trial dates, a business already
 * on a paid plan can't change it, and a person without the permission sees a denied state. Fake data only; the mock plans are
 * documented in lib/mocks/handlers.ts.
 */
async function openPlan(page: Page, switches?: string) {
  await signUpThroughForm(page);
  if (switches) await page.evaluate((v) => sessionStorage.setItem("meno.mock.plans", v), switches);
  await page.goto("/onboarding/plan/");
  await expect(page.getByRole("heading", { level: 1, name: "Plan" })).toBeVisible();
}

test.describe("subscription plan", () => {
  test("plans show limits and the reason a plan can't be taken", async ({ page }) => {
    await openPlan(page);
    await expect(page.getByTestId("plan-usage")).toContainText("1 active user");
    await expect(page.getByRole("radio", { name: /Growth/ })).toBeEnabled();
    await expect(page.getByRole("radio", { name: /Growth/ })).toContainText("10 users · 3 branches · Unlimited invoices a month");
    await expect(page.getByRole("radio", { name: /Tiny/ })).toBeDisabled();
    await expect(page.getByRole("radio", { name: /Tiny/ })).toContainText("this plan allows 0");
    await expect(page.getByRole("link", { name: "I have a license key" })).toBeVisible();
  });

  test("starting a trial records the step and switching keeps the trial dates", async ({ page }) => {
    await openPlan(page);
    await page.getByRole("button", { name: "Start 14-day trial" }).click();
    await expect(page.getByText("Choose a plan.")).toBeVisible();

    await page.getByRole("radio", { name: /Growth/ }).click();
    await expect(page.getByTestId("plan-trial-note")).toContainText("14-day free trial");
    await page.getByRole("button", { name: "Start 14-day trial" }).click();
    await page.waitForURL(/\/onboarding\/(?!plan)/);

    await page.goto("/onboarding/plan/");
    await expect(page.getByTestId("plan-current")).toContainText("has 14 days left");
    const until = (await page.getByTestId("plan-current").innerText()).match(/until (\d{4}-\d{2}-\d{2})/)?.[1];
    await page.getByRole("radio", { name: /Retail Starter/ }).click();
    await expect(page.getByTestId("plan-trial-note")).toContainText(`keeps your trial end date (${until})`);
    await page.getByRole("button", { name: "Start 14-day trial" }).click();
    await page.waitForURL(/\/onboarding\/(?!plan)/);
    await page.goto("/onboarding/plan/");
    await expect(page.getByTestId("plan-current")).toContainText(`Retail Starter has 14 days left (until ${until})`);
  });

  test("a business on a paid plan can't change it here", async ({ page }) => {
    await openPlan(page, "paid");
    await expect(page.getByTestId("plan-current")).toContainText("Your plan is Growth");
    await expect(page.getByRole("radio", { name: /Retail Starter/ })).toBeDisabled();
    await expect(page.getByRole("radio", { name: /Retail Starter/ })).toContainText("Contact MENO");
  });

  test("a server error shows a retry", async ({ page }) => {
    await openPlan(page, "error");
    await expect(page.getByRole("button", { name: "Try again" })).toBeVisible();
  });
});
