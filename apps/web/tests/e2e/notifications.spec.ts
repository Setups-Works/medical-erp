import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Notification centre and alert rules (NTF-01, NTF-05) on the MSW mocks. Runs on the counter-pc and phone projects.
 */
test.describe("notifications", () => {
  test("owner reads, filters and marks notifications read", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/notifications/");
    await expect(page.getByRole("heading", { level: 1, name: "Notifications" })).toBeVisible();

    const rows = page.getByTestId("notification-row");
    await expect(rows).toHaveCount(3);
    await expect(page.getByTestId("unread-count")).toHaveText("2 unread");

    await page.getByRole("radio", { name: "Unread" }).click();
    await expect(rows).toHaveCount(2);

    await page.getByRole("button", { name: /Mark ".*expire within 90 days" read/ }).click();
    await expect(page.getByTestId("unread-count")).toHaveText("1 unread");
    await expect(rows).toHaveCount(1);

    await page.getByTestId("mark-all-read").click();
    await expect(page.getByTestId("unread-count")).toHaveText("You're all caught up.");
    await expect(page.getByText("No unread notifications.")).toBeVisible();
    await expect(page.getByTestId("mark-all-read")).toBeDisabled();

    await page.getByRole("radio", { name: "All" }).click();
    await expect(rows).toHaveCount(3);
    await expect(page.locator('[data-testid="notification-row"][data-read="false"]')).toHaveCount(0);
  });

  test("owner changes alert rules and sees every rule's own limits", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/notifications/");
    await expect(page.getByTestId("alert-rule-list").locator("li")).toHaveCount(5);

    // Out of range: the rule's own limit is said plainly and nothing is saved.
    const threshold = page.getByTestId("rule-NEAR_EXPIRY-threshold");
    await expect(threshold).toHaveValue("90");
    await threshold.fill("0");
    await page.getByTestId("rule-NEAR_EXPIRY-save").click();
    await expect(page.getByText("Enter a number from 1 to 365.")).toBeVisible();

    await threshold.fill("60");
    await page.getByTestId("rule-NEAR_EXPIRY-save").click();
    await expect(page.getByTestId("rule-NEAR_EXPIRY").getByText("Saved")).toBeVisible();
    await expect(page.getByTestId("rule-NEAR_EXPIRY-threshold")).toHaveValue("60");

    // A rule without a number can only be switched off.
    await expect(page.getByTestId("rule-LOW_STOCK-threshold")).toHaveCount(0);
    await page.getByTestId("rule-LOW_STOCK-enabled").uncheck();
    await page.getByTestId("rule-LOW_STOCK-save").click();
    await expect(page.getByTestId("rule-LOW_STOCK").getByText("Saved")).toBeVisible();
    await expect(page.getByTestId("rule-LOW_STOCK-enabled")).not.toBeChecked();
  });

  test("the keyboard reaches a control on the page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/notifications/");
    await expect(page.getByTestId("notifications")).toBeVisible();
    await page.keyboard.press("Tab");
    const focused = await page.evaluate(() => document.activeElement?.tagName ?? "BODY");
    expect(focused).not.toBe("BODY");
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.notifications", "error"));
    await page.goto("/notifications/");
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByText("Couldn’t load your notifications.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.notifications"));
    await page.getByTestId("notifications-retry").click();
    await expect(page.getByTestId("notification-list")).toBeVisible();
  });

  test("a billing operator has an inbox but no alert rules", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/notifications/");
    await expect(page.getByTestId("notification-list")).toBeVisible();
    await expect(page.getByTestId("alert-rules")).toHaveCount(0);
  });
});
