import { expect, test } from "@playwright/test";

/**
 * /platform businesses (PLT-14, PLT-15) on the MSW mocks: staff put a business on a plan, see its limits, and suspend
 * and resume businesses with a reason. Runs on counter-pc and phone.
 */
test.describe("platform subscriptions and suspension", () => {
  test("staff give a business a plan, suspend it and resume another", async ({ page, isMobile }) => {
    await page.goto("/platform/plans/");
    await page.getByTestId("platform-login-email").fill("admin@meno.test");
    await page.getByTestId("platform-login-password").fill("platform-pass-12");
    await page.getByTestId("platform-login-submit").click();
    await page.getByTestId("plan-add").click();
    await page.getByTestId("plan-code").fill("RETAIL_STD_1Y");
    await page.getByTestId("plan-name").fill("Retail Standard");
    await page.getByTestId("plan-maxUsers").fill("5");
    await page.getByTestId("plan-durationMonths").fill("12");
    await page.getByTestId("plan-graceDays").fill("15");
    await page.getByTestId("plan-listPrice").fill("11999");
    await page.getByTestId("plan-validFrom").fill("2020-04-01");
    await page.getByTestId("plan-save").click();
    await expect(page.getByTestId("plan-row")).toContainText("5 users");

    if (isMobile) await page.getByTestId("menu-button").click();
    const menu = page.getByRole("navigation", { name: "Main" });
    await menu.getByRole("button", { name: "Overview" }).click();
    await menu.getByRole("link", { name: "Platform dashboard" }).click();
    if (isMobile) await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { level: 1, name: "Platform dashboard" })).toBeVisible();

    // A plan: its limits are shown against what the business uses.
    const sample = page.getByTestId("business-row").filter({ hasText: "Sample Medicals" });
    await sample.getByRole("button", { name: "Manage Sample Medicals" }).click();
    await expect(page.getByTestId("business-manage")).toContainText("No plan yet");
    await page.getByTestId("subscription-save").click();
    await expect(page.getByText("Choose a plan.")).toBeVisible();
    await page.getByTestId("subscription-plan").click();
    await page.getByRole("option", { name: "Retail Standard (RETAIL_STD_1Y)" }).click();
    await page.getByTestId("subscription-save").click();
    await expect(page.getByTestId("subscription-summary")).toContainText("Retail Standard");
    await expect(page.getByTestId("subscription-summary")).toContainText("4 of 5");
    await expect(page.getByTestId("subscription-summary")).toContainText("2 of no limit");
    await page.keyboard.press("Escape");

    // Suspend needs a reason and a confirmation.
    const demo = page.getByTestId("business-row").filter({ hasText: "Demo Pharmacy" });
    await demo.getByRole("button", { name: "Manage Demo Pharmacy" }).click();
    await page.getByTestId("status-submit").click();
    await expect(page.getByText("Give a reason of 3 to 300 characters.")).toBeVisible();
    await page.getByTestId("status-reason").fill("Payment dispute");
    await page.getByTestId("status-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("status-panel")).toContainText("Suspended: Payment dispute");
    await page.keyboard.press("Escape");
    await expect(demo).toContainText("Suspended");

    // A suspended business comes back with a reason.
    const old = page.getByTestId("business-row").filter({ hasText: "Old Chemists" });
    await old.getByRole("button", { name: "Manage Old Chemists" }).click();
    await page.getByTestId("status-reason").fill("Paid");
    await page.getByTestId("status-submit").click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("status-panel")).not.toContainText("Suspended:");
    await page.keyboard.press("Escape");
    await expect(old).not.toContainText("Suspended");
  });
});
